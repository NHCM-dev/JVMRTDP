package nhcm.jvmrtdp.controllerside;

import nhcm.jvmrtdp.JVMRTDP;
import nhcm.jvmrtdp.controllerside.command.ShellCommand;
import nhcm.jvmrtdp.controllerside.command.ShellCommandRegistry;
import org.junit.jupiter.api.Test;
import java.io.*;
import java.lang.reflect.Field;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

class ShellTest {
    @Test void parsesQuotedValuesWithoutTreatingCommasAsSeparators() {
        assertEquals(Arrays.asList("string:a, \"b\"", "string:", "$label", "$n",
                "int:-3", "long:20", "float:1.5", "double:-0.2", "null", "false"),
                Repl.arguments("\"a, \\\"b\\\"\", \"\", label, $n, -3, 20L, 1.5f, -0.2, null, false"));
        assertTrue(Repl.arguments("  ").isEmpty());
        for (String input : Arrays.asList("\"unfinished", "a,", ",b", "a,,b", "f(3)", "1+2"))
            assertThrows(IllegalArgumentException.class, () -> Repl.arguments(input), input);
    }

    @Test void shortcutsPreserveDescriptorsAndExistingCommands() {
        assertEquals("debugger step 0", Repl.expand("/step"));
        assertEquals("debugger step-out 2", Repl.expand("/out 2"));
        assertEquals("debugger continue all", Repl.expand("/continue all"));
        assertEquals("debugger break demo.A main ([Ljava/lang/String;)V 0",
                Repl.expand("/break demo.A main ([Ljava/lang/String;)V 0"));
        assertEquals("back", Repl.expand("/back"));
        assertEquals("echo /step", Repl.expand("echo /step"));
        assertEquals("help /where", CommandGuide.normalize(" /help /where  "));
        assertEquals("help debugger step", CommandGuide.normalize("debugger step --help"));
        assertEquals("echo \"--help\"", CommandGuide.normalize("echo \"--help\""));
    }

    @Test void historyIsBoundedPrivateAndDeduplicated() {
        List<String> history = new ArrayList<>();
        for (int i = 0; i < 205; ++i) ShellInput.remember(history, "entry " + i);
        ShellInput.remember(history, "entry 204");
        ShellInput.remember(history, " ");
        ShellInput.remember(history, " private command");
        assertEquals(200, history.size());
        assertEquals("entry 5", history.get(0));
        assertEquals("entry 204", history.get(199));
    }

    @Test void everyCommandAndShortcutHasAnExampleAndResultInThePackagedGuide() throws Exception {
        InputStream input = new ByteArrayInputStream(new byte[0]);
        for (Object shell : Arrays.asList(new InteractiveCli(input, System.out, System.err),
                new ControllerShell(new JVMRTDP(), input, System.out, System.err))) {
            Field field = shell.getClass().getDeclaredField("commands");
            field.setAccessible(true);
            ShellCommandRegistry<?> registry = (ShellCommandRegistry<?>) field.get(shell);
            for (ShellCommand<?> command : registry.commands()) {
                assertTrue(CommandGuide.documented(command.name()), command.name());
                ByteArrayOutputStream bytes = new ByteArrayOutputStream();
                CommandGuide.show(new PrintStream(bytes), command);
                assertCard(bytes.toString(), command.name());
                for (String alias : command.aliases()) assertSame(command, registry.find(alias));
            }
        }
        for (String name : Repl.shortcuts()) {
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            assertTrue(CommandGuide.special(new PrintStream(bytes), name), name);
            assertCard(bytes.toString(), name);
        }
    }

    @Test void actionCompletionMatchesHelpIncludingAliases() {
        InteractiveCli cli = new InteractiveCli(System.in, System.out, System.err);
        assertEquals(Arrays.asList("step", "step-out"), cli.completions("dbg ste"));
        assertEquals(cli.completions("debugger "), cli.completions("/help dbg "));
        assertTrue(cli.completions("help ").containsAll(Arrays.asList("syntax", "repl", "/step")));
        assertTrue(cli.completions("history c").contains("clear"));
        assertTrue(cli.completions("echo b").isEmpty());
        for (String action : cli.completions("debugger ")) {
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            assertTrue(CommandGuide.detail(new PrintStream(bytes), "debugger", action));
            assertCard(bytes.toString(), action);
        }
    }

    @Test void launcherHelpRequiresNoModelOrFile() {
        for (String name : Arrays.asList("ps", "attach", "tool", "tools", "mcp", "ask", "check",
                "--tui", "--cli", "--version", "--help", "list", "inject")) {
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            assertTrue(CommandGuide.launcherHelp(new String[]{name, "--help"}, new PrintStream(bytes)), name);
            assertCard(bytes.toString(), name);
        }
        assertFalse(CommandGuide.launcherHelp(new String[]{"ask", "help"}, System.out));
    }

    private static void assertCard(String text, String topic) {
        for (String label : Arrays.asList("When", "Try", "Result"))
            assertTrue(text.matches("(?s).*" + label + " +\\S.*"), topic + " missing " + label);
    }
}
