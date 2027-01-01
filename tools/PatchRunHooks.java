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
 * 给编辑器运行页（runtime jar 中的旧 FusionActivity）注入主题钩子：
 *   onCreate 返回前 -> RunHooks.onActivityCreated(this)
 *   x() 返回前      -> RunHooks.onLuaLoaded(this)     （Lua main 执行完）
 *   onResume 返回前 -> RunHooks.onActivityResumed(this)
 *
 * 这样项目主题与 Material 换肤不再依赖 Application 生命周期回调的触发时机。
 */
public class PatchRunHooks {

    static final String OWNER = "com/android/aluaide/core/FusionActivity";
    static final String HOOKS = "com/android/aluaide/next/RunHooks";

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
        byte[] cls = entries.get(OWNER + ".class");
        if (cls == null) throw new IllegalStateException("FusionActivity not found");
        entries.put(OWNER + ".class", patch(cls));
        try (ZipOutputStream zos = new ZipOutputStream(Files.newOutputStream(jar))) {
            for (Map.Entry<String, byte[]> en : entries.entrySet()) {
                ZipEntry ze = new ZipEntry(en.getKey());
                zos.putNextEntry(ze);
                zos.write(en.getValue());
                zos.closeEntry();
            }
        }
        System.out.println("patched run hooks: " + jar);
    }

    static byte[] patch(byte[] bytes) {
        ClassReader cr = new ClassReader(bytes);
        ClassNode cn = new ClassNode();
        cr.accept(cn, 0);

        boolean hookedCreate = false, hookedLua = false, hookedResume = false;
        for (MethodNode m : cn.methods) {
            String hook = null;
            if ("onCreate".equals(m.name) && "(Landroid/os/Bundle;)V".equals(m.desc)) {
                hook = "onActivityCreated";
                hookedCreate = true;
            } else if ("x".equals(m.name) && "()V".equals(m.desc)) {
                hook = "onLuaLoaded";
                hookedLua = true;
            } else if ("onResume".equals(m.name) && "()V".equals(m.desc)) {
                hook = "onActivityResumed";
                hookedResume = true;
            }
            if (hook == null) continue;

            boolean already = false;
            for (AbstractInsnNode ins : m.instructions) {
                if (ins instanceof MethodInsnNode mi && HOOKS.equals(mi.owner) && hook.equals(mi.name)) {
                    already = true;
                    break;
                }
            }
            if (already) continue;

            for (AbstractInsnNode ins = m.instructions.getFirst(); ins != null; ) {
                AbstractInsnNode next = ins.getNext();
                if (ins.getOpcode() == Opcodes.RETURN) {
                    // 每个返回点都新建一段指令，避免同一 InsnList 被重复插入导致位置错乱
                    InsnList inject = new InsnList();
                    inject.add(new VarInsnNode(Opcodes.ALOAD, 0));
                    inject.add(new MethodInsnNode(
                            Opcodes.INVOKESTATIC,
                            HOOKS,
                            hook,
                            "(Landroid/app/Activity;)V",
                            false
                    ));
                    m.instructions.insertBefore(ins, inject);
                }
                ins = next;
            }
        }
        if (!hookedCreate || !hookedLua || !hookedResume) {
            throw new IllegalStateException("missing hook target: create=" + hookedCreate
                    + " lua=" + hookedLua + " resume=" + hookedResume);
        }

        ClassWriter cw = new ClassWriter(ClassWriter.COMPUTE_MAXS);
        cn.accept(cw);
        return cw.toByteArray();
    }
}
