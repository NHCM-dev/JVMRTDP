package nhcm.jvmrtdp.controllerside.tui;

import java.util.ArrayList;
import java.util.List;
import static nhcm.jvmrtdp.controllerside.tui.TerminalScreen.*;

/** Built together with each frame. Only the UI thread paints or dispatches actions. */
final class MouseMap {
    interface Handler { int onMouse(TuiMouse mouse); }
    static final String HOVER = "\033[48;5;30m\033[38;5;231m\033[4m";
    private final List<Span> spans = new ArrayList<>();
    private int x = -1, y = -1, previousX, previousY;
    private Object previousId;
    private long previousTime;
    private boolean held;

    private static final class Span {
        final int row, from, to;
        final Handler handler;
        Span(int row, int from, int to, Handler handler) {
            this.row = row;
            this.from = from;
            this.to = to;
            this.handler = handler;
        }
    }

    void begin() { spans.clear(); }

    void area(int row, int from, int width, Handler handler) {
        if (width > 0) spans.add(new Span(row, from, from + width, handler));
    }

    private Span hit() {
        for (int i = spans.size() - 1; i >= 0; i--) {
            Span span = spans.get(i);
            if (span.row == y && x >= span.from && x < span.to) return span;
        }
        return null;
    }

    int dispatch(TuiMouse event) {
        x = event.x;
        y = event.y;
        if (event.release) held = false;
        if (event.release || event.motion) return TuiKey.NONE;
        if (event.wheel == 0) {
            if (held || event.button != 0) return TuiKey.NONE;
            held = true;
        }
        Span span = hit();
        if (event.wheel != 0 || x != previousX || y != previousY || span == null) previousId = null;
        return span == null ? TuiKey.NONE : span.handler.onMouse(event);
    }

    void keyboard() {
        x = y = -1;
        held = false;
        previousId = null;
    }

    /** A refresh can put a different item under the same pointer between presses. */
    boolean twice(Object id) {
        long now = System.nanoTime();
        boolean match = id.equals(previousId) && previousX == x && previousY == y
                && now - previousTime < 450_000_000L;
        previousId = match ? null : id;
        previousTime = now;
        previousX = x;
        previousY = y;
        return match;
    }

    List<String> highlight(List<String> rows) {
        Span span = hit();
        if (span == null || y < 0 || y >= rows.size()) return rows;
        String line = rows.get(y);
        StringBuilder out = new StringBuilder(line.length() + 40);
        int column = 0;
        boolean on = false;
        for (int i = 0; i < line.length();) {
            int end = line.charAt(i) == 27 ? sgrEnd(line, i) : -1;
            if (end > i) {
                out.append(line, i, end + 1);
                if (on && column < span.to) out.append(HOVER);
                i = end + 1;
                continue;
            }
            int cp = line.codePointAt(i);
            int size = Math.max(0, org.jline.utils.WCWidth.wcwidth(cp));
            if (size > 0 && column >= span.to) break;
            if (!on && column >= span.from) {
                out.append(HOVER);
                on = true;
            }
            out.appendCodePoint(cp);
            column += size;
            i += Character.charCount(cp);
            if (column >= span.to) {
                out.append(RESET).append(line, i, line.length());
                break;
            }
        }
        if (!on) return rows;
        List<String> styled = new ArrayList<>(rows);
        styled.set(y, out.append(RESET).toString());
        return styled;
    }

    String editor(int row, String prompt, LineBuffer buffer, int width) {
        int start = Math.min(Math.max(0, width - 4), displayWidth(prompt));
        int limit = Math.max(1, width - start);
        int offset = Math.max(0, displayWidth(buffer.prefix()) - limit + 3);
        area(row, start, limit, e -> {
            if (e.wheel == 0) buffer.position(offset + e.x - start - (offset > 0 ? 1 : 0));
            else buffer.edit(e.wheel < 0 ? TuiKey.LEFT : TuiKey.RIGHT);
            return TuiKey.NONE;
        });
        return Studio.PANEL + Studio.MINT + pad(crop(prompt, start)
                + TuiViewport.horizontal(buffer.marked(), offset, limit), width) + RESET;
    }

    Bar bar(int row, int width) { return new Bar(row, width); }

    /** The same cell widths govern clipping, visual boundaries and hit testing. */
    final class Bar {
        final int row, width;
        final StringBuilder text = new StringBuilder();
        int column;
        Bar(int row, int width) { this.row = row; this.width = width; }

        boolean add(String label, int key) {
            return add(label, e -> e.wheel == 0 ? key : TuiKey.NONE);
        }

        boolean add(String label, Handler handler) {
            int cells = displayWidth(label) + 2;
            if (column + cells > width) return false;
            area(row, column, cells, handler);
            text.append(Studio.PANEL).append(Studio.MINT).append(' ').append(label).append(' ').append(RESET);
            column += cells;
            if (column < width) {
                text.append(' ');
                column++;
            }
            return true;
        }

        void hint(String label) {
            if (column < width) text.append(Studio.MUTED).append(crop(label, width - column)).append(RESET);
        }

        public String toString() { return text.toString(); }
    }
}
