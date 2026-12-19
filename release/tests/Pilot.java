import java.net.*;
import javax.swing.*;
import java.awt.*;
import java.awt.event.*;
import java.nio.file.*;
import java.util.*;
import java.util.List;
import java.security.MessageDigest;

/** Events are dispatched only to Swing components of this process. No host keystrokes. */
public final class Pilot {
    static List<Component> nodes(Container parent) {
        var all=new ArrayList<Component>();
        for(Component c:parent.getComponents())if(c.isShowing()){
            all.add(c); if(c instanceof Container sub)all.addAll(nodes(sub));
        }
        return all;
    }
    static void click(Component c,int x,int y,int count) {
        long now=System.currentTimeMillis();
        for(int i=1;i<=count;i++){
            for(int kind:new int[]{MouseEvent.MOUSE_PRESSED,MouseEvent.MOUSE_RELEASED,MouseEvent.MOUSE_CLICKED}){
                int mask=kind==MouseEvent.MOUSE_PRESSED?InputEvent.BUTTON1_DOWN_MASK:0;
                c.dispatchEvent(new MouseEvent(c,kind,now++,mask,x,y,i,false,MouseEvent.BUTTON1));
            }
        }
    }
    static String title(Window w){
        return w instanceof Frame f?f.getTitle():w instanceof Dialog d?d.getTitle():"";
    }
    static boolean editing,edited,trust;
    static String pin;
    static boolean opened,selected,accepted,done,menu,hinted,ending;
    static String mode=System.getProperty("it.mode");
    static boolean enrollment=Set.of("mixed","inspect","touch").contains(mode);
    static Path base=Path.of(System.getProperty("fsagent.base"));
    static void complete(String why){System.out.println("RESULT "+why);Runtime.getRuntime().halt(0);}
    static long lastOpen;
    static void step(){
        for(Window w:Window.getWindows()){
            if(!w.isShowing())continue;
            if(w.getClass().getName().equals("iw") && title(w).contains("帮助")){w.dispose();continue;}
            if("首次绑定 · 核对服务器身份".equals(title(w)) && w instanceof JDialog && !trust){
                var components=nodes(w);
                if(!components.stream().anyMatch(c->c instanceof JTextArea a&&a.getText().contains(pin)))fail("bad first pin");
                boolean yes="editor".equals(mode)||"touch".equals(mode)||"mixed".equals(mode);
                String answer=yes?"已核对，保存并继续":"取消连接";
                for(Component c:components)if(c instanceof JButton b&&answer.equals(b.getText())){
                    System.out.println("CHECK first host verified");trust=true;b.doClick();
                    if(!yes){
                        var end=new javax.swing.Timer(2000,e->complete("cancel-pin"));
                        end.setRepeats(false);end.start();
                    }
                    return;
                }
            }
            if("FinalShell Agent".equals(title(w)) && w instanceof JDialog){
                for(Component item:nodes(w))if(item instanceof JLabel||item instanceof JTextArea){
                    String msg=item instanceof JLabel text?String.valueOf(text.getText()):((JTextArea)item).getText();
                    if(msg.contains("正在等待 1Password")&&!hinted){
                        hinted=true;System.out.println("CHECK waiting hint shown");
                        if(mode.equals("stall-stop")){
                            for(Component c:nodes(w))if(c instanceof JButton b&&"停止等待".equals(b.getText())){b.doClick();settle();return;}
                            fail("no stop button");
                        }
                    }
                    if(msg.contains("没有回应")){
                        if(!mode.equals("stall"))fail("unexpected timeout notice");
                        if(!ending){settle();return;}
                    }
                    if(msg.contains("主机指纹不匹配"))complete("bad-pin");
                    if(msg.contains("找不到已绑定"))complete("alias".equals(mode)?"alias":"missing");
                    if(msg.contains("1Password 没有应答"))complete("offline");
                    if(msg.contains("服务器未接受"))complete("rejected");
                    if(msg.contains("未返回签名"))complete("denied");
                    if(msg.contains("把认证方法改为"))complete("password-block");
                }
            }
            if(title(w).contains("选择私钥")&&mode.equals("unbound"))complete("unbound");
            if(title(w).contains("选择私钥")||title(w).contains("登录-密码"))fail("unexpected credentials dialog");
            if(w instanceof JDialog d&&"安全警告".equals(d.getTitle())){
                var items=nodes(d);
                boolean same=items.stream().anyMatch(c->c instanceof JLabel l && pin.equals(l.getText().strip()));
                if(!same)fail("unconfirmed host fingerprint");
                if(!accepted){
                    for(Component c:items)if(c instanceof JButton b&&"只接受本次".equals(b.getText())){
                        System.out.println("CHECK ephemeral host verified");accepted=true;b.doClick();return;
                    }
                }
                return;
            }
            if(!selected&&"连接管理器".equals(title(w))){
                for(var c:nodes(w))if(c instanceof JTree tree && tree.getRowCount()==2){
                    Rectangle r=tree.getRowBounds(1);
                    selected=true;System.out.println("CHECK native double click");
                    click(tree,r.x+32,r.y+r.height/2,2);return;
                }
                return;
            }
        }
        for(Frame f:Frame.getFrames())if(f.isShowing()&&f.getTitle().startsWith("FinalShell 4.6.5")){
            if(!menu && f instanceof JFrame frame && frame.getJMenuBar()!=null){
               var bar=frame.getJMenuBar();
               for(int i=0;i<bar.getMenuCount();i++)if(bar.getMenu(i)!=null&&"1Password".equals(bar.getMenu(i).getText())){
                   menu=true; System.out.println("CHECK native extension menu");
               }
            }
            if(!menu)continue;
            if(("editor".equals(mode)||enrollment)&&!edited){
                if(!editing){
                    var bar=((JFrame)f).getJMenuBar();
                    for(int i=0;i<bar.getMenuCount();i++)if(bar.getMenu(i)!=null&&"1Password".equals(bar.getMenu(i).getText())){
                        editing=true;bar.getMenu(i).getItem(0).doClick();return;
                    }
                }
                try{
                    edited=enrollment?fsagent.Editor.enrollment(mode):fsagent.Editor.exercise();
                    if(edited && mode.equals("inspect"))complete("inspected");
                }catch(Throwable e){e.printStackTrace();fail("editor");}
                return;
            }
            if(!selected && (!opened||System.currentTimeMillis()-lastOpen>2500)){
                for(var c:nodes(f)){
                    if((c instanceof JLabel j && "\uf115".equals(j.getText())) ||
                       (c instanceof AbstractButton b && "\uf115".equals(b.getText()))){
                         opened=true;lastOpen=System.currentTimeMillis();
                         System.out.println("CHECK connection manager");click(c,8,8,1);return;
                    }
                }
            }
            if(accepted&&!done)for(var c:nodes(f))if(c instanceof JTable tab && tab.getRowCount()==1 && tab.getColumnCount()==6){
                var cell=tab.prepareRenderer(tab.getCellRenderer(0,0),0,0);
                if(cell instanceof JLabel label&&"loop-only.txt".equals(label.getText().strip())){
                    System.out.println("CHECK native SFTP file shown");done=true;
                    var close=new javax.swing.Timer(2300,e->{complete("connected");});
                    close.setRepeats(false); close.start(); return;
                }
            }
        }
    }
    // After the wait ends, the signing request must be gone and no credentials dialog may follow.
    static void settle(){
        ending=true;
        var end=new javax.swing.Timer(1500,e->{
            if(!hinted)fail("no waiting hint");
            if(Thread.getAllStackTraces().keySet().stream().anyMatch(t->t.isAlive()&&"fsagent-sign".equals(t.getName())))fail("signing request still pending");
            System.out.println("CHECK signing request stopped");complete(mode);
        });
        end.setRepeats(false);end.start();
    }
    static void fail(String reason){System.out.println("CHECK stopped "+reason);Runtime.getRuntime().halt(70);}
    public static void premain(String options) throws Exception {
        if(!base.toString().matches("/private/tmp/fa-[A-Za-z0-9_-]+"))throw new SecurityException();
        try(var file=Files.newInputStream(base.resolve("blocked"))){throw new SecurityException("not sandboxed");}
        catch(FileSystemException e){if(!e.getReason().contains("not permitted")&&!e.getReason().contains("Permission denied"))throw e;}
        try(Socket s=new Socket()){
          s.connect(new InetSocketAddress("127.0.0.1",54980),300);
          throw new SecurityException("unexpected other port");
        }catch(SocketException e){if(!e.getMessage().contains("not permitted")&&!e.getMessage().contains("Permission denied"))throw e;}
        System.out.println("CHECK sandbox");
        // Never start a real program from a test. Record the request, and keep the wait short.
        try{
            Class<?> source=Class.forName("fsagent.AgentSource");
            var wait=source.getDeclaredField("WAKE_MS");wait.setAccessible(true);wait.setLong(null,3000L);
            var how=source.getDeclaredField("WAKE");how.setAccessible(true);
            Path flag=Path.of(System.getProperty("user.home")).getParent().resolve("wake.requested");
            how.set(null,(Runnable)()->{
                try{Files.writeString(flag,"1");}catch(Exception e){System.out.println("CHECK wake flag failed");}
                System.out.println("CHECK wake requested");
            });
        }catch(ReflectiveOperationException e){System.out.println("CHECK no wake settings in this build");}
        // The host is already known to the client, so no host key question will come up.
        if("known-rsa-pinned".equals(mode))accepted=true;
        if(mode.startsWith("stall")){
            // Shorten the waits so the scenario fits its time budget.
            try{
                Class<?> c=Class.forName("fsagent.Integration");
                for(var e:Map.of("HINT_MS",2000L,"LIMIT_MS",7000L).entrySet()){
                    var f=c.getDeclaredField(e.getKey());f.setAccessible(true);f.setLong(null,e.getValue());
                }
                System.out.println("CHECK short waits set");
            }catch(ReflectiveOperationException e){System.out.println("CHECK no wait settings in this build");}
        }

        byte[] host=Base64.getDecoder().decode(Files.readString(base.resolve("input/host.pub")).strip().split("\\s+")[1]);
        pin="SHA256:"+Base64.getEncoder().withoutPadding().encodeToString(MessageDigest.getInstance("SHA-256").digest(host));
        Thread.ofPlatform().daemon(true).start(()->{
            try{
                Thread.sleep(3600);
                for(int i=0;i<("touch".equals(mode)?650:95);i++) {

                    SwingUtilities.invokeAndWait(Pilot::step);
                    if(i==42&&!selected) {
                        SwingUtilities.invokeAndWait(()->{
                            for(Window w:Window.getWindows())if(w.isShowing())System.out.println("CHECK window "+w.getClass().getName()+" "+title(w));
                        });
                        fail("no synthetic connection");
                    }
                    if(i==92&&!accepted)fail("host key not confirmed");
                    Thread.sleep(220);
                }
            }catch(Exception e){System.out.println("CHECK event error "+e.getClass().getSimpleName());}
            fail("timeout");
        });

    }
}
