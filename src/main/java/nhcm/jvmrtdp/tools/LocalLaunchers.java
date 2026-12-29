package nhcm.jvmrtdp.tools;

import nhcm.jvmrtdp.JVMProcess;
import java.io.File;
import java.lang.reflect.Method;
import java.time.Instant;
import java.util.Map;
import java.util.HashSet;
import java.util.Set;
import java.util.Collections;
import java.util.Optional;
import java.util.stream.Stream;

/** Optional ProcessHandle adapter. Java 8 keeps the JDK Attach provider only. */
final class LocalLaunchers {
    static final LocalLaunchers INSTANCE = create();
    private final Method all, of, info, pid, user, command, started, alive;

    private static LocalLaunchers create() {
        try { return new LocalLaunchers(); }
        catch (ReflectiveOperationException | SecurityException unavailable) { return null; }
    }

    private LocalLaunchers() throws ReflectiveOperationException {
        Class<?> handle = Class.forName("java.lang.ProcessHandle");
        Class<?> details = Class.forName("java.lang.ProcessHandle$Info");
        all = handle.getMethod("allProcesses");
        of = handle.getMethod("of", long.class);
        info = handle.getMethod("info");
        pid = handle.getMethod("pid");
        alive = handle.getMethod("isAlive");
        user = details.getMethod("user");
        command = details.getMethod("command");
        started = details.getMethod("startInstant");
    }

    private Object handle(long id) throws ReflectiveOperationException {
        return ((Optional<?>) of.invoke(null, id)).orElse(null);
    }

    boolean alive(long id) {
        try {
            Object process = handle(id);
            return process != null && (boolean) alive.invoke(process);
        } catch (ReflectiveOperationException | SecurityException unavailable) { return false; }
    }

    Instant start(long id) {
        try {
            Object process = handle(id);
            return process == null ? null : (Instant) ((Optional<?>) started.invoke(info.invoke(process))).orElse(null);
        } catch (ReflectiveOperationException | SecurityException unavailable) { return null; }
    }

    // On Windows, reading ProcessHandle.Info opens a process and resolves its user.
    // A Windows executable cannot change in place. Recheck negatives periodically
    // and always inspect new identities (ProcessHandle includes creation time).
    private Set<Object> skipped = Collections.emptySet();
    private long expires;

    // Do not probe candidates by attaching or expose command-line arguments.
    synchronized void supplement(long self, Map<Long, JVMProcess> found, JRDInjector injector) {
        try {
            Optional<?> owner = (Optional<?>) user.invoke(info.invoke(handle(self)));
            if (!owner.isPresent()) return;
            boolean windows = File.separatorChar == '\\';
            if (System.nanoTime() >= expires) {
                skipped = Collections.emptySet();
                expires = System.nanoTime() + 10_000_000_000L;
            }
            Set<Object> next = new HashSet<>();
            try (Stream<?> stream = (Stream<?>) all.invoke(null)) {
                stream.forEach(process -> {
                    try {
                        long id = (long) pid.invoke(process);
                        if (id <= 0 || id == self || found.containsKey(id)) return;
                        if (windows && skipped.contains(process)) {
                            next.add(process);
                            return;
                        }
                        Object details = info.invoke(process);
                        Optional<?> processOwner = (Optional<?>) user.invoke(details);
                        if (!owner.equals(processOwner)) {
                            if (windows && processOwner.isPresent()) next.add(process);
                            return;
                        }
                        String path = (String) ((Optional<?>) command.invoke(details)).orElse(null);
                        if (path == null) return;
                        String name = new File(path).getName();
                        if (!isLauncher(name)) {
                            if (windows) next.add(process);
                            return;
                        }
                        Instant time = (Instant) ((Optional<?>) started.invoke(details)).orElse(null);
                        found.put(id, new JVMProcess(id, name, "", name + " [candidate]", time, injector));
                    } catch (ReflectiveOperationException | SecurityException ignored) {
                        // A process can disappear between enumeration and reading its info.
                    }
                });
            }
            skipped = next;
        } catch (ReflectiveOperationException | SecurityException ignored) {
            // Keep the provider's confirmed results.
        }
    }

    static boolean isLauncher(String name) {
        return "java".equalsIgnoreCase(name) || "javaw".equalsIgnoreCase(name)
                || "java.exe".equalsIgnoreCase(name) || "javaw.exe".equalsIgnoreCase(name);
    }
}
