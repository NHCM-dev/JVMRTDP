package nhcm.jvmrtdp.controllerside.tui;

import org.junit.jupiter.api.Test;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static nhcm.jvmrtdp.controllerside.tui.TerminalScreen.*;

class ShellUiTest {
    @Test void cursorEditingPreservesSupplementaryCodePoints() {
        LineBuffer line = new LineBuffer("a界");
        line.edit(TuiKey.LEFT);
        line.edit(0x1F604);
        assertEquals("a😄_界", line.marked());
        line.edit(TuiKey.LEFT);
        line.edit(TuiKey.DELETE);
        assertEquals("a_界", line.marked());
        line.edit(TuiKey.RIGHT);
        line.edit(TuiKey.BACKSPACE);
        assertEquals("a", line.toString());
        line.edit(TuiKey.CTRL_U);
        assertEquals("_", line.marked());
    }

    @Test void completionReplacesOnlyTheTokenBeingEdited() {
        LineBuffer line = new LineBuffer("dbg stez 2");
        for (int i = 0; i < 3; i++) line.edit(TuiKey.LEFT);
        line.complete("step");
        assertEquals("dbg step_ 2", line.marked());
        line.set("/var");
        line.complete("/vars");
        assertEquals("/vars _", line.marked());
    }

    @Test void styledRowsFitTheActualCellBudget() {
        String source = "public int id = 42; // 中文";
        assertEquals(source, strip(Studio.source(source)));
        assertEquals("invokevirtual #7", strip(Studio.instruction("invokevirtual #7")));
        for (int width : new int[]{1, 12, 24, 40, 80, 132}) {
            for (String line : Arrays.asList(Studio.header(" JVMRTDP 100  |  debug", "PAUSED", width),
                    Studio.status("connected / 测试", width), Studio.section("Debug", width),
                    Studio.hint("Ctrl+K command", width))) {
                assertEquals(width, displayWidth(line), line);
            }
        }
    }

    @Test void navigatorFiltersAndResizesWithoutLosingSelection() {
        TuiNavigator menu = new TuiNavigator(Arrays.asList("Browse", "Threads", "Debug"), 2, false);
        for (int width : new int[]{24, 40, 80}) {
            for (int height : new int[]{1, 2, 3, 8, 18}) {
                List<String> rows = menu.render(width, height, "browse");
                assertEquals(height, rows.size());
                for (String line : rows) assertTrue(displayWidth(line) <= width, line);
            }
        }
        menu.key('r');
        menu.key(TuiKey.DOWN);
        assertEquals(1, menu.key(TuiKey.ENTER).intValue());
        menu.key('z');
        assertNull(menu.key(TuiKey.ENTER));
        assertEquals(-1, menu.key(TuiKey.ESCAPE).intValue());
    }

    private static String strip(String text) { return text.replaceAll("\033\\[[0-9;]*m", ""); }
}
