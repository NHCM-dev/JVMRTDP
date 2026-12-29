package nhcm.jvmrtdp.tools;

import java.util.Locale;

/** Resource layout shared by CMake and the target JVM, independent of the controller OS. */
public final class NativePlatform {
    private NativePlatform() {}

    public static String agentResource(String osName, String architecture) {
        String os = osName.toLowerCase(Locale.ROOT);
        String arch = architecture.toLowerCase(Locale.ROOT);
        if ("amd64".equals(arch) || "x64".equals(arch)) arch = "x86_64";
        if ("arm64".equals(arch)) arch = "aarch64";
        if (!"x86_64".equals(arch) && !"aarch64".equals(arch)) {
            throw new IllegalArgumentException("Unsupported JVM architecture: " + architecture);
        }
        if (os.startsWith("windows")) return "/natives/windows-" + arch + "/jvmrtdp-agent.dll";
        if (os.equals("linux")) return "/natives/linux-" + arch + "/libjvmrtdp-agent.so";
        if (os.startsWith("mac") || os.equals("darwin")) {
            return "/natives/macos-" + arch + "/libjvmrtdp-agent.dylib";
        }
        throw new IllegalArgumentException("Unsupported JVM operating system: " + osName);
    }
}
