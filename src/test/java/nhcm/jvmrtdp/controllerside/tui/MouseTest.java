package nhcm.jvmrtdp.controllerside.tui;

import org.jline.terminal.Size;
import org.jline.terminal.impl.DumbTerminal;
import org.junit.jupiter.api.Test;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

class MouseTest {
    @Test void hoverIsVisualOnlyAndUsesCellsAcrossColorChanges() {
        MouseMap mouse = new MouseMap();
        mouse.area(0, 1, 3, e -> fail("motion must not execute a button"));
        List<String> rows = Collections.singletonList("A" + Studio.MINT + "中" + TerminalScreen.RESET + "BC");
        mouse.dispatch(new TuiMouse(35, 2, 0, false));
        String painted = mouse.highlight(rows).get(0);
        assertTrue(painted.contains(MouseMap.HOVER));
        assertEquals(5, TerminalScreen.displayWidth(painted));
        assertEquals("A中BC", painted.replaceAll("\033\\[[0-9;]*m", ""));
        mouse.dispatch(new TuiMouse(35, 4, 0, false));
        assertSame(rows, mouse.highlight(rows));
        mouse.begin();
        mouse.dispatch(new TuiMouse(35, 1, 0, false));
        assertSame(rows, mouse.highlight(rows));
    }

    @Test void clicksAndDragsCannotActivateAnAdjacentOrReplacedRow() {
        MouseMap mouse = new MouseMap();
        mouse.area(4, 0, 8, e -> mouse.twice(42L) ? 2 : 1);
        mouse.area(4, 8, 8, e -> 3);
        assertEquals(1, mouse.dispatch(new TuiMouse(0, 7, 4, false)));
        assertEquals(TuiKey.NONE, mouse.dispatch(new TuiMouse(32, 8, 4, false)));
        assertEquals(TuiKey.NONE, mouse.dispatch(new TuiMouse(0, 8, 4, true)));
        mouse.begin();
        mouse.area(4, 0, 8, e -> mouse.twice(99L) ? 2 : 1);
        assertEquals(1, mouse.dispatch(new TuiMouse(0, 7, 4, false)));
        mouse.dispatch(new TuiMouse(0, 7, 4, true));
        assertEquals(2, mouse.dispatch(new TuiMouse(0, 7, 4, false)));
        mouse.dispatch(new TuiMouse(0, 7, 4, true));
        assertEquals(TuiKey.NONE, mouse.dispatch(new TuiMouse(0, 8, 4, false)));
    }

    @Test void modalControlsAndClippedTabsHaveExactBounds() {
        MouseMap mouse = new MouseMap();
        int[] selected = {1};
        TuiNavigator.tabs(Arrays.asList("left", "center", "right"), 1, 15, mouse, delta -> selected[0] += delta);
        mouse.dispatch(new TuiMouse(0, 12, 1, false));
        assertEquals(2, selected[0]);
        mouse.begin();
        mouse.dispatch(new TuiMouse(0, 12, 1, true));
        TuiNavigator picker = new TuiNavigator(Arrays.asList("one", "two"), 0, false);
        picker.render(25, 8, "browse", mouse);
        int key = mouse.dispatch(new TuiMouse(0, 3, 3, false));
        assertEquals(1, picker.key(key).intValue());
        assertEquals(2, selected[0]);
        mouse.keyboard();
        LineBuffer line = new LineBuffer("中ab");
        mouse.editor(7, "> ", line, 15);
        mouse.dispatch(new TuiMouse(0, 4, 7, false));
        assertEquals("中_ab", line.marked());
    }

    @Test void sgrAndLegacyReportsDoNotLeakIntoKeyboardInput() throws IOException {
        String stream = "\033[<35;301;2M\033[<0;301;2M\033[<0;301;2m"
                + "\033[<69;301;2M\033[<66;301;2M\033[<64;301;2M"
                + "\033[M" + (char) 97 + (char) 35 + (char) 34
                + "\033[<0;0;0M\033[<0;9999999999;4M\033[Aq";
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        DumbTerminal term = new DumbTerminal("test", "dumb",
                new ByteArrayInputStream(stream.getBytes(StandardCharsets.UTF_8)), out, StandardCharsets.UTF_8);
        term.setSize(new Size(340, 8));
        List<String> events = new ArrayList<>();
        try (TerminalScreen screen = new TerminalScreen(term)) {
            screen.mouse.area(1, 0, 339, e -> {
                events.add(e.x + "/" + e.wheel + "/" + e.horizontal);
                return 'x';
            });
            screen.draw(Arrays.asList("title", "test"));
            for (int i = 0; i < 5; i++) assertEquals('x', screen.readKey(1500));
            assertEquals(TuiKey.UP, screen.readKey(1500));
            assertEquals('q', screen.readKey(1500));
        }
        assertEquals(Arrays.asList("300/0/false", "300/1/true", "300/-1/true",
                "300/-1/false", "2/1/false"), events);
        String rendered = out.toString("UTF-8");
        assertTrue(rendered.contains("\033[?1003h\033[?1006h"));
        assertTrue(rendered.contains("\033[?1006l\033[?1003l"));
    }
}
