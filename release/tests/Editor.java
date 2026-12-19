package fsagent;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.nio.file.*;
import java.nio.file.attribute.PosixFilePermissions;
import javax.imageio.ImageIO;
import javax.swing.*;
import fsagent.Routes.*;

/** Exercise the same editor opened from the real client's menu, against mock identities. */
public final class Editor {
    static void require(boolean flag,String step){
        if(!flag)throw new AssertionError("editor "+step);
        System.out.println("CHECK editor "+step);
    }
    static void form(KeyDialog d,String host,String port,String user,int index){
        d.host.setText(host);d.port.setText(port);d.user.setText(user);
        d.pin.setText("");d.keys.setSelectedIndex(index);d.save.doClick();
    }
    static boolean press(Container root,String name){
        for(Component c:root.getComponents()){
            if(c instanceof JButton b && name.equals(b.getText())){b.doClick();return true;}
            if(c instanceof Container p && press(p,name))return true;
        }
        return false;
    }
    static void confirm(JButton action){
        SwingUtilities.invokeLater(()->{
            for(Window w:Window.getWindows())
                if(w instanceof JDialog dlg && w.isShowing() && "确认修改".equals(dlg.getTitle()) && press(dlg,"确认"))return;
        });
        action.doClick();
    }
    static boolean refreshed;
    public static boolean exercise()throws Exception{
        for(Window w:Window.getWindows())if(w instanceof KeyDialog d && w.isShowing()){
            if(!d.refresh.isEnabled())return false;
            require(d.keys.getItemCount()==2 && !d.save.isEnabled(),"two choices, no implicit key");
            if(!refreshed){d.refresh.doClick();refreshed=true;return false;}
            int ed=d.keys.getItemAt(0).algorithm().equals("ssh-ed25519")?0:1, rsa=1-ed;
            var current=Integration.routes();
            var one=new Target("127.0.0.1",54982,"fstest");
            var two=new Target("EXAMPLE.COM.",2222,"other");
            var state=Path.of(System.getProperty("user.home")).getParent();
            var file=state.resolve("bindings.v1");
            require(new Target("[::1]",22,"user").equals(new Target("0:0:0:0:0:0:0:1",22,"user")),"IPv6");
            form(d,"127.0.0.1","65536","fstest",ed);
            require(current.all().isEmpty(),"port validation");
            form(d,"127.0.0.1","54982","fstest",ed);
            form(d,"127.0.0.1","54982","fstest",rsa);
            require(current.all().size()==1 && current.find(one).algorithm().equals("ssh-ed25519"),"duplicate blocked");
            form(d,"example.com","2222","other",rsa);
            require(new Routes(state).all().equals(current.all()) && current.find(two).algorithm().equals("ssh-rsa"),"persistence and DNS normalization");
            require(current.find(new Target("example.com",2222,"Other"))==null &&
                current.find(new Target("example.com",22,"other"))==null,"user and port isolation");
            require(PosixFilePermissions.toString(Files.getPosixFilePermissions(file)).equals("rw-------"),"private binding file");
            var stale=new Routes(state);
            d.table.setRowSelectionInterval(0,0);
            require(!d.host.isEditable() && d.keys.getSelectedIndex()==ed,"row selection");
            var content=d.getContentPane();
            var shot=new BufferedImage(content.getWidth(),content.getHeight(),BufferedImage.TYPE_INT_RGB);
            var g=shot.createGraphics();content.printAll(g);g.dispose();
            ImageIO.write(shot,"png",state.resolve("editor.png").toFile());
            d.keys.setSelectedIndex(rsa);confirm(d.save);
            require(current.find(one).algorithm().equals("ssh-rsa"),"replace key");
            try{stale.update(two,stale.find(two),null);throw new AssertionError("stale write");}
            catch(java.io.IOException ok){System.out.println("CHECK stale write blocked");}
            d.table.setRowSelectionInterval(0,0);d.keys.setSelectedIndex(ed);confirm(d.save);
            d.table.setRowSelectionInterval(1,1);confirm(d.remove);
            require(current.all().size()==1 && current.find(two)==null && current.find(one).algorithm().equals("ssh-ed25519"),"unbind only selected");
            try{Routes.parse(Files.readString(file)+Files.readString(file).split("\n")[1]+"\n");throw new AssertionError("duplicate file");}
            catch(java.io.IOException ok){System.out.println("CHECK corrupt file blocked");}
            d.dispose();return true;
        }
        return false;
    }
}
