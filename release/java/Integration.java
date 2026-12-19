package fsagent;
import fsagent.Routes.*;
import javax.swing.*;
import java.awt.*;
import java.nio.file.*;
import java.util.concurrent.*;

public final class Integration {
    private static Routes rules;
    private static AgentSource agent;
    private static JFrame owner;
    private static KeyDialog dialog;
    public static void setup(Path state, Path home)throws Exception{
        if(rules!=null)throw new IllegalStateException();
        rules=new Routes(state);
        agent=new AgentSource(home);
    }
    public static Routes routes(){return rules;}
    public static AgentSource source(){return agent;}
    static void show(){
        if(dialog==null||!dialog.isDisplayable())dialog=new KeyDialog(owner,rules,agent);
        dialog.setVisible(true); dialog.toFront();
    }
    public static void attach(){
        SwingUtilities.invokeLater(()->{
            var timer=new Timer(550,null);
            timer.addActionListener(evt->{
                for(Frame f:Frame.getFrames()){
                    if(!(f instanceof JFrame frame)||!frame.isShowing()||frame.getTitle()==null||!frame.getTitle().startsWith("FinalShell"))continue;
                    owner=frame;
                    JMenuBar bar=frame.getJMenuBar();
                    if(bar==null){bar=new JMenuBar();frame.setJMenuBar(bar);}
                    JMenu menu=new JMenu("1Password");
                    var item=menu.add("管理服务器密钥…");
                    item.setAccelerator(KeyStroke.getKeyStroke("meta shift K"));
                    item.addActionListener(e->show());
                    bar.add(menu);
                    frame.getRootPane().getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW)
                         .put(KeyStroke.getKeyStroke("meta shift K"),"fsagent.keys");
                    frame.getRootPane().getActionMap().put("fsagent.keys",new AbstractAction(){
                        public void actionPerformed(java.awt.event.ActionEvent e){show();}
                    });
                    frame.revalidate();bar.repaint();timer.stop();
                    break;
                }
            });
            timer.start();
        });
    }
    public static SecurityException reject(String text){
        SwingUtilities.invokeLater(()->JOptionPane.showMessageDialog(owner,text,"FinalShell Agent",JOptionPane.WARNING_MESSAGE));
        return new SecurityException(text);
    }
    public static Binding pin(Binding selected,String fingerprint){
        FutureTask<Binding> ask=new FutureTask<>(()->{
            var info=new JTextArea(selected.target()+"\n\n主机公钥指纹\n"+fingerprint+
                "\n\n请先向管理员或从可信渠道核对指纹。\n确认后仅为这个目标保存主机指纹，再向 1Password 请求签名。");
            info.setEditable(false);info.setOpaque(false);
            Object[] buttons={"取消连接","已核对，保存并继续"};
            int decision=JOptionPane.showOptionDialog(owner,info,"首次绑定 · 核对服务器身份",
                JOptionPane.DEFAULT_OPTION,JOptionPane.WARNING_MESSAGE,null,buttons,buttons[0]);
            if(decision!=1)throw new CancellationException();
            Binding pinned=new Binding(selected.target(),selected.key(),selected.algorithm(),fingerprint);
            rules.update(selected.target(),selected,pinned);
            if(dialog!=null&&dialog.isDisplayable())dialog.pinned(pinned);
            return pinned;
        });
        if(SwingUtilities.isEventDispatchThread())ask.run();else SwingUtilities.invokeLater(ask);
        try{return ask.get();}
        catch(InterruptedException e){Thread.currentThread().interrupt();throw new SecurityException("Interrupted");}
        catch(ExecutionException e){throw new SecurityException("Host not confirmed");}
    }
}
