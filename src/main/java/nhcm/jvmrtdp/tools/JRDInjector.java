package nhcm.jvmrtdp.tools;

import com.sun.tools.attach.VirtualMachine;
import com.sun.tools.attach.VirtualMachineDescriptor;
import nhcm.jvmrtdp.JVMProcess;
import nhcm.jvmrtdp.attach.AgentJarLocator;
import nhcm.jvmrtdp.attach.AgentOptions;
import nhcm.jvmrtdp.attach.AgentJarStager;
import nhcm.jvmrtdp.attach.EndpointFactory;
import nhcm.jvmrtdp.handles.ServerHandle;
import nhcm.jvmrtdp.throwble.InjectionException;
import nhcm.jvmrtdp.utils.ProcessIds;

import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.*;

/** Controller facade over the local JDK Attach provider. No controller-side native library is required. */
public class JRDInjector {
    public static final Duration DEFAULT_CONNECT_TIMEOUT = Duration.ofSeconds(15);

    public List<JVMProcess> getProcesses() {
        long self = ProcessIds.current();
        Map<Long, JVMProcess> found = new TreeMap<>();
        try {
            for (VirtualMachineDescriptor descriptor : VirtualMachine.list()) {
                long pid;
                try { pid = Long.parseLong(descriptor.id()); }
                catch (NumberFormatException notPid) { continue; }
                if (pid <= 0 || pid == self) continue;
                String display = descriptor.displayName();
                // Main arguments may contain credentials. Keep only the entry point.
                found.put(pid, process(pid, entryPoint(display, pid)));
            }
        } catch (NoClassDefFoundError missing) {
            throw missingProvider(missing);
        }
        if (LocalLaunchers.INSTANCE != null) LocalLaunchers.INSTANCE.supplement(self, found, this);
        return Collections.unmodifiableList(new ArrayList<>(found.values()));
    }

    static String entryPoint(String display, long pid) {
        if (display == null || display.isEmpty() || display.equals(Long.toString(pid))) return "java";
        int end = 0;
        while (end < display.length() && !Character.isWhitespace(display.charAt(end))
                && !Character.isISOControl(display.charAt(end))) end++;
        return end == 0 ? "java" : display.substring(0, end);
    }

    public JVMProcess getProcess(long pid) {
        if (pid <= 0 || pid == ProcessIds.current()) throw new InjectionException("Choose another JVM PID");
        for (JVMProcess process : getProcesses()) if (process.pid() == pid) return process;
        // A JVM with performance counters disabled may not be listed. Only the provider decides access.
        return process(pid, Long.toString(pid));
    }

    private JVMProcess process(long pid, String display) {
        return new JVMProcess(pid, "java", "", display, startInstant(pid), this);
    }

    private static Instant startInstant(long pid) {
        return LocalLaunchers.INSTANCE == null ? null : LocalLaunchers.INSTANCE.start(pid);
    }

    /** A caller that already chose a PID does not need a second system-wide scan. */
    public JVMProcess attachTarget(long pid) {
        if (pid <= 0 || pid == ProcessIds.current()) throw new InjectionException("Choose another JVM PID");
        return process(pid, Long.toString(pid));
    }

    public boolean isProcessAlive(long pid) {
        if (LocalLaunchers.INSTANCE != null) return LocalLaunchers.INSTANCE.alive(pid);
        for (JVMProcess process : getProcesses()) if (process.pid() == pid) return true;
        return false;
    }

    public String processArchitecture(long pid) {
        // Discovery must not attach to every process merely to read a system property.
        return "unknown";
    }

    public ServerHandle inject(JVMProcess process) {
        return inject(process, AgentJarLocator.locateCurrentJar(), DEFAULT_CONNECT_TIMEOUT);
    }

    public ServerHandle inject(JVMProcess process, Path agentJar, Duration timeout) {
        if (timeout == null || timeout.isZero() || timeout.isNegative()) {
            throw new IllegalArgumentException("Timeout must be positive");
        }
        Path staged = AgentJarStager.stage(agentJar);
        AgentOptions options = EndpointFactory.create(process.pid());
        long deadline = System.nanoTime() + timeout.toNanos();
        CompletableFuture<ServerHandle> request = new CompletableFuture<>();
        Thread worker = new Thread(() -> {
            try {
                request.complete(attachAndConnect(process, staged, options, deadline));
            } catch (Throwable failure) {
                request.completeExceptionally(failure);
            }
        }, "jvmrtdp-jdk-attach");
        worker.setDaemon(true);
        worker.start();
        try {
            return request.get(Math.max(0, deadline - System.nanoTime()), TimeUnit.NANOSECONDS);
        } catch (InterruptedException interrupted) {
            request.thenAccept(ServerHandle::close);
            worker.interrupt();
            Thread.currentThread().interrupt();
            throw new InjectionException("Interrupted during JDK attach", interrupted);
        } catch (TimeoutException expired) {
            request.thenAccept(ServerHandle::close);
            worker.interrupt();
            throw new InjectionException("JDK attach timed out for PID " + process.pid(), expired);
        } catch (ExecutionException failed) {
            Throwable cause = failed.getCause();
            if (cause instanceof NoClassDefFoundError) throw missingProvider(cause);
            throw new InjectionException("JDK attach failed for PID " + process.pid() + ": " + cause, cause);
        }
    }

    private static ServerHandle attachAndConnect(JVMProcess process, Path staged, AgentOptions options,
                                                  long deadline) throws Exception {
        VirtualMachine vm = VirtualMachine.attach(Long.toString(process.pid()));
        try {
            if (Thread.currentThread().isInterrupted() || System.nanoTime() >= deadline) {
                throw new TimeoutException("JDK attach expired before agent startup");
            }
            vm.loadAgent(staged.toString(), options.encode());
        } finally {
            vm.detach();
        }
        long remaining = deadline - System.nanoTime();
        if (remaining <= 0) throw new InjectionException("No time left for the agent handshake");
        return ServerHandle.connect(process, options, Duration.ofNanos(remaining));
    }

    private static InjectionException missingProvider(Throwable cause) {
        return new InjectionException("Use a full JDK with jdk.attach, or include JDK 8 lib/tools.jar on the classpath", cause);
    }
}
