import java.lang.instrument.ClassFileTransformer;
import java.lang.instrument.Instrumentation;
import java.nio.file.*;
import java.security.MessageDigest;
import java.security.ProtectionDomain;
import java.util.*;
import org.objectweb.asm.*;
import fsagent.Integration;
import static org.objectweb.asm.Opcodes.*;

/** Startup agent for the macOS profile. Original application files stay intact. */
public final class NativeAgent implements ClassFileTransformer {
    private static final Path APP = Path.of(System.getProperty("fsagent.client"));
    private static final String HASH = "0454247139b3355d603b5039f19aca5b2300aa8841108e1e2696272d04cbe3b1";
    private static final String CTOR = "(Lcom/Xi;Ljava/lang/String;Ljava/lang/String;ILFs;LLs;I)V";

    private static boolean constructor, connect, ready;
    static void check(Path file,String sha)throws Exception{
        if(!file.isAbsolute()||Files.isSymbolicLink(file)||
           !HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(file))).equals(sha))
            throw new SecurityException("Unsupported client");
    }
    public static void premain(String options,Instrumentation vm)throws Exception{
        Path base=Path.of(System.getProperty("fsagent.base")).toRealPath();
        Path state=base.resolve("Library/Application Support/FinalShellAgent");
        Path profile=state.resolve("Profile");
        if(!"Mac OS X".equals(System.getProperty("os.name"))||!"AgentEntry".equals(System.getProperty("sun.java.command"))||
           !profile.toRealPath().equals(profile)||!profile.toString().equals(System.getProperty("user.home"))||
           !profile.toString().equals(System.getenv("HOME"))||!profile.toString().equals(System.getenv("CFFIXED_USER_HOME")))
            throw new SecurityException("Missing isolated profile");
        check(APP,HASH);
        check(APP.resolveSibling("lib-run/bcprov.jar"),"ad3ae628f4459a8fecb5c1a142b5525ce5118817414f97efd92f5448a69180ff");
        Integration.setup(state,base);
        vm.addTransformer(new NativeAgent());
        Class.forName("com.z3",false,ClassLoader.getSystemClassLoader());
        if(!constructor||!connect)throw new SecurityException("Unsupported SSH session API");
        ready=true;
    }
    static void requireReady(){
        if(!ready)throw new IllegalStateException("Agent missing");
    }

    static boolean origin(ProtectionDomain pd){
        try{return APP.equals(Path.of(pd.getCodeSource().getLocation().toURI()));}
        catch(Exception e){return false;}
    }
    @Override public byte[] transform(ClassLoader loader, String name, Class<?> type,
                                      ProtectionDomain domain, byte[] original) {
        if (!"com/z3".equals(name) || domain == null || domain.getCodeSource() == null ||
            !origin(domain)) return null;
        ClassReader in = new ClassReader(original);
        ClassWriter out = new ClassWriter(in, ClassWriter.COMPUTE_MAXS);
        // Capture only the target coordinates. At connect time, configure that session's
        // identity repository and publickey handler. No change to the SSH wire exchange.
        in.accept(new ClassVisitor(ASM9, out) {
            @Override public MethodVisitor visitMethod(int access, String method, String desc,
                                                        String sig, String[] throwsTypes) {
                MethodVisitor delegate = super.visitMethod(access, method, desc, sig, throwsTypes);
                if (method.equals("<init>") && desc.equals(CTOR)) {
                    constructor=true;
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
                    connect=true;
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
