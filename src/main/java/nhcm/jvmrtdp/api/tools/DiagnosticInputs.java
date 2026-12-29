package nhcm.jvmrtdp.api.tools;

import com.google.gson.*;
import org.objectweb.asm.*;

import java.nio.charset.StandardCharsets;
import java.util.*;

import static nhcm.jvmrtdp.api.tools.Json.*;
import static nhcm.jvmrtdp.api.tools.JvmTools.Param.*;

/** Keep only the metadata used by queries. Never forward a raw snapshot or load a class. */
final class DiagnosticInputs {
    private DiagnosticInputs() {}

    static void snapshot(JvmTools tools, byte[] bytes) {
        String text = new String(bytes, StandardCharsets.UTF_8).trim();
        JsonObject root;
        try {
            root = parse(text);
            if (new JsonPrimitive("meta").equals(root.get("type"))) root = jsonLines(text);
        } catch (IllegalArgumentException invalid) {
            int newline = text.indexOf('\n');
            if (newline < 0 || !text.substring(0, newline).trim().endsWith("}")) throw invalid;
            root = jsonLines(text);
        }
        if (!"jvmrtdp.debug-analysis".equals(required(root, "schema"))
                || !new JsonPrimitive(5).equals(root.get("version"))) {
            throw new IllegalArgumentException("Expected jvmrtdp.debug-analysis version 5");
        }
        List<JsonObject> threads = rows(root, "threads", "index", "name", "state", "priority", "daemon", "debuggerPaused");
        List<JsonObject> stops = rows(root, "stops", "index", "thread", "reason", "class", "method",
                "descriptor", "bci", "sourceLine");
        Map<Integer, List<JsonObject>> frames = new HashMap<>();
        Map<Integer, JsonObject> locations = new HashMap<>();
        Map<String, Integer> states = new TreeMap<>();
        for (JsonObject thread : threads) states.merge(required(thread, "state"), 1, Integer::sum);
        int rowIndex = 0;
        for (JsonElement value : root.getAsJsonArray("stops")) {
            JsonObject stop = value.getAsJsonObject();
            JsonElement index = stop.get("index");
            if (index == null || !index.isJsonPrimitive() || !index.getAsJsonPrimitive().isNumber()
                    || !index.getAsString().matches("[0-9]{1,9}") || frames.containsKey(index.getAsInt())) {
                throw new IllegalArgumentException("Invalid stop index");
            }
            locations.put(index.getAsInt(), stops.get(rowIndex++));
            frames.put(index.getAsInt(), rows(stop, "frames", "depth", "class", "method", "descriptor",
                    "bci", "native", "platform"));
        }
        JsonObject summary = object("capturedAt", clip(required(root, "capturedAt")), "threads", threads.size(),
                "stops", stops.size(), "states", states);
        tools.add("snapshot_summary", "Count threads, states and debugger stops at capture time.", a -> summary.deepCopy());
        tools.add("threads", "List snapshot thread names and states.", a -> page(threads, a), FILTER, OFFSET, LIMIT);
        tools.add("stops", "List paused threads and source locations in the snapshot.", a -> page(stops, a),
                FILTER, OFFSET, LIMIT);
        tools.add("stop_details", "Get one stop and its first five stack frames. Use an index from stops.", a -> {
            int id = a.get("stop").getAsInt();
            if (!locations.containsKey(id)) throw new IllegalArgumentException("Unknown stop index");
            return object("capturedAt", summary.get("capturedAt"), "stop", locations.get(id).deepCopy(),
                    "frames", page(frames.get(id), object("limit", 5)));
        }, STOP);
        tools.add("frames", "List stack locations for a stop index from stops.", a -> {
            List<JsonObject> stack = frames.get(a.get("stop").getAsInt());
            if (stack == null) throw new IllegalArgumentException("Unknown stop index");
            return page(stack, a);
        }, STOP, FILTER, OFFSET, LIMIT);
    }

    private static JsonObject jsonLines(String text) {
        String[] lines = text.split("\n");
        JsonObject root = parse(lines[0]);
        if (!new JsonPrimitive("meta").equals(root.get("type"))) throw new IllegalArgumentException("Missing JSONL meta");
        root.add("threads", new JsonArray());
        root.add("stops", new JsonArray());
        for (int i = 1; i < lines.length; i++) {
            if (lines[i].trim().isEmpty()) continue;
            JsonObject row = parse(lines[i]);
            String type = required(row, "type");
            if ("thread".equals(type) || "stop".equals(type)) root.getAsJsonArray(type + "s").add(row.get("data"));
        }
        return root;
    }

    private static List<JsonObject> rows(JsonObject source, String key, String... fields) {
        List<JsonObject> rows = new ArrayList<>();
        if (!source.has(key) || !source.get(key).isJsonArray()) throw new IllegalArgumentException("Expected " + key + " array");
        for (JsonElement element : source.getAsJsonArray(key)) {
            if (!element.isJsonObject()) throw new IllegalArgumentException("Invalid " + key + " entry");
            JsonObject row = new JsonObject();
            for (String field : fields) {
                JsonElement value = element.getAsJsonObject().get(field);
                if (string(value)) row.addProperty(field, clip(value.getAsString()));
                else if (value != null && value.isJsonPrimitive() && value.getAsString().length() <= 32) row.add(field, value);
            }
            rows.add(row);
        }
        return rows;
    }

    static void classFile(JvmTools tools, byte[] bytes) {
        List<JsonObject> methods = new ArrayList<>();
        JsonObject summary;
        try {
            ClassReader reader = new ClassReader(bytes);
            if (reader.readInt(0) != 0xcafebabe) throw new IllegalArgumentException();
            reader.accept(new ClassVisitor(Opcodes.ASM9) {
                @Override public MethodVisitor visitMethod(int access, String name, String descriptor,
                        String signature, String[] exceptions) {
                    methods.add(object("name", clip(name), "descriptor", clip(descriptor), "access", access));
                    return null;
                }
            }, ClassReader.SKIP_CODE | ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
            summary = object("class", clip(reader.getClassName().replace('/', '.')),
                    "majorVersion", reader.readUnsignedShort(6), "methods", methods.size());
        } catch (RuntimeException invalid) {
            throw new IllegalArgumentException("Invalid or unsupported class file");
        }
        tools.add("class_summary", "Read binary name, major version and method count.", a -> summary.deepCopy());
        tools.add("methods", "List declared method names, descriptors and access flags.", a -> page(methods, a),
                FILTER, OFFSET, LIMIT);
    }

    private static String clip(String value) {
        if (value.length() <= 512) return value;
        int end = Character.isHighSurrogate(value.charAt(510)) ? 510 : 511;
        return value.substring(0, end) + "…";
    }

    private static JsonObject page(List<JsonObject> rows, JsonObject args) {
        int offset = args.has("offset") ? args.get("offset").getAsInt() : 0;
        int limit = args.has("limit") ? args.get("limit").getAsInt() : 20;
        String filter = args.has("filter") ? args.get("filter").getAsString().toLowerCase(Locale.ROOT) : "";
        int count = 0;
        JsonArray items = new JsonArray();
        if (filter.isEmpty()) {
            count = rows.size();
            for (int i = offset; i < count && items.size() < limit; i++) items.add(rows.get(i).deepCopy());
        } else {
            for (JsonObject row : rows) {
                for (JsonElement value : row.asMap().values()) {
                    if (!value.getAsString().toLowerCase(Locale.ROOT).contains(filter)) continue;
                    if (count++ >= offset && items.size() < limit) items.add(row.deepCopy());
                    break;
                }
            }
        }
        JsonObject page = object("total", count, "offset", offset, "items", items);
        if (offset + (long) items.size() < count) page.addProperty("nextOffset", offset + items.size());
        return page;
    }
}
