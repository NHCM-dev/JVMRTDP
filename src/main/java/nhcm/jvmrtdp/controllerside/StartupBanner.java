package nhcm.jvmrtdp.controllerside;

import nhcm.jvmrtdp.BuildInfo;

import java.io.PrintStream;
import java.util.Objects;

/** Renders the controller banner without introducing terminal-specific dependencies. */
public class StartupBanner {
    private StartupBanner() {
    }

    public static void printTo(PrintStream output) {
        Objects.requireNonNull(output, "output");
        output.println(BuildInfo.displayVersion() + "    ps  /  attach <pid>  /  tui  /  tools  /  help");
    }
}
