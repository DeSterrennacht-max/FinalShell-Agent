package fsagent;
import java.io.*;
import java.net.IDN;
import java.net.InetAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.nio.file.attribute.PosixFilePermissions;
import java.security.MessageDigest;
import java.util.*;
import java.util.stream.Collectors;
import static java.nio.file.LinkOption.NOFOLLOW_LINKS;
import static java.nio.file.StandardCopyOption.*;

public final class Routes {
    public record Target(String host,int port,String user) {
        public Target {
            host=normalize(host);
            if(port<1||port>65535||user.isBlank()||user.length()>256||!user.equals(user.strip())||
               user.chars().anyMatch(c->Character.isISOControl(c)||c=='<'||c=='>'))
                throw new IllegalArgumentException("请检查用户名和端口（1–65535）。");
        }
        private static String normalize(String value) {
            String host=value.strip();
            if(host.startsWith("[")&&host.endsWith("]"))host=host.substring(1,host.length()-1);
            if(host.contains(":")){
                if(!host.matches("[a-fA-F0-9:.]+")) throw new IllegalArgumentException("IPv6 地址格式不正确。");
                try{return InetAddress.getByName(host).getHostAddress();}
                catch(Exception e){throw new IllegalArgumentException("IPv6 地址格式不正确。");}
            }
            if(host.endsWith("."))host=host.substring(0,host.length()-1);
            host=IDN.toASCII(host,IDN.USE_STD3_ASCII_RULES).toLowerCase(Locale.ROOT);
            if(host.length()>253||host.isBlank()||host.endsWith("."))throw new IllegalArgumentException("请填写有效的主机名或 IP 地址。");
            return host;
        }
        @Override public String toString(){return user+"@"+(host.contains(":")?"["+host+"]":host)+":"+port;}
    }
    public record Binding(Target target,String key,String algorithm,String hostKey) {
        public Binding {
            if(!Set.of("ssh-ed25519","ssh-rsa").contains(algorithm))throw new IllegalArgumentException("密钥类型不受支持。");
            validatePin(key); if(!hostKey.isEmpty())validatePin(hostKey);
        }
    }
    public static String fingerprint(byte[] blob){
        try{return "SHA256:"+Base64.getEncoder().withoutPadding().encodeToString(MessageDigest.getInstance("SHA-256").digest(blob));}
        catch(Exception e){throw new IllegalStateException(e);}
    }
    private static void validatePin(String s){
        if(!s.matches("SHA256:[A-Za-z0-9+/]{43}") ||
           !Base64.getEncoder().withoutPadding().encodeToString(Base64.getDecoder().decode(s.substring(7))).equals(s.substring(7)))
            throw new IllegalArgumentException("请使用完整的 SHA256 公钥指纹。");
    }
    public static final String HEADER="FinalShell Agent routes v1";
    private final Path file;
    private Map<Target,Binding> rules;
    private String previous;
    public Routes(Path directory)throws IOException {
        if(!directory.isAbsolute() || !directory.toRealPath().equals(directory))throw new IOException("非法目录");
        file=directory.resolve("bindings.v1");
        previous=read();
        rules=parse(previous);
    }
    private String read()throws IOException{
        if(Files.notExists(file,NOFOLLOW_LINKS))return HEADER+"\n";
        if(!Files.isRegularFile(file,NOFOLLOW_LINKS)||Files.size(file)>2097152 ||
           !Files.getOwner(file).equals(Files.getOwner(file.getParent())))throw new IOException("绑定文件不安全");
        return Files.readString(file);
    }
    static Map<Target,Binding> parse(String text)throws IOException{
        Map<Target,Binding> results=new LinkedHashMap<>();
        String[] rows=text.split("\n",-1);
        if(!rows[0].equals(HEADER)||!text.endsWith("\n"))throw new IOException("绑定文件格式错误");
        try{
            for(int i=1;i<rows.length-1;i++){
                String[] fields=rows[i].split("\t",-1);
                if(fields.length!=6)throw new IllegalArgumentException();
                Target t=new Target(fields[0],Integer.parseInt(fields[1]),fields[2]);
                if(results.put(t,new Binding(t,fields[3],fields[4],fields[5]))!=null)
                    throw new IllegalArgumentException();
            }
        } catch(RuntimeException bad){throw new IOException("绑定损坏或重复",bad);}
        return results;
    }
    public synchronized Binding find(Target t){return rules.get(t);}
    public synchronized List<Binding> all(){return List.copyOf(rules.values());}
    public synchronized void update(Target t,Binding expected,Binding next)throws IOException{
        if(!Objects.equals(rules.get(t),expected)||!read().equals(previous))throw new IOException("绑定已变化，请重新打开。");
        var copy=new LinkedHashMap<>(rules);
        if(next==null) copy.remove(t);
        else if(next.target().equals(t))copy.put(t,next);
        else throw new IllegalArgumentException("目标不符");
        var out=new StringBuilder(HEADER+"\n");
        for(var b:copy.values()){
            Target a=b.target();
            out.append(String.join("\t",a.host(),Integer.toString(a.port()),a.user(),b.key(),b.algorithm(),b.hostKey())).append('\n');
        }
        String data=out.toString();
        if(data.getBytes(StandardCharsets.UTF_8).length>2097152||!parse(data).equals(copy))throw new IOException("绑定无法保存");
        Path tmp=Files.createTempFile(file.getParent(),"bindings-",".partial",
            PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rw-------")));
        Files.writeString(tmp,data,StandardOpenOption.WRITE,StandardOpenOption.TRUNCATE_EXISTING,StandardOpenOption.SYNC);
        Files.move(tmp,file,ATOMIC_MOVE,REPLACE_EXISTING);
        previous=data;rules=copy;
    }
}
