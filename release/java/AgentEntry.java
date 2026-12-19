import fsagent.Integration;
import java.nio.file.*;
import java.nio.channels.*;
import java.util.*;

public final class AgentEntry {
    public static void main(String[] args)throws Exception{
        NativeAgent.requireReady();
        if(args.length!=0)throw new IllegalArgumentException();
        Path state=Path.of(System.getProperty("user.home")).getParent();
        FileChannel channel=FileChannel.open(state.resolve("running.lock"),StandardOpenOption.CREATE,
            StandardOpenOption.WRITE, LinkOption.NOFOLLOW_LINKS);
        FileLock lock=channel.tryLock();
        if(lock==null)throw new IllegalStateException("Already running");
        Runtime.getRuntime().addShutdownHook(new Thread(()->{
            try{ lock.close();channel.close(); }catch(Exception ignored){}
        }));
        Integration.attach();
        st.main(new String[0]);
    }
}
