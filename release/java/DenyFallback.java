package com;
import fsagent.Integration;
public final class DenyFallback extends lH {
    @Override public boolean k(z3 session){
        throw Integration.reject("此连接已绑定 1Password。请在 FinalShell 中将认证方式设为公钥，不要填写密码或导入私钥。");
    }
}
