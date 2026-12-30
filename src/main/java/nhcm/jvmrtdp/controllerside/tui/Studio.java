package nhcm.jvmrtdp.controllerside.tui;

import java.util.Collections;
import static nhcm.jvmrtdp.controllerside.tui.TerminalScreen.*;

/** Shared terminal palette. All widths refer to visible cells. */
final class Studio {
    private Studio() {}

    private static final java.util.regex.Pattern TOKEN = java.util.regex.Pattern.compile(
            "//.*|\"(?:[^\"\\\\]++|\\\\.)*+\"|\\b(?:public|private|protected|abstract|static|final|class|interface|"
            + "enum|return|throw|throws|if|else|switch|case|new|this|super|for|while|try|catch|finally|break|"
            + "continue|import|package|synchronized|volatile|void|boolean|long|int|float|char|double|byte|short|"
            + "true|false|null)\\b|\\b\\d+\\b|\\b[A-Z][A-Za-z0-9_$]*\\b");

    /** Colour only already clipped, escaped text. Never colour a partial escape sequence. */
    static String source(String text) {
        java.util.regex.Matcher tokens = TOKEN.matcher(text);
        StringBuilder result = new StringBuilder();
        int last = 0;
        while (tokens.find()) {
            char first = text.charAt(tokens.start());
            String color = first == '/' ? MUTED : first == '"' ? MINT : Character.isDigit(first)
                    ? YELLOW : Character.isUpperCase(first) ? CYAN : IRIS;
            result.append(text, last, tokens.start()).append(color).append(tokens.group()).append(RESET);
            last = tokens.end();
        }
        return result.append(text, last, text.length()).toString();
    }

    static String instruction(String text) {
        int at = text.indexOf(' ');
        if (at < 0) at = text.length();
        String mnemonic = text.substring(0, at);
        String color = mnemonic.startsWith("invoke") ? MINT
                : mnemonic.startsWith("if") || mnemonic.startsWith("goto") ? YELLOW : IRIS;
        return color + mnemonic + RESET + text.substring(at);
    }
    static final String MINT = "\033[38;5;121m";
    static final String IRIS = "\033[38;5;147m";
    static final String MUTED = "\033[38;5;109m";
    static final String INK = "\033[38;5;254m";
    static final String PANEL = "\033[48;5;235m";
    static final String EDGE = "\033[38;5;60m";
    static final String RULE = EDGE + " │ " + RESET;

    static String header(String label, String mode, int width) {
        int tail = displayWidth(mode) + 4;
        if (width < tail + 35) return BOLD + CYAN + pad(label, width) + RESET;
        return PANEL + BOLD + INK + pad(label, width - tail) + RESET
                + PANEL + (mode.contains("PAUSED") ? YELLOW : MINT) + " ● " + mode + " " + RESET;
    }

    static String section(String label, int width) {
        String text = crop("  " + label + "  ", width);
        return IRIS + BOLD + text + RESET + EDGE + repeat("─", width - displayWidth(text)) + RESET;
    }

    static String repeat(String text, int n) {
        return String.join("", Collections.nCopies(Math.max(0, n), text));
    }

    static String status(String text, int width) {
        String style = text.startsWith("ERROR") || text.contains("failed") ? RED : MINT;
        return PANEL + style + pad(" › " + text.trim(), width) + RESET;
    }

    static String hint(String text, int width) {
        return MUTED + pad(" " + text, width) + RESET;
    }
}
