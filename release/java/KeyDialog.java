package fsagent;
import fsagent.Routes.*;
import fsagent.AgentSource.Choice;
import java.awt.*;
import java.util.List;
import javax.swing.*;
import javax.swing.table.*;
import javax.swing.border.*;

final class KeyDialog extends JDialog {
    private final Routes store;
    private final AgentSource source;
    private final DefaultTableModel rows=new DefaultTableModel(new String[]{"服务器","端口","用户名","密钥","主机核对"},0){
        public boolean isCellEditable(int row,int col){return false;}
    };
    final JTable table=new JTable(rows);
    final JTextField host=new JTextField(), user=new JTextField(), port=new JTextField("22"), pin=new JTextField();
    final JComboBox<Choice> keys=new JComboBox<>();
    final JLabel status=new JLabel("正在读取 1Password 中可用的公钥…");
    final JButton save=new JButton("保存绑定"),remove=new JButton("解除绑定"),refresh=new JButton("刷新密钥");
    private List<Binding> data;
    KeyDialog(JFrame frame,Routes rules,AgentSource source){
        super(frame,"1Password · 服务器密钥",false);
        this.store=rules;this.source=source;
        setDefaultCloseOperation(DISPOSE_ON_CLOSE);
        var box=new JPanel(new BorderLayout(0,16));
        box.setBorder(new EmptyBorder(22,24,20,24));setContentPane(box);
        JPanel heading=new JPanel(new GridLayout(2,1,0,4));
        JLabel h=new JLabel("服务器密钥");h.setFont(h.getFont().deriveFont(Font.BOLD,23f));
        heading.add(h);
        heading.add(new JLabel("在 FinalShell 中选择公钥认证。下列连接会由 1Password 签名，其他连接沿用原认证方式。"));
        box.add(heading,BorderLayout.NORTH);
        table.setRowHeight(30);table.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        table.getTableHeader().setReorderingAllowed(false);table.setFillsViewportHeight(true);
        table.getColumnModel().getColumn(0).setPreferredWidth(205);
        table.getColumnModel().getColumn(1).setPreferredWidth(46);
        table.getColumnModel().getColumn(3).setPreferredWidth(208);
        table.getSelectionModel().addListSelectionListener(e->{if(!e.getValueIsAdjusting())select();});
        var middle=new JPanel(new BorderLayout(0,10));
        middle.add(new JScrollPane(table),BorderLayout.CENTER);
        var tools=new JPanel(new FlowLayout(FlowLayout.LEFT,4,0));
        var add=new JButton("新增绑定");
        add.addActionListener(e->{table.clearSelection();reset();host.requestFocusInWindow();});
        remove.addActionListener(e->unbind()); tools.add(add); tools.add(remove);
        middle.add(tools,BorderLayout.SOUTH);box.add(middle,BorderLayout.CENTER);
        var fields=new JPanel(new GridBagLayout());
        var c=new GridBagConstraints();c.fill=GridBagConstraints.HORIZONTAL;c.insets=new Insets(3,3,3,4);
        String[] labels={"主机名或 IP 地址","端口","SSH 用户名"};
        JTextField[] inputs={host,port,user};
        for(int i=0;i<3;i++){
            c.gridx=i;c.gridy=0;c.weightx=i==0?.53:i==1?.15:.32;
            fields.add(new JLabel(labels[i]),c);c.gridy=1;
            inputs[i].setColumns(i==1?5:15);fields.add(inputs[i],c);
        }
        c.gridx=0;c.gridwidth=3;c.weightx=1;c.gridy=2;fields.add(new JLabel("1Password 密钥 · 公钥指纹"),c);
        keys.setFont(new Font(Font.MONOSPACED,Font.PLAIN,13));
        c.gridy=3;fields.add(keys,c);c.gridy=4;
        fields.add(new JLabel("服务器主机指纹 · 可留空，首次连接时须另行核对"),c);
        pin.setFont(keys.getFont());c.gridy=5;fields.add(pin,c);
        c.gridy=6;fields.add(status,c);
        var bottom=new JPanel(new BorderLayout());bottom.add(refresh,BorderLayout.WEST);
        var right=new JPanel(new FlowLayout(FlowLayout.RIGHT,4,0));
        var close=new JButton("关闭");close.addActionListener(e->dispose());
        right.add(close);right.add(save);bottom.add(right,BorderLayout.EAST);
        c.gridy=7;c.insets=new Insets(10,0,0,0);fields.add(bottom,c);box.add(fields,BorderLayout.SOUTH);
        save.addActionListener(e->save());refresh.addActionListener(e->refresh());
        keys.addActionListener(e->save.setEnabled(refresh.isEnabled()&&keys.getSelectedIndex()>=0));
        getRootPane().setDefaultButton(save);
        setSize(800,656);setMinimumSize(new Dimension(765,610));setLocationRelativeTo(frame);
        reload();refresh();
    }
    private Binding current(){
        int i=table.getSelectedRow();
        return i<0||i>=data.size()?null:data.get(i);
    }
    void pinned(Binding now){
        int i=0;
        for(Binding old:data){
            if(old.target().equals(now.target())){
                rows.setValueAt("已固定",i,4);
                data=store.all();
                if(table.getSelectedRow()==i){
                    pin.setText(now.hostKey());
                    status.setText("已保存核对过的服务器主机指纹。");
                }
                return;
            }
            i++;
        }
    }
    private void reload(){
        table.clearSelection();rows.setRowCount(0); data=store.all();
        for(var b:data){
            var t=b.target();
            rows.addRow(new Object[]{t.host(),t.port(),t.user(),(b.algorithm().equals("ssh-rsa")?"RSA":"Ed25519")+" · …"+b.key().substring(40),
                        b.hostKey().isEmpty()?"待确认":"已固定"});
        }
        reset();
    }
    private void reset(){
        host.setText("");port.setText("22");user.setText("");pin.setText("");
        for(var f:List.of(host,port,user))f.setEditable(true);
        keys.setSelectedIndex(-1);remove.setEnabled(false);save.setEnabled(false);
    }
    private void select(){
        Binding b=current(); if(b==null){reset();return;}
        host.setText(b.target().host());port.setText(""+b.target().port());
        user.setText(b.target().user());pin.setText(b.hostKey());remove.setEnabled(true);
        for(var f:List.of(host,port,user))f.setEditable(false);
        keys.setSelectedIndex(-1);
        for(int i=0;i<keys.getItemCount();i++){
            if(b.key().equals(keys.getItemAt(i).fingerprint()))keys.setSelectedIndex(i);
        }
        status.setText(keys.getSelectedIndex()<0?"已绑定的公钥不在当前列表中。刷新或另选密钥。":"已选择现有绑定。更换密钥后请重新连接。");
    }
    private void refresh(){
        keys.removeAllItems();refresh.setEnabled(false);save.setEnabled(false);
        status.setText("正在读取 1Password SSH Agent…");
        new SwingWorker<List<Choice>,Void>(){
            protected List<Choice> doInBackground() throws Exception{return source.list();}
            protected void done(){
                refresh.setEnabled(true);
                try{
                    var all=get();
                    for(Choice key:all)keys.addItem(key);
                    keys.setSelectedIndex(-1);
                    status.setText(all.isEmpty()?"未找到可用公钥。请检查 1Password 和 SSH Agent。":"可选密钥 "+all.size()+" 把。请对照 1Password 中的公钥指纹选择。");
                    if(current()!=null)select();
                }catch(Exception e){status.setText("无法读取公钥。请打开 1Password、启用 SSH Agent 后刷新。");}
            }
        }.execute();
    }
    private boolean confirm(String text){
        return JOptionPane.showOptionDialog(this,text,"确认修改",JOptionPane.DEFAULT_OPTION,
            JOptionPane.WARNING_MESSAGE,null,new Object[]{"取消","确认"},"取消")==1;
    }
    private void save(){
        try{
            var target=new Target(host.getText(),Integer.parseInt(port.getText().strip()),user.getText());
            var choice=(Choice)keys.getSelectedItem();
            if(choice==null)return;
            var before=store.find(target);
            if(before!=null&&!before.equals(current())){status.setText("已有相同连接。请选择上方对应行再修改。");return;}
            var next=new Binding(target,choice.fingerprint(),choice.algorithm(),pin.getText().strip());
            if(before!=null&&!before.equals(next)&&!confirm("要修改所选服务器的密钥或主机指纹吗？下次连接时生效。"))return;
            store.update(target,before,next);reload();status.setText("绑定已保存。请使用公钥认证重新连接。");
        }catch(NumberFormatException e){status.setText("请填写 1–65535 之间的端口。");}
        catch(IllegalArgumentException e){status.setText("请检查主机名、端口、用户名和 SHA256 指纹格式。");}
        catch(Exception e){status.setText("保存失败，原绑定未替换。请检查权限或重新启动。");}
    }
    private void unbind(){
        var old=current();
        if(old==null||!confirm("解除后，所选连接将恢复 FinalShell 原有的认证方式。继续吗？"))return;
        try{store.update(old.target(),old,null);reload();status.setText("已解除绑定。未更改 1Password 密钥。");}
        catch(Exception e){status.setText("解除绑定失败，请重新启动并检查权限。");}
    }
}
