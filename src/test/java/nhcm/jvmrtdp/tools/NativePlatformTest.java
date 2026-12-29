package nhcm.jvmrtdp.tools;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class NativePlatformTest {
    @Test void mapsSystemAndCpuNames() {
        assertEquals("/natives/windows-x86_64/jvmrtdp-agent.dll",
                NativePlatform.agentResource("Windows 11", "amd64"));
        assertEquals("/natives/linux-x86_64/libjvmrtdp-agent.so",
                NativePlatform.agentResource("Linux", "x86_64"));
        assertEquals("/natives/linux-aarch64/libjvmrtdp-agent.so",
                NativePlatform.agentResource("Linux", "aarch64"));
        assertEquals("/natives/macos-aarch64/libjvmrtdp-agent.dylib",
                NativePlatform.agentResource("Mac OS X", "arm64"));
        assertEquals("/natives/macos-x86_64/libjvmrtdp-agent.dylib",
                NativePlatform.agentResource("Darwin", "x64"));
        assertThrows(IllegalArgumentException.class, () -> NativePlatform.agentResource("Linux", "i386"));
        assertThrows(IllegalArgumentException.class, () -> NativePlatform.agentResource("other", "amd64"));
    }

    @Test void hostLibraryIsPackaged() {
        assertNotNull(DLLSupport.class.getResource(DLLSupport.AGENT_RESOURCE), DLLSupport.AGENT_RESOURCE);
    }
}
