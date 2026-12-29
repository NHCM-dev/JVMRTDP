package nhcm.jvmrtdp.controllerside;

import nhcm.jvmrtdp.api.tools.JvmTools;
import nhcm.jvmrtdp.controllerside.command.ShellCommand;
import java.util.List;

final class DiagnosticCommand extends ShellCommand<TargetSession> {
    DiagnosticCommand() {
        super("tool", "tool [name [key=value ...]]", "List or run a read-only query. Try tool runtime_stats.", "tools");
    }

    @Override public boolean execute(TargetSession session, List<String> args) {
        JvmTools tools = new JvmTools().withRuntime(() -> session.jni().statistics());
        if (args.isEmpty()) ToolCli.list(tools, session.output());
        else session.output().println(ToolCli.query(tools, args.get(0), args.subList(1, args.size())));
        return true;
    }
}
