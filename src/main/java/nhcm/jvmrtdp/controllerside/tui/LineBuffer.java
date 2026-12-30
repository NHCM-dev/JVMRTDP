package nhcm.jvmrtdp.controllerside.tui;

/** Code-point aware editing shared between input dialogs and the command drawer. */
final class LineBuffer {
    private final StringBuilder value = new StringBuilder();
    private int cursor;

    LineBuffer(String initial) { set(initial); }

    void set(String text) {
        value.setLength(0);
        value.append(text);
        cursor = value.length();
    }

    void edit(int key) {
        if (key == TuiKey.LEFT) {
            if (cursor > 0) cursor = value.offsetByCodePoints(cursor, -1);
        } else if (key == TuiKey.RIGHT) {
            if (cursor < value.length()) cursor = value.offsetByCodePoints(cursor, 1);
        } else if (key == TuiKey.HOME || key == 1) cursor = 0;
        else if (key == TuiKey.END || key == TuiKey.CTRL_E) cursor = value.length();
        else if (key == TuiKey.CTRL_U) set("");
        else if (key == TuiKey.BACKSPACE) {
            if (cursor > 0) {
                int left = value.offsetByCodePoints(cursor, -1);
                value.delete(left, cursor);
                cursor = left;
            }
        } else if (key == TuiKey.DELETE) {
            if (cursor < value.length()) value.delete(cursor, value.offsetByCodePoints(cursor, 1));
        } else if (Character.isValidCodePoint(key) && !Character.isISOControl(key)) {
            value.insert(cursor, Character.toChars(key));
            cursor += Character.charCount(key);
        }
    }

    /** Hit test the rendered underscore caret, including wide characters. */
    void position(int cell) {
        int column = 0, target = 0;
        while (target < value.length()) {
            if (target == cursor) column++;
            int cp = value.codePointAt(target);
            int width = Math.max(0, org.jline.utils.WCWidth.wcwidth(cp));
            if (column + width > cell) break;
            column += width;
            target += Character.charCount(cp);
        }
        cursor = target;
    }

    String prefix() { return value.substring(0, cursor); }

    void complete(String word) {
        int from = prefix().lastIndexOf(' ') + 1;
        int end = cursor;
        while (end < value.length() && value.charAt(end) != ' ') end++;
        value.replace(from, end, word);
        cursor = from + word.length();
        if (cursor == value.length() && !word.endsWith("(")) edit(' ');
    }

    String marked() { return prefix() + "_" + value.substring(cursor); }
    @Override public String toString() { return value.toString(); }
}
