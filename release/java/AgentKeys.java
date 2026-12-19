package com;
import com.jcraft.jsch.Identity;
import com.jcraft.jsch.IdentityRepository;
import fsagent.*;
import fsagent.Routes.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;

/** One immutable selection per session. No key material is imported into FinalShell. */
public final class AgentKeys implements So {
    private static final Map<z3,AgentKeys> SESSION=Collections.synchronizedMap(new WeakHashMap<>());
    private final Binding choice;
    private final AtomicBoolean signed=new AtomicBoolean();
    private volatile Binding authorized;
    private AgentKeys(Binding b){choice=b;}
    public static void bind(z3 session,String user,String host,int port){
        if(user==null||host==null)return;
        Target target;
        try{target=new Target(host,port,user);}catch(IllegalArgumentException e){return;}
        Binding rule=Integration.routes().find(target);
        if(rule==null)return;
        SESSION.put(session,new AgentKeys(rule));
    }
    public static void start(z3 s){
        AgentKeys repo=SESSION.get(s);
        if(repo==null)return;
        s.P(repo);
        s.G("PreferredAuthentications","publickey");
        s.G("userauth.publickey","com.AgentPublicKey");
        // The bundled client selects a handler from its saved authentication mode, so a
        // connection saved with a password asks for the password handler. A bound target
        // signs with its key there too. The saved password is never sent.
        s.G("userauth.password","com.AgentPublicKey");
        // Bound targets must never fall back to interactive questions.
        for(String kind:List.of("keyboard-interactive","gssapi-with-mic"))
            s.G("userauth."+kind,"com.DenyFallback");
    }
    static AgentKeys verified(z3 s){
        AgentKeys repo=SESSION.get(s);
        if(repo==null || s.C()==null)throw new SecurityException("No verified host");
        String pin=Routes.fingerprint(Base64.getDecoder().decode(s.C().h()));
        Binding b=repo.authorized==null?repo.choice:repo.authorized;
        if(!b.equals(Integration.routes().find(b.target())))throw new SecurityException("Binding changed");
        if(b.hostKey().isEmpty()){
            b=Integration.pin(b,pin);
        }
        if(!pin.equals(b.hostKey()))throw Integration.reject("服务器主机指纹不匹配。请先核实主机身份，未向 Agent 请求签名。");
        repo.authorized=b;
        return repo;
    }
    String algorithm(){return choice.algorithm();}
    private void requireBound(){
        if(authorized==null||!authorized.equals(Integration.routes().find(choice.target())))
            throw new SecurityException("Binding unavailable");
    }
    @Override public String I(){return "1Password SSH Agent";}
    @Override public int H(){return IdentityRepository.RUNNING;}
    @Override public boolean e(byte[] ignored){return false;}
    @Override public boolean C(byte[] ignored){return false;}
    @Override public void D(){}
    @Override public Vector<V4> R(){
        requireBound();
        try{return new Vector<>(List.of(new Key(Integration.source().lookup(choice))));}
        catch(Exception e){throw Integration.reject("找不到已绑定的密钥。请打开 1Password 并检查 SSH Agent 中的密钥。");}
    }
    private final class Key implements V4 {
        private final Identity key;
        Key(Identity key){this.key=key;}
        @Override public byte[] d(){return key.getPublicKeyBlob();}
        @Override public byte[] Y(byte[] request,String algorithm){
            requireBound();
            if(!AgentPublicKey.allowed(choice.algorithm()).contains(algorithm)||!signed.compareAndSet(false,true))
                throw new SecurityException("Invalid or repeated signing request");
            byte[] answer=Integration.sign(()->key.getSignature(request,algorithm));
            if(answer==null||answer.length==0)
                throw Integration.reject("1Password 未返回签名。已停止本次连接，请准备好后重新连接。");
            return answer;
        }
        @Override public byte[] H(byte[] request){return Y(request,choice.algorithm());}
        @Override public boolean V(byte[] ignored){return false;}
        @Override public boolean C(){return false;}
        @Override public boolean h(){return false;}
        @Override public String u(){return choice.algorithm();}
        @Override public String o(){return "1Password";}
        @Override public void J(){}
    }
}
