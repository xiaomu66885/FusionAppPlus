import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.*;

import java.io.ByteArrayOutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

/**
 * 从运行库 jar 中移除旧版 AppUpdater（远程更新/公告检查）：
 * 1. 删除全部 com/android/aluaide/AppUpdater*.class；
 * 2. 清理其他类（MainActivity）里对 AppUpdater 的静态调用，按参数槽位补 POP，
 *    并移除调用前压栈的字符串常量（旧更新地址 cloud.166855.xyz/fa.json），
 *    避免运行库中残留旧地址与 NoClassDefFoundError。
 */
public class PatchRemoveAppUpdater {
    static final String TARGET = "com/android/aluaide/AppUpdater";

    public static void main(String[] args) throws Exception {
        Path jar = Paths.get(args[0]);
        LinkedHashMap<String, byte[]> entries = new LinkedHashMap<>();
        try (ZipInputStream zis = new ZipInputStream(Files.newInputStream(jar))) {
            ZipEntry e;
            while ((e = zis.getNextEntry()) != null) {
                ByteArrayOutputStream bos = new ByteArrayOutputStream();
                zis.transferTo(bos);
                entries.put(e.getName(), bos.toByteArray());
            }
        }
        int removed = 0;
        for (String name : new ArrayList<>(entries.keySet())) {
            if (name.startsWith(TARGET) && name.endsWith(".class")) {
                entries.remove(name);
                removed++;
            }
        }
        int patched = 0;
        int calls = 0;
        for (Map.Entry<String, byte[]> en : entries.entrySet()) {
            if (!en.getKey().endsWith(".class")) continue;
            Object[] result = patch(en.getValue());
            if (result != null) {
                en.setValue((byte[]) result[0]);
                patched++;
                calls += (Integer) result[1];
            }
        }
        if (calls == 0) {
            throw new IllegalStateException("未找到 AppUpdater 调用点，可能已经打过补丁");
        }
        try (ZipOutputStream zos = new ZipOutputStream(Files.newOutputStream(jar))) {
            for (Map.Entry<String, byte[]> en : entries.entrySet()) {
                ZipEntry ze = new ZipEntry(en.getKey());
                zos.putNextEntry(ze);
                zos.write(en.getValue());
                zos.closeEntry();
            }
        }
        System.out.println("removed classes=" + removed + ", patched classes=" + patched + ", cleared calls=" + calls);
    }

    /** 返回 {byte[] 新字节码, Integer 清除的调用数}，无引用返回 null。 */
    static Object[] patch(byte[] bytes) {
        ClassNode cn = new ClassNode();
        new ClassReader(bytes).accept(cn, 0);
        int calls = 0;
        for (MethodNode mn : cn.methods) {
            InsnList list = mn.instructions;
            for (AbstractInsnNode insn = list.getFirst(); insn != null; ) {
                AbstractInsnNode next = insn.getNext();
                if (insn instanceof MethodInsnNode) {
                    MethodInsnNode m = (MethodInsnNode) insn;
                    if (m.owner.startsWith(TARGET)) {
                        if (m.getOpcode() != Opcodes.INVOKESTATIC) {
                            throw new IllegalStateException("不支持的 AppUpdater 调用方式: " + m.name + m.desc);
                        }
                        int pops = slots(m.desc);
                        AbstractInsnNode prev = m.getPrevious();
                        if (pops > 0 && prev instanceof LdcInsnNode
                                && ((LdcInsnNode) prev).cst instanceof String) {
                            list.remove(prev);
                            pops--;
                        }
                        for (int i = 0; i < pops; i++) {
                            list.insertBefore(m, new InsnNode(Opcodes.POP));
                        }
                        list.remove(m);
                        calls++;
                    }
                }
                insn = next;
            }
        }
        if (calls == 0) return null;
        ClassWriter cw = new ClassWriter(ClassWriter.COMPUTE_MAXS);
        cn.accept(cw);
        return new Object[]{cw.toByteArray(), calls};
    }

    static int slots(String desc) {
        int n = 0;
        for (Type t : Type.getArgumentTypes(desc)) {
            n += (t.getSize() == 2) ? 2 : 1;
        }
        return n;
    }
}
