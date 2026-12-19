package fsagent;
import com.jcraft.jsch.*;
import java.nio.file.*;
import java.util.*;

public final class AgentSource {
    public static final String RELATIVE="Library/Group Containers/2BUA8C4S2C.com.1password/t/agent.sock";
    public record Choice(String algorithm,String fingerprint){
        @Override public String toString(){return (algorithm.equals("ssh-ed25519")?"Ed25519":"RSA")+"   "+fingerprint;}
    }
    private final Path home, socket;
    public AgentSource(Path home){this.home=home;socket=home.resolve(RELATIVE);}
    private List<Identity> keys()throws Exception{
        // The path must be the socket itself: no symlink at any level, and owned like the home folder.
        if(!Files.exists(socket,LinkOption.NOFOLLOW_LINKS)||!socket.toRealPath().equals(socket)||
           ((int)Files.getAttribute(socket,"unix:mode",LinkOption.NOFOLLOW_LINKS)&0170000)!=0140000||
           !Files.getOwner(socket,LinkOption.NOFOLLOW_LINKS).equals(Files.getOwner(home)))
            throw new IllegalStateException("无法访问 1Password SSH Agent");
        var repo=new AgentIdentityRepository(new SSHAgentConnector(socket));
        return repo.getIdentities().stream()
            .filter(k->Set.of("ssh-ed25519","ssh-rsa").contains(k.getAlgName()) && k.getPublicKeyBlob()!=null).toList();
    }
    private static Choice describe(Identity id){return new Choice(id.getAlgName(),Routes.fingerprint(id.getPublicKeyBlob()));}
    public List<Choice> list()throws Exception{
        return keys().stream().map(AgentSource::describe).distinct().toList();
    }
    public Identity lookup(Routes.Binding b)throws Exception{
        Choice wanted=new Choice(b.algorithm(),b.key());
        return keys().stream().filter(i->wanted.equals(describe(i))).findFirst().orElseThrow();
    }
}
