package nhcm.jvmrtdp.api.tools;

import com.google.gson.*;
import java.io.*;
import java.nio.file.Files;
import java.nio.file.Path;

/** UTF-8 boundary shared by file, CLI, model and MCP adapters. */
public final class Json {
    private static final Gson CODEC = new GsonBuilder().setStrictness(Strictness.STRICT)
            .disableHtmlEscaping().serializeNulls().create();

    private Json() {}

    public static JsonObject object(Object... pairs) {
        JsonObject value = new JsonObject();
        for (int i = 0; i < pairs.length; i += 2) {
            Object item = pairs[i + 1];
            value.add((String) pairs[i], item instanceof JsonElement ? (JsonElement) item : CODEC.toJsonTree(item));
        }
        return value;
    }

    static JsonElement decode(String text) {
        try {
            JsonElement value = CODEC.fromJson(text, JsonElement.class);
            if (value != null) return value;
        } catch (JsonParseException | StackOverflowError invalid) {
            throw new IllegalArgumentException("Malformed JSON");
        }
        throw new IllegalArgumentException("Empty JSON input");
    }

    public static JsonObject parse(String text) {
        JsonElement value = decode(text);
        if (!value.isJsonObject()) throw new IllegalArgumentException("Expected a JSON object");
        return value.getAsJsonObject();
    }

    public static boolean string(JsonElement value) {
        return value != null && value.isJsonPrimitive() && value.getAsJsonPrimitive().isString();
    }

    public static String required(JsonObject obj, String key) {
        JsonElement value = obj.get(key);
        if (!string(value) || value.getAsString().trim().isEmpty()) {
            throw new IllegalArgumentException("Expected a non-empty string for " + key);
        }
        return value.getAsString();
    }

    public static byte[] read(InputStream stream, int limit) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        byte[] buffer = new byte[8192];
        int count;
        while ((count = stream.read(buffer)) != -1) {
            if (bytes.size() + count > limit) throw new IOException("Input exceeds " + limit + " bytes");
            bytes.write(buffer, 0, count);
        }
        return bytes.toByteArray();
    }

    static byte[] file(Path path) throws IOException {
        if (!Files.isRegularFile(path)) throw new IOException("Expected a regular file: " + path);
        try (InputStream stream = Files.newInputStream(path)) {
            return read(stream, 16 * 1024 * 1024);
        }
    }
}
