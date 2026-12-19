package com;
import fsagent.Integration;
public final class DenyFallback extends lH {
    @Override public boolean k(z3 session){
        throw Integration.reject("此连接已绑定 1Password，只用绑定的密钥登录。服务器要求的其他验证方式不受支持。");
    }
}
