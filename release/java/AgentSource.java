package fsagent;
import com.jcraft.jsch.*;
import java.io.IOException;
import java.net.StandardProtocolFamily;
import java.net.UnixDomainSocketAddress;
import java.nio.channels.SocketChannel;
import java.nio.file.*;
import java.util.*;

public final class AgentSource {
    public static final String RELATIVE="Library/Group Containers/2BUA8C4S2C.com.1password/t/agent.sock";
    public record Choice(String algorithm,String fingerprint){
        @Override public String toString(){return (algorithm.equals("ssh-ed25519")?"Ed25519":"RSA")+"   "+fingerprint;}
    }
    /** Nothing answers on the agent socket: 1Password is not running, or its SSH agent is turned off. */
    public static final class Asleep extends Exception{}
    // The agent lives inside the 1Password app. When the app is not running it is opened once, in the
    // background, and the connection waits this long for the agent and the bound key to appear.
    static volatile long WAKE_MS=20_000;
    static volatile Runnable WAKE=AgentSource::open;
    private final Path home, socket;
    public AgentSource(Path home){this.home=home;socket=home.resolve(RELATIVE);}
    private static void open(){
        try{
            var launch=new ProcessBuilder("/usr/bin/open","-g","-b","com.1password.1password");
            launch.environment().clear();
            launch.redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.DISCARD).start();
        }catch(IOException|RuntimeException unavailable){}
    }
    private void check()throws Exception{
        // The path must be the socket itself: no symlink at any level, and owned like the home folder.
        if(!Files.exists(socket,LinkOption.NOFOLLOW_LINKS)||!socket.toRealPath().equals(socket)||
           ((int)Files.getAttribute(socket,"unix:mode",LinkOption.NOFOLLOW_LINKS)&0170000)!=0140000||
           !Files.getOwner(socket,LinkOption.NOFOLLOW_LINKS).equals(Files.getOwner(home)))
            throw new IllegalStateException("无法访问 1Password SSH Agent");
    }
    // A missing socket or a refused connection means the app is not running. A socket that fails
    // the checks above is an error, never a reason to start anything.
    private boolean answering()throws Exception{
        if(!Files.exists(socket,LinkOption.NOFOLLOW_LINKS))return false;
        check();
        try(var probe=SocketChannel.open(StandardProtocolFamily.UNIX)){
            probe.connect(UnixDomainSocketAddress.of(socket));return true;
        }catch(IOException refused){return false;}
    }
    private List<Identity> keys()throws Exception{
        check();
        var repo=new AgentIdentityRepository(new SSHAgentConnector(socket));
        return repo.getIdentities().stream()
            .filter(k->Set.of("ssh-ed25519","ssh-rsa").contains(k.getAlgName()) && k.getPublicKeyBlob()!=null).toList();
    }
    private static Choice describe(Identity id){return new Choice(id.getAlgName(),Routes.fingerprint(id.getPublicKeyBlob()));}
    public List<Choice> list()throws Exception{
        return keys().stream().map(AgentSource::describe).distinct().toList();
    }
    private Optional<Identity> find(Routes.Binding b)throws Exception{
        Choice wanted=new Choice(b.algorithm(),b.key());
        return keys().stream().filter(i->wanted.equals(describe(i))).findFirst();
    }
    public Identity lookup(Routes.Binding b)throws Exception{
        if(answering())return find(b).orElseThrow();
        WAKE.run();
        long end=System.nanoTime()+WAKE_MS*1_000_000;
        while(System.nanoTime()<end){
            Thread.sleep(250);
            // Right after starting, the agent may answer before it has loaded its keys.
            if(answering()){var key=find(b);if(key.isPresent())return key.get();}
        }
        if(!answering())throw new Asleep();
        return find(b).orElseThrow();
    }
}
