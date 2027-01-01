import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.*;

import java.io.ByteArrayOutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

/**
 * 从模板 jar 中移除运行时调试器（DebugConsole）：
 * 1. FusionActivity.onCreate 不再调用 DebugConsole.attach(h)；
 * 2. h.sendError / h.sendMessage 与 CrashHandler.handleException 不再向调试器上报；
 * 3. 删除全部 com/android/aluaide/core/DebugConsole*.class。
 *
 * 模板 APK 是打包器生成应用 APK 的底包，而编辑器自身不运行模板 FusionActivity，
 * 因此调试器不应进入打包产物。
 */
public class PatchTemplateClean {
    static final String OWNER = "com/android/aluaide/core/FusionActivity";
    static final String H = "com/android/aluaide/core/h";
    static final String CRASH = "com/androlua/CrashHandler";
    static final String DEBUG = "com/android/aluaide/core/DebugConsole";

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
        // 1) 清掉挂载和日志调用
        entries.put(OWNER + ".class", patchCalls(entries.get(OWNER + ".class"), new Call[]{
                new Call(DEBUG, "attach", "(Lcom/android/aluaide/core/h;)V", 1),
        }));
        entries.put(H + ".class", patchCalls(entries.get(H + ".class"), new Call[]{
                new Call(DEBUG, "logError", "(Ljava/lang/Throwable;)V", 1),
                new Call(DEBUG, "log", "(Lcom/android/aluaide/core/h;Ljava/lang/String;)V", 2),
        }));
        byte[] crash = entries.get(CRASH + ".class");
        if (crash != null) {
            entries.put(CRASH + ".class", patchCalls(crash, new Call[]{
                    new Call(DEBUG, "logError", "(Ljava/lang/Throwable;)V", 1),
            }));
        }
        // 2) 删除调试器相关类
        int removed = 0;
        for (Map.Entry<String, byte[]> en : new LinkedHashMap<>(entries).entrySet()) {
            String name = en.getKey();
            if (name.startsWith(DEBUG) && name.endsWith(".class")) {
                entries.remove(name);
                removed++;
            }
        }
        // 3) 校验没有残留引用
        for (Map.Entry<String, byte[]> en : entries.entrySet()) {
            if (en.getKey().endsWith(".class") && contains(en.getValue(), DEBUG)) {
                throw new IllegalStateException("residual DebugConsole reference in " + en.getKey());
            }
        }
        try (ZipOutputStream zos = new ZipOutputStream(Files.newOutputStream(jar))) {
            for (Map.Entry<String, byte[]> en : entries.entrySet()) {
                ZipEntry ze = new ZipEntry(en.getKey());
                zos.putNextEntry(ze);
                zos.write(en.getValue());
                zos.closeEntry();
            }
        }
        System.out.println("cleaned " + jar + ", removed debug classes: " + removed);
    }

    static final class Call {
        final String owner, name, desc;
        final int args;
        Call(String owner, String name, String desc, int args) {
            this.owner = owner; this.name = name; this.desc = desc; this.args = args;
        }
    }

    static byte[] patchCalls(byte[] bytes, Call[] calls) {
        ClassReader cr = new ClassReader(bytes);
        ClassNode cn = new ClassNode();
        cr.accept(cn, 0);
        int hits = 0;
        for (MethodNode m : cn.methods) {
            for (Call call : calls) {
                hits += stripInvocation(m.instructions, call);
            }
        }
        if (hits == 0) {
            throw new IllegalStateException("no DebugConsole calls stripped");
        }
        ClassWriter cw = new ClassWriter(ClassWriter.COMPUTE_MAXS);
        cn.accept(cw);
        return cw.toByteArray();
    }

    static int stripInvocation(InsnList il, Call call) {
        int removed = 0;
        AbstractInsnNode ins = il.getFirst();
        while (ins != null) {
            AbstractInsnNode next = ins.getNext();
            if (ins instanceof MethodInsnNode mi
                    && call.owner.equals(mi.owner)
                    && call.name.equals(mi.name)
                    && call.desc.equals(mi.desc)) {
                il.remove(ins);
                // 移除紧邻的实参入栈指令（跳过标签/行号等伪指令）
                // 上面 ins 已移除，next.getPrevious() 指向调用之前的最后一个节点
                AbstractInsnNode p = next == null ? il.getLast() : next.getPrevious();
                for (int i = 0; i < call.args; i++) {
                    while (p != null && p.getOpcode() < 0) p = p.getPrevious();
                    if (p == null) break;
                    AbstractInsnNode before = p.getPrevious();
                    il.remove(p);
                    p = before;
                }
                removed++;
                ins = next;
                continue;
            }
            ins = next;
        }
        return removed;
    }

    static boolean contains(byte[] data, String ascii) {
        byte[] pat = ascii.getBytes(java.nio.charset.StandardCharsets.UTF_8);
        outer:
        for (int i = 0; i <= data.length - pat.length; i++) {
            for (int j = 0; j < pat.length; j++) {
                if (data[i + j] != pat[j]) continue outer;
            }
            return true;
        }
        return false;
    }
}
