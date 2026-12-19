package com;

import java.nio.file.*;
import java.io.IOException;
import java.util.*;
import com.jcraft.jsch.AgentIdentityRepository;
import com.jcraft.jsch.Identity;
import com.jcraft.jsch.IdentityRepository;
import com.jcraft.jsch.SSHAgentConnector;

/** Scoped, read-only SSH agent identity repository. Never receives private key bytes. */
public final class AgentKeys implements So {
    static final String TYPE = "ssh-ed25519";
    private static final Path SOCKET = Path.of("/run/agent/lab.sock");
    private static final Map<z3,AgentKeys> BINDINGS = Collections.synchronizedMap(new WeakHashMap<>());
    private final byte[] selected;
    private final String hostPin;

    private static String pin(String name) throws IOException {
        String[] parts = Files.readString(Path.of("/work", name)).trim().split("\\s+");
        if (parts.length < 2 || !TYPE.equals(parts[0])) throw new SecurityException("Unsupported public key");
        return parts[1];
    }

    private AgentKeys() {
        try {
            hostPin = pin("host.pub");
            selected = Base64.getDecoder().decode(pin("chosen.pub"));
        } catch (IOException e) {
            throw new SecurityException("Missing public key pin", e);
        }
    }

    public static void bind(z3 session, String user, String host, int port) {
        if (!"fstest".equals(user) || !"127.0.0.1".equals(host) || port != 54982) {
            System.out.println("PLUGIN out of scope");
            return;
        }
        BINDINGS.put(session, new AgentKeys());
    }

    public static void start(z3 session) {
        AgentKeys keys = BINDINGS.get(session);
        if (keys == null) return;
        session.P(keys);
        session.G("PreferredAuthentications", "publickey");
        session.G("userauth.publickey", "com.AgentPublicKey");
        System.out.println("PLUGIN session bound");
    }

    static AgentKeys verified(z3 session) {
        AgentKeys keys = BINDINGS.get(session);
        var peer = session.C();
        if (keys == null || peer == null || !keys.hostPin.equals(peer.h())) {
            System.out.println("PLUGIN host pin rejected");
            throw new SecurityException("Peer not authorized");
        }
        return keys;
    }

    @Override public String I() { return "SSH Agent (VM only)"; }
    @Override public int H() { return IdentityRepository.RUNNING; }
    @Override public boolean e(byte[] ignored) { return false; }
    @Override public boolean C(byte[] ignored) { return false; }
    @Override public void D() { }

    @Override public Vector<V4> R() {
        Vector<V4> matches = new Vector<>();
        try {
            if (!Files.exists(SOCKET, LinkOption.NOFOLLOW_LINKS) || Files.isSymbolicLink(SOCKET)) {
                System.out.println("PLUGIN socket unavailable");
                return matches;
            }
            var agent = new AgentIdentityRepository(new SSHAgentConnector(SOCKET));
            for (Identity id : agent.getIdentities()) {
                if (TYPE.equals(id.getAlgName()) && Arrays.equals(id.getPublicKeyBlob(), selected)) {
                    matches.add(new AgentKey(id));
                    break;
                }
            }
        } catch (Exception error) {
            System.out.println("PLUGIN identity lookup failed");
        }
        return matches;
    }

    private record AgentKey(Identity id) implements V4 {
        @Override public byte[] d() { return id.getPublicKeyBlob(); }
        @Override public byte[] Y(byte[] request, String alg) {
            if (!TYPE.equals(alg)) throw new SecurityException("Unsupported signature algorithm");
            byte[] reply = id.getSignature(request, alg);
            if (reply == null || reply.length == 0) throw new SecurityException("Agent declined");
            return reply;
        }
        @Override public byte[] H(byte[] request) { return Y(request, TYPE); }
        @Override public boolean V(byte[] ignored) { return false; }
        @Override public boolean C() { return false; }
        @Override public boolean h() { return false; }
        @Override public String u() { return TYPE; }
        @Override public String o() { return "VM agent identity"; }
        @Override public void J() { }
    }
}
