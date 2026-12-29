package nhcm.jvmrtdp.controllerside.tui;

import org.junit.jupiter.api.Test;
import org.jline.terminal.Size;
import org.jline.terminal.impl.DumbTerminal;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

class TuiNavigatorTest {
    @Test void silentPollDoesNotBlockNavigationOrDisplaceUserAction() {
        List<String> completed = new ArrayList<>();
        try (TuiTaskRunner tasks = new TuiTaskRunner("test-navigation")) {
            assertTrue(tasks.submit("", () -> "poll", completed::add, error -> fail(error)));
            assertTrue(tasks.submitOrQueue("", () -> "refresh", completed::add, error -> fail(error)));
            assertFalse(tasks.userOperationBusy());
            assertTrue(tasks.submitOrQueue("load", () -> "load", completed::add, error -> fail(error)));
            assertFalse(tasks.submitOrQueue("", () -> "refresh", completed::add, error -> fail(error)));
            assertTrue(tasks.userOperationBusy());
            assertTrue(tasks.awaitCompletion(2000));
            tasks.poll();
            assertTrue(tasks.userOperationBusy());
            assertTrue(tasks.awaitCompletion(2000));
            tasks.poll();
            assertEquals(Arrays.asList("poll", "load"), completed);
            assertFalse(tasks.busy());
        }
    }

    @Test void terminalDecodesKeysAndRepaintsOnlyChangedRows() throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        byte[] keys = "\020测\033[B".getBytes(StandardCharsets.UTF_8);
        DumbTerminal terminal = new DumbTerminal("test", "dumb", new ByteArrayInputStream(keys),
                bytes, StandardCharsets.UTF_8);
        terminal.setSize(new Size(30, 5));
        try (TerminalScreen screen = new TerminalScreen(terminal)) {
            assertEquals(TuiKey.CTRL_P, screen.readKey(2000));
            assertEquals((int) '测', screen.readKey(2000));
            assertEquals(TuiKey.DOWN, screen.readKey(2000));
            screen.draw(Arrays.asList("first", "second"));
            bytes.reset();
            screen.draw(Arrays.asList("first", "second"));
            assertEquals(0, bytes.size());
            screen.draw(Arrays.asList("first", "changed"));
            assertFalse(bytes.toString("UTF-8").contains("first"));
            assertTrue(bytes.toString("UTF-8").contains("\033[2;1Hchanged"));
            terminal.setSize(new Size(20, 4));
            bytes.reset();
            screen.draw(Arrays.asList("first", "changed"));
            assertTrue(bytes.toString("UTF-8").contains("first"));
        }
        assertTrue(bytes.toString("UTF-8").contains("\033[?25h"));
    }

    @Test void narrowScreensKeepCurrentView() {
        List<String> names = Arrays.asList("browse", "debug", "methods", "threads");
        for (int i = 0; i < names.size(); i++) {
            String line = TuiNavigator.tabs(names, i, 14);
            assertTrue(line.contains(TerminalScreen.REVERSE + " " + names.get(i)));
            assertTrue(TerminalScreen.displayWidth(line) <= 14);
        }
        for (TargetTui.Tab tab : TargetTui.Tab.values()) {
            List<String> keys = ViewShortcuts.forView(tab, false, false, true);
            assertTrue(TerminalScreen.displayWidth(TuiNavigator.hints(30, keys)) <= 30);
            assertEquals(4, new TuiNavigator(keys, 0, true).render(26, 4, "help").size());
        }
    }

    @Test void filterAndCancel() {
        TuiNavigator menu = new TuiNavigator(Arrays.asList("browse", "debug", "threads"), 0, false);
        menu.key('T');
        assertEquals(2, menu.key(TuiKey.ENTER));
        menu.key('z');
        assertNull(menu.key(TuiKey.ENTER));
        assertEquals(-1, menu.key(TuiKey.ESCAPE));
        assertEquals(-1, new TuiNavigator(Collections.singletonList("F8 Run"), 0, true).key(TuiKey.ENTER));
    }

    @Test void unicodeInputAndSpecialKeys() {
        StringBuilder text = new StringBuilder();
        assertTrue(TuiKey.edit(text, '测'));
        assertTrue(TuiKey.edit(text, 0x1f680));
        assertFalse(TuiKey.edit(text, TuiKey.UP));
        assertTrue(TuiKey.edit(text, TuiKey.BACKSPACE));
        assertEquals("测", text.toString());
        assertEquals(Arrays.asList("中", "文"), TuiFooter.wrapText("中\r\n文", 20));
    }
}
