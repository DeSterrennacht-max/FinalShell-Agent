package com;
import java.io.*;
import java.nio.file.*;
import java.net.*;
import java.util.*;
import java.security.*;
import java.util.concurrent.atomic.AtomicBoolean;

/** Guard loaded before the client main entry. Input paths exist only in the test directory. */
public final class MacGuard {
    private static final Path ROOT = Path.of(System.getProperty("user.dir")).toAbsolutePath();
    public static final Path INPUT = ROOT.resolve("input");
    public static final Path SOCKET = Path.of(System.getenv("SSH_AUTH_SOCK"));
    private static final AtomicBoolean SIGNED = new AtomicBoolean();
    private static boolean checked;

    public static synchronized void verify() throws Exception {
        if(checked) return;
        String home=ROOT.resolve("home").toString();
        if(!"Mac OS X".equals(System.getProperty("os.name")) ||
           !"LocalDriver".equals(System.getProperty("sun.java.command")) ||
           !ROOT.toString().matches("/private/tmp/fs-direct\\.[a-zA-Z0-9]+/case-[A-Za-z0-9_-]+") ||
           !ROOT.equals(ROOT.toRealPath()) ||
           !home.equals(System.getProperty("user.home")) || !home.equals(System.getenv("HOME")) ||
           !home.equals(System.getenv("CFFIXED_USER_HOME")) ||
           !ROOT.resolve("tmp").toString().equals(System.getProperty("java.io.tmpdir")) ||
           !SOCKET.toString().equals(Files.readString(INPUT.resolve("socket.path"))) ||
           !Files.isRegularFile(INPUT.resolve("allow-once"))) throw new SecurityException("Bad test context");
        for(Path p:List.of(ROOT.resolve("home"),ROOT.resolve("tmp"),INPUT)) {
            if(!p.toRealPath().equals(p))throw new SecurityException("Unexpected symlink");
        }
        // Both negative probes must be specifically denied by the sandbox.
        try(var ignored=Files.newInputStream(ROOT.resolve("blocked"))){
            throw new SecurityException("Missing sandbox");
        }catch(FileSystemException denied){
            if(!Set.of("Operation not permitted","Permission denied").contains(denied.getReason()))throw denied;
        }
        try(Socket test=new Socket()){
            test.connect(new InetSocketAddress("127.0.0.1",54980),300);
            throw new SecurityException("Unrelated port accessible");
        }catch(SocketException denied){
            if(!denied.getMessage().contains("not permitted")&&!denied.getMessage().contains("Permission denied"))throw denied;
        }
        if(!Files.exists(SOCKET,LinkOption.NOFOLLOW_LINKS)||Files.isSymbolicLink(SOCKET))
            throw new SecurityException("No approved socket");
        checked=true;
        System.out.println("CHECK sandbox active and temporary home verified");
    }
    public static void requireReady() {
        if(!checked)throw new SecurityException("Sandbox preflight did not run");
    }
    public static boolean matches(byte[] blob,byte[] digest) {
        try{return MessageDigest.isEqual(MessageDigest.getInstance("SHA-256").digest(blob),digest);}
        catch(NoSuchAlgorithmException e){throw new IllegalStateException(e);}
    }
    public static void beforeSign() {
        requireReady();
        if(!SIGNED.compareAndSet(false,true))throw new SecurityException("Additional signature blocked");
        System.out.println("CHECK signature requested");
    }
}
