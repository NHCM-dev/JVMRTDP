import nhcm.jvmrtdp.api.JvmRtdpClient;
import nhcm.jvmrtdp.api.JvmRtdpSession;
import nhcm.jvmrtdp.handles.jvm.RemoteJvmtiThread;
import nhcm.jvmrtdp.handles.java.RemoteObject;
import java.io.*;
import java.util.*;
import java.util.concurrent.TimeUnit;

/** Local smoke benchmark, JDK 17+. Only attaches to its own child. */
public class PerformanceProbe {
    public static void main(String[] args) throws Exception {
        if (args.length > 0 && args[0].equals("child")) {
            Thread worker = new Thread(() -> {
                try { Thread.sleep(120000); } catch (InterruptedException done) { }
            }, "probe-worker");
            worker.setDaemon(true);
            worker.start();
            System.out.println("ready");
            System.in.read();
            return;
        }
        boolean hidden = args.length > 0 && args[0].equals("no-perf");
        boolean debug = args.length == 2 && "debug".equals(args[0]);
        String startup = debug ? "-agentpath:" + new File(args[1]).getAbsolutePath() : "-Xms16m";
        Process child = new ProcessBuilder("java", startup, "-XX:+EnableDynamicAgentLoading",
                "--enable-native-access=ALL-UNNAMED", hidden ? "-XX:-UsePerfData" : "-XX:+UsePerfData",
                "-cp", new File(PerformanceProbe.class.getProtectionDomain().getCodeSource()
                        .getLocation().toURI()).getAbsolutePath(), "PerformanceProbe", "child")
                .redirectError(ProcessBuilder.Redirect.INHERIT).start();
        try (JvmRtdpClient client = JvmRtdpClient.open()) {
            if (!"ready".equals(new BufferedReader(new InputStreamReader(child.getInputStream())).readLine()))
                throw new IOException("Fixture startup failed");
            boolean found = client.processes().stream().anyMatch(p -> p.pid() == child.pid());
            System.out.println("discovered=" + found);
            if (!found) throw new AssertionError("Fixture missing from process list");
            measure("scan", 5, () -> client.processes());
            for (int i = 0; i < 3; i++) {
                long start = System.nanoTime();
                try (JvmRtdpSession session = client.attach(child.pid())) {
                    System.out.printf(Locale.ROOT, "attach #%d %.2f ms%n", i+1, (System.nanoTime()-start)/1e6);
                    if (!session.nativeAvailable()) throw new AssertionError(session.nativeDescription());
                    if (i != 0) continue;
                    if (debug) verifyPausedProbe(session);
                    measure("root package", 25, () -> session.jni().findPackage(""));
                    measure("stats", 100, () -> session.jni().statistics());
                    measure("debug probe", 100, () -> {
                        if (session.jvmti().pausedSequences().length != 0) throw new AssertionError("unexpected stop");
                    });
                    measure("debug states", 100, () -> session.jvmti().debuggerStates().forEach(s -> s.close()));
                }
            }
        } finally {
            child.getOutputStream().close();
            if (!child.waitFor(10, TimeUnit.SECONDS)) {
                child.destroyForcibly();
                throw new AssertionError("Fixture failed to exit");
            }
        }
    }

    private static void verifyPausedProbe(JvmRtdpSession session) {
        long before = session.jni().statistics().retainedHandles();
        session.jvmti().configureDebugger(true);
        List<RemoteJvmtiThread> threads = session.jvmti().threads();
        try {
            RemoteJvmtiThread worker = threads.stream().filter(t -> t.name().equals("probe-worker"))
                    .findFirst().orElseThrow(AssertionError::new);
            worker.pauseInDebugger();
            try {
                long handles = session.jni().statistics().retainedHandles();
                long[] ids = session.jvmti().pausedSequences();
                if (ids.length != 1) throw new AssertionError("Expected one paused thread");
                measure("paused probe", 100, () -> {
                    if (!Arrays.equals(ids, session.jvmti().pausedSequences())) throw new AssertionError();
                });
                if (session.jni().statistics().retainedHandles() != handles) throw new AssertionError("Handle leak");
                measure("paused states", 100, () -> session.jvmti().debuggerStates().forEach(s -> s.close()));
            } finally {
                session.jvmti().continueExecution(worker.object());
            }
        } finally {
            List<RemoteObject> handles = new ArrayList<>();
            for (RemoteJvmtiThread thread : threads) handles.add(thread.object());
            RemoteObject.closeAll(handles);
            if (handles.stream().anyMatch(h -> !h.isReleased())) throw new AssertionError("Open handle");
            if (session.jni().statistics().retainedHandles() != before) throw new AssertionError("Retained handle");
            session.jvmti().configureDebugger(false);
        }
    }

    private static void measure(String name, int count, Runnable operation) {
        for (int i=0; i<3; i++) operation.run();
        long[] times = new long[count];
        for (int i=0; i<count; i++) {
            long start = System.nanoTime();
            operation.run();
            times[i] = System.nanoTime() - start;
        }
        Arrays.sort(times);
        System.out.printf(Locale.ROOT, "%s median %.3f ms, p95 %.3f ms%n", name,
                times[count/2]/1e6, times[(int)Math.ceil(count*0.95)-1]/1e6);
    }
}
