package nhcm.jvmrtdp.controllerside.tui;

import org.jline.utils.NonBlockingReader;
import java.io.IOException;

/** Terminal cell coordinates are zero-based from here on. */
final class TuiMouse {
    final int x, y, wheel;
    final boolean horizontal, motion, release;
    final int button;

    TuiMouse(int code, int x, int y, boolean up) {
        this.x = x;
        this.y = y;
        button = code & 3;
        wheel = (code & 64) == 0 ? 0 : (code & 1) == 0 ? -1 : 1;
        horizontal = (code & 4) != 0 || (wheel != 0 && button >= 2);
        motion = (code & 32) != 0;
        release = up || (wheel == 0 && button == 3);
    }

    static TuiMouse read(NonBlockingReader reader, boolean legacy) throws IOException {
        if (legacy) {
            int button = reader.read(100), col = reader.read(100), row = reader.read(100);
            if (button < 32 || col < 33 || row < 33) return null;
            return new TuiMouse(button - 32, col - 33, row - 33, false);
        }
        // SGR 1006. Consume the entire report, including its final M/m, even on overflow.
        int[] parts = new int[3];
        int part = 0;
        boolean invalid = false;
        for (int i = 0; i < 64; i++) {
            int c = reader.read(100);
            if (c < 0) return null;
            if (c == 'M' || c == 'm') {
                if (invalid || part != 2 || parts[0] > 127 || parts[1] < 1 || parts[2] < 1) return null;
                return new TuiMouse(parts[0], parts[1] - 1, parts[2] - 1, c == 'm');
            }
            if (c == ';' && part < 2) part++;
            else if (c >= '0' && c <= '9' && parts[part] < 100000) parts[part] = parts[part] * 10 + c - '0';
            else if (c >= 64 && c <= 126) return null;
            else invalid = true;
        }
        return null;
    }
}
