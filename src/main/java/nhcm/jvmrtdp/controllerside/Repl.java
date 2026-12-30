package nhcm.jvmrtdp.controllerside;

import nhcm.jvmrtdp.command.CommandLine;
import nhcm.jvmrtdp.handles.java.RemoteClass;
import nhcm.jvmrtdp.handles.java.RemoteField;
import nhcm.jvmrtdp.handles.java.RemoteMethod;
import nhcm.jvmrtdp.handles.java.RemoteObject;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** A small expression grammar over the existing session. No source compilation or local shell. */
final class Repl {
    private static final int ACC_BRIDGE = 0x0040;
    private static final String NAME = "[a-zA-Z_][a-zA-Z_0-9]*";
    private static final String RECEIVER = "\\$?" + NAME + "(?:\\.[\\w$]+)*";
    private static final Pattern ASSIGN = Pattern.compile("(var\\s+)?("+RECEIVER+")\\s*=(?!=)\\s*(.*)");
    private static final Pattern CALL = Pattern.compile("("+RECEIVER+")\\.("+NAME+")\\((.*)\\)");
    private static final Pattern NEW = Pattern.compile("new\\s+([\\w.$]+)\\((.*)\\)");
    private static final Pattern FIELD = Pattern.compile("(\\$?" + NAME + ")\\.(" + NAME + ")");
    private static final Pattern QUOTED = Pattern.compile("\"(?:[^\"\\\\]++|\\\\.)*+\"");
    private static final Map<String,String> DEBUG = new LinkedHashMap<>();
    static {
        DEBUG.put("/where", "status");
        DEBUG.put("/frames", "frames");
        DEBUG.put("/locals", "locals");
        DEBUG.put("/break", "break");
        DEBUG.put("/step", "step");
        DEBUG.put("/out", "step-out");
        DEBUG.put("/continue", "continue");
    }

    // Only keep strings from lookups the user has already requested. Typing never calls the JVM.
    private final Map<String,Set<String>> memberNames = new LinkedHashMap<>();

    static List<String> shortcuts() {
        List<String> names = new ArrayList<>(DEBUG.keySet());
        Collections.addAll(names, "var", "/vars", "/methods", "/drop", "/back");
        return names;
    }

    static String expand(String text) {
        if (!text.startsWith("/")) return text;
        if (text.equals("/back")) return "back";
        String[] parts = text.split("\\s+", 2);
        String op = DEBUG.get(parts[0]);
        if (op == null) return text;
        String tail = parts.length == 2 ? " " + parts[1] : "";
        if (tail.isEmpty() && ("step".equals(op) || "step-out".equals(op) || "continue".equals(op))) tail = " 0";
        return "debugger " + op + tail;
    }

    List<String> complete(TargetSession session, String prefix, List<String> commands) {
        String[] words = prefix.replaceFirst("^\\s+", "").split("\\s+", -1);
        String last = prefix.substring(prefix.lastIndexOf(' ') + 1);
        if (words.length > 1 && !"/drop".equals(words[0]) && !"/methods".equals(words[0])
                && !prefix.contains(" = ") && !last.startsWith("$")) return commands;
        Set<String> results = new TreeSet<>(commands);
        String sigil = last.startsWith("$") ? "$" : "";
        for (Map.Entry<String,RemoteObject> variable : session.workspace().objects().entrySet()) {
            String name = sigil + variable.getKey();
            if (name.startsWith(last)) results.add(name);
            if (!last.startsWith(name + ".")) continue;
            Set<String> members = memberNames.get(variable.getValue().className());
            if (members != null) for (String member : members) {
                String candidate = name + "." + member;
                if (candidate.startsWith(last)) results.add(candidate);
            }
        }
        return new ArrayList<>(results);
    }

    private void rememberMembers(String type, List<RemoteMethod> methods) {
        Set<String> names = new TreeSet<>();
        for (RemoteMethod method : methods) {
            if (!java.lang.reflect.Modifier.isPublic(method.modifiers())) continue;
            names.add(method.name() + (method.descriptor().startsWith("()") ? "()" : "("));
        }
        if (memberNames.size() >= 16) memberNames.remove(memberNames.keySet().iterator().next());
        memberNames.put(type, names);
    }

    boolean evaluate(TargetSession session, String line) {
        if (line.equals("/methods") || line.startsWith("/methods ")) {
            String[] terms = line.split("\\s+");
            if (terms.length < 2 || terms.length > 3) throw new IllegalArgumentException("Use /methods name [prefix]");
            RemoteObject object = receiver(session, terms[1]);
            List<RemoteMethod> methods = object.getVirtualMethods();
            rememberMembers(object.className(), methods);
            Set<String> signatures = new TreeSet<>();
            for (RemoteMethod method : methods) {
                if (!java.lang.reflect.Modifier.isPublic(method.modifiers())) continue;
                if (terms.length == 3 && !method.name().startsWith(terms[2])) continue;
                signatures.add(method.name() + "(" + String.join(", ", method.parameterTypeNames())
                        + ") -> " + method.returnTypeName());
            }
            if (signatures.isEmpty()) session.output().println("No matching public methods");
            else signatures.forEach(session.output()::println);
            return true;
        }
        if (line.equals("/vars")) {
            if (session.workspace().objects().isEmpty()) session.output().println("No variables. Try var label = \"orders\"");
            session.workspace().objects().forEach((key, value) -> show(session, key, value));
            return true;
        }
        if (line.equals("/drop") || line.startsWith("/drop ")) {
            String key = line.substring(5).trim();
            if (!key.matches("\\$?" + NAME)) throw new IllegalArgumentException("Use /drop name");
            session.workspace().release(key);
            session.output().println("Released " + key);
            return true;
        }
        String text = line.endsWith(";") ? line.substring(0, line.length() - 1).trim() : line;
        Matcher assign = ASSIGN.matcher(text);
        boolean assigning = assign.matches();
        String name = assigning ? assign.group(2) : null;
        String expr = assigning ? assign.group(3).trim() : text;
        if (assigning && assign.group(1) != null && !name.matches(NAME))
            throw new IllegalArgumentException("Declare a simple variable with var name = value");
        Matcher call = CALL.matcher(expr);
        Matcher constructor = NEW.matcher(expr);
        Matcher read = FIELD.matcher(expr);
        if (!assigning && !call.matches() && !constructor.matches() && !read.matches() && !expr.startsWith("$")
                && !session.workspace().objects().containsKey(expr)) return false;
        if (assigning && Arrays.asList("this", "context", "true", "false", "null").contains(RemoteWorkspace.normalize(name)))
            throw new IllegalArgumentException("Reserved variable name");
        int dot = assigning ? name.lastIndexOf('.') : -1;
        if (dot >= 0) {
            RemoteObject receiver = receiver(session, name.substring(0, dot));
            RemoteField field = receiver.remoteClass().getVirtualField(name.substring(dot + 1));
            try (RemoteArgumentList arg = RemoteArgumentList.resolve(session,
                    Collections.singletonList(argument(expr)))) {
                session.operations().write(field, receiver, arg.only());
                show(session, name, arg.only());
            }
            return true;
        }
        if (call.matches() || constructor.matches() || read.matches()) {
            RemoteObject result;
            if (call.matches()) {
                result = invoke(session, call.group(1), call.group(2), arguments(call.group(3)));
            } else if (constructor.matches()) {
                try (RemoteArgumentList args = RemoteArgumentList.resolve(session, arguments(constructor.group(2)))) {
                    result = session.findClass(constructor.group(1)).construct(args.values());
                }
            } else {
                result = receiver(session, read.group(1)).readField(read.group(2));
            }
            if (name == null || "void".equals(result.className())) {
                try { show(session, null, result); }
                finally { result.close(); }
            } else show(session, name, session.workspace().defineObject(name, result));
        } else if (assigning) {
            String arg = argument(expr);
            try (RemoteArgumentList value = RemoteArgumentList.resolve(session, Collections.singletonList(arg))) {
                // A binding owns a handle independently of its source variable or context.
                RemoteObject owned = arg.startsWith("$") || arg.equals("this")
                        ? session.jni().retain(value.only(), false) : value.transferOnly();
                show(session, name, session.workspace().defineObject(name, owned));
            }
        } else {
            show(session, expr, session.workspace().objectValue(expr));
        }
        return true;
    }

    private static RemoteObject receiver(TargetSession session, String name) {
        return name.equals("this") ? session.context().remoteObject() : session.workspace().objectValue(name);
    }

    private static void show(TargetSession session, String name, RemoteObject value) {
        session.output().println((name == null ? "" : name + " ") + "==> "
                + value.displayValue().replaceAll("[\\p{Cntrl}]", " ") + "  [" + value.className() + "]");
    }

    static List<String> arguments(String body) {
        List<String> args = new ArrayList<>();
        if (body.trim().isEmpty()) return args;
        boolean quote = false;
        int start = 0;
        for (int i = 0; i < body.length(); i++) {
            char ch = body.charAt(i);
            if (ch == '\\' && quote) i++;
            else if (ch == '"') quote = !quote;
            else if (ch == ',' && !quote) {
                args.add(argument(body.substring(start, i).trim()));
                start = i + 1;
            }
        }
        if (quote) throw new IllegalArgumentException("Unclosed string");
        args.add(argument(body.substring(start).trim()));
        return args;
    }

    private static String argument(String value) {
        if (QUOTED.matcher(value).matches())
            return "string:" + CommandLine.parse("literal " + value).arguments().get(0);
        if (value.matches("true|false|null|this")) return value;
        if (value.matches("-?\\d+")) return "int:" + value;
        if (value.matches("-?\\d+[lL]")) return "long:" + value.substring(0, value.length() - 1);
        if (value.matches("-?\\d+\\.\\d+[fF]")) return "float:" + value.substring(0, value.length() - 1);
        if (value.matches("-?\\d+\\.\\d+")) return "double:" + value;
        if (value.matches("\\$?" + NAME)) return value.startsWith("$") ? value : "$" + value;
        throw new IllegalArgumentException("Expected a literal or variable. Use help repl for examples.");
    }

    private RemoteObject invoke(TargetSession s, String receiver, String method, List<String> args) {
        RemoteObject object = receiver.equals("this") ? s.context().remoteObject()
                : s.workspace().objects().get(RemoteWorkspace.normalize(receiver));
        RemoteClass owner = object == null ? s.workspace().classValue(receiver) : object.remoteClass();
        List<RemoteMethod> methods = object == null ? owner.getStaticMethods() : owner.getVirtualMethods();
        if (object != null && !memberNames.containsKey(object.className())) rememberMembers(object.className(), methods);
        try (RemoteArgumentList resolved = RemoteArgumentList.resolve(s, args)) {
            RemoteObject[] values = resolved.values();
            RemoteMethod chosen = null;
            Set<String> signatures = new LinkedHashSet<>();
            // The target enumerates subclasses first. Overrides and compiler bridges
            // with the same parameter list are one callable Java signature.
            Map<List<String>,RemoteMethod> overloads = new LinkedHashMap<>();
            for (RemoteMethod candidate : methods) {
                if (!candidate.name().equals(method)) continue;
                signatures.add(candidate.descriptor());
                List<String> types = candidate.parameterTypeNames();
                if (types.size() != args.size()) continue;
                RemoteMethod previous = overloads.get(types);
                if (previous == null || (previous.declaringClass().equals(candidate.declaringClass())
                        && (previous.modifiers() & ACC_BRIDGE) != 0 && (candidate.modifiers() & ACC_BRIDGE) == 0))
                    overloads.put(types, candidate);
            }
            for (Map.Entry<List<String>,RemoteMethod> entry : overloads.entrySet()) {
                List<String> types = entry.getKey();
                boolean match = true;
                for (int i = 0; i < values.length; i++) {
                    RemoteObject value = values[i];
                    String type = types.get(i);
                    if (value.isNull() ? primitive(type) : !type.equals(value.className())
                            && !boxed(type).equals(value.className())) match = false;
                }
                if (!match) continue;
                if (chosen != null) throw new IllegalArgumentException("Ambiguous overload. Specify a descriptor with invoke or static invoke.");
                chosen = entry.getValue();
            }
            if (chosen == null) throw new IllegalArgumentException("No exact match for " + method
                    + ". Available descriptors " + signatures + ". Use help invoke or help static.");
            return s.operations().invoke(chosen, object, false, values);
        }
    }

    private static boolean primitive(String type) { return !boxed(type).equals(type); }
    private static String boxed(String type) {
        switch (type) {
            case "boolean": return "java.lang.Boolean";
            case "byte": return "java.lang.Byte";
            case "short": return "java.lang.Short";
            case "int": return "java.lang.Integer";
            case "long": return "java.lang.Long";
            case "float": return "java.lang.Float";
            case "double": return "java.lang.Double";
            case "char": return "java.lang.Character";
            default: return type;
        }
    }
}
