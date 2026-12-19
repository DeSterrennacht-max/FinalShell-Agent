package fsagent;
import fsagent.Routes.*;
import javax.swing.*;
import java.awt.*;
import java.awt.event.*;
import java.nio.file.*;
import java.util.concurrent.*;

public final class Integration {
    private static Routes rules;
    private static AgentSource agent;
    private static JFrame owner;
    private static KeyDialog dialog;
    // How long a signing request may stay unanswered before the user is told where to look,
    // and before the connection is stopped. The second stays below a usual server login limit.
    static volatile long HINT_MS=15_000, LIMIT_MS=90_000;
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
    /** Asks for one signature. 1Password shows no prompt when it does not see this app in front,
     *  so a silent wait gets a notice first and then ends the connection. Null means no signature. */
    public static byte[] sign(Callable<byte[]> request){
        var task=new FutureTask<>(request);
        var worker=new Thread(task,"fsagent-sign");
        worker.setDaemon(true);worker.start();
        JDialog[] notice={null};
        try{
            try{return task.get(HINT_MS,TimeUnit.MILLISECONDS);}catch(TimeoutException waiting){}
            SwingUtilities.invokeLater(()->{if(!task.isDone()){notice[0]=waiting(task);notice[0].setVisible(true);}});
            try{return task.get(LIMIT_MS-HINT_MS,TimeUnit.MILLISECONDS);}
            catch(TimeoutException silent){
                task.cancel(true);
                throw reject("1Password 在 "+LIMIT_MS/1000+" 秒内没有回应，已停止本次连接。请确认 1Password 已解锁，再重新连接。");
            }
        }catch(CancellationException stopped){throw new SecurityException("Signing stopped");}
        catch(ExecutionException failed){return null;}
        catch(InterruptedException e){task.cancel(true);Thread.currentThread().interrupt();throw new SecurityException("Interrupted");}
        finally{SwingUtilities.invokeLater(()->{if(notice[0]!=null)notice[0].dispose();});}
    }
    private static JDialog waiting(Future<?> task){
        var box=new JDialog(owner,"FinalShell Agent",false);
        var text=new JTextArea("正在等待 1Password 授权。\n\n如果没有看到指纹窗口，请点屏幕顶部菜单栏的 1Password 图标，\n查看是否有等待处理的 SSH 请求。");
        text.setEditable(false);text.setOpaque(false);text.setFocusable(false);
        text.setBorder(BorderFactory.createEmptyBorder(18,22,6,22));
        var stop=new JButton("停止等待");
        stop.addActionListener(e->task.cancel(true));
        var row=new JPanel(new FlowLayout(FlowLayout.RIGHT,14,12));
        row.add(stop);
        box.add(text,BorderLayout.CENTER);box.add(row,BorderLayout.SOUTH);
        box.setDefaultCloseOperation(WindowConstants.DO_NOTHING_ON_CLOSE);
        box.addWindowListener(new WindowAdapter(){@Override public void windowClosing(WindowEvent e){task.cancel(true);}});
        // Must not take the keyboard away from the 1Password prompt.
        box.setAutoRequestFocus(false);box.setResizable(false);
        box.pack();box.setLocationRelativeTo(owner);
        return box;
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
