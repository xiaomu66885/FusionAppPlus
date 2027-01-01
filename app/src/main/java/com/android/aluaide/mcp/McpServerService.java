package com.android.aluaide.mcp;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.IBinder;
import android.util.Log;

import androidx.core.app.NotificationCompat;

import com.android.aluaide.R;

/** 让 MCP 服务在 IDE 退到后台时仍然可用。 */
public final class McpServerService extends Service {

    private static final String TAG = "McpServerService";
    public static final String ACTION_START = "com.android.aluaide.mcp.action.START";
    public static final String ACTION_STOP = "com.android.aluaide.mcp.action.STOP";
    private static final String CHANNEL_ID = "fusion_mcp_channel";
    private static final int NOTIFICATION_ID = 0x4d4350;

    private static volatile boolean sRunning;
    private static volatile boolean sStarting;
    private static volatile String sLastError;

    private McpServer server;

    public static boolean isRunning() {
        return sRunning;
    }

    public static boolean isStarting() {
        return sStarting;
    }

    public static String getLastError() {
        return sLastError;
    }

    public static void start(Context context) {
        Intent intent = new Intent(context, McpServerService.class);
        intent.setAction(ACTION_START);
        if (Build.VERSION.SDK_INT >= 26) {
            context.startForegroundService(intent);
        } else {
            context.startService(intent);
        }
    }

    public static void stop(Context context) {
        McpPrefs.setEnabled(context, false);
        context.stopService(new Intent(context, McpServerService.class));
    }

    @Override
    public void onCreate() {
        super.onCreate();
        createNotificationChannel();
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        String action = intent == null ? null : intent.getAction();
        if (ACTION_STOP.equals(action)) {
            McpPrefs.setEnabled(this, false);
            stopServer();
            sLastError = null;
            stopForeground(true);
            stopSelf();
            return START_NOT_STICKY;
        }
        if (!McpPrefs.isEnabled(this)) {
            // 可能由 startForegroundService 拉起后又被关闭，仍需先进入前台避免 FGS 超时
            try {
                startForegroundCompat(buildNotification("MCP 服务未启用"));
            } catch (Throwable error) {
                Log.w(TAG, "Unable to show transient MCP notification", error);
            }
            stopServer();
            stopForeground(true);
            stopSelf();
            return START_NOT_STICKY;
        }
        try {
            startForegroundCompat(buildNotification("MCP 服务启动中…"));
        } catch (Throwable error) {
            Log.w(TAG, "startForeground failed", error);
            sLastError = "startForeground failed: " + error;
        }
        sLastError = null;
        stopServer();
        sStarting = true;
        try {
            McpPrefs prefs = new McpPrefs();
            // 直接读取 SharedPreferences 构造配置（保持字段兼容）
            int port = McpPrefs.getPort(this);
            boolean allowLan = McpPrefs.isAllowLan(this);
            boolean requireAuth = McpPrefs.isAuthRequired(this);
            String token = McpPrefs.getToken(this);
            prefs.port = port;
            prefs.allowLan = allowLan;
            prefs.requireAuth = requireAuth;
            prefs.token = token;
            boolean ok = McpServer.start(this, prefs);
            if (!ok) {
                throw new IllegalStateException(McpServer.lastError().isEmpty()
                        ? "无法绑定端口 " + port : McpServer.lastError());
            }
            sRunning = true;
            sStarting = false;
            updateNotification(buildNotification("运行中 · " + McpPrefs.endpoint(this)));
        } catch (Throwable error) {
            Log.e(TAG, "Unable to start MCP server", error);
            sRunning = false;
            sStarting = false;
            String message = error.getMessage();
            sLastError = message == null || message.isEmpty()
                    ? error.getClass().getSimpleName() : message;
            McpPrefs.setEnabled(this, false);
            stopServer();
            stopForeground(true);
            stopSelf();
            return START_NOT_STICKY;
        }
        return START_STICKY;
    }

    @Override
    public void onDestroy() {
        stopServer();
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    private void stopServer() {
        sRunning = false;
        sStarting = false;
        if (server != null) {
            server = null;
        }
        McpServer.stopServer();
    }

    private void startForegroundCompat(Notification notification) {
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(NOTIFICATION_ID, notification,
                    android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
        } else {
            startForeground(NOTIFICATION_ID, notification);
        }
    }

    private void updateNotification(Notification notification) {
        NotificationManager manager = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        if (manager != null) manager.notify(NOTIFICATION_ID, notification);
    }

    private void createNotificationChannel() {
        if (Build.VERSION.SDK_INT < 26) return;
        NotificationManager manager = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        if (manager == null || manager.getNotificationChannel(CHANNEL_ID) != null) return;
        NotificationChannel channel = new NotificationChannel(CHANNEL_ID, "MCP 服务",
                NotificationManager.IMPORTANCE_LOW);
        channel.setDescription("本地 MCP HTTP 服务运行状态");
        channel.setShowBadge(false);
        manager.createNotificationChannel(channel);
    }

    private Notification buildNotification(String text) {
        Intent openIntent = new Intent(this, McpSettingsActivity.class);
        openIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        PendingIntent openPending = PendingIntent.getActivity(this, 1001, openIntent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Intent stopIntent = new Intent(this, McpServerService.class).setAction(ACTION_STOP);
        PendingIntent stopPending = PendingIntent.getService(this, 1002, stopIntent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        return new NotificationCompat.Builder(this, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_mcp_notification)
                .setContentTitle("FusionApp MCP 服务")
                .setContentText(text)
                .setContentIntent(openPending)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setCategory(NotificationCompat.CATEGORY_SERVICE)
                .setPriority(NotificationCompat.PRIORITY_LOW)
                .addAction(0, "停止", stopPending)
                .build();
    }
}
