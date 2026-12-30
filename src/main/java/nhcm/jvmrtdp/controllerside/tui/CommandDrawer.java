package nhcm.jvmrtdp.controllerside.tui;

import nhcm.jvmrtdp.controllerside.InteractiveCli;
import nhcm.jvmrtdp.controllerside.TargetSession;
import java.io.*;
import java.util.*;
import static nhcm.jvmrtdp.controllerside.tui.TerminalScreen.*;

/** Session-local command transcript, displayed over the bottom part of a view. */
final class CommandDrawer {
    private final InteractiveCli cli = new InteractiveCli(new ByteArrayInputStream(new byte[0]), System.out, System.err);
    private final TargetSession session;
    private final LineBuffer input = new LineBuffer("");
    private final Deque<String> transcript = new ArrayDeque<>();
    // Only the original command may be recalled, never text printed by a target.
    private final Map<String,String> commands = new IdentityHashMap<>();
    private final Map<Integer,String> recallRows = new HashMap<>();
    private int scroll, recalled, horizontal, page = 1;
    private final List<String> wrapped = new ArrayList<>();
    private int wrappedWidth = -1;
    private String draft = "", hint = "";
    boolean open;
    boolean running;

    CommandDrawer(TargetSession session) { this.session = session; }

    void toggle() {
        open = !open;
        recalled = 0;
        hint = "";
    }

    String key(int key) {
        hint = "";
        if (key == TuiKey.ESCAPE || key == TuiKey.F10) {
            if (!input.toString().isEmpty()) input.set("");
            else toggle();
        } else if (key == TuiKey.PAGE_UP || key == TuiKey.PAGE_DOWN) {
            scroll = Math.max(0, scroll + (key == TuiKey.PAGE_UP ? page : -page));
        } else if (key == TuiKey.UP || key == TuiKey.DOWN) {
            List<String> history = cli.history(session);
            if (recalled == 0) draft = input.toString();
            recalled = Math.max(0, Math.min(history.size(), recalled + (key == TuiKey.UP ? 1 : -1)));
            input.set(recalled == 0 ? draft : history.get(history.size() - recalled));
        } else if (key == TuiKey.TAB) {
            List<String> matches = completions();
            if (matches.size() == 1) input.complete(matches.get(0));
            else hint = matches.isEmpty() ? "No completion" : String.join("  ", matches);
        } else if (key == 12) {
            clear();
        } else if (key == TuiKey.ENTER && !running) {
            String line = input.toString();
            String command = line.trim();
            input.set("");
            recalled = scroll = horizontal = 0;
            if (command.isEmpty()) return null;
            if (Arrays.asList("clear", "/clear", "cls").contains(command)) clear();
            else if (command.equals("history clear")) {
                cli.clearHistory(session);
                append("History cleared");
            } else if (command.equals("history") || command.equals("/history")) cli.history(session).forEach(this::append);
            else {
                cli.remember(session, line);
                String prompt = "› " + command;
                if (!line.startsWith(" ")) commands.put(prompt, line);
                append(prompt);
                return line;
            }
        } else {
            input.edit(key);
            if (key != TuiKey.NONE) recalled = 0;
        }
        return null;
    }

    // The caller dispatches through the same serial worker as view refreshes.
    String execute(String line) throws Exception {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream() {
            @Override public synchronized void write(byte[] b, int off, int length) {
                super.write(b, off, Math.min(length, 65536 - count));
            }
            @Override public synchronized void write(int b) { if (count < 65536) super.write(b); }
        };
        try (PrintStream out = new PrintStream(bytes, true, "UTF-8")) {
            boolean keep = session.withStreams(out, out, () -> cli.executeCommand(session, line));
            if (!keep) return null;
            return bytes.toString("UTF-8").trim() + (bytes.size() == 65536 ? "\nOutput limited to 64 KiB" : "");
        }
    }

    void finish(String result) {
        running = false;
        scroll = 0;
        if (result != null) for (String line : (result.isEmpty() ? "Done" : result).split("\\R")) append(line);
    }

    private List<String> completions() {
        return running ? cli.completions(input.prefix()) : cli.completions(session, input.prefix());
    }

    private void clear() {
        transcript.clear();
        commands.clear();
        recallRows.clear();
        scroll = 0;
        wrappedWidth = -1;
        horizontal = 0;
    }

    private void append(String text) {
        if (transcript.size() == 160) commands.remove(transcript.removeFirst());
        transcript.addLast(text);
        wrappedWidth = -1;
    }

    int rows(int height) {
        return open ? Math.min(height, Math.max(6, height / 2)) : 0;
    }

    void render(List<String> output, int width, int height, MouseMap mouse) {
        int rows = rows(height);
        page = Math.max(0, rows - 3);
        int limit = Math.max(1, width - 4);
        int wrapAt = horizontal > 0 ? Integer.MAX_VALUE : limit;
        if (wrapAt != wrappedWidth) {
            wrappedWidth = wrapAt;
            wrapped.clear();
            recallRows.clear();
            if (transcript.isEmpty()) {
                wrapped.add("Try   var label = \"orders\"");
                wrapped.add("      label.length()    /methods label    /where");
            } else {
                for (String line : transcript) {
                    int start = wrapped.size();
                    wrapped.addAll(TuiFooter.wrapText(line, wrapAt));
                    String original = commands.get(line);
                    if (original != null) {
                        for (int j = start; j < wrapped.size(); j++) recallRows.put(j, original);
                    }
                }
            }
        }
        scroll = Math.min(scroll, Math.max(0, wrapped.size() - page));
        String position = scroll > 0 ? "  ↑ " + scroll + " lines" : "";
        if (rows >= 3) {
            String heading = (running ? "Command  •  running" : "Command  /  session") + position
                    + (horizontal > 0 ? "  x=" + horizontal : "");
            int close = width >= 36 ? 9 : 0;
            if (close > 0) mouse.area(output.size(), width - close, close, e -> e.wheel == 0 ? TuiKey.CTRL_K : TuiKey.NONE);
            output.add(Studio.section(heading, width - close)
                    + (close > 0 ? Studio.PANEL + Studio.MINT + " × Close " + RESET : ""));
        }
        for (int i = 0; i < page; i++) {
            int index = wrapped.size() - scroll - page + i;
            String text = index < 0 ? "" : wrapped.get(index);
            String command = recallRows.get(index);
            String color = command != null ? Studio.IRIS : text.startsWith("Error") ? RED : Studio.INK;
            mouse.area(output.size(), 0, width, e -> {
                if (e.wheel == 0) {
                    if (command != null) {
                        input.set(command);
                        recalled = 0;
                    }
                } else if (e.horizontal) {
                    int end = Math.max(0, TuiViewport.maximumWidth(transcript) - limit + 1);
                    horizontal = Math.min(end, Math.max(0, horizontal + 8 * e.wheel));
                } else scroll = Math.max(0, scroll - 3 * e.wheel);
                return TuiKey.NONE;
            });
            output.add(color + pad("  " + TuiViewport.horizontal(text, horizontal, limit), width) + RESET);
        }
        output.add(mouse.editor(output.size(), " › ", input, width));
        if (rows >= 2) {
            MouseMap.Bar bar = mouse.bar(output.size(), width);
            bar.add("Enter run", TuiKey.ENTER);
            bar.add("Tab complete", TuiKey.TAB);
            List<String> choices = input.prefix().trim().isEmpty() ? Collections.emptyList() : completions();
            if (!choices.isEmpty()) {
                for (String choice : choices) {
                    if (!bar.add(choice, e -> {
                        if (e.wheel == 0) input.complete(choice);
                        return TuiKey.NONE;
                    })) break;
                }
            } else {
                bar.add("↑ prev", TuiKey.UP);
                bar.add("↓ next", TuiKey.DOWN);
                bar.add("Esc cancel", TuiKey.ESCAPE);
                bar.add("Ctrl+K close", TuiKey.CTRL_K);
                bar.hint(hint.isEmpty() ? "PgUp/Dn output" : hint);
            }
            output.add(bar.toString());
        }
    }
}
