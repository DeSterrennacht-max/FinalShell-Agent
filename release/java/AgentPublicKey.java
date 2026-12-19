package com;

import fsagent.Integration;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.*;

/** Adapter for FinalShell 4.6.5's bundled JSch public-key handler.
 * Normal host verification happens first. Supply only the granted identity to
 * the native method that offers a key, signs a challenge and waits for the peer.
 */
public final class AgentPublicKey extends lN {
    public AgentPublicKey() { super(); }

    @Override void f(z3 session) throws C0 {
        session.P(AgentKeys.verified(session));
    }

    private static List<String> unavailable(z3 session) throws ReflectiveOperationException {
        // The bundled class overloads p() by return type at the JVM level.
        Method get = Arrays.stream(z3.class.getMethods())
            .filter(m -> m.getName().equals("p") && m.getParameterCount() == 0
                       && m.getReturnType() == String[].class)
            .findFirst().orElseThrow(NoSuchMethodException::new);
        String[] names = (String[])get.invoke(session);
        return names == null ? List.of() : Arrays.asList(names);
    }

    static List<String> allowed(String kind){
        return switch(kind){
            case "ssh-ed25519" -> List.of("ssh-ed25519");
            case "ssh-rsa" -> List.of("rsa-sha2-512","rsa-sha2-256");
            default -> List.of();
        };
    }

    @Override boolean H(z3 session) throws Exception {
        AgentKeys keys = AgentKeys.verified(session);
        var enabled = Arrays.asList(session.D("PubkeyAcceptedAlgorithms").split(","));
        var missing = unavailable(session);
        var methods = allowed(keys.algorithm()).stream().filter(enabled::contains).filter(m->!missing.contains(m)).toList();
        if (methods.isEmpty())
            throw Integration.reject("此连接不支持所选密钥的签名算法，请核对服务器与绑定密钥。");
        var identities = keys.R();
        if (identities.size() != 1) {
            throw new SecurityException("No authorized key available");
        }
        // Non-public API. The startup guard pins the exact build before this runs.
        Method offer = lN.class.getDeclaredMethod("A", z3.class, List.class, List.class, List.class);
        if (!offer.trySetAccessible()) throw new IllegalStateException("Unsupported library");
        try {
            boolean authenticated = (Boolean)offer.invoke(this, session, identities, methods, missing);
            if (!authenticated) throw Integration.reject("服务器未接受所选公钥。请核对用户名、服务器授权和当前绑定。");
            return authenticated;
        } catch (InvocationTargetException error) {
            if (error.getCause() instanceof Exception cause) throw cause;
            throw error;
        }
    }
}
