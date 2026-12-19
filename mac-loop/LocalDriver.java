import com.MacGuard;
import javax.swing.*;
import java.awt.*;
import java.awt.event.*;
import java.nio.file.*;
import java.util.*;
import java.util.List;
import java.security.MessageDigest;

/** Events are dispatched only to Swing components of this process. No host keystrokes. */
public final class LocalDriver {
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
    static String pin;
    static boolean opened,selected,accepted,done;
    static long lastOpen;
    static void step(){
        for(Window w:Window.getWindows()){
            if(!w.isShowing())continue;
            if(w.getClass().getName().equals("iw") && title(w).contains("帮助")){w.dispose();continue;}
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
                    var close=new javax.swing.Timer(2300,e->{System.out.println("CHECK client finish");Runtime.getRuntime().halt(0);});
                    close.setRepeats(false); close.start(); return;
                }
            }
        }
    }
    static void fail(String reason){System.out.println("CHECK stopped "+reason);Runtime.getRuntime().halt(70);}
    public static void main(String[]args) throws Exception {
        MacGuard.requireReady();
        byte[] host=Base64.getDecoder().decode(Files.readString(MacGuard.INPUT.resolve("host.pub")).strip().split("\\s+")[1]);
        pin="SHA256:"+Base64.getEncoder().withoutPadding().encodeToString(MessageDigest.getInstance("SHA-256").digest(host));
        Thread.ofPlatform().daemon(true).start(()->{
            try{
                Thread.sleep(3600);
                for(int i=0;i<600;i++) {
                    if(Files.exists(MacGuard.INPUT.resolve("session-ended")))fail("server disconnected before login");
                    SwingUtilities.invokeAndWait(LocalDriver::step);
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
        st.main(new String[0]);
    }
}
