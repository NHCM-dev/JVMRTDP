package nhcm.jvmrtdp.controllerside.tui;

import nhcm.jvmrtdp.controllerside.tui.TargetTui.Tab;
import java.util.*;

final class ViewShortcuts {
    private ViewShortcuts() {}

    static int key(String action) {
        String shortcut = action.split(" ", 2)[0];
        if (shortcut.length() == 1) return shortcut.charAt(0);
        switch (shortcut) {
            case "Enter": case "Enter/B": case "Enter/F6": return TuiKey.ENTER;
            case "x/X": return 'x';
            case "n/N": return 'n';
            case "I/Esc": return 'I';
            case "Tab": return TuiKey.TAB;
            case "Delete": return TuiKey.DELETE;
            case "Space": return ' ';
            case "Backspace": return TuiKey.BACKSPACE;
            case "Ctrl+R": return TuiKey.CTRL_R;
            case "Ctrl+E": return TuiKey.CTRL_E;
            case "Ctrl+X": return TuiKey.CTRL_X;
            case "F2": return TuiKey.F2;
            case "F3": return TuiKey.F3;
            case "Shift+F3": return TuiKey.SHIFT_F3;
            case "F4": return TuiKey.F4;
            case "F5": return TuiKey.F5;
            case "F7": return TuiKey.F7;
            case "Shift+F7": return TuiKey.SHIFT_F7;
            case "F8": return TuiKey.F8;
            case "F9": case "F9/Delete": return TuiKey.F9;
            case "Shift+F9": return TuiKey.SHIFT_F9;
            default: return TuiKey.NONE;
        }
    }

    static List<String> forView(Tab tab, boolean inspectorFocused, boolean browseUnloaded,
            boolean horizontal) {
        List<String> result = new ArrayList<String>();
        result.add("Ctrl+K Command");
        if (inspectorFocused) {
            Collections.addAll(result, "[ / ] Horizontal", "0 Reset", "I/Esc Bytecode",
                    "Up/Down Info", "PgUp/PgDn Page", "Home/End Edge",
                    "F7 Step", "F8 Run", "F2 CLI", "Q Back");
            return result;
        }
        if (tab == Tab.BROWSE) Collections.addAll(result,
                "Enter Open", "/ Filter", "F Global Find", "f Find List", ": Exact", "P Package", "J JDK",
                browseUnloaded ? "U Loaded Classes" : "U Unloaded Classes", "a Arrays",
                "A Class Decompile", "B Method Bytecode", "F9 Pending Break", "Backspace Parent", "Ctrl+E/X Events", "u/W Field watches");
        else if (tab == Tab.FIELDS) Collections.addAll(result,
                "/ Filter", "f Find List", "F Global Find", "@ Static", "# Instance", "Enter Read", "= Set",
                "& Track Ref", "; String Hook", "U Break Read", "W Break Write",
                "A Class Decompile", "Backspace Context", "D Dump");
        else if (tab == Tab.REFERENCES) Collections.addAll(result,
                "Enter Context", "s Save Strong", "S Save Weak", "= Replace", "X Set Null",
                "Delete Release", "F5 Refresh");
        else if (tab == Tab.METHODS) Collections.addAll(result,
                "/ Filter", "f Find List", "F Global Find", "@ Static", "# Virtual",
                "H Hide Object", "K <init>/<clinit>", "x/X Invoke/Exact", "Enter/B Bytecode",
                "F9 Break", "Shift+F9 Object Break", "Ctrl+E Entry Event", "Ctrl+X Exit Event",
                "S Method Decompile", "A Class Decompile");
        else if (tab == Tab.SOURCE) Collections.addAll(result,
                "G Current Frame", "Enter Bytecode", "/ Search", "n/N Match", "g Line", "F9 Break", "Shift+F9 Object Break",
                "A Class Decompile", "O Export");
        else if (tab == Tab.BYTECODE) Collections.addAll(result,
                "G Current Frame", "/ Search", "n/N Match", "g BCI/Line", "+ Insert ASM", "- Delete ASM", "~ Replace ASM",
                "| Try/Catch", "F3 Flush Edits", "Shift+F3 Discard Edits", "F9 Break", "Shift+F9 Object Break", "S Method Decompile",
                "V Range Decompile", "A Class Decompile", "I Info");
        else if (tab == Tab.DEBUG) Collections.addAll(result,
                "F7 Step", "F8 Run", "T Threads", "G Current", "+ Insert ASM", "- Delete ASM", "~ Replace ASM", "| Try/Catch",
                "F3 Flush Edits", "Shift+F3 Discard Edits", "F4 Live Follow", "F9 Break", "Shift+F9 Object Break", "Shift+F7 Step Out", "Ctrl+R Force Return", "Ctrl+X Exceptions", "Y Run All", "* Freeze/Thaw",
                "/ Search", "S Method Decompile", "V Range Decompile", "A Class Decompile", "I Info");
        else if (tab == Tab.STRINGS) Collections.addAll(result,
                "A Add Hook", "Enter Open", "F9 Enable/Disable/Rearm", "= Replace Field",
                "& Track Value", "Delete Remove", "F5 Refresh Hits");
        else if (tab == Tab.FRAMES) Collections.addAll(result,
                "Enter Debug Frame", "B Frame Bytecode", "S Frame Decompile", "G Frame BCI",
                "M Frame Locals", "T Threads", "F4 Live Follow", "* Freeze/Thaw", "F5 Refresh");
        else if (tab == Tab.LOCALS) Collections.addAll(result,
                "Enter To Context", "= Set Paused Local", "G Current BCI", "T Threads", "F4 Live Follow", "F5 Refresh");
        else if (tab == Tab.BREAKPOINTS) Collections.addAll(result,
                "Enter Open", "F9/Delete Clear", "A Clear All", "G Current BCI");
        else if (tab == Tab.THREADS) Collections.addAll(result,
                "Enter/F6 Pause", "G Open Stop", "F7 Step", "Shift+F7 Step Out", "F8 Run",
                "T Next", "F5 Refresh", "Y Run All", "* Freeze/Thaw");
        else Collections.addAll(result, "Enter Select", "Space Copy", "S Swap", "Delete Remove", "X Clear", "= Set Source", "A Class Decompile", "Backspace Context", "D Dump", "O Export");
        Collections.addAll(result, "Tab Next", "F2 CLI", "Q Back", "! Next status page",
                "Ctrl+P Views", "E Engine", "F5 Refresh", "D Dump", "O Export");
        Collections.addAll(result, "[ / ] Horizontal", "0 Reset", "l Initialize", "L Load No-Init",
                "M Locals", "Z Breakpoints");
        Collections.addAll(result, "Up/Down Move", "PgUp/PgDn Page", "Home/End Edge",
                horizontal ? "Left/Right Scroll" : "Left/Right Tab",
                "Shift+Tab Previous", "Ctrl+Left/Right Tab");
        return new ArrayList<>(new LinkedHashSet<>(result));
    }
}
