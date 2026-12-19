package com;
import fsagent.Integration;
public final class DenyFallback extends lH {
    @Override public boolean k(z3 session){
        throw Integration.reject("这台服务器已绑定 1Password，只用密钥登录。\n请在连接设置里把认证方法改为「公钥」，私钥留空，再重新连接。\n保存的密码没有发送。");
    }
}
