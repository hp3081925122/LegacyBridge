package com.hp.legacybridge.tooling;

/** 继续支持旧版的两个参数审计入口。 */
public final class JeiAudit {
    private JeiAudit() {}
    public static void main(String[] args) throws Exception { PluginAudit.main(args); }
}
