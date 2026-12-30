package nhcm.jvmrtdp;

import nhcm.jvmrtdp.controllerside.ControllerShell;
import nhcm.jvmrtdp.controllerside.CommandGuide;
import nhcm.jvmrtdp.controllerside.ToolCli;
import nhcm.jvmrtdp.controllerside.tui.ControllerTui;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;

public class JVMRuntimeDump {
    private JVMRuntimeDump() {
    }

    public static void main(String[] args) {
        try {
            if (CommandGuide.launcherHelp(args, System.out)) return;
            if (args.length > 0 && ToolCli.accepts(args[0])) {
                ToolCli.run(args, System.in, System.out);
                return;
            }
            if (args.length == 1) {
                if ("help".equalsIgnoreCase(args[0]) || "--help".equalsIgnoreCase(args[0]) || "-h".equals(args[0])) {
                    printUsage();
                    return;
                }
                if ("version".equalsIgnoreCase(args[0]) || "--version".equalsIgnoreCase(args[0]) || "-V".equals(args[0])) {
                    System.out.println(BuildInfo.displayVersion());
                    return;
                }
            }
            JVMRTDP controller = new JVMRTDP();
            BufferedReader input = new BufferedReader(new InputStreamReader(System.in, StandardCharsets.UTF_8));
            ControllerShell shell = new ControllerShell(input, controller, System.out, System.err);
            if (args.length == 0) {
                boolean useCli = Boolean.getBoolean("jvmrtdp.cli") || System.console() == null;
                if (useCli || new ControllerTui(controller, input, System.out, System.err).run()) shell.run();
            } else if ("--tui".equalsIgnoreCase(args[0]) && args.length == 1) {
                if (new ControllerTui(controller, input, System.out, System.err).run()) shell.run();
            } else if ("--cli".equalsIgnoreCase(args[0]) && args.length == 1) {
                shell.run();
            } else if (("list".equalsIgnoreCase(args[0]) || "ps".equalsIgnoreCase(args[0]))
                    && args.length == 1) {
                shell.listProcesses();
            } else if (("inject".equalsIgnoreCase(args[0]) || "attach".equalsIgnoreCase(args[0]))
                    && args.length == 2) {
                shell.attach(parsePid(args[1]));
            } else {
                printUsage();
                System.exit(2);
            }
        } catch (IllegalArgumentException exception) {
            System.err.println("JVMRTDP: " + exception.getMessage());
            System.exit(2);
        } catch (RuntimeException | IOException exception) {
            System.err.println("JVMRTDP: " + exception.getMessage());
            System.exit(1);
        }
    }

    private static long parsePid(String value) {
        try {
            long pid = Long.parseLong(value);
            if (pid <= 0) {
                throw new NumberFormatException();
            }
            return pid;
        } catch (NumberFormatException exception) {
            throw new IllegalArgumentException("Invalid PID: " + value);
        }
    }

    private static void printUsage() {
        System.out.println(BuildInfo.displayVersion());
        System.out.println("Usage  java -jar JVMRTDP.jar [command]");
        System.out.println();
        System.out.println("Explore    --tui | --cli | ps | attach <pid> | --version");
        System.out.println("Validate   check <file.jrd>");
        System.out.println("Discover   tools [--json | --openai]");
        System.out.println("Query      tool <name> [key=value ... | JSON | -]   (- reads JSON from stdin)");
        System.out.println("Connect    mcp                                     (stdio)");
        System.out.println("Analyze    ask [--json] <question>                 (configured model)");
        System.out.println();
        System.out.println("Add --snapshot <file.json|file.jsonl> or --class-file <file.class> to");
        System.out.println("tools, tool, mcp or ask to enable read-only queries for that input.");
        System.out.println("Guides     help <command> or <command> --help");
        System.out.println("Example    tool describe_type \"descriptor=(I)Z\"");
    }
}
