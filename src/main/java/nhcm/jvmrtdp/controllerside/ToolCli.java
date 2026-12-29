package nhcm.jvmrtdp.controllerside;

import com.google.gson.*;
import nhcm.jvmrtdp.api.tools.*;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Paths;
import java.nio.file.Files;
import java.util.*;

/** One-shot adapter. File selection belongs to the host, never to tool arguments. */
public final class ToolCli {
    private ToolCli() {}

    public static boolean accepts(String command) {
        return Arrays.asList("tools", "tool", "mcp", "ask", "check").contains(command);
    }

    public static void run(String[] argv, InputStream input, PrintStream output) throws IOException {
        String command = argv[0];
        JvmTools tools = new JvmTools();
        List<String> args = new ArrayList<>();
        boolean json = false, openai = false;
        for (int i = 1; i < argv.length; i++) {
            String arg = argv[i];
            if ("--snapshot".equals(arg) || "--class-file".equals(arg)) {
                if (++i == argv.length) throw new IllegalArgumentException("Missing file for " + arg);
                if ("--snapshot".equals(arg)) tools.withSnapshot(Paths.get(argv[i]));
                else tools.withClassFile(Paths.get(argv[i]));
            } else if ("--json".equals(arg) && ("tools".equals(command) || "ask".equals(command))) json = true;
            else if ("--openai".equals(arg) && "tools".equals(command)) openai = true;
            else if ("--".equals(arg)) {
                args.addAll(Arrays.asList(argv).subList(i + 1, argv.length));
                break;
            } else if (arg.startsWith("--")) throw new IllegalArgumentException("Unknown option: " + arg);
            else args.add(arg);
        }
        if ("check".equals(command) && args.size() == 1) {
            try (InputStream file = Files.newInputStream(Paths.get(args.get(0)))) {
                String source = new String(Json.read(file, 256 * 1024), StandardCharsets.UTF_8);
                write(output, tools.call("check_script", Json.object("source", source)).toString());
            }
        } else if ("mcp".equals(command) && args.isEmpty()) {
            new McpServer(tools).serve(input, output);
        } else if ("tools".equals(command) && args.isEmpty() && !(openai && json)) {
            if (openai || json) write(output, (openai ? tools.functions() : tools.list()).toString());
            else list(tools, output);
        } else if ("tool".equals(command) && !args.isEmpty()) {
            String name = args.remove(0);
            JsonObject result = args.size() == 1 && "-".equals(args.get(0))
                    ? tools.call(name, Json.parse(new String(Json.read(input, 1024 * 1024), StandardCharsets.UTF_8)))
                    : query(tools, name, args);
            write(output, result.toString());
        } else if ("ask".equals(command) && !args.isEmpty()) {
            DiagnosticChat.Model model = DiagnosticChat.chatCompletions(System.getenv("JVMRTDP_LLM_URL"),
                    System.getenv("JVMRTDP_LLM_MODEL"), System.getenv("JVMRTDP_LLM_KEY"));
            JsonObject result = new DiagnosticChat(tools, model).askDetailed(String.join(" ", args));
            write(output, json ? result.toString()
                    : result.get("answer").getAsString().replaceAll("[\\p{Cntrl}&&[^\\n\\t]]|[\\x80-\\x9f]", ""));
        } else throw new IllegalArgumentException("Invalid " + command + " arguments. See --help");
    }

    private static void write(PrintStream output, String text) throws IOException {
        output.write((text + "\n").getBytes(StandardCharsets.UTF_8));
        output.flush();
    }

    static void list(JvmTools tools, PrintStream output) {
        for (JsonElement entry : tools.list()) {
            JsonObject tool = entry.getAsJsonObject();
            output.printf("%-18s %s%n", tool.get("name").getAsString(), tool.get("description").getAsString());
            JsonObject schema = tool.getAsJsonObject("inputSchema");
            List<String> args = new ArrayList<>();
            for (String key : schema.getAsJsonObject("properties").keySet()) {
                args.add(schema.getAsJsonArray("required").contains(new JsonPrimitive(key)) ? key : "[" + key + "]");
            }
            if (!args.isEmpty()) output.println("                   " + String.join(" ", args));
        }
    }

    static JsonObject query(JvmTools tools, String name, List<String> tokens) {
        if (tokens.size() == 1 && tokens.get(0).trim().startsWith("{")) {
            return tools.call(name, Json.parse(tokens.get(0)));
        }
        Map<String, String> args = new LinkedHashMap<>();
        for (String token : tokens) {
            int split = token.indexOf('=');
            if (split < 1) throw new IllegalArgumentException("Expected key=value or a JSON object");
            String key = token.substring(0, split);
            if (args.put(key, token.substring(split + 1)) != null) {
                throw new IllegalArgumentException("Duplicate argument: " + key);
            }
        }
        return tools.callWithStrings(name, args);
    }
}
