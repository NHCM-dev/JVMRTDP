package nhcm.jvmrtdp.controllerside;

import nhcm.jvmrtdp.controllerside.command.ShellCommand;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** Read the same examples users see in docs/SHELL.md. */
public final class CommandGuide {
    private CommandGuide() {}
    private static final Map<String,String[]> GUIDE = new LinkedHashMap<>();
    static {
        InputStream stream = CommandGuide.class.getResourceAsStream("/SHELL.md");
        if (stream != null) try (BufferedReader in = new BufferedReader(new InputStreamReader(stream, StandardCharsets.UTF_8))) {
            String line;
            boolean launcher = false;
            while ((line = in.readLine()) != null) {
                if (line.startsWith("## ")) launcher = line.equals("## Launcher");
                if (!line.startsWith("| ") || line.startsWith("| Command |") || line.startsWith("| ---")) continue;
                String[] row = line.substring(2).replace("`", "").split(" \\| ");
                if (row.length == 4) {
                    row[3] = row[3].replaceFirst(" \\|$", "");
                    GUIDE.put(launcher ? "launch " + row[0] : row[0], row);
                }
            }
        } catch (IOException ignored) { /* usage and descriptions still work in unpackaged builds */ }
    }

    /** Recognize launcher help before a tool can read stdin or open a model connection. */
    public static boolean launcherHelp(String[] args, PrintStream out) {
        if (args.length != 2) return false;
        String name;
        if ("--help".equals(args[1])) name = args[0];
        else if ("help".equals(args[0]) || "--help".equals(args[0])) name = args[1];
        else return false;
        switch (name) {
            case "list": name = "ps"; break;
            case "inject": name = "attach"; break;
            case "-V": case "version": name = "--version"; break;
            case "-h": case "help": name = "--help"; break;
            default: break;
        }
        if (!documented("launch " + name)) return false;
        out.println("java -jar JVMRTDP.jar " + name);
        print(out, "launch " + name);
        return true;
    }

    static String normalize(String line) {
        String text = line.trim();
        if (text.equals("/help") || text.startsWith("/help ") || text.equals("/exit")) return text.substring(1);
        if (text.matches("[\\w/-]+\\s+--help") || text.matches("(debugger|dbg)\\s+[\\w-]+\\s+--help"))
            return "help " + text.substring(0, text.length() - 6).trim();
        return text;
    }

    static boolean special(PrintStream out, String name) {
        String key = name.toLowerCase(Locale.ROOT);
        if (Arrays.asList("/back", "/help", "/exit", "/clear", "/history").contains(key)) {
            print(out, key.substring(1));
            return true;
        }
        if (key.equals("cls")) key = "clear";
        if (key.equals("var")) key = "repl";
        if (!key.equals("repl") && !key.equals("history") && !key.equals("clear") && !key.startsWith("/")) return false;
        if (!GUIDE.containsKey(key)) return false;
        print(out, key);
        return true;
    }

    static void show(PrintStream out, ShellCommand<?> command) {
        out.println(command.name() + "  " + command.description());
        if (!command.aliases().isEmpty()) out.println("Aliases  " + String.join(", ", command.aliases()));
        print(out, command.name());
        if (command.name().equals("debugger")) {
            out.println("Details  help debugger <action>    e.g. help debugger step");
            wrapped(out, "Actions  ", String.join(" ", children("debugger")));
        } else wrapped(out, "Syntax   ", command.usage());
    }

    static boolean detail(PrintStream out, String root, String child) {
        String topic = root + " " + child.toLowerCase(Locale.ROOT);
        if (!GUIDE.containsKey(topic)) return false;
        out.println(topic);
        print(out, topic);
        return true;
    }

    private static void wrapped(PrintStream out, String label, String text) {
        StringBuilder line = new StringBuilder(label);
        for (String word : text.split(" ")) {
            if (line.length() > label.length() && line.length() + 1 + word.length() > 80) {
                out.println(line);
                line = new StringBuilder("         ");
            }
            if (line.length() > label.length()) line.append(' ');
            line.append(word);
        }
        out.println(line);
    }

    static boolean documented(String name) { return GUIDE.containsKey(name); }

    private static void print(PrintStream out, String name) {
        String[] row = GUIDE.get(name);
        if (row == null) return;
        wrapped(out, "When     ", row[1]);
        out.println("Try      " + row[2]);
        wrapped(out, "Result   ", row[3]);
    }

    static String[] children(String root) {
        switch (root) {
            case "debugger": return GUIDE.keySet().stream().filter(key -> key.startsWith("debugger "))
                    .map(key -> key.substring(9)).toArray(String[]::new);
            case "strings": return "list field method allocation on off rearm read use set track call remove clear".split(" ");
            case "context": return "class value field static index as runtime history save use back list clear peek pop dup swap pick".split(" ");
            case "stack": return "list depth pop peek dup swap pick clear".split(" ");
            case "class": return "info load methods fields constructors".split(" ");
            case "references": return "save use list info field static refresh release set null".split(" ");
            case "static": return "field invoke set".split(" ");
            case "array": return "length list get set".split(" ");
            case "find": return "class package method field interface enum annotation array unloaded extends implements".split(" ");
            case "jvmti": return ("phase capabilities capability capability-status method field class time processors "
                    + "timer-info current-thread-cpu-time location-format property verbose events retransform redefine "
                    + "breakpoint watch threads thread size hash monitor-usage tag tagged gc properties").split(" ");
            case "decompile": return "class method range".split(" ");
            case "code": return "source methods jar list close run callback".split(" ");
            case "history": return new String[]{"clear"};
            default: return new String[0];
        }
    }
}
