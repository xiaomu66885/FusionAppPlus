package com.android.aluaide.mcp;

import android.content.Context;

/** 应用回到前台时按设置自动拉起 MCP 前台服务。 */
public final class McpAutoStart {

    private McpAutoStart() {
    }

    public static void ensure(Context context) {
        try {
            if (context == null) return;
            Context app = context.getApplicationContext();
            if (!McpPrefs.isEnabled(app) || !McpPrefs.isAutoStartEnabled(app)) return;
            if (McpServerService.isRunning() || McpServerService.isStarting()) return;
            startNow(app);
        } catch (Throwable ignored) {
            // 自动启动失败不影响应用启动
        }
    }

    public static boolean startNow(Context context) {
        Context app = context.getApplicationContext();
        McpPrefs.setEnabled(app, true);
        try {
            McpServerService.start(app);
            return true;
        } catch (Throwable error) {
            McpPrefs.setEnabled(app, false);
            return false;
        }
    }
}
