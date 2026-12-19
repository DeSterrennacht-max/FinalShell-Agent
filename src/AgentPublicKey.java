package com;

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

    @Override boolean H(z3 session) throws Exception {
        AgentKeys keys = AgentKeys.verified(session);
        var enabled = Arrays.asList(session.D("PubkeyAcceptedAlgorithms").split(","));
        var missing = unavailable(session);
        if (!enabled.contains(AgentKeys.TYPE) || missing.contains(AgentKeys.TYPE))
            throw new SecurityException("Algorithm not supported");
        var identities = keys.R();
        if (identities.size() != 1) {
            System.out.println("PLUGIN no matching identity");
            throw new SecurityException("No authorized key available");
        }
        // Non-public API. The startup guard pins the exact build before this runs.
        Method offer = lN.class.getDeclaredMethod("A", z3.class, List.class, List.class, List.class);
        if (!offer.trySetAccessible()) throw new IllegalStateException("Unsupported library");
        try {
            boolean authenticated = (Boolean)offer.invoke(this, session, identities, List.of(AgentKeys.TYPE), missing);
            if (!authenticated) throw new SecurityException("Server rejected public key");
            System.out.println("PLUGIN native authentication accepted");
            return authenticated;
        } catch (InvocationTargetException error) {
            if (error.getCause() instanceof Exception cause) throw cause;
            throw error;
        }
    }
}
