package nhcm.jvmrtdp.tools;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class DiscoveryTest {
    @Test void identifiesLaunchersWithoutMatchingSubstrings() {
        for (String name : new String[]{"java", "javaw", "java.exe", "JAVAW.EXE"})
            assertTrue(LocalLaunchers.isLauncher(name));
        for (String name : new String[]{"javac", "java-helper.exe", "javascript", "notjava", ""})
            assertFalse(LocalLaunchers.isLauncher(name));
    }

    @Test void neverDisplaysArgumentsOrTerminalControls() {
        assertEquals("example.Main", JRDInjector.entryPoint("example.Main --token=example", 123));
        assertEquals("app.jar", JRDInjector.entryPoint("app.jar\tpassword", 123));
        assertEquals("app.jar", JRDInjector.entryPoint("app.jar\033[2J", 123));
        assertEquals("java", JRDInjector.entryPoint("123", 123));
    }
}
