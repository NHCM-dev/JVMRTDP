package nhcm.jvmrtdp.api.tools;

import com.google.gson.*;
import nhcm.jvmrtdp.handles.jvm.RemoteRuntimeStats;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.*;
import java.nio.file.*;
import java.util.concurrent.atomic.AtomicInteger;

import static java.nio.charset.StandardCharsets.UTF_8;
import static nhcm.jvmrtdp.api.tools.Json.*;
import static org.junit.jupiter.api.Assertions.*;

class ToolsTest {
    @TempDir Path dir;

    @Test void schemasAndArguments() {
        JvmTools tools = new JvmTools();
        assertEquals(3, tools.list().size());
        assertEquals(tools.list().size(), tools.functions().size());
        assertEquals("void", tools.call("describe_type", object("descriptor", "(I[Ljava/lang/String;)V"))
                .get("returns").getAsString());
        for (String invalid : new String[]{"[V", "L;", "(V)I", "()VJ", "(Ljava.lang.String;)V", "(I)"}) {
            assertThrows(IllegalArgumentException.class, () -> tools.call("describe_type", object("descriptor", invalid)));
        }
        assertThrows(IllegalArgumentException.class, () -> tools.call("describe_type", object()));
        assertThrows(IllegalArgumentException.class, () -> tools.call("build_info", object("path", "x")));
        assertThrows(IllegalArgumentException.class, () -> tools.call("runtime_stats", object()));
        tools.withRuntime(() -> new RemoteRuntimeStats(1, 2, 3, 4, 5, 6, 7, 8));
        assertEquals(3, tools.call("runtime_stats", object()).get("liveThreads").getAsInt());
    }

    @Test void scriptLabelsAreCheckedBeforeRunningAnything() {
        JvmTools tools = new JvmTools();
        assertTrue(tools.call("check_script", object("source", "goto ok\n:ok")).get("valid").getAsBoolean());
        for (String branch : new String[]{"goto absent", "if @x goto absent", "switch @x default=absent",
                "switch @x a=ok a=ok", "switch @x default=ok default=ok"}) {
            IllegalArgumentException error = assertThrows(IllegalArgumentException.class, () ->
                    tools.call("check_script", object("source", "# header\n" + branch + "\n:ok")));
            assertTrue(error.getMessage().contains("line 2"));
        }
    }

    @Test void metadataOnly() throws IOException {
        Path file = dir.resolve("example.class");
        try (InputStream stream = getClass().getResourceAsStream("ToolsTest.class")) {
            Files.copy(stream, file);
        }
        JvmTools tools = new JvmTools().withClassFile(file);
        assertEquals(getClass().getName(), tools.call("class_summary", object()).get("class").getAsString());
        assertEquals(1, tools.call("methods", object("filter", "metadataOnly")).get("total").getAsInt());
    }

    @Test void snapshotProjectionAndPaging() throws IOException {
        JvmTools tools = new JvmTools().withSnapshot(Paths.get("examples/diagnostics.json"));
        assertEquals(2, tools.call("snapshot_summary", object()).get("threads").getAsInt());
        assertEquals(1, tools.call("threads", object("limit", 1)).get("nextOffset").getAsInt());
        assertEquals(1, tools.call("threads", object("filter", "WORKER")).get("total").getAsInt());
        assertFalse(tools.call("threads", object("offset", Integer.MAX_VALUE)).has("nextOffset"));
        assertThrows(IllegalArgumentException.class, () -> tools.call("frames", object("stop", 1)));
        for (Object value : new Object[]{0, -1, 1.1, 51, "1", true, null}) {
            assertThrows(IllegalArgumentException.class, () -> tools.call("threads", object("limit", value)));
        }
        Path lines = dir.resolve("capture.jsonl");
        Files.write(lines, ("{\"type\":\"meta\",\"schema\":\"jvmrtdp.debug-analysis\",\"version\":5,\"capturedAt\":\"now\"}\n"
                + "{\"type\":\"thread\",\"data\":{\"name\":\"线程\",\"state\":\"WAITING\",\"other\":\"secret\"}}\n"
                + "{\"type\":\"stop\",\"data\":{\"index\":2,\"returnValue\":\"secret\",\"locals\":[\"secret\"],"
                + "\"frames\":[{\"depth\":0,\"method\":\"test\",\"extra\":\"secret\"}]}}\n").getBytes(UTF_8));
        JvmTools fromLines = new JvmTools().withSnapshot(lines);
        assertFalse(fromLines.call("stops", object()).toString().contains("secret"));
        assertFalse(fromLines.call("threads", object()).toString().contains("secret"));
        assertFalse(fromLines.call("frames", object("stop", 2)).toString().contains("secret"));
        assertFalse(fromLines.call("stop_details", object("stop", 2)).toString().contains("secret"));
        assertThrows(IllegalArgumentException.class, () -> fromLines.call("stop_details", object("stop", 0)));
        assertTrue(fromLines.call("threads", object()).toString().contains("线程"));
    }

    @Test void mcpLifecycleKeepsStdoutClean() throws IOException {
        String input = "not json\n"
                + request(0, "tools/list", object())
                + request(1, "initialize", object("protocolVersion", "2025-11-25", "capabilities", object(),
                        "clientInfo", object("name", "test", "version", "1")))
                + object("jsonrpc", "2.0", "method", "notifications/initialized") + "\n"
                + request(2, "tools/list", object())
                + request(3, "tools/call", object("name", "describe_type"))
                + request(4, "tools/call", object("name", "execute"))
                + request("ok", "tools/call", object("name", "build_info"))
                + request(6, "ping", object());
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        new McpServer(new JvmTools()).serve(new ByteArrayInputStream(input.getBytes(UTF_8)), out);
        String[] lines = out.toString("UTF-8").split("\n");
        assertEquals(8, lines.length);
        assertEquals(-32700, parse(lines[0]).getAsJsonObject("error").get("code").getAsInt());
        assertTrue(parse(lines[1]).has("error"));
        assertTrue(parse(lines[2]).getAsJsonObject("result").has("capabilities"));
        assertEquals(3, parse(lines[3]).getAsJsonObject("result").getAsJsonArray("tools").size());
        assertTrue(parse(lines[4]).getAsJsonObject("result").get("isError").getAsBoolean());
        assertEquals(-32602, parse(lines[5]).getAsJsonObject("error").get("code").getAsInt());
        assertEquals("ok", parse(lines[6]).get("id").getAsString());
        assertTrue(parse(lines[6]).getAsJsonObject("result").has("structuredContent"));
        assertEquals(object(), parse(lines[7]).get("result"));
    }

    @Test void mcpCannotReadFilesOrOfferPromptsForUnboundData() throws IOException {
        String input = request(1, "initialize", object("protocolVersion", "2024-11-05", "capabilities", object(),
                        "clientInfo", object("name", "test", "version", "1")))
                + object("jsonrpc", "2.0", "method", "notifications/initialized") + "\n"
                + request(2, "resources/read", object("uri", "file:///tmp/local"))
                + request(3, "prompts/get", object("name", "triage_snapshot"))
                + request(4, "resources/list", object())
                + request(5, "tools/call", object("name", "build_info"));
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        new McpServer(new JvmTools()).serve(new ByteArrayInputStream(input.getBytes(UTF_8)), out);
        String[] lines = out.toString("UTF-8").split("\n");
        assertEquals(-32002, parse(lines[1]).getAsJsonObject("error").get("code").getAsInt());
        assertEquals(-32602, parse(lines[2]).getAsJsonObject("error").get("code").getAsInt());
        assertEquals(1, parse(lines[3]).getAsJsonObject("result").getAsJsonArray("resources").size());
        assertFalse(parse(lines[4]).getAsJsonObject("result").has("structuredContent"));
    }

    @Test void modelTraceCachesOnlyStaticResultsAndOmitsValues() throws IOException {
        AtomicInteger reads = new AtomicInteger();
        JvmTools tools = new JvmTools().withRuntime(() ->
                new RemoteRuntimeStats(1, 2, reads.incrementAndGet(), 4, 5, 6, 7, 8));
        JsonObject result = new DiagnosticChat(tools, (messages, functions) -> {
            if (messages.size() > 2) return object("role", "assistant", "content", "ok");
            JsonArray calls = new JsonArray();
            for (String name : new String[]{"build_info", "build_info", "runtime_stats", "runtime_stats", "secret"}) {
                calls.add(object("id", "call-" + calls.size(), "function", object("name", name, "arguments", object())));
            }
            return object("role", "assistant", "tool_calls", calls);
        }).askDetailed("diagnostics");
        assertEquals(2, reads.get());
        JsonArray calls = result.getAsJsonArray("calls");
        assertTrue(calls.get(1).getAsJsonObject().get("cached").getAsBoolean());
        assertFalse(calls.get(4).getAsJsonObject().get("success").getAsBoolean());
        assertFalse(result.toString().contains("secret"));
        assertFalse(result.toString().contains("liveThreads"));
    }

    @Test void finalAnswerAfterEightCallsGetsNoAdditionalTools() throws IOException {
        DiagnosticChat chat = new DiagnosticChat(new JvmTools(), (messages, functions) -> {
            if (messages.size() > 2) {
                assertEquals(0, functions.size());
                return object("role", "assistant", "content", "done");
            }
            JsonArray calls = new JsonArray();
            for (int i = 0; i < 8; i++) calls.add(object("id", "call-" + i,
                    "function", object("name", "build_info", "arguments", "{}")));
            return object("role", "assistant", "tool_calls", calls);
        });
        assertEquals("done", chat.ask("version?"));
    }

    private static String request(Object id, String method, JsonObject params) {
        return object("jsonrpc", "2.0", "id", id, "method", method, "params", params) + "\n";
    }

    @Test void modelLoopAndBudget() throws IOException {
        JsonArray calls = new JsonArray();
        calls.add(object("id", "a", "type", "function", "function", object("name", "build_info", "arguments", "{}")));
        JsonObject ask = object("role", "assistant", "tool_calls", calls);
        AtomicInteger rounds = new AtomicInteger();
        DiagnosticChat chat = new DiagnosticChat(new JvmTools(), (messages, tools) -> {
            if (rounds.getAndIncrement() == 0) return ask;
            JsonObject output = messages.get(3).getAsJsonObject();
            assertEquals("a", output.get("tool_call_id").getAsString());
            assertTrue(output.get("content").getAsString().contains("JVMRTDP"));
            return object("role", "assistant", "content", "done");
        });
        assertEquals("done", chat.ask("version?"));
        assertThrows(IOException.class, () -> new DiagnosticChat(new JvmTools(), (m, t) -> ask).ask("loop"));
        assertThrows(IllegalArgumentException.class, () -> DiagnosticChat.chatCompletions("http://example.org", "model", "key"));
    }
}
