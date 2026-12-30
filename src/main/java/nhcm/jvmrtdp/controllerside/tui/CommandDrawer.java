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
    private int scroll, recalled, page = 1;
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
            recalled = scroll = 0;
            if (command.isEmpty()) return null;
            if (Arrays.asList("clear", "/clear", "cls").contains(command)) clear();
            else if (command.equals("history clear")) {
                cli.clearHistory(session);
                append("History cleared");
            } else if (command.equals("history") || command.equals("/history")) cli.history(session).forEach(this::append);
            else {
                cli.remember(session, line);
                append("› " + command);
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
        scroll = 0;
        wrappedWidth = -1;
    }

    private void append(String text) {
        if (transcript.size() == 160) transcript.removeFirst();
        transcript.addLast(text);
        wrappedWidth = -1;
    }

    int rows(int height) {
        return open ? Math.min(height, Math.max(6, height / 2)) : 0;
    }

    void render(List<String> output, int width, int height) {
        int rows = rows(height);
        page = Math.max(0, rows - 3);
        int limit = Math.max(1, width - 4);
        if (limit != wrappedWidth) {
            wrappedWidth = limit;
            wrapped.clear();
            if (transcript.isEmpty()) {
                wrapped.add("Try   var label = \"orders\"");
                wrapped.add("      label.length()    /methods label    /where");
            } else {
                for (String line : transcript) wrapped.addAll(TuiFooter.wrapText(line, limit));
            }
        }
        scroll = Math.min(scroll, Math.max(0, wrapped.size() - page));
        String position = scroll > 0 ? "  ↑ " + scroll + " lines" : "";
        if (rows >= 3) output.add(Studio.section(running ? "Command  •  running" : "Command  /  session" + position, width));
        for (int i = 0; i < page; i++) {
            int index = wrapped.size() - scroll - page + i;
            String text = index < 0 ? "" : wrapped.get(index);
            String color = text.startsWith("›") ? Studio.IRIS : text.startsWith("Error") ? RED : Studio.INK;
            output.add(color + pad("  " + text, width) + RESET);
        }
        int offset = Math.max(0, displayWidth(input.prefix()) - limit + 3);
        output.add(Studio.PANEL + Studio.MINT + pad(" › " + TuiViewport.horizontal(input.marked(), offset, limit), width) + RESET);
        if (rows >= 2) {
            String guide = hint;
            if (guide.isEmpty() && !input.prefix().trim().isEmpty()) {
                List<String> choices = completions();
                if (!choices.isEmpty()) guide = "Tab  " + String.join("   ", choices);
            }
            if (guide.isEmpty()) guide = width < 83 ? "Enter run  Tab complete  ↑↓ history  Esc cancel  Ctrl+K close"
                    : "Enter run   Tab complete   ↑↓ history   PgUp/Dn output   Esc cancel   Ctrl+K close";
            output.add(Studio.hint(guide, width));
        }
    }
}
