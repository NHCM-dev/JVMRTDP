package nhcm.jvmrtdp.remoteside;

import nhcm.jvmrtdp.api.jvmti.JvmtiClassFileEvent;
import nhcm.jvmrtdp.controllerside.analysis.JvmClassFileParser;
import org.junit.jupiter.api.Test;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.LdcInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

class StringLdcProbeTransformerTest {
    @Test void instrumentsOnlyMatchingStringConstantsAndDoesNotDuplicate() {
        StringLdcProbeTransformer transformer = new StringLdcProbeTransformer();
        transformer.configure(new String[] { "*license accepted*" }, new boolean[] { false });

        byte[] transformed = transformer.transform(new JvmtiClassFileEvent(null,
                "example.Target", null, fixtureClass()));
        assertNotNull(transformed);
        assertEquals(1, probeCount(transformed));
        assertEquals(Arrays.asList(Integer.valueOf(0)), probeBcis(transformed));

        byte[] repeated = transformer.transform(new JvmtiClassFileEvent(null,
                "example.Target", null, transformed));
        assertNotNull(repeated);
        assertEquals(1, probeCount(repeated));
    }

    @Test void preservesOriginalBciAcrossOtherLdcKindsAndLdcWide() {
        StringLdcProbeTransformer transformer = new StringLdcProbeTransformer();
        transformer.configure(new String[] { "target" }, new boolean[] { true });

        byte[] mixed = transformer.transformBytes(mixedConstantFixture());
        assertNotNull(mixed);
        assertEquals(Arrays.asList(Integer.valueOf(4)), probeBcis(mixed));

        byte[] wideFixture = wideStringFixture();
        assertEquals(19, new JvmClassFileParser().parse(wideFixture)
                .method("text", "()Ljava/lang/String;").instructions().get(0).opcode());
        byte[] wide = transformer.transformBytes(wideFixture);
        assertNotNull(wide);
        assertEquals(Arrays.asList(Integer.valueOf(0)), probeBcis(wide));
    }

    @Test void removesInstalledProbesWhenLdcObservationIsDisabled() {
        StringLdcProbeTransformer transformer = new StringLdcProbeTransformer();
        transformer.configure(new String[] { "*Accepted*" }, new boolean[] { true });
        byte[] transformed = transformer.transformBytes(fixtureClass());
        assertNotNull(transformed);
        assertEquals(1, probeCount(transformed));

        transformer.configure(new String[0], new boolean[0]);
        byte[] restored = transformer.transformBytes(transformed);
        assertNotNull(restored);
        assertEquals(0, probeCount(restored));
        assertEquals(2, stringConstantCount(restored));
    }

    @Test void ignoresAgentInfrastructureAndNonMatchingClasses() {
        StringLdcProbeTransformer transformer = new StringLdcProbeTransformer();
        transformer.configure(new String[] { "missing" }, new boolean[] { true });
        assertNull(transformer.transform(new JvmtiClassFileEvent(null,
                "example.Target", null, fixtureClass())));
        transformer.configure(new String[] { "*" }, new boolean[] { true });
        assertNull(transformer.transform(new JvmtiClassFileEvent(null,
                "nhcm.jvmrtdp.Internal", null, fixtureClass())));
    }

    @Test void prefiltersRawJvmtiConstantPoolWithoutRetransformingUnrelatedClasses()
            throws IOException {
        StringLdcProbeTransformer transformer = new StringLdcProbeTransformer();
        transformer.configure(new String[] { "*accepted*" }, new boolean[] { false });
        assertEquals(true, transformer.mayMatchConstantPool(
                constantPool("License Accepted")));
        assertEquals(false, transformer.mayMatchConstantPool(constantPool("unrelated")));
    }

    @Test void locatesMatchingLdcInCurrentJvmtiMethodBytecodes() throws IOException {
        StringLdcProbeTransformer transformer = new StringLdcProbeTransformer();
        transformer.configure(new String[] { "WCNM" }, new boolean[] { true });

        List<StringLdcProbeTransformer.Site> sites = transformer.matchingSites(
                "main", "([Ljava/lang/String;)V",
                new byte[] { (byte) Opcodes.GETSTATIC, 0, 7,
                        (byte) Opcodes.LDC, 2,
                        (byte) Opcodes.INVOKEVIRTUAL, 0, 13,
                        (byte) Opcodes.RETURN },
                constantPool("WCNM"));

        assertEquals(1, sites.size());
        assertEquals(3, sites.get(0).bci());
        assertEquals("WCNM", sites.get(0).literal());
    }

    private static byte[] fixtureClass() {
        ClassWriter writer = new ClassWriter(0);
        writer.visit(Opcodes.V1_8, Opcodes.ACC_PUBLIC, "example/Target", null,
                "java/lang/Object", null);
        org.objectweb.asm.MethodVisitor method = writer.visitMethod(
                Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC, "text", "()Ljava/lang/String;",
                null, null);
        method.visitCode();
        method.visitLdcInsn("License Accepted");
        method.visitInsn(Opcodes.POP);
        method.visitLdcInsn("other");
        method.visitInsn(Opcodes.ARETURN);
        method.visitMaxs(1, 0);
        method.visitEnd();
        writer.visitEnd();
        return writer.toByteArray();
    }

    private static byte[] mixedConstantFixture() {
        ClassWriter writer = new ClassWriter(0);
        writer.visit(Opcodes.V1_8, Opcodes.ACC_PUBLIC, "example/Mixed", null,
                "java/lang/Object", null);
        org.objectweb.asm.MethodVisitor method = writer.visitMethod(
                Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC, "text", "()Ljava/lang/String;",
                null, null);
        method.visitCode();
        method.visitLdcInsn(Long.valueOf(7L));
        method.visitInsn(Opcodes.POP2);
        method.visitLdcInsn("target");
        method.visitInsn(Opcodes.ARETURN);
        method.visitMaxs(2, 0);
        method.visitEnd();
        writer.visitEnd();
        return writer.toByteArray();
    }

    private static byte[] wideStringFixture() {
        ClassWriter writer = new ClassWriter(0);
        writer.visit(Opcodes.V1_8, Opcodes.ACC_PUBLIC, "example/Wide", null,
                "java/lang/Object", null);
        for (int index = 0; index < 300; index++) writer.newConst("padding-" + index);
        org.objectweb.asm.MethodVisitor method = writer.visitMethod(
                Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC, "text", "()Ljava/lang/String;",
                null, null);
        method.visitCode();
        method.visitLdcInsn("target");
        method.visitInsn(Opcodes.ARETURN);
        method.visitMaxs(1, 0);
        method.visitEnd();
        writer.visitEnd();
        return writer.toByteArray();
    }

    private static byte[] constantPool(String value) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        DataOutputStream output = new DataOutputStream(bytes);
        output.writeByte(1); // #1 CONSTANT_Utf8
        output.writeUTF(value);
        output.writeByte(8); // #2 CONSTANT_String -> #1
        output.writeShort(1);
        output.close();
        return bytes.toByteArray();
    }

    private static int probeCount(byte[] bytes) {
        ClassNode type = read(bytes);
        int count = 0;
        for (MethodNode method : type.methods) {
            for (AbstractInsnNode instruction = method.instructions.getFirst();
                    instruction != null; instruction = instruction.getNext()) {
                if (!(instruction instanceof MethodInsnNode)) continue;
                MethodInsnNode call = (MethodInsnNode) instruction;
                if (StringLdcProbeTransformer.BRIDGE_INTERNAL.equals(call.owner)
                        && StringLdcProbeTransformer.BRIDGE_METHOD.equals(call.name)) count++;
            }
        }
        return count;
    }

    private static int stringConstantCount(byte[] bytes) {
        ClassNode type = read(bytes);
        int count = 0;
        for (MethodNode method : type.methods) {
            for (AbstractInsnNode instruction = method.instructions.getFirst();
                    instruction != null; instruction = instruction.getNext()) {
                if (instruction instanceof LdcInsnNode
                        && ((LdcInsnNode) instruction).cst instanceof String) count++;
            }
        }
        return count;
    }

    private static List<Integer> probeBcis(byte[] bytes) {
        ClassNode type = read(bytes);
        List<Integer> result = new ArrayList<Integer>();
        for (MethodNode method : type.methods) {
            for (AbstractInsnNode instruction = method.instructions.getFirst();
                    instruction != null; instruction = instruction.getNext()) {
                if (!(instruction instanceof MethodInsnNode)) continue;
                MethodInsnNode call = (MethodInsnNode) instruction;
                if (!StringLdcProbeTransformer.BRIDGE_INTERNAL.equals(call.owner)
                        || !StringLdcProbeTransformer.BRIDGE_METHOD.equals(call.name)) continue;
                AbstractInsnNode site = instruction.getPrevious();
                while (site != null && site.getOpcode() < 0) site = site.getPrevious();
                assertEquals(Opcodes.SIPUSH, site.getOpcode());
                result.add(Integer.valueOf(((org.objectweb.asm.tree.IntInsnNode) site).operand
                        & 0xffff));
            }
        }
        return result;
    }

    private static ClassNode read(byte[] bytes) {
        ClassNode type = new ClassNode();
        new ClassReader(bytes).accept(type, 0);
        return type;
    }
}
