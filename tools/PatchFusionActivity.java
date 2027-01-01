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
 * 修补模板 jar 中 FusionActivity.onCreate：
 *
 * 系统切换深浅色（uiMode）时 Activity 会被重建，FragmentActivity 会从
 * savedInstanceState 的 "android:support:fragments" 恢复上一实例的 Fragment 状态。
 * 模板的 ViewPager 页（FragmentStatePagerAdapter）在旧实例 onDestroy 里用
 * commitAllowingStateLoss 移除了 Fragment，保存下来的状态里 mAdded 与 mActive
 * 不一致，恢复时抛：
 *   IllegalStateException: No instantiated fragment for (uuid)
 *
 * 模板的界面完全由 Lua 配置在 onCreate 中重建，无需恢复旧 Fragment；
 * 这里在 super.onCreate 之前把该 key 从 savedInstanceState 中移除，
 * 让 ViewPager 按自己的状态重建页面，避免崩溃。
 */
public class PatchFusionActivity {
    static final String OWNER = "com/android/aluaide/core/FusionActivity";
    static final String ADAPTER = "com/android/aluaide/core/ui/adapter/c";
    static final String KEY = "android:support:fragments";
    static final String SAVED_STATE_KEY = "androidx.lifecycle.BundlableSavedStateRegistry.key";
    static final String HELPER = "aluaideStripFragments";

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
        byte[] adapter = entries.get(ADAPTER + ".class");
        if (adapter == null) throw new IllegalStateException("adapter.c not found");
        entries.put(ADAPTER + ".class", patchAdapter(adapter));
        try (ZipOutputStream zos = new ZipOutputStream(Files.newOutputStream(jar))) {
            for (Map.Entry<String, byte[]> en : entries.entrySet()) {
                ZipEntry ze = new ZipEntry(en.getKey());
                zos.putNextEntry(ze);
                zos.write(en.getValue());
                zos.closeEntry();
            }
        }
        System.out.println("patched " + jar);
    }

    /** 让 ViewPager 的 FragmentStatePagerAdapter 不再保存/恢复旧 Fragment 引用（saveState 返回 null）。 */
    static byte[] patchAdapter(byte[] bytes) {
        ClassReader cr = new ClassReader(bytes);
        ClassNode cn = new ClassNode();
        cr.accept(cn, 0);
        boolean has = false;
        for (MethodNode m : cn.methods) {
            if ("saveState".equals(m.name) && "()Landroid/os/Parcelable;".equals(m.desc)) {
                has = true;
                m.instructions.clear();
                m.instructions.add(new InsnNode(Opcodes.ACONST_NULL));
                m.instructions.add(new InsnNode(Opcodes.ARETURN));
                m.tryCatchBlocks.clear();
                m.localVariables = null;
                break;
            }
        }
        if (!has) {
            MethodNode save = new MethodNode(
                    Opcodes.ACC_PUBLIC,
                    "saveState",
                    "()Landroid/os/Parcelable;",
                    null,
                    null
            );
            save.instructions.add(new InsnNode(Opcodes.ACONST_NULL));
            save.instructions.add(new InsnNode(Opcodes.ARETURN));
            cn.methods.add(save);
        }
        ClassWriter cw = new ClassWriter(ClassWriter.COMPUTE_MAXS);
        cn.accept(cw);
        return cw.toByteArray();
    }

    static byte[] patch(byte[] bytes) {
        ClassReader cr = new ClassReader(bytes);
        ClassNode cn = new ClassNode();
        // 保留原有栈帧，仅重算 max stack/locals
        cr.accept(cn, 0);

        // 始终重建 helper，保证补丁升级后旧逻辑被替换
        cn.methods.removeIf(m -> HELPER.equals(m.name));
        {
            // Fragment 1.8+ 通过 SavedStateRegistry.consumeRestoredStateForKey("android:support:fragments")
            // 恢复状态；SavedStateRegistry.performRestore 直接从
            // outer.getBundle("androidx.lifecycle.BundlableSavedStateRegistry.key") 读取内层 Bundle。
            // 因此必须同时清理外层旧 key 与内层 SavedStateRegistry 中的 fragment 状态。
            MethodNode helper = new MethodNode(
                    Opcodes.ACC_PRIVATE | Opcodes.ACC_STATIC,
                    HELPER,
                    "(Landroid/os/Bundle;)V",
                    null,
                    null
            );
            LabelNode skipInner = new LabelNode();
            InsnList il = helper.instructions;
            // outer == null -> return
            il.add(new VarInsnNode(Opcodes.ALOAD, 0));
            il.add(new JumpInsnNode(Opcodes.IFNULL, skipInner));
            // outer.remove("android:support:fragments")
            il.add(new VarInsnNode(Opcodes.ALOAD, 0));
            il.add(new LdcInsnNode(KEY));
            il.add(new MethodInsnNode(Opcodes.INVOKEVIRTUAL, "android/os/Bundle", "remove", "(Ljava/lang/String;)V", false));
            // Bundle inner = outer.getBundle(SAVED_STATE_KEY)
            il.add(new VarInsnNode(Opcodes.ALOAD, 0));
            il.add(new LdcInsnNode(SAVED_STATE_KEY));
            il.add(new MethodInsnNode(Opcodes.INVOKEVIRTUAL, "android/os/Bundle", "getBundle", "(Ljava/lang/String;)Landroid/os/Bundle;", false));
            il.add(new VarInsnNode(Opcodes.ASTORE, 1));
            il.add(new VarInsnNode(Opcodes.ALOAD, 1));
            il.add(new JumpInsnNode(Opcodes.IFNULL, skipInner));
            // Bundle copy = new Bundle(inner); copy.remove(KEY); outer.putBundle(SAVED_STATE_KEY, copy)
            il.add(new TypeInsnNode(Opcodes.NEW, "android/os/Bundle"));
            il.add(new InsnNode(Opcodes.DUP));
            il.add(new VarInsnNode(Opcodes.ALOAD, 1));
            il.add(new MethodInsnNode(Opcodes.INVOKESPECIAL, "android/os/Bundle", "<init>", "(Landroid/os/Bundle;)V", false));
            il.add(new VarInsnNode(Opcodes.ASTORE, 2));
            il.add(new VarInsnNode(Opcodes.ALOAD, 2));
            il.add(new LdcInsnNode(KEY));
            il.add(new MethodInsnNode(Opcodes.INVOKEVIRTUAL, "android/os/Bundle", "remove", "(Ljava/lang/String;)V", false));
            il.add(new VarInsnNode(Opcodes.ALOAD, 0));
            il.add(new LdcInsnNode(SAVED_STATE_KEY));
            il.add(new VarInsnNode(Opcodes.ALOAD, 2));
            il.add(new MethodInsnNode(Opcodes.INVOKEVIRTUAL, "android/os/Bundle", "putBundle", "(Ljava/lang/String;Landroid/os/Bundle;)V", false));
            il.add(skipInner);
            il.add(new FrameNode(Opcodes.F_APPEND, 2, new Object[]{"android/os/Bundle", "android/os/Bundle"}, 0, null));
            il.add(new InsnNode(Opcodes.RETURN));
            cn.methods.add(helper);
        }

        for (MethodNode m : cn.methods) {
            if ("onCreate".equals(m.name) && "(Landroid/os/Bundle;)V".equals(m.desc)) {
                boolean already = false;
                for (AbstractInsnNode ins : m.instructions) {
                    if (ins instanceof MethodInsnNode mi && HELPER.equals(mi.name)) {
                        already = true;
                        break;
                    }
                }
                if (already) break;
                InsnList pre = new InsnList();
                pre.add(new VarInsnNode(Opcodes.ALOAD, 1));
                pre.add(new MethodInsnNode(
                        Opcodes.INVOKESTATIC,
                        OWNER,
                        HELPER,
                        "(Landroid/os/Bundle;)V",
                        false
                ));
                m.instructions.insert(pre);
                break;
            }
        }

        ClassWriter cw = new ClassWriter(ClassWriter.COMPUTE_MAXS);
        cn.accept(cw);
        return cw.toByteArray();
    }
}
