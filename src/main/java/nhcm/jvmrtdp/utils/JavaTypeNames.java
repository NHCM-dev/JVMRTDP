package nhcm.jvmrtdp.utils;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Converts JVM descriptors into source-like Java type names. */
public class JavaTypeNames {
    private JavaTypeNames() {
    }

    public static String of(Class<?> type) {
        if (type.isArray()) return of(type.getComponentType()) + "[]";
        return type.getName();
    }

    public static String fromDescriptor(String descriptor) {
        ParseResult result = parse(descriptor, 0);
        if (result.next != descriptor.length()) {
            throw new IllegalArgumentException("Invalid JVM type descriptor: " + descriptor);
        }
        return result.type;
    }

    public static List<String> parameterTypes(String methodDescriptor) {
        List<String> result = new ArrayList<String>();
        parseMethod(methodDescriptor, result);
        return Collections.unmodifiableList(result);
    }

    public static String returnType(String methodDescriptor) {
        return parseMethod(methodDescriptor, null);
    }

    private static String parseMethod(String methodDescriptor, List<String> parameters) {
        requireMethod(methodDescriptor);
        int offset = 1;
        while (offset < methodDescriptor.length() && methodDescriptor.charAt(offset) != ')') {
            ParseResult parameter = parse(methodDescriptor, offset);
            if ("void".equals(parameter.type)) throw new IllegalArgumentException("Invalid void parameter");
            if (parameters != null) parameters.add(parameter.type);
            offset = parameter.next;
        }
        ParseResult result = parse(methodDescriptor, offset + 1);
        if (result.next != methodDescriptor.length()) throw new IllegalArgumentException("Invalid return type");
        return result.type;
    }

    private static void requireMethod(String descriptor) {
        if (descriptor == null || descriptor.length() < 3 || descriptor.charAt(0) != '('
                || descriptor.indexOf(')') < 1) {
            throw new IllegalArgumentException("Invalid JVM method descriptor: " + descriptor);
        }
    }

    private static ParseResult parse(String descriptor, int offset) {
        if (descriptor == null || offset < 0 || offset >= descriptor.length()) {
            throw new IllegalArgumentException("Invalid JVM type descriptor: " + descriptor);
        }
        int arrays = 0;
        while (offset < descriptor.length() && descriptor.charAt(offset) == '[') {
            arrays++;
            offset++;
        }
        if (offset >= descriptor.length()) throw new IllegalArgumentException("Invalid JVM descriptor: " + descriptor);
        char kind = descriptor.charAt(offset++);
        if (arrays > 255 || (arrays > 0 && kind == 'V')) throw new IllegalArgumentException("Invalid array type");
        String type;
        switch (kind) {
        case 'V': type = "void"; break;
        case 'Z': type = "boolean"; break;
        case 'B': type = "byte"; break;
        case 'C': type = "char"; break;
        case 'S': type = "short"; break;
        case 'I': type = "int"; break;
        case 'J': type = "long"; break;
        case 'F': type = "float"; break;
        case 'D': type = "double"; break;
        case 'L':
            int end = descriptor.indexOf(';', offset);
            if (end <= offset) throw new IllegalArgumentException("Invalid JVM descriptor: " + descriptor);
            String name = descriptor.substring(offset, end);
            if (name.contains(".") || name.contains("[") || name.contains("//")
                    || name.startsWith("/") || name.endsWith("/")) {
                throw new IllegalArgumentException("Invalid class name in descriptor");
            }
            type = name.replace('/', '.');
            offset = end + 1;
            break;
        default:
            throw new IllegalArgumentException("Invalid JVM descriptor: " + descriptor);
        }
        StringBuilder name = new StringBuilder(type);
        for (int index = 0; index < arrays; index++) name.append("[]");
        return new ParseResult(name.toString(), offset);
    }

    private static class ParseResult {
        private final String type;
        private final int next;

        private ParseResult(String type, int next) {
            this.type = type;
            this.next = next;
        }
    }
}
