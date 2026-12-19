import java.nio.file.*;
import java.security.CodeSource;
import java.security.ProtectionDomain;
import java.security.cert.Certificate;
import java.util.*;
import java.util.zip.*;
import org.objectweb.asm.*;

/** Static check of the transformed session class. Reads class bytes only; no client code is loaded or run. */
public final class TransformCheck {
    public static void main(String[] args) throws Exception {
        Path jar = Path.of(System.getProperty("fsagent.client"));
        byte[] original;
        try (ZipFile zip = new ZipFile(jar.toFile()); var in = zip.getInputStream(zip.getEntry("com/z3.class"))) {
            original = in.readAllBytes();
        }
        var domain = new ProtectionDomain(new CodeSource(jar.toUri().toURL(), (Certificate[]) null), null);
        byte[] changed = new NativeAgent().transform(null, "com/z3", null, domain, original);
        if (changed == null) throw new AssertionError("session class was not transformed");

        List<String> constructors = new ArrayList<>();
        Set<String> bound = new TreeSet<>();
        int[] connect = {0};
        new ClassReader(changed).accept(new ClassVisitor(Opcodes.ASM9) {
            @Override public MethodVisitor visitMethod(int access, String name, String desc, String sig, String[] thrown) {
                if (name.equals("<init>")) constructors.add(desc);
                return new MethodVisitor(Opcodes.ASM9) {
                    @Override public void visitMethodInsn(int op, String owner, String method, String d, boolean itf) {
                        if (!owner.equals("com/AgentKeys")) return;
                        if (name.equals("<init>") && method.equals("bind")) bound.add(desc);
                        if (name.equals("p") && desc.equals("(I)V") && method.equals("start")) connect[0]++;
                    }
                };
            }
        }, ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);

        System.out.println("CHECK session constructors " + constructors.size() + ", with binding hook " + bound.size());
        for (String desc : constructors)
            if (!bound.contains(desc)) throw new AssertionError("constructor without binding hook: " + desc);
        if (constructors.isEmpty()) throw new AssertionError("no constructor found");
        if (connect[0] != 1) throw new AssertionError("connect hook count " + connect[0]);
        if (!NativeAgent.complete()) throw new AssertionError("startup self-check does not report complete coverage");
        System.out.println("PASS every session constructor registers the binding");
    }
}
