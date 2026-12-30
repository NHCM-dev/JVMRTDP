package nhcm.jvmrtdp.controllerside.tui;

import java.util.*;

/** Searchable view switcher and shortcut sheet. Help rows never execute target actions. */
final class TuiNavigator {
    private final List<String> entries;
    private final boolean help;
    private final LineBuffer query = new LineBuffer("");
    private final List<Integer> matches = new ArrayList<>();
    private int selected;
    private int scroll, horizontal;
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
        selected = scroll = horizontal = 0;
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
        return render(width, height, view, new MouseMap());
    }

    List<String> render(int width, int height, String view, MouseMap mouse) {
        List<String> lines = new ArrayList<>();
        String title = help ? " Keys / " + view : " Views";
        String badge = "  " + matches.size() + " matches  ";
        int tail = width >= 55 ? badge.length() : 0;
        lines.add(mouse.editor(0, title + "   › ", query, width - tail)
                + (tail > 0 ? Studio.IRIS + badge + TerminalScreen.RESET : ""));
        if (height >= 7) lines.add(Studio.section(help ? "Shortcuts" : "Jump to view", width));
        page = Math.max(1, height - lines.size() - 1);
        scroll = Math.max(0, Math.min(scroll, Math.max(0, matches.size() - page)));
        if (selected < scroll) scroll = selected;
        if (selected >= scroll + page) scroll = selected - page + 1;
        for (int row = 0; row < page && lines.size() < height; row++) {
            int i = scroll + row;
            String text = i < matches.size() ? (i == selected ? " › " : "   ") + entries.get(matches.get(i)) :
                    i == 0 ? "  No matches" : "";
            mouse.area(lines.size(), 0, width, e -> {
                if (e.wheel != 0) {
                    if (e.horizontal) horizontal = Math.max(0, Math.min(horizontal + 8 * e.wheel,
                            Math.max(0, TuiViewport.maximumWidth(entries) + 3 - width + 1)));
                    else {
                        scroll = Math.max(0, Math.min(scroll + 3 * e.wheel, matches.size() - page));
                        selected = Math.max(0, Math.min(selected + 3 * e.wheel, matches.size() - 1));
                    }
                } else if (i < matches.size()) {
                    selected = i;
                    if (!help) return TuiKey.ENTER;
                }
                return TuiKey.NONE;
            });
            text = TuiViewport.horizontal(text, horizontal, width);
            lines.add(i == selected && !matches.isEmpty()
                    ? TerminalScreen.REVERSE + TerminalScreen.pad(text, width) + TerminalScreen.RESET
                    : TerminalScreen.pad(text, width));
        }
        if (height > 2) {
            MouseMap.Bar bar = mouse.bar(lines.size(), width);
            if (!help) bar.add("Enter open", TuiKey.ENTER);
            bar.add("Esc close", TuiKey.ESCAPE);
            bar.hint("Type to filter   ↑↓ move");
            lines.add(bar.toString());
        }
        return lines;
    }

    static String tabs(List<String> names, int current, int width) {
        return tabs(names, current, width, null, null);
    }

    static String tabs(List<String> names, int current, int width, MouseMap mouse,
                       java.util.function.IntConsumer change) {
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
        if (mouse != null) {
            int x = 0;
            for (int i = left + 1; i < right; i++) {
                int size = TerminalScreen.displayWidth(names.get(i)) + 2;
                int index = i;
                mouse.area(1, x, Math.min(width - x, size), e -> {
                    int delta = e.wheel == 0 ? index - current : e.wheel;
                    if (delta != 0) change.accept(delta);
                    return TuiKey.NONE;
                });
                x += size;
            }
        }
        return Studio.MUTED + result.replace(TerminalScreen.RESET, TerminalScreen.RESET + Studio.MUTED) + TerminalScreen.RESET;
    }

    static String hints(int width, List<String> actions) {
        return hints(width, actions, new MouseMap(), 0);
    }

    static String hints(int width, List<String> actions, MouseMap mouse, int row) {
        MouseMap.Bar bar = mouse.bar(row, width);
        bar.add("? Keys", '?');
        bar.add("Ctrl+P Views", TuiKey.CTRL_P);
        bar.add("Ctrl+K Command", TuiKey.CTRL_K);
        for (String action : actions) {
            if ("Ctrl+K Command".equals(action) || "Ctrl+P Views".equals(action)) continue;
            int key = ViewShortcuts.key(action);
            if (key != TuiKey.NONE && !bar.add(action, key)) break;
        }
        return bar.toString();
    }
}
