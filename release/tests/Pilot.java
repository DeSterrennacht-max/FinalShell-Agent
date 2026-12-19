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
    static int focusAttempts;
    static boolean waiting,editing,edited,trust;
    static String pin;
    static boolean opened,selected,accepted,done,menu;
    static String mode=System.getProperty("it.mode");
    static boolean enrollment=Set.of("mixed","inspect","touch").contains(mode);
    static Path base=Path.of(System.getProperty("fsagent.base"));
    static void complete(String why){System.out.println("RESULT "+why);Runtime.getRuntime().halt(0);}
    static long lastOpen;
    static void step(){
        for(Window w:Window.getWindows()){
            if(!w.isShowing())continue;
            if(w.getClass().getName().equals("iw") && title(w).contains("帮助")){w.dispose();continue;}
            if(title(w).startsWith("连接授权 · FinalShell Agent")){
                for(Component c:nodes(w))if(c instanceof JButton b && "继续登录".equals(b.getText())){
                    if(!mode.equals("touch")&&!w.isFocused() && ++focusAttempts%12==1){
                        System.out.println("CHECK request test focus "+w.isActive()+" "+b.isEnabled());
                        if(Desktop.isDesktopSupported()&&Desktop.getDesktop().isSupported(Desktop.Action.APP_REQUEST_FOREGROUND))
                            Desktop.getDesktop().requestForeground(true);
                        w.toFront();w.requestFocus();
                    }
                    if(!mode.equals("touch")&&w.isFocused()){
                        b.doClick();
                        if(!b.isEnabled())System.out.println("CHECK foreground proceed");
                    }
                    return;
                }
            }
            if(title(w).startsWith("连接授权 · FinalShell Agent") && !waiting){
                waiting=true;
                System.out.println("CHECK waiting indicator");
                if("stalled".equals(mode)||"slow".equals(mode)){
                    for(Component c:nodes(w))if(c instanceof JButton b && "未见弹窗？".equals(b.getText())){
                        b.doClick();System.out.println("CHECK show without replay");break;
                    }
                    if("stalled".equals(mode))for(Component c:nodes(w))if(c instanceof JButton b && "停止等待".equals(b.getText())){
                        b.doClick();var end=new javax.swing.Timer(1800,e->complete("stalled"));end.setRepeats(false);end.start();return;
                    }
                }
            }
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
                for(Component item:nodes(w))if(item instanceof JLabel text){
                    String msg=String.valueOf(text.getText());
                    if(msg.contains("主机指纹不匹配"))complete("bad-pin");
                    if(msg.contains("找不到已绑定"))complete(mode.equals("offline")?"offline":"missing");
                    if(msg.contains("服务器未接受"))complete("rejected");
                    if(msg.contains("授权超时"))complete("expiry");
                    if(msg.contains("未返回签名"))complete("denied");
                    if(msg.contains("请在 FinalShell"))complete("password-block");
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
            if(mode.equals("inspect"))return;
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

        byte[] host=Base64.getDecoder().decode(Files.readString(base.resolve("input/host.pub")).strip().split("\\s+")[1]);
        pin="SHA256:"+Base64.getEncoder().withoutPadding().encodeToString(MessageDigest.getInstance("SHA-256").digest(host));
        Thread.ofPlatform().daemon(true).start(()->{
            try{
                Thread.sleep(3600);
                for(int i=0;i<(Set.of("touch","expiry").contains(mode)?650:95);i++) {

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
