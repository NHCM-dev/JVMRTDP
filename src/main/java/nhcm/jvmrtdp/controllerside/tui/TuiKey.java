package nhcm.jvmrtdp.controllerside.tui;

final class TuiKey {
    static final int EOF = -1;
    static final int NONE = -2;
    static final int MOUSE = -3;
    static final int UP = 0x110001;
    static final int DOWN = 0x110002;
    static final int LEFT = 0x110003;
    static final int RIGHT = 0x110004;
    static final int SHIFT_TAB = 0x110005;
    static final int CTRL_LEFT = 0x110006;
    static final int CTRL_RIGHT = 0x110007;
    static final int F2 = 0x110012;
    static final int F3 = 0x110013;
    static final int SHIFT_F3 = 0x110113;
    static final int F4 = 0x110014;
    static final int F5 = 0x110015;
    static final int F6 = 0x110016;
    static final int F7 = 0x110017;
    static final int SHIFT_F7 = 0x110117;
    static final int F8 = 0x110018;
    static final int F9 = 0x110019;
    static final int SHIFT_F9 = 0x110119;
    static final int F10 = 0x110020;
    static final int HOME = 0x110030;
    static final int END = 0x110031;
    static final int PAGE_UP = 0x110032;
    static final int PAGE_DOWN = 0x110033;
    static final int CTRL_U = 21;
    static final int CTRL_C = 3;
    static final int CTRL_G = 7;
    static final int CTRL_E = 5;
    static final int CTRL_R = 18;
    static final int CTRL_X = 24;
    static final int ENTER = 13;
    static final int TAB = 9;
    static final int ESCAPE = 27;
    static final int BACKSPACE = 8;
    static final int DELETE = 127;
    static final int CTRL_P = 16;
    static final int CTRL_K = 11;

    static boolean edit(StringBuilder buffer, int key) {
        if (key == CTRL_U) buffer.setLength(0);
        else if (key == BACKSPACE || key == DELETE) {
            if (buffer.length() > 0) buffer.setLength(buffer.offsetByCodePoints(buffer.length(), -1));
        } else if (Character.isValidCodePoint(key) && !Character.isISOControl(key)) {
            buffer.appendCodePoint(key);
        } else return false;
        return true;
    }

    private TuiKey() {}
}
