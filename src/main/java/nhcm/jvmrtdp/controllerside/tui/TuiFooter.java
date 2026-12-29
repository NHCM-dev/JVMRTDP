package nhcm.jvmrtdp.controllerside.tui;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Width-aware footer pagination. No shortcut is silently lost off the right edge. */
final class TuiFooter {
    private TuiFooter() { }

    static List<String> allRows(List<String> tokens, int width) {
        List<String> rows = new ArrayList<>();
        String line = "";
        for (String token : tokens) {
            String next = line.isEmpty() ? token : line + "  " + token;
            if (!line.isEmpty() && TerminalScreen.displayWidth(next) > width) {
                rows.addAll(wrapText(line, width));
                next = token;
            }
            line = next;
        }
        rows.addAll(wrapText(line, width));
        return rows;
    }

    static List<String> statusRows(String value, int width, int maxRows, int requestedPage) {
        int availableRows = Math.max(1, maxRows);
        List<String> rows = wrapText(value, width);
        if (rows.size() <= availableRows) return rows;

        // The terminal is too short to display the complete message. Retain chunk paging as a
        // last-resort fallback, reserving room for a visible page marker without cropping text.
        int markerWidth = width < 14 ? 0 : Math.min(12, width - 2);
        int contentWidth = Math.max(1, width - markerWidth);
        rows = wrapText(value, contentWidth);
        int pageCount = Math.max(1, (rows.size() + availableRows - 1) / availableRows);
        int page = Math.floorMod(requestedPage, pageCount);
        int start = page * availableRows;
        int end = Math.min(rows.size(), start + availableRows);
        String marker = markerWidth == 0 ? "" : "[" + (page + 1) + "/" + pageCount + "] ";
        String continuation = spaces(marker.length());
        List<String> result = new ArrayList<String>(end - start);
        for (int index = start; index < end; index++) {
            result.add((index == start ? marker : continuation) + rows.get(index));
        }
        return Collections.unmodifiableList(result);
    }

    static List<String> wrapText(String value, int width) {
        int limit = Math.max(1, width);
        String normalized = (value == null ? "" : value)
                .replace("\r\n", "\n").replace('\r', '\n');
        List<String> result = new ArrayList<String>();
        String[] paragraphs = normalized.split("\n", -1);
        for (String paragraph : paragraphs) wrapParagraph(TuiViewport.expandTabs(paragraph), limit, result);
        if (result.isEmpty()) result.add("");
        return Collections.unmodifiableList(result);
    }

    private static void wrapParagraph(String text, int width, List<String> output) {
        if (text.isEmpty()) output.add("");
        int start = 0;
        while (start < text.length()) {
            int end = start;
            int cells = 0;
            int whitespace = -1;
            while (end < text.length()) {
                int cp = text.codePointAt(end);
                int size = Math.max(0, org.jline.utils.WCWidth.wcwidth(cp));
                if (cells + size > width && end > start) break;
                if (Character.isWhitespace(cp)) whitespace = end;
                cells += size;
                end += Character.charCount(cp);
            }
            if (end < text.length() && !Character.isWhitespace(text.codePointAt(end))
                    && whitespace > start) end = whitespace;
            int last = end;
            while (last > start && Character.isWhitespace(text.charAt(last - 1))) last--;
            output.add(text.substring(start, last));
            start = end;
            while (start < text.length() && Character.isWhitespace(text.charAt(start))) start++;
        }
    }

    private static String spaces(int count) {
        StringBuilder result = new StringBuilder(Math.max(0, count));
        for (int index = 0; index < count; index++) result.append(' ');
        return result.toString();
    }
}
