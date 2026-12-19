import java.lang.instrument.ClassFileTransformer;
import java.lang.instrument.Instrumentation;
import java.nio.file.*;
import java.security.MessageDigest;
import java.security.ProtectionDomain;
import java.util.*;
import org.objectweb.asm.*;
import static org.objectweb.asm.Opcodes.*;

/** Startup agent for the pinned VM test build. Original application files stay intact. */
public final class NativeAgent implements ClassFileTransformer {
    private static final Path APP = Path.of("/lab/app/finalshell.jar");
    private static final String HASH = "0454247139b3355d603b5039f19aca5b2300aa8841108e1e2696272d04cbe3b1";
    private static final String CTOR = "(Lcom/Xi;Ljava/lang/String;Ljava/lang/String;ILFs;LLs;I)V";

    public static void premain(String options, Instrumentation runtime) throws Exception {
        if (!"Linux".equals(System.getProperty("os.name")) ||
            !"Driver".equals(System.getProperty("sun.java.command")) ||
            !"/home/test".equals(System.getProperty("user.home")) ||
            !"/home/test".equals(System.getenv("HOME")) ||
            !"/run/agent/lab.sock".equals(System.getenv("SSH_AUTH_SOCK")) ||
            !"fsvm".equals(Files.readString(Path.of("/proc/sys/kernel/hostname")).strip()) ||
            !Set.of("lo").equals(Set.of(new java.io.File("/sys/class/net").list())) ||
            !HASH.equals(HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(APP)))))
            throw new SecurityException("This build runs only in the isolated test guest");
        runtime.addTransformer(new NativeAgent());
        System.out.println("PLUGIN isolated build verified");
    }

    @Override public byte[] transform(ClassLoader loader, String name, Class<?> type,
                                      ProtectionDomain domain, byte[] original) {
        if (!"com/z3".equals(name) || domain == null || domain.getCodeSource() == null ||
            !APP.toUri().getPath().equals(domain.getCodeSource().getLocation().getPath())) return null;
        ClassReader in = new ClassReader(original);
        ClassWriter out = new ClassWriter(in, ClassWriter.COMPUTE_MAXS);
        // Capture only the target coordinates. At connect time, configure that session's
        // identity repository and publickey handler. No change to the SSH wire exchange.
        in.accept(new ClassVisitor(ASM9, out) {
            @Override public MethodVisitor visitMethod(int access, String method, String desc,
                                                        String sig, String[] throwsTypes) {
                MethodVisitor delegate = super.visitMethod(access, method, desc, sig, throwsTypes);
                if (method.equals("<init>") && desc.equals(CTOR)) {
                    return new MethodVisitor(ASM9, delegate) {
                        @Override public void visitInsn(int op) {
                            if (op == RETURN) {
                                super.visitVarInsn(ALOAD, 0);
                                super.visitVarInsn(ALOAD, 2);
                                super.visitVarInsn(ALOAD, 3);
                                super.visitVarInsn(ILOAD, 4);
                                super.visitMethodInsn(INVOKESTATIC, "com/AgentKeys", "bind",
                                    "(Lcom/z3;Ljava/lang/String;Ljava/lang/String;I)V", false);
                            }
                            super.visitInsn(op);
                        }
                    };
                }
                if (method.equals("p") && desc.equals("(I)V")) {
                    return new MethodVisitor(ASM9, delegate) {
                        @Override public void visitCode() {
                            super.visitCode();
                            super.visitVarInsn(ALOAD, 0);
                            super.visitMethodInsn(INVOKESTATIC, "com/AgentKeys", "start", "(Lcom/z3;)V", false);
                        }
                    };
                }
                return delegate;
            }
        }, 0);
        return out.toByteArray();
    }
}
