package nhcm.jvmrtdp.controllerside;

import nhcm.jvmrtdp.controllerside.command.ShellCommand;
import nhcm.jvmrtdp.controllerside.command.ShellCommandRegistry;
import org.jline.reader.*;
import org.jline.reader.impl.DefaultParser;
import org.jline.terminal.Terminal;
import org.jline.terminal.Attributes;
import org.jline.terminal.TerminalBuilder;
import org.jline.utils.InfoCmp;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** One editor per active prompt. Never open the system terminal for a pipe or embedded client. */
final class ShellInput implements AutoCloseable {
    private final BufferedReader input;
    private final PrintStream out;
    private final List<String> history;
    private final java.util.function.Function<String,List<String>> complete;
    private final boolean console;
    private Terminal terminal;
    private LineReader reader;
    private Attributes original;
    private boolean fallback;

    ShellInput(BufferedReader input, PrintStream out, List<String> history,
               java.util.function.Function<String,List<String>> complete) {
        this.input = input;
        this.out = out;
        this.history = history;
        this.complete = complete;
        console = System.console() != null && out == System.out;
    }

    boolean interactive() { return console; }

    private void open() {
        if (reader != null || fallback) return;
        try {
            terminal = TerminalBuilder.builder().system(true).name("JVMRTDP")
                    .encoding(StandardCharsets.UTF_8).build();
            // Read Ctrl+C as an editor key even under a PTY with no foreground process group.
            original = terminal.getAttributes();
            Attributes mode = new Attributes(original);
            mode.setLocalFlag(Attributes.LocalFlag.ISIG, false);
            terminal.setAttributes(mode);
            // Let CommandLine own quoting, backslashes and JVM descriptors.
            DefaultParser parser = new DefaultParser().escapeChars(new char[0]).quoteChars(new char[0]);
            reader = LineReaderBuilder.builder().terminal(terminal).parser(parser)
                    .option(LineReader.Option.DISABLE_EVENT_EXPANSION, true)
                    .option(LineReader.Option.HISTORY_IGNORE_SPACE, true)
                    .variable(LineReader.HISTORY_SIZE, 200)
                    .completer((r, line, candidates) -> {
                        for (String word : complete.apply(line.line().substring(0, line.cursor())))
                            candidates.add(new Candidate(word, word, null, null, null, null, !word.endsWith("(")));
                    }).build();
            org.jline.keymap.KeyMap<Binding> keys = reader.getKeyMaps().get(LineReader.EMACS);
            keys.bind(new Reference(LineReader.UP_LINE_OR_HISTORY), "\033[A", "\033OA");
            keys.bind(new Reference(LineReader.DOWN_LINE_OR_HISTORY), "\033[B", "\033OB");
            keys.bind(new Reference(LineReader.BACKWARD_CHAR), "\033[D", "\033OD");
            keys.bind(new Reference(LineReader.FORWARD_CHAR), "\033[C", "\033OC");
            keys.bind(new Reference(LineReader.BEGINNING_OF_LINE), "\033[H", "\033OH");
            keys.bind(new Reference(LineReader.END_OF_LINE), "\033[F", "\033OF");
            keys.bind(new Reference(LineReader.SEND_BREAK), "\003");
            for (String line : history) reader.getHistory().add(line);
        } catch (RuntimeException | IOException | LinkageError failure) {
            close();
            fallback = true;
            out.println("Line editing unavailable. Using plain input.");
        }
    }

    static List<String> choices(ShellCommandRegistry<?> registry, String before) {
        String[] parts = before.replaceFirst("^\\s+", "").split("\\s+", -1);
        String root = parts[0];
        Set<String> names = new TreeSet<>();
        boolean help = "help".equals(root) || "/help".equals(root);
        if (parts.length == 1 || (help && parts.length == 2)) {
            for (ShellCommand<?> command : registry.commands()) {
                names.add(command.name());
                names.addAll(command.aliases());
            }
            Collections.addAll(names, "clear", "cls", "history", "/help", "/exit", "/history", "/clear");
            if (help && registry.find("debugger") != null) Collections.addAll(names, "repl", "syntax");
            if (registry.find("debugger") != null) names.addAll(Repl.shortcuts());
        } else if (parts.length == 2 || (help && parts.length == 3)) {
            ShellCommand<?> command = registry.find(help ? parts[1] : root);
            if ("history".equals(root)) names.add("clear");
            if (command != null && (!help || "debugger".equals(command.name()))) {
                String[] words = CommandGuide.children(command.name());
                Collections.addAll(names, words);
            }
        }
        String prefix = parts[parts.length - 1].toLowerCase(Locale.ROOT);
        List<String> result = new ArrayList<>();
        for (String name : names) if (name.startsWith(prefix)) result.add(name);
        return result;
    }

    String read(String prompt) throws IOException {
        while (true) {
            String line;
            if (!console) return input.readLine();
            open();
            try {
                if (reader == null) {
                    out.print(prompt);
                    out.flush();
                    line = input.readLine();
                } else line = reader.readLine("\033[1;36m" + prompt + "\033[0m");
            } catch (UserInterruptException cancelled) {
                out.println("^C");
                continue;
            } catch (EndOfFileException end) {
                return null;
            }
            if (line == null) return null;
            String text = line.trim();
            if ("clear".equals(text) || "cls".equals(text) || "/clear".equals(text)) {
                if (terminal != null && terminal.puts(InfoCmp.Capability.clear_screen)) terminal.flush();
                else out.print("\033[2J\033[H");
                continue;
            }
            if ("history".equals(text) || "/history".equals(text)) {
                for (int i = 0; i < history.size(); i++) out.printf("%4d  %s%n", i + 1, history.get(i));
                continue;
            }
            if ("history clear".equals(text)) {
                history.clear();
                if (reader != null) reader.getHistory().purge();
                continue;
            }
            remember(history, line);
            return line;
        }
    }

    static void remember(List<String> history, String line) {
        if (line.trim().isEmpty() || line.startsWith(" ")) return;
        if (!history.isEmpty() && history.get(history.size() - 1).equals(line)) return;
        if (history.size() >= 200) history.remove(0);
        history.add(line);
    }

    @Override public void close() {
        if (terminal != null) {
            try { if (original != null) terminal.setAttributes(original); } catch (RuntimeException ignored) { }
            // Closing JLine interrupts its Windows reader but does not wait for the
            // pending console read. Join it before another terminal takes over.
            try {
                if (terminal instanceof org.jline.terminal.impl.AbstractWindowsTerminal) terminal.pause(true);
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
            }
            try { terminal.close(); } catch (IOException ignored) { }
            terminal = null;
            reader = null;
        }
    }
}
