package nhcm.jvmrtdp.controllerside.tui;

import nhcm.jvmrtdp.BuildInfo;
import nhcm.jvmrtdp.JVMProcess;
import nhcm.jvmrtdp.JVMRTDP;
import nhcm.jvmrtdp.handles.ServerHandle;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.PrintStream;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

/** Default full-screen process selector. */
public final class ControllerTui {
    private final JVMRTDP controller;
    private final BufferedReader input;
    private final PrintStream output;
    private final PrintStream error;
    private String status = "Enter attaches; C switches to CLI";

    public ControllerTui(JVMRTDP controller, BufferedReader input, PrintStream output, PrintStream error) {
        this.controller = Objects.requireNonNull(controller, "controller");
        this.input = Objects.requireNonNull(input, "input");
        this.output = Objects.requireNonNull(output, "output");
        this.error = Objects.requireNonNull(error, "error");
    }

    /** Returns true when the user requested the controller CLI, false when exiting. */
    public boolean run() {
        while (!Thread.currentThread().isInterrupted()) {
            Selection selection;
            try (TerminalScreen screen = TerminalScreen.open()) {
                selection = selectProcess(screen);
            } catch (IOException | RuntimeException failure) {
                error.println("TUI unavailable; using CLI: " + failure.getMessage());
                return true;
            }
            if (selection.cli) return true;
            if (selection.exit) return false;
            try (ServerHandle handle = selection.handle) {
                boolean back = new TargetSessionCoordinator(input, output, error).run(handle, true);
                if (!back) return false;
                status = "Detached from PID " + handle.process().pid();
            } catch (RuntimeException failure) {
                status = "Attach failed: " + rootMessage(failure);
            }
        }
        return false;
    }

    private Selection selectProcess(TerminalScreen screen) throws IOException {
        SelectorState state = new SelectorState();
        try (TuiTaskRunner tasks = new TuiTaskRunner("jvmrtdp-process-worker")) {
            tasks.setWakeup(screen::wakeup);
            requestProcessRefresh(tasks, state);
            while (true) {
                tasks.poll();
                if (state.attached != null) return Selection.handle(state.attached);

                int width = Math.max(1, screen.width() - 1);
                int height = screen.height();
                boolean columnsVisible = height >= 5;
                boolean statusVisible = height >= 3;
                boolean helpVisible = height >= 7;
                boolean spacious = height >= 12 && width >= 58;
                int headerRows = 1 + (columnsVisible ? 1 : 0) + (spacious ? 1 : 0);
                String activity = tasks.activity();
                String message = state.pidInput != null ? "PID " + state.pidInput.marked() : state.editing ? "/ " + state.query.marked() : activity.isEmpty() ? status : activity;
                int helpRows = helpVisible ? 1 : 0;
                int maximumStatusRows = height >= 10 ? 2 : 1;
                List<String> statusRows = statusVisible
                        ? TuiFooter.statusRows(message, Math.max(1, width - 3), maximumStatusRows, state.editing ? -1 : state.statusPage)
                        : Collections.<String>emptyList();
                int footerRows = statusRows.size() + helpRows + (spacious ? 2 : 0);
                int body = Math.max(0, height - headerRows - footerRows);
                state.selected = clamp(state.selected, 0, Math.max(0, state.processes.size() - 1));
                if (state.selected < state.scroll) state.scroll = state.selected;
                if (state.selected >= state.scroll + body) state.scroll = state.selected - body + 1;
                List<String> lines = new ArrayList<String>();
                String filter = state.query.toString().length() == 0 ? "" : "    / " + state.query;
                lines.add(Studio.header(" JVMRTDP " + BuildInfo.VERSION + "    Local JVMs   " + state.processes.size()
                        + "/" + state.all.size() + filter, state.scanning ? "SCANNING" : "LOCAL", width));
                if (spacious) lines.add(Studio.section("Select a Java application", width));
                if (columnsVisible) {
                    String columns = width < 52 ? "      PID  MAIN / JAR" :
                            String.format("   %8s  %-12s %s", "PID", "UPTIME", "APPLICATION / MAIN / JAR");
                    lines.add(Studio.MUTED + TerminalScreen.pad(columns, width) + TerminalScreen.RESET);
                }
                for (int row = 0; row < body; row++) {
                    int index = state.scroll + row;
                    String text = row == 0 && state.processes.isEmpty() && !tasks.busy()
                            ? (state.scanError != null ? " " + state.scanError : state.all.isEmpty()
                                    ? " No local JVMs listed. R refresh or P enter PID" : " No matches. Esc clear filter") : "";
                    if (index < state.processes.size()) {
                        JVMProcess process = state.processes.get(index);
                        text = width < 52 ? String.format(" %8d  %s", process.pid(), process.displayName())
                                : String.format("   %8d  %-12s %s", process.pid(),
                                        process.startedAt() == null ? "-" : duration(process.uptime()), process.displayName());
                    }
                    boolean focused = index == state.selected && index < state.processes.size();
                    if (focused && width >= 52) text = " › " + text.substring(3);
                    String rendered = TerminalScreen.pad(text, width);
                    lines.add(focused ? TerminalScreen.REVERSE + rendered + TerminalScreen.RESET : rendered);
                }
                if (spacious) {
                    JVMProcess selected = state.processes.isEmpty() ? null : state.processes.get(state.selected);
                    lines.add(Studio.section(selected == null ? "Session" : "PID " + selected.pid(), width));
                    lines.add(Studio.hint(selected == null ? "Press P to enter a known PID"
                            : selected.displayName() + (selected.startedAt() == null ? "" : "    started "
                            + java.time.format.DateTimeFormatter.ofPattern("HH:mm:ss")
                            .withZone(java.time.ZoneId.systemDefault()).format(selected.startedAt())), width));
                }
                for (String statusRow : statusRows) lines.add(Studio.status(statusRow, width));
                if (helpVisible) {
                    String help = state.pidInput != null ? "Enter attach  Esc cancel  Ctrl+U clear" : state.editing ? "Enter apply  Esc cancel  Ctrl+U clear"
                            : "Enter attach  P PID  / filter  R refresh  F2 CLI  Q quit  ! status";
                    lines.add(TerminalScreen.CYAN + TerminalScreen.pad(help, width) + TerminalScreen.RESET);
                }
                screen.draw(lines);
                if (tasks.busy() && !state.scanning) {
                    if (!tasks.awaitCompletion(160L)) return Selection.exit();
                    continue;
                }
                int key = screen.readKey(tasks.busy() ? 160L : 600L);
                if (key == TuiKey.NONE) continue;
                if (key == TuiKey.EOF) return Selection.exit();
                if (state.pidInput != null) {
                    if (key == TuiKey.ESCAPE) state.pidInput = null;
                    else if (key == TuiKey.ENTER) {
                        String input = state.pidInput.toString();
                        state.pidInput = null;
                        try {
                            long pid = Long.parseLong(input);
                            if (pid <= 0) throw new NumberFormatException();
                            attach(tasks, state, controller.injector().attachTarget(pid));
                        } catch (NumberFormatException invalid) {
                            status = "Enter a positive PID";
                        } catch (RuntimeException invalid) {
                            status = invalid.getMessage();
                        }
                    } else if ((key >= '0' && key <= '9' && state.pidInput.toString().length() < 19)
                            || key == TuiKey.BACKSPACE || key == TuiKey.DELETE || key == TuiKey.CTRL_U
                            || key == TuiKey.LEFT || key == TuiKey.RIGHT || key == TuiKey.HOME || key == TuiKey.END) {
                        state.pidInput.edit(key);
                    }
                    continue;
                }
                if (state.editing) {
                    if (key == TuiKey.ESCAPE) {
                        state.query.set(state.previous);
                        state.filter();
                        state.editing = false;
                    } else if (key == TuiKey.ENTER) state.editing = false;
                    else { state.query.edit(key); state.filter(); }
                    continue;
                }
                if (key == '/' && (!tasks.busy() || state.scanning)) {
                    state.previous = state.query.toString();
                    state.editing = true;
                } else if (key == TuiKey.ESCAPE) {
                    state.query.set("");
                    state.filter();
                } else if (key == '!') state.statusPage++;
                else if (key == TuiKey.HOME) state.selected = 0;
                else if (key == TuiKey.END) state.selected = state.processes.size() - 1;
                else if (key == TuiKey.PAGE_UP) state.selected -= body;
                else if (key == TuiKey.PAGE_DOWN) state.selected += body;
                else if (key == TuiKey.UP) state.selected--;
                else if (key == TuiKey.DOWN) state.selected++;
                else if (key == TuiKey.ENTER && !state.processes.isEmpty() && !tasks.busy()) {
                    attach(tasks, state, state.processes.get(state.selected));
                } else if ((key == 'p' || key == 'P') && !tasks.busy()) {
                    state.pidInput = new LineBuffer("");
                } else if ((key == 'r' || key == 'R' || key == TuiKey.F5) && !tasks.busy()) {
                    requestProcessRefresh(tasks, state);
                } else if ((key == 'c' || key == 'C' || key == TuiKey.F2) && (!tasks.busy() || state.scanning)) {
                    return Selection.cli();
                } else if ((key == 'q' || key == 'Q' || key == TuiKey.F10) && (!tasks.busy() || state.scanning)) {
                    return Selection.exit();
                }
            }
        }
    }

    private void attach(TuiTaskRunner tasks, SelectorState state, JVMProcess process) {
        status = "Attaching to PID " + process.pid() + " ...";
        tasks.submit(status, process::inject, handle -> state.attached = handle,
                failure -> status = "Attach failed: " + failure.getMessage());
    }

    private void requestProcessRefresh(TuiTaskRunner tasks, SelectorState state) {
        state.scanning = true;
        status = "Scanning JVM processes ...";
        tasks.submit("Scanning JVM processes ...", controller::getProcesses,
                processes -> {
                    state.scanning = false;
                    state.scanError = null;
                    state.all = processes;
                    state.filter();
                    status = processes.isEmpty() ? "Check JDK, user and OS (Windows and WSL are separate)" : "Ready";
                },
                failure -> {
                    state.scanning = false;
                    state.scanError = "Process scan failed: " + failure.getMessage();
                    status = state.scanError;
                });
    }

    private static String duration(Duration value) {
        long seconds = Math.max(0, value.getSeconds());
        long hours = seconds / 3600;
        return String.format("%02d:%02d:%02d", hours, seconds / 60 % 60, seconds % 60);
    }

    private static int clamp(int value, int min, int max) { return Math.max(min, Math.min(max, value)); }

    private static String rootMessage(Throwable failure) {
        Throwable current = failure;
        while (current.getCause() != null) current = current.getCause();
        return current.getMessage() == null ? current.toString() : current.getMessage();
    }

    private static final class Selection {
        private final ServerHandle handle;
        private final boolean cli;
        private final boolean exit;
        private Selection(ServerHandle handle, boolean cli, boolean exit) {
            this.handle = handle; this.cli = cli; this.exit = exit;
        }
        private static Selection handle(ServerHandle value) { return new Selection(value, false, false); }
        private static Selection cli() { return new Selection(null, true, false); }
        private static Selection exit() { return new Selection(null, false, true); }
    }

    private static final class SelectorState {
        private List<JVMProcess> all = Collections.emptyList();
        private final List<JVMProcess> processes = new ArrayList<>();
        private final LineBuffer query = new LineBuffer("");
        private String previous = "";
        private LineBuffer pidInput;
        private String scanError;
        private boolean scanning;
        private boolean editing;
        private int statusPage;

        private void filter() {
            long pid = selected < processes.size() && selected >= 0 ? processes.get(selected).pid() : -1;
            processes.clear();
            selected = scroll = statusPage = 0;
            String term = query.toString().toLowerCase(Locale.ROOT);
            for (JVMProcess process : all) {
                String name = process.pid() + " " + process.displayName() + " "
                        + process.executableName() + " " + process.windowTitle();
                if (!name.toLowerCase(Locale.ROOT).contains(term)) continue;
                if (process.pid() == pid) selected = processes.size();
                processes.add(process);
            }
        }
        private int selected;
        private int scroll;
        private ServerHandle attached;
    }
}
