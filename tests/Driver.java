import java.awt.*;
import javax.swing.*;
import java.nio.file.*;
import java.util.*;
public class Driver {
 static java.util.List<Component> nodes(Container parent) {
    var all=new ArrayList<Component>();
    for(Component c:parent.getComponents()){
      if(!c.isShowing())continue;
      all.add(c);if(c instanceof Container sub)all.addAll(nodes(sub));
    }
    return all;
 }
 static volatile boolean trusted; static volatile boolean matched; static volatile boolean shown; static volatile boolean chooser; static volatile boolean password;
 static void check(String pin){
   for(Window w:Window.getWindows())if(w.isShowing()&&w instanceof JDialog d&&"安全警告".equals(d.getTitle())){
      var items=nodes(d);
      boolean same=items.stream().anyMatch(c->c instanceof JLabel l&&pin.equals(l.getText().strip()));
      System.out.println("CHECK host fingerprint match="+same);
      trusted=true; matched=same;
      for(Component c:items)if(c instanceof JButton b && (same?"接受并保存":"取消").equals(b.getText())){b.doClick();return;}
   }
 }
 static Robot robot; static volatile boolean connected;
 static void connect(Container p){
    for(Component c:p.getComponents()){
      if(c instanceof JTree tree && tree.isShowing() && tree.getRowCount()==2) {

        Rectangle r=tree.getRowBounds(1);
        connected=true;click(c,r.x+34,r.y+r.height/2,2);System.out.println("DOUBLE_CLICK");return;
      }
      if(c instanceof Container k)connect(k);
    }
 }
 static void click(Component c,int x,int y,int n){
    Point loc=c.getLocationOnScreen();
    robot.mouseMove(loc.x+x,loc.y+y);
    for(int i=0;i<n;i++){
      robot.mousePress(1024);robot.delay(48);robot.mouseRelease(1024);robot.delay(60);
    }
 }
 static void open(Container p){
   for(Component c:p.getComponents()){
     if(c.isShowing() && (c instanceof JLabel j && "\uf115".equals(j.getText()) || c instanceof AbstractButton b && "\uf115".equals(b.getText()))){click(c,8,8,1);System.out.println("MANAGER");return;}
     if(c instanceof Container k)open(k);
   }
 }
 public static void main(String[]args)throws Exception {
  if(!"fsvm".equals(Files.readString(Path.of("/proc/sys/kernel/hostname")).strip())||!"/home/test".equals(System.getProperty("user.home")))throw new SecurityException();
  Thread.ofPlatform().daemon(true).start(()->{
   try{ robot=new Robot();Thread.sleep(4400);
    SwingUtilities.invokeAndWait(()->{
      for(Window w:Window.getWindows())if(w.isShowing()&&w.getClass().getName().equals("iw"))w.dispose();
      for(Frame f:Frame.getFrames()) if(f.isShowing() && f.getTitle().contains("FinalShell")){f.setBounds(30,50,1280,780);f.toFront();}
    });
    Thread.sleep(500);
    for(int tries=0;tries<8&&!connected;tries++) {
     SwingUtilities.invokeAndWait(()->{
       for(Window w:Window.getWindows())if(w.isShowing() && w.getClass().getName().equals("in")){connect(w);return;}
       for(Window w:Window.getWindows())if(w.isShowing() && w.getClass().getName().equals("iw"))w.dispose();
       for(Frame f:Frame.getFrames())if(f.isShowing()&&f.getTitle().contains("FinalShell"))open(f);
     });
     Thread.sleep(800);
    }
    String pin=Files.readAllLines(Path.of("/work/fingerprints")).get(0);
    for(int t=0;t<22&&!trusted;t++){
      Thread.sleep(160); SwingUtilities.invokeAndWait(()->check(pin));
    }
    Thread.sleep(2500);
    if(Files.readString(Path.of("events")).contains("SHELL")){
      robot.mouseMove(570,320);robot.mousePress(1024);robot.mouseRelease(1024);
      for(int code:new int[]{86,77,69,67,72,79,10}){robot.keyPress(code);robot.keyRelease(code);robot.delay(60);}
    }
    Thread.sleep(1600);
    SwingUtilities.invokeAndWait(()->{
       for(Window w:Window.getWindows()) if(w.isShowing()){
           String title=w instanceof Frame f?f.getTitle():w instanceof Dialog d?d.getTitle():"";
           if(title.contains("选择私钥")) chooser=true;
           if(title.contains("密码")) password=true;
           for(Component c:nodes(w))if(c instanceof JTable tab && tab.getRowCount()==1 && tab.getColumnCount()==6){
              var cell=tab.prepareRenderer(tab.getCellRenderer(0,0),0,0);
              if(cell instanceof JLabel label && "vm-proof.txt".equals(label.getText().strip())) shown=true;
           }
       }
    });
    String scenario=Files.readString(Path.of("/lab/scenario")).strip();
    System.out.println("CHECK file="+shown+" chooser="+chooser+" password="+password);
    if(!connected||!trusted||!matched||password) throw new IllegalStateException("Unexpected UI state");
    if(scenario.equals("allow")){
       if(!shown||chooser)throw new IllegalStateException("Missing file panel");
       var out=new java.io.ByteArrayOutputStream();
       javax.imageio.ImageIO.write(robot.createScreenCapture(new Rectangle(30,50,1280,780)), "png",out);
       System.out.println("PROOF_BEGIN");
       System.out.println(Base64.getMimeEncoder(1000,new byte[]{10}).encodeToString(out.toByteArray()));
       System.out.println("PROOF_END");
       // Close only the single synthetic session tab, within the VM's X display.
       System.out.println("CHECK closing tab");
       robot.mouseMove(371,93);robot.delay(180);
       robot.mousePress(1024);robot.delay(50);robot.mouseRelease(1024);
       Thread.sleep(800);
       SwingUtilities.invokeAndWait(()->{
         for(Window w:Window.getWindows())if(w.isShowing()){
           if(w instanceof Dialog) throw new IllegalStateException("Unconfirmed close");
           if(nodes(w).stream().anyMatch(c -> c instanceof JLabel l && "VM-Native".equals(l.getText())))
             throw new IllegalStateException("Session tab still visible");
         }
       });
       System.out.println("CHECK tab closed");
       Thread.sleep(1500);
    }else if(shown || chooser!=Set.of("control","excluded").contains(scenario)){
       throw new IllegalStateException("Unexpected credential fallback");
    }
    System.out.println("CHECK UI complete");
    System.out.flush();Runtime.getRuntime().halt(0);
   }catch(Exception e){e.printStackTrace();Runtime.getRuntime().halt(1);}
  });
  st.main(new String[0]);
 }
}
