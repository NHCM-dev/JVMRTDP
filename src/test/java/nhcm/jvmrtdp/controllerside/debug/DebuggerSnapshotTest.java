package nhcm.jvmrtdp.controllerside.debug;

import nhcm.jvmrtdp.api.tools.Json;
import nhcm.jvmrtdp.api.tools.JvmTools;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collections;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.jupiter.api.Assertions.*;

class DebuggerSnapshotTest {
    @Test void roundTripBothFormats(@TempDir Path dir) throws IOException {
        DebuggerAnalysisExporter.Snapshot data = new DebuggerAnalysisExporter.Snapshot();
        data.capturedAt = "2026-01-01T00:00:00Z";
        data.pid = 123;
        data.freeze = new DebuggerFreezeReport(DebuggerFreezeReport.Operation.STATUS,
                false, 0, 0, 0, Collections.emptyList());
        String json = DebuggerAnalysisExporter.json(data);
        assertEquals(data.capturedAt, Json.parse(json).get("capturedAt").getAsString());
        for (String capture : new String[]{json, DebuggerAnalysisExporter.jsonLines(data)}) {
            Path file = Files.write(dir.resolve("capture"), capture.getBytes(UTF_8));
            assertEquals(data.capturedAt, new JvmTools().withSnapshot(file)
                    .call("snapshot_summary", Json.object()).get("capturedAt").getAsString());
        }
    }
}
