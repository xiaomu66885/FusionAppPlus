package com.android.aluaide.mcp;

import android.content.Context;
import android.content.SharedPreferences;

import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.security.SecureRandom;
import java.util.Collections;
import java.util.List;

/** MCP 服务的本地配置（prefs 文件：mcp_settings）。 */
public final class McpPrefs {

    public static final String PREFS_NAME = "mcp_settings";
    public static final String KEY_ENABLED = "enabled";
    public static final String KEY_AUTO_START = "auto_start";
    public static final String KEY_PORT = "port";
    public static final String KEY_ALLOW_LAN = "allow_lan";
    public static final String KEY_REQUIRE_AUTH = "require_auth";
    public static final String KEY_TOKEN = "token";
    public static final int DEFAULT_PORT = 8765;

    // 供服务启动时构造一次性的运行参数（不落盘）
    public int port = DEFAULT_PORT;
    public boolean allowLan;
    public boolean requireAuth;
    public String token = "";

    public McpPrefs() {
    }

    public static SharedPreferences preferences(Context context) {
        return context.getApplicationContext()
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
    }

    public static boolean isEnabled(Context context) {
        return preferences(context).getBoolean(KEY_ENABLED, false);
    }

    public static void setEnabled(Context context, boolean enabled) {
        preferences(context).edit().putBoolean(KEY_ENABLED, enabled).apply();
    }

    public static boolean isAutoStartEnabled(Context context) {
        return preferences(context).getBoolean(KEY_AUTO_START, false);
    }

    public static void setAutoStartEnabled(Context context, boolean enabled) {
        preferences(context).edit().putBoolean(KEY_AUTO_START, enabled).commit();
    }

    public static int getPort(Context context) {
        int port = preferences(context).getInt(KEY_PORT, DEFAULT_PORT);
        return port >= 1024 && port <= 65535 ? port : DEFAULT_PORT;
    }

    public static boolean isValidPort(int port) {
        return port >= 1024 && port <= 65535;
    }

    public static void setPort(Context context, int port) {
        if (isValidPort(port)) {
            preferences(context).edit().putInt(KEY_PORT, port).apply();
        }
    }

    public static boolean isAllowLan(Context context) {
        return preferences(context).getBoolean(KEY_ALLOW_LAN, false);
    }

    public static void setAllowLan(Context context, boolean allow) {
        preferences(context).edit().putBoolean(KEY_ALLOW_LAN, allow).apply();
    }

    public static boolean isAuthRequired(Context context) {
        return preferences(context).getBoolean(KEY_REQUIRE_AUTH, false);
    }

    public static void setAuthRequired(Context context, boolean required) {
        preferences(context).edit().putBoolean(KEY_REQUIRE_AUTH, required).apply();
    }

    public static synchronized String getToken(Context context) {
        SharedPreferences prefs = preferences(context);
        String token = prefs.getString(KEY_TOKEN, null);
        if (token == null || token.isEmpty()) {
            token = newToken();
            prefs.edit().putString(KEY_TOKEN, token).apply();
        }
        return token;
    }

    public static synchronized String regenerateToken(Context context) {
        String token = newToken();
        preferences(context).edit().putString(KEY_TOKEN, token).apply();
        return token;
    }

    public static String localBaseUrl(Context context) {
        return "http://127.0.0.1:" + getPort(context) + "/mcp";
    }

    /** 局域网访问关闭或没有可用局域网 IPv4 时返回 null。 */
    public static String lanBaseUrl(Context context) {
        if (!isAllowLan(context)) return null;
        String address = findLanAddress();
        if (address == null) return null;
        return "http://" + address + ":" + getPort(context) + "/mcp";
    }

    /** 当前生效的端点（用于通知栏、日志）。 */
    public static String endpoint(Context context) {
        if (isAllowLan(context)) {
            String lan = lanBaseUrl(context);
            if (lan != null) return lan;
            return "http://0.0.0.0:" + getPort(context) + "/mcp";
        }
        return localBaseUrl(context);
    }

    public static String findLanAddress() {
        try {
            List<NetworkInterface> interfaces = Collections.list(NetworkInterface.getNetworkInterfaces());
            for (NetworkInterface networkInterface : interfaces) {
                if (!networkInterface.isUp() || networkInterface.isLoopback()) continue;
                List<InetAddress> addresses = Collections.list(networkInterface.getInetAddresses());
                for (InetAddress address : addresses) {
                    if (address instanceof Inet4Address && !address.isLoopbackAddress()
                            && address.isSiteLocalAddress()) {
                        return address.getHostAddress();
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    private static String newToken() {
        byte[] bytes = new byte[16];
        new SecureRandom().nextBytes(bytes);
        StringBuilder builder = new StringBuilder(bytes.length * 2);
        for (byte value : bytes) {
            int b = value & 0xff;
            builder.append(Character.forDigit(b >>> 4, 16));
            builder.append(Character.forDigit(b & 0x0f, 16));
        }
        return builder.toString();
    }
}
