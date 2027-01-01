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
 * 修补模板 jar 中网页控制（WebControl）的脚本注入逻辑。
 *
 * 原逻辑的问题：
 *  1) FusionCoreWebView$c.onPageStarted 调用 k(url)，此时 DOM 未就绪；
 *  2) FusionCoreWebView$b.onProgressChanged 在页面加载进度每次变化时都调用 k(url)，
 *     一次页面加载会调用多次，同一脚本被重复注入执行；
 *  3) FusionCoreWebView.j(url) 内部按规则遍历 d map，k() 又会用完整 URL 与 host 各调一次 j()，
 *     同一 host 规则会命中两次；d map 的脚本列表也可能被重复追加。
 *
 * 修补后：
 *  - onPageStarted 不再注入，只重置“本次页面加载已注入脚本集合” wcSeen；
 *  - onProgressChanged 不再注入；
 *  - onPageFinished 时调用 k(url) 注入（DOM 已就绪，且每次加载只触发一次）；
 *  - j() 与 l() 内部按脚本内容在 wcSeen 中做去重，确保同一脚本在一次页面加载内只执行一次。
 */
public class PatchWebControl {
    static final String OWNER = "com/android/aluaide/core/webcore/FusionCoreWebView";
    static final String OWNER_C = "com/android/aluaide/core/webcore/FusionCoreWebView$c";
    static final String OWNER_B = "com/android/aluaide/core/webcore/FusionCoreWebView$b";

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
        byte[] wv = entries.get(OWNER + ".class");
        byte[] cl = entries.get(OWNER_C + ".class");
        byte[] ch = entries.get(OWNER_B + ".class");
        if (wv == null || cl == null || ch == null) throw new IllegalStateException("classes not found");
        entries.put(OWNER + ".class", patchWebView(wv));
        entries.put(OWNER_C + ".class", patchClient(cl));
        entries.put(OWNER_B + ".class", patchChrome(ch));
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

    static ClassWriter writer() {
        return new ClassWriter(ClassWriter.COMPUTE_FRAMES | ClassWriter.COMPUTE_MAXS) {
            @Override
            protected String getCommonSuperClass(String type1, String type2) {
                return "java/lang/Object";
            }
        };
    }

    static boolean isInsn(AbstractInsnNode n, int opcode) {
        return n != null && n.getOpcode() == opcode;
    }

    static byte[] patchWebView(byte[] bytes) {
        ClassReader cr = new ClassReader(bytes);
        ClassNode cn = new ClassNode();
        cr.accept(cn, ClassReader.SKIP_FRAMES);

        boolean hasField = false;
        for (FieldNode f : cn.fields) {
            if ("wcSeen".equals(f.name)) {
                hasField = true;
                f.access = Opcodes.ACC_PUBLIC;
            }
        }
        if (!hasField) {
            cn.fields.add(new FieldNode(Opcodes.ACC_PUBLIC, "wcSeen", "Ljava/util/Set;", null, null));
        }

        for (MethodNode m : cn.methods) {
            // j(url)：遍历规则后对每个脚本 evaluateJavascript，执行前按脚本内容去重
            if ("j".equals(m.name) && "(Ljava/lang/String;)V".equals(m.desc)) {
                for (AbstractInsnNode ins = m.instructions.getFirst(); ins != null; ins = ins.getNext()) {
                    if (ins instanceof MethodInsnNode mi && "evaluateJavascript".equals(mi.name)) {
                        AbstractInsnNode a = ins.getPrevious();                    // aconst_null
                        AbstractInsnNode b = a == null ? null : a.getPrevious();   // aload 6 (脚本)
                        AbstractInsnNode c = b == null ? null : b.getPrevious();   // aload_0
                        if (isInsn(c, Opcodes.ALOAD) && ((VarInsnNode) c).var == 0
                                && isInsn(b, Opcodes.ALOAD) && ((VarInsnNode) b).var == 6
                                && isInsn(a, Opcodes.ACONST_NULL)) {
                            LabelNode l1 = new LabelNode();
                            LabelNode after = new LabelNode();
                            InsnList guard = new InsnList();
                            guard.add(new VarInsnNode(Opcodes.ALOAD, 0));
                            guard.add(new FieldInsnNode(Opcodes.GETFIELD, OWNER, "wcSeen", "Ljava/util/Set;"));
                            guard.add(new JumpInsnNode(Opcodes.IFNONNULL, l1));
                            guard.add(new VarInsnNode(Opcodes.ALOAD, 0));
                            guard.add(new TypeInsnNode(Opcodes.NEW, "java/util/HashSet"));
                            guard.add(new InsnNode(Opcodes.DUP));
                            guard.add(new MethodInsnNode(Opcodes.INVOKESPECIAL, "java/util/HashSet", "<init>", "()V", false));
                            guard.add(new FieldInsnNode(Opcodes.PUTFIELD, OWNER, "wcSeen", "Ljava/util/Set;"));
                            guard.add(l1);
                            guard.add(new VarInsnNode(Opcodes.ALOAD, 0));
                            guard.add(new FieldInsnNode(Opcodes.GETFIELD, OWNER, "wcSeen", "Ljava/util/Set;"));
                            guard.add(new VarInsnNode(Opcodes.ALOAD, 6));
                            guard.add(new MethodInsnNode(Opcodes.INVOKEINTERFACE, "java/util/Set", "add", "(Ljava/lang/Object;)Z", true));
                            guard.add(new JumpInsnNode(Opcodes.IFEQ, after));
                            m.instructions.insertBefore(c, guard);
                            m.instructions.insert(ins, after);
                            break;
                        }
                    }
                }
            }
        }
        ClassWriter cw = writer();
        cn.accept(cw);
        return cw.toByteArray();
    }

    static byte[] patchClient(byte[] bytes) {
        ClassReader cr = new ClassReader(bytes);
        ClassNode cn = new ClassNode();
        cr.accept(cn, ClassReader.SKIP_FRAMES);
        for (MethodNode m : cn.methods) {
            // onPageStarted：移除注入调用，改为重置 wcSeen
            if ("onPageStarted".equals(m.name) && "(Landroid/webkit/WebView;Ljava/lang/String;Landroid/graphics/Bitmap;)V".equals(m.desc)) {
                for (AbstractInsnNode ins = m.instructions.getFirst(); ins != null; ) {
                    AbstractInsnNode next = ins.getNext();
                    if (ins instanceof MethodInsnNode mi && OWNER.equals(mi.owner) && "k".equals(mi.name)) {
                        AbstractInsnNode p1 = ins.getPrevious();                       // aload_2 (url)
                        AbstractInsnNode p2 = p1 == null ? null : p1.getPrevious();   // getfield c
                        AbstractInsnNode p3 = p2 == null ? null : p2.getPrevious();   // aload_0
                        m.instructions.remove(ins);
                        if (p1 != null && isInsn(p1, Opcodes.ALOAD) && ((VarInsnNode) p1).var == 2) m.instructions.remove(p1);
                        if (p2 != null && p2 instanceof FieldInsnNode) m.instructions.remove(p2);
                        if (p3 != null && isInsn(p3, Opcodes.ALOAD) && ((VarInsnNode) p3).var == 0) m.instructions.remove(p3);
                        break;
                    }
                    ins = next;
                }
                InsnList reset = new InsnList();
                reset.add(new VarInsnNode(Opcodes.ALOAD, 0));
                reset.add(new FieldInsnNode(Opcodes.GETFIELD, OWNER_C, "c", "L" + OWNER + ";"));
                reset.add(new InsnNode(Opcodes.ACONST_NULL));
                reset.add(new FieldInsnNode(Opcodes.PUTFIELD, OWNER, "wcSeen", "Ljava/util/Set;"));
                m.instructions.insert(reset);
            }
            // onPageFinished：DOM 就绪后注入一次
            if ("onPageFinished".equals(m.name) && "(Landroid/webkit/WebView;Ljava/lang/String;)V".equals(m.desc)) {
                boolean already = false;
                for (AbstractInsnNode ins = m.instructions.getFirst(); ins != null; ins = ins.getNext()) {
                    if (ins instanceof MethodInsnNode mi && OWNER.equals(mi.owner) && "k".equals(mi.name)) already = true;
                }
                if (!already) {
                    for (AbstractInsnNode ins = m.instructions.getFirst(); ins != null; ins = ins.getNext()) {
                        if (ins instanceof MethodInsnNode mi && "onPageFinished".equals(mi.name) && mi.owner.endsWith("/h1")) {
                            InsnList call = new InsnList();
                            call.add(new VarInsnNode(Opcodes.ALOAD, 0));
                            call.add(new FieldInsnNode(Opcodes.GETFIELD, OWNER_C, "c", "L" + OWNER + ";"));
                            call.add(new VarInsnNode(Opcodes.ALOAD, 2));
                            call.add(new MethodInsnNode(Opcodes.INVOKEVIRTUAL, OWNER, "k", "(Ljava/lang/String;)V", false));
                            m.instructions.insert(ins, call);
                            break;
                        }
                    }
                }
            }
        }
        ClassWriter cw = writer();
        cn.accept(cw);
        return cw.toByteArray();
    }

    static byte[] patchChrome(byte[] bytes) {
        ClassReader cr = new ClassReader(bytes);
        ClassNode cn = new ClassNode();
        cr.accept(cn, ClassReader.SKIP_FRAMES);
        for (MethodNode m : cn.methods) {
            if ("onProgressChanged".equals(m.name) && "(Landroid/webkit/WebView;I)V".equals(m.desc)) {
                for (AbstractInsnNode ins = m.instructions.getFirst(); ins != null; ) {
                    AbstractInsnNode next = ins.getNext();
                    if (ins instanceof MethodInsnNode mi && OWNER.equals(mi.owner) && "k".equals(mi.name)) {
                        AbstractInsnNode p1 = ins.getPrevious();                       // invokevirtual WebView.getUrl
                        AbstractInsnNode p2 = p1 == null ? null : p1.getPrevious();   // aload_1
                        AbstractInsnNode p3 = p2 == null ? null : p2.getPrevious();   // getfield c
                        AbstractInsnNode p4 = p3 == null ? null : p3.getPrevious();   // aload_0
                        boolean ok = p1 instanceof MethodInsnNode m1 && "getUrl".equals(m1.name)
                                && isInsn(p2, Opcodes.ALOAD) && ((VarInsnNode) p2).var == 1
                                && p3 instanceof FieldInsnNode f3 && "c".equals(f3.name)
                                && isInsn(p4, Opcodes.ALOAD) && ((VarInsnNode) p4).var == 0;
                        if (ok) {
                            m.instructions.remove(ins);
                            m.instructions.remove(p1);
                            m.instructions.remove(p2);
                            m.instructions.remove(p3);
                            m.instructions.remove(p4);
                            break;
                        }
                    }
                    ins = next;
                }
            }
        }
        ClassWriter cw = writer();
        cn.accept(cw);
        return cw.toByteArray();
    }
}
