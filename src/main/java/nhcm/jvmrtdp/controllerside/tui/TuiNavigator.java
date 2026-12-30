package nhcm.jvmrtdp.controllerside.tui;

import java.util.*;

/** Keyboard-only view switcher and searchable shortcut sheet. Never dispatches target actions. */
final class TuiNavigator {
    private final List<String> entries;
    private final boolean help;
    private final LineBuffer query = new LineBuffer("");
    private final List<Integer> matches = new ArrayList<>();
    private int selected;
    private int scroll;
    private int page = 1;

    TuiNavigator(List<String> entries, int current, boolean help) {
        this.entries = entries;
        this.help = help;
        filter();
        selected = current;
    }

    private void filter() {
        matches.clear();
        String term = query.toString().toLowerCase(Locale.ROOT);
        for (int i = 0; i < entries.size(); i++) {
            if (entries.get(i).toLowerCase(Locale.ROOT).contains(term)) matches.add(i);
        }
        selected = scroll = 0;
    }

    /** null keeps the overlay open, -1 dismisses it, other values select an original entry. */
    Integer key(int key) {
        if (key == TuiKey.ESCAPE || key == TuiKey.F10 || key == TuiKey.CTRL_P || (help && key == '?')) return -1;
        if (key == TuiKey.ENTER) {
            if (help) return -1;
            if (!matches.isEmpty()) return matches.get(selected);
        }
        if (key == TuiKey.UP || key == TuiKey.SHIFT_TAB) selected--;
        else if (key == TuiKey.DOWN || key == TuiKey.TAB) selected++;
        else if (key == TuiKey.PAGE_UP) selected -= page;
        else if (key == TuiKey.PAGE_DOWN) selected += page;
        else if (key == TuiKey.HOME) selected = 0;
        else if (key == TuiKey.END) selected = matches.size() - 1;
        else {
            String before = query.toString();
            query.edit(key);
            if (!query.toString().equals(before)) filter();
        }
        selected = Math.max(0, Math.min(selected, matches.size() - 1));
        return null;
    }

    List<String> render(int width, int height, String view) {
        List<String> lines = new ArrayList<>();
        String title = help ? " Keys / " + view : " Views";
        lines.add(Studio.header(title + "   › " + query.marked(), matches.size() + " MATCHES", width));
        if (height >= 7) lines.add(Studio.section(help ? "Shortcuts" : "Jump to view", width));
        page = Math.max(1, height - lines.size() - 1);
        scroll = Math.max(0, Math.min(scroll, Math.max(0, matches.size() - page)));
        if (selected < scroll) scroll = selected;
        if (selected >= scroll + page) scroll = selected - page + 1;
        for (int row = 0; row < page && lines.size() < height; row++) {
            int i = scroll + row;
            String text = i < matches.size() ? (i == selected ? " › " : "   ") + entries.get(matches.get(i)) :
                    i == 0 ? "  No matches" : "";
            lines.add(i == selected && !matches.isEmpty()
                    ? TerminalScreen.REVERSE + TerminalScreen.pad(text, width) + TerminalScreen.RESET
                    : TerminalScreen.pad(text, width));
        }
        if (height > 2) lines.add(TerminalScreen.pad(help ? " Esc close   Type to filter   Up/Down move"
                : " Enter open   Esc close   Type to filter", width));
        return lines;
    }

    static String tabs(List<String> names, int current, int width) {
        String active = " " + names.get(current) + " ";
        String result = TerminalScreen.REVERSE + TerminalScreen.crop(active, width) + TerminalScreen.RESET;
        int left = current - 1, right = current + 1;
        while (left >= 0 || right < names.size()) {
            boolean added = false;
            if (right < names.size() && TerminalScreen.displayWidth(result) + names.get(right).length() + 2 <= width) {
                result += " " + names.get(right++) + " ";
                added = true;
            }
            if (left >= 0 && TerminalScreen.displayWidth(result) + names.get(left).length() + 2 <= width) {
                result = " " + names.get(left--) + " " + result;
                added = true;
            }
            if (!added) break;
        }
        return Studio.MUTED + result.replace(TerminalScreen.RESET, TerminalScreen.RESET + Studio.MUTED) + TerminalScreen.RESET;
    }

    static String hints(int width, List<String> actions) {
        StringBuilder bar = new StringBuilder("? Keys  Ctrl+P Views  Ctrl+K Command");
        for (String action : actions) {
            if ("Ctrl+K Command".equals(action)) continue;
            if (bar.length() + 3 + action.length() > width) break;
            bar.append("  ").append(action);
        }
        return Studio.hint(bar.toString(), width);
    }
}
