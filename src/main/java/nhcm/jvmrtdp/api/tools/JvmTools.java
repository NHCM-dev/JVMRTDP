package nhcm.jvmrtdp.api.tools;

import com.google.gson.*;
import nhcm.jvmrtdp.BuildInfo;
import nhcm.jvmrtdp.controllerside.script.ScriptParser;
import nhcm.jvmrtdp.controllerside.script.ScriptProgram;
import nhcm.jvmrtdp.handles.jvm.RemoteRuntimeStats;
import nhcm.jvmrtdp.utils.JavaTypeNames;

import java.io.IOException;
import java.nio.file.Path;
import java.util.*;
import java.util.function.Function;
import java.util.function.Supplier;

import static nhcm.jvmrtdp.api.tools.Json.*;

/** A capability-scoped registry. Hosts choose inputs once, callers only supply typed query parameters. */
public final class JvmTools {
    private final Map<String, Entry> entries = new LinkedHashMap<>();

    public JvmTools() {
        add("build_info", "Get the JVMRTDP controller version.", args ->
                object("name", BuildInfo.NAME, "version", BuildInfo.VERSION));
        add("describe_type", "Decode a JVM type or method descriptor into Java names.", args -> {
            String descriptor = required(args, "descriptor");
            if (!descriptor.startsWith("(")) return object("type", JavaTypeNames.fromDescriptor(descriptor));
            return object("parameters", JavaTypeNames.parameterTypes(descriptor),
                    "returns", JavaTypeNames.returnType(descriptor));
        }, Param.DESCRIPTOR);
        add("check_script", "Parse .jrd instructions and check jump labels without executing the script.", args -> {
            ScriptProgram program = new ScriptParser().parse(Arrays.asList(required(args, "source").split("\\R")));
            return object("valid", true, "instructions", program.instructions().size());
        }, Param.SOURCE);
    }

    public JvmTools withSnapshot(Path path) throws IOException {
        DiagnosticInputs.snapshot(this, Json.file(path));
        return this;
    }

    public JvmTools withClassFile(Path path) throws IOException {
        DiagnosticInputs.classFile(this, Json.file(path));
        return this;
    }

    /** The host retains ownership of the attached session and its lifetime. */
    public JvmTools withRuntime(Supplier<RemoteRuntimeStats> source) {
        add("runtime_stats", "Sample heap, threads, class counts and uptime for the connected JVM.", args -> {
            RemoteRuntimeStats s = source.get();
            return object("loadedClasses", s.loadedClasses(), "totalLoadedClasses", s.totalLoadedClasses(),
                    "liveThreads", s.liveThreads(), "retainedHandles", s.retainedHandles(),
                    "usedHeapBytes", s.usedHeapBytes(), "maxHeapBytes", s.maxHeapBytes(),
                    "processors", s.processors(), "uptimeMillis", s.uptimeMillis());
        });
        return this;
    }

    public JsonArray list() {
        JsonArray list = new JsonArray();
        entries.forEach((name, entry) -> list.add(object("name", name, "description", entry.description,
                "inputSchema", entry.schema(), "annotations", object("readOnlyHint", true, "openWorldHint", false))));
        return list;
    }

    public JsonArray functions() {
        JsonArray list = new JsonArray();
        entries.forEach((name, entry) -> list.add(object("type", "function", "function",
                object("name", name, "description", entry.description, "parameters", entry.schema()))));
        return list;
    }

    public boolean contains(String name) { return entries.containsKey(name); }

    /** Convert untyped key=value input according to this tool's declared schema. */
    public JsonObject callWithStrings(String name, Map<String, String> arguments) {
        Entry entry = entries.get(name);
        if (entry == null) throw new IllegalArgumentException("Unknown or unavailable tool: " + name);
        JsonObject values = new JsonObject();
        arguments.forEach((key, value) -> {
            Param param = entry.params.get(key);
            if (param == null || param.text) values.addProperty(key, value);
            else {
                try { values.addProperty(key, Integer.valueOf(value)); }
                catch (NumberFormatException invalid) { throw new IllegalArgumentException("Expected integer for " + key); }
            }
        });
        return call(name, values);
    }

    public JsonObject call(String name, JsonObject arguments) {
        Entry entry = entries.get(name);
        if (entry == null) throw new IllegalArgumentException("Unknown or unavailable tool: " + name);
        if (arguments == null) throw new IllegalArgumentException("Expected tool arguments");
        for (String key : arguments.keySet()) {
            if (!entry.params.containsKey(key)) throw new IllegalArgumentException("Unknown argument: " + key);
        }
        for (Param param : entry.params.values()) param.check(arguments);
        return entry.handler.apply(arguments);
    }

    void add(String name, String description, Function<JsonObject, JsonObject> handler, Param... params) {
        if (entries.containsKey(name)) throw new IllegalArgumentException("Duplicate tool: " + name);
        entries.put(name, new Entry(description, handler, params));
    }

    enum Param {
        DESCRIPTOR("descriptor", "For example ([Ljava/lang/String;)V", true, 1, 1024, true),
        SOURCE("source", "JVMRTDP .jrd script text", true, 1, 65536, true),
        FILTER("filter", "Case-insensitive substring", true, 1, 128, false),
        STOP("stop", "Stop index reported by stops", false, 0, Integer.MAX_VALUE, true),
        OFFSET("offset", "Zero-based start in matching rows", false, 0, Integer.MAX_VALUE, false),
        LIMIT("limit", "Maximum rows, default 20", false, 1, 50, false);

        final String key, description;
        final boolean text, required;
        final int min, max;

        Param(String key, String description, boolean text, int min, int max, boolean required) {
            this.key = key;
            this.description = description;
            this.text = text;
            this.min = min;
            this.max = max;
            this.required = required;
        }

        JsonObject schema() {
            return object("type", text ? "string" : "integer", "description", description,
                    text ? "minLength" : "minimum", min, text ? "maxLength" : "maximum", max);
        }

        void check(JsonObject args) {
            if (!required && !args.has(key)) return;
            JsonElement value = args.get(key);
            if (text) {
                if (Json.required(args, key).length() <= max) return;
            } else if (value != null && value.isJsonPrimitive() && value.getAsJsonPrimitive().isNumber()) {
                try {
                    int n = Integer.parseInt(value.getAsString());
                    if (n >= min && n <= max) return;
                } catch (NumberFormatException ignored) { }
            }
            throw new IllegalArgumentException(key + " must be " + (text ? "a string of length " : "an integer in ")
                    + min + ".." + max);
        }
    }

    private static final class Entry {
        final String description;
        final Function<JsonObject, JsonObject> handler;
        final Map<String, Param> params = new LinkedHashMap<>();

        Entry(String description, Function<JsonObject, JsonObject> handler, Param[] params) {
            this.description = description;
            this.handler = handler;
            for (Param param : params) this.params.put(param.key, param);
        }

        JsonObject schema() {
            JsonObject properties = new JsonObject();
            JsonArray required = new JsonArray();
            for (Param p : params.values()) {
                properties.add(p.key, p.schema());
                if (p.required) required.add(p.key);
            }
            return object("type", "object", "properties", properties, "required", required,
                    "additionalProperties", false);
        }
    }
}
