package nhcm.jvmrtdp.tools;

import nhcm.jvmrtdp.throwble.DLLException;

import java.io.IOException;
import java.io.InputStream;
import java.lang.management.ManagementFactory;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.HashMap;
import java.util.Map;

/** Native library loader. The original class and method names are retained for Java API compatibility. */
public final class DLLSupport {
    public static final String AGENT_RESOURCE = NativePlatform.agentResource(
            System.getProperty("os.name"), System.getProperty("os.arch"));
    private static final Map<String, Path> LOADED_RESOURCES = new HashMap<>();

    private DLLSupport() {}

    public static void loadAgent() {
        // -agentpath can run before the agent's Java classes are visible. Loading the
        // same image through JNI later binds those classes to the OnLoad environment.
        String filename = Paths.get(AGENT_RESOURCE).getFileName().toString();
        for (String option : ManagementFactory.getRuntimeMXBean().getInputArguments()) {
            if (option.equals("-agentlib:jvmrtdp-agent") || option.startsWith("-agentlib:jvmrtdp-agent=")) {
                // Bind the image selected at VM startup. A second extraction would have
                // separate JVMTI state and could not see an existing startup stop.
                System.loadLibrary("jvmrtdp-agent");
                return;
            }
            if (!option.startsWith("-agentpath:")) continue;
            String path = option.substring("-agentpath:".length()).split("=", 2)[0];
            Path agent = Paths.get(path);
            if (agent.isAbsolute() && filename.equals(agent.getFileName().toString())) {
                System.load(agent.toString());
                return;
            }
        }
        loadDllFromJar(AGENT_RESOURCE);
    }

    public static synchronized Path loadDllFromJar(String resourcePath) {
        Path loaded = LOADED_RESOURCES.get(resourcePath);
        if (loaded != null) return loaded;
        try (InputStream in = DLLSupport.class.getResourceAsStream(resourcePath)) {
            if (in == null) throw new IOException("Missing native resource. Package the library for the target JVM.");
            Path directory = Files.createTempDirectory("jvmrtdp-native-");
            directory.toFile().deleteOnExit();
            Path library = directory.resolve(Paths.get(resourcePath).getFileName());
            Files.copy(in, library);
            library.toFile().deleteOnExit();
            System.load(library.toAbsolutePath().toString());
            LOADED_RESOURCES.put(resourcePath, library);
            return library;
        } catch (IOException | UnsatisfiedLinkError exception) {
            throw new DLLException(resourcePath, exception.toString());
        }
    }
}
