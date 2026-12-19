package fsagent;

import fsagent.Routes.Binding;
import java.awt.*;
import java.awt.event.*;
import java.nio.file.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import javax.swing.*;

/** Send a single challenge from the foreground client. No focus changes to other apps. */
public final class Approval {
    private static final AtomicBoolean BUSY=new AtomicBoolean();
    private static final AtomicBoolean FIRST=new AtomicBoolean(true);
    private static final int SIGN_LIMIT=75, READY_LIMIT=45;
    private static native int frontmost();
    private static final class Native {
        static final boolean loaded=load();
        private static boolean load(){
            try{
                Path jar=Path.of(Approval.class.getProtectionDomain().getCodeSource().getLocation().toURI());
                Path lib=jar.resolveSibling("AgentFocus.dylib");
                if(!Files.isRegularFile(lib,LinkOption.NOFOLLOW_LINKS))return false;
                System.load(lib.toString());return true;
            }catch(Exception|LinkageError failure){return false;}
        }
    }
    static boolean foreground(){
        try{return Native.loaded && frontmost()==1;}
        catch(LinkageError failure){return false;}
    }
    private final Binding binding;
    private final FutureTask<byte[]> signature;
    private final CountDownLatch ready=new CountDownLatch(1);
    private final long started=System.nanoTime();
    private volatile long sent;
    private JDialog window;
    private Timer timer;
    private Approval(Binding binding,Callable<byte[]> job){
        this.binding=binding;
        signature=new FutureTask<>(()->{
            if(FIRST.get()||!foreground()){
                SwingUtilities.invokeLater(()->show(true));
                if(!ready.await(READY_LIMIT,TimeUnit.SECONDS))throw new TimeoutException();
            }
            if(Thread.currentThread().isInterrupted())throw new InterruptedException();
            if(Native.loaded && !foreground())throw new IllegalStateException("Lost focus");
            FIRST.set(false);
            sent=System.nanoTime();
            System.out.println(Native.loaded?"APPROVAL client foreground verified":"APPROVAL client confirmation");
            SwingUtilities.invokeLater(()->{
                Timer delay=new Timer(550,e->show(false));
                delay.setRepeats(false);delay.start();
            });
            return job.call();
        });
    }
    private void close(){
        if(timer!=null)timer.stop();
        if(window!=null)window.dispose();
    }
    private void show(boolean needsClick){
        if(signature.isDone()||window!=null)return;
        window=new JDialog(Integration.owner,"连接授权 · FinalShell Agent",false);
        window.setAutoRequestFocus(needsClick);
        window.setDefaultCloseOperation(WindowConstants.DO_NOTHING_ON_CLOSE);
        var panel=new JPanel(new BorderLayout(0,12));
        panel.setBorder(BorderFactory.createEmptyBorder(18,22,16,22));
        var details=new JTextArea(binding.target()+"\n"+binding.key());
        details.setEditable(false);details.setOpaque(false);
        var state=new JLabel("请核对目标和公钥，保持本窗口在前台，点击「继续登录」。");
        var help=new JTextArea("仅在 1Password 中批准签名。若未见弹窗，请点屏幕顶部的\n1Password 菜单栏图标，查看是否有等待中的 SSH 请求。");
        help.setEditable(false);help.setOpaque(false);
        var info=new JPanel(new BorderLayout(0,12));
        info.add(state,BorderLayout.NORTH);info.add(help);
        var buttons=new JPanel(new FlowLayout(FlowLayout.RIGHT,6,0));
        var cancel=new JButton("停止等待");
        var proceed=new JButton("继续登录");
        var more=new JButton("未见弹窗？");
        cancel.addActionListener(e->signature.cancel(true));
        proceed.addActionListener(e->{
            if(signature.isDone()||ready.getCount()==0)return;
            if(Native.loaded?!foreground():!window.isFocused()){
                state.setText("请先点选这个 FinalShell 窗口，再点击「继续登录」。");return;
            }
            proceed.setEnabled(false);
            proceed.setVisible(false);more.setVisible(true);
            state.setText("等待 1Password 返回签名，切勿批准不明请求。");
            ready.countDown();
        });
        more.addActionListener(e->{
            help.setText("在 1Password 菜单栏中查找「SSH request waiting…」并核对密钥。\n如果没有待处理请求，请停止等待，核对 1Password 后手动重连。");
            window.pack();
        });
        window.addWindowListener(new WindowAdapter(){
            public void windowClosing(WindowEvent e){signature.cancel(true);}
        });
        buttons.add(cancel);buttons.add(proceed);buttons.add(more);
        proceed.setVisible(needsClick);more.setVisible(!needsClick);
        panel.add(details,BorderLayout.NORTH);panel.add(info);panel.add(buttons,BorderLayout.SOUTH);
        window.setContentPane(panel);window.pack();
        window.setSize(Math.max(550,window.getWidth()),window.getHeight());
        window.setLocationRelativeTo(Integration.owner);
        window.setVisible(true);
        timer=new Timer(250,e->{
            if(signature.isDone()){close();return;}
            long now=System.nanoTime(),when=sent;
            if(when!=0){
                long remaining=SIGN_LIMIT-TimeUnit.NANOSECONDS.toSeconds(now-when);
                state.setText("等待 1Password 签名  ·  剩余 "+Math.max(0,remaining)+" 秒");
                if(remaining<=0)expire();
            }else{
                long remaining=READY_LIMIT-TimeUnit.NANOSECONDS.toSeconds(now-started);
                window.setTitle("连接授权 · FinalShell Agent  ·  "+Math.max(0,remaining)+" 秒");
            }
        });
        timer.start();
    }
    private void expire(){
        if(signature.cancel(true))Integration.reject("等待 1Password 授权超时。已停止连接，请核对授权状态后手动重连。");
    }
    public static byte[] request(Binding binding,Callable<byte[]> job){
        if(SwingUtilities.isEventDispatchThread())throw Integration.reject("请在后台连接线程请求签名。");
        if(!BUSY.compareAndSet(false,true))
            throw Integration.reject("另一个连接正在等待 1Password 授权，请在完成后重新连接。");
        Approval pending=new Approval(binding,job);
        Thread.ofPlatform().name("FSAgent-Sign").daemon().start(()->{
            try{pending.signature.run();}finally{BUSY.set(false);}
        });
        try{
            byte[] answer;
            while(true){
                try{answer=pending.signature.get(500,TimeUnit.MILLISECONDS);break;}
                catch(TimeoutException waiting){
                    long when=pending.sent;
                    if(when!=0 && System.nanoTime()-when>=TimeUnit.SECONDS.toNanos(SIGN_LIMIT))pending.expire();
                }
            }
            if(answer==null||answer.length==0)
                throw Integration.reject("1Password 未返回签名。已停止连接，请核对授权状态后手动重连。");
            return answer;
        }catch(CancellationException e){
            throw new SecurityException("Authorization cancelled");
        }catch(InterruptedException e){
            Thread.currentThread().interrupt();throw new SecurityException("Connection interrupted");
        }catch(ExecutionException e){
            if(e.getCause() instanceof TimeoutException)
                throw Integration.reject("等待连接确认超时。未向 1Password 请求签名。");
            throw Integration.reject("窗口失去焦点、签名中断或绑定已变化。请核对后手动重连。");
        }finally{
            pending.signature.cancel(true);
            SwingUtilities.invokeLater(pending::close);
        }
    }
}
