package nhcm.jvmrtdp.controllerside;

import nhcm.jvmrtdp.controllerside.command.ShellCommand;
import nhcm.jvmrtdp.controllerside.command.ShellCommandRegistry;
import java.util.*;

final class TargetHelp extends ShellCommand<TargetSession> {
    private final ShellCommandRegistry<TargetSession> commands;

    TargetHelp(ShellCommandRegistry<TargetSession> commands) {
        super("help", "help [command [action]|syntax]", "Lists commands and context-language examples.", "?");
        this.commands = commands;
    }

    @Override
    public boolean execute(TargetSession session, List<String> arguments) {
        if (arguments.size() == 2) {
            ShellCommand<TargetSession> command = commands.find(arguments.get(0));
            if (command != null && CommandGuide.detail(session.output(), command.name(), arguments.get(1))) return true;
            session.error().println("Unknown help topic. Try help " + arguments.get(0));
            return true;
        }
        if (arguments.size() > 2) return usageError(session);
        if (arguments.size() == 1 && "syntax".equalsIgnoreCase(arguments.get(0))) {
            session.output().println("Context navigation:");
            session.output().println("  context class java.lang.System");
            session.output().println("  context static field app.State INSTANCE -> field users -> value --deep");
            session.output().println("  context back | context save home | context use home");
            session.output().println("  stack | stack pop | stack peek 2 | stack swap | stack pick 3");
            session.output().println("  context as app.Parent | field app.Parent::value | invoke app.Parent::run ()V");
            session.output().println("Invocation and mutation:");
            session.output().println("  read name | read Parent::name | read static app.Config VALUE   # context unchanged");
            session.output().println("  set name string:newName | set Parent::count int:7               # current object");
            session.output().println("  invoke methodName (I)Ljava/lang/String; int:7");
            session.output().println("  static invoke app.Tools run ()V");
            session.output().println("  construct app.Model (Ljava/lang/String;)V string:name");
            session.output().println("  invoke accept (Lapp/Model;)V {new app.Model ()V}");
            session.output().println("  set service {static app.Services create ()Lapp/Service;}");
            session.output().println("  resolve {context -> field service -> invoke status ()Ljava/lang/String;}");
            session.output().println("  set field name string:newName | set index 2 int:9");
            session.output().println("Search (glob '*' matches any text; '?' matches one character):");
            session.output().println("  find package java.* --limit 100");
            session.output().println("  find class *Service --package com.example.** --extends *Base --implements *Api");
            session.output().println("  find interface *Listener | find extends java.util.Abstract* *Map*");
            session.output().println("  find field *cache* --class com.example.* --type java.util.Map --static");
            session.output().println("  find method get* --class com.example.* --returns byte[] --params \"java.lang.String,*\"");
            session.output().println("  find unloaded class com.example.* | find unloaded method run --class com.example.*");
            session.output().println("  class fields virtual *name* | context list methods get*");
            session.output().println("Packages and class files:");
            session.output().println("  package                 # root packages plus classes in the default package");
            session.output().println("  package com.example     # immediate children only");
            session.output().println("  dumpclass com.example.Type build/dump/Type.class");
            session.output().println("  dump package com.example build/dump --recursive --match *Service --limit 500");
            session.output().println("Literals: null, true, int:1, class:app.Type, enum:app.Mode:FAST, $variable, this");
            session.output().println("{new ...}, {invoke ...}, {static ...} and {... -> ...} are nestable value expressions.");
            session.output().println("Top-level unquoted -> is temporary: current context, stack and bookmarks are restored afterward.");
            return true;
        }
        if (arguments.size() == 1) {
            if (CommandGuide.special(session.output(), arguments.get(0))) return true;
            ShellCommand<TargetSession> command = commands.find(arguments.get(0));
            if (command == null) session.error().println("Unknown target command: " + arguments.get(0));
            else CommandGuide.show(session.output(), command);
            return true;
        }
        Map<String, List<String>> groups = new LinkedHashMap<>();
        for (ShellCommand<TargetSession> command : commands.commands()) {
            groups.computeIfAbsent(group(command.name()), key -> new ArrayList<>()).add(command.name());
        }
        groups.forEach((label, names) -> session.output().printf("%-12s %s%n", label, String.join("  ", names)));
        session.output().println("Shell        clear  history  /vars  /methods  /drop  /where  /frames  /locals  /step  /out  /continue  /break");
        session.output().println("Expressions  var name = \"orders\"   name.length()   help repl");
        session.output().println("Use help <command> for arguments or help syntax for examples.");
        return true;
    }

    private boolean usageError(TargetSession session) {
        session.error().println("Usage: " + usage());
        return true;
    }

    private static String group(String name) {
        switch (name) {
            case "find": case "class": case "package": case "decompile": case "bytecode": return "Explore";
            case "stack": case "context": case "references": case "value": case "field":
            case "read": case "resolve": case "array": return "Inspect";
            case "invoke": case "static": case "construct": case "set": case "code": return "Modify";
            case "strings": case "debug": case "debugger": case "jvmti": case "native": return "Debug";
            case "export": case "script": case "batch": case "dumpclass": return "Files";
            case "stats": case "info": case "tool": case "ping": return "Diagnostics";
            default: return "Session";
        }
    }
}
