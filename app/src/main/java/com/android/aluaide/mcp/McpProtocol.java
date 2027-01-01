package com.android.aluaide.mcp;

import android.content.Context;
import android.content.pm.PackageManager;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.Collections;
import java.util.HashSet;
import java.util.Set;

/** MCP JSON-RPC 2.0 方法分发（对齐 Streamable HTTP 规范）。 */
public final class McpProtocol {

    private static final String TAG = "McpProtocol";
    private static final String DEFAULT_PROTOCOL_VERSION = "2025-03-26";
    private static final Set<String> SUPPORTED_PROTOCOL_VERSIONS;

    static {
        Set<String> versions = new HashSet<>();
        versions.add("2024-11-05");
        versions.add("2025-03-26");
        versions.add("2025-06-18");
        SUPPORTED_PROTOCOL_VERSIONS = Collections.unmodifiableSet(versions);
    }

    private final Context appContext;
    private final String serverVersion;

    public McpProtocol(Context appContext) {
        this.appContext = appContext;
        String version = "2.0";
        try {
            version = appContext.getPackageManager()
                    .getPackageInfo(appContext.getPackageName(), 0).versionName;
        } catch (PackageManager.NameNotFoundException ignored) {
        }
        this.serverVersion = version == null || version.isEmpty() ? "2.0" : version;
    }

    /** 处理一条 JSON-RPC 消息；通知（没有 id）返回 null。 */
    public JSONObject handle(JSONObject request) {
        boolean hasId = request.has("id");
        Object id = hasId ? request.opt("id") : null;

        if (!"2.0".equals(request.optString("jsonrpc"))) {
            return hasId ? errorResponse(id, -32600, "Invalid Request") : null;
        }
        String method = request.optString("method", "");
        if (method.isEmpty()) {
            return hasId ? errorResponse(id, -32600, "Invalid Request") : null;
        }
        if (!hasId) {
            // initialized / cancelled 等通知：不需要返回响应
            return null;
        }
        try {
            JSONObject params = request.optJSONObject("params");
            if (params == null) params = new JSONObject();
            switch (method) {
                case "initialize":
                    return resultResponse(id, initialize(params));
                case "ping":
                    return resultResponse(id, new JSONObject());
                case "tools/list": {
                    JSONObject result = new JSONObject();
                    result.put("tools", McpTools.toolList());
                    return resultResponse(id, result);
                }
                case "tools/call": {
                    JSONObject result = callTool(params);
                    return resultResponse(id, result);
                }
                case "notifications/initialized":
                case "notifications/cancelled":
                    return null;
                default:
                    return errorResponse(id, -32601, "Method not found: " + method);
            }
        } catch (Throwable error) {
            Log.w(TAG, "MCP request failed: " + method, error);
            return errorResponse(id, -32603, "Internal error: " + message(error));
        }
    }

    private JSONObject initialize(JSONObject params) throws JSONException {
        String requested = params.optString("protocolVersion", DEFAULT_PROTOCOL_VERSION);
        String negotiated = SUPPORTED_PROTOCOL_VERSIONS.contains(requested)
                ? requested : DEFAULT_PROTOCOL_VERSION;

        JSONObject capabilities = new JSONObject();
        capabilities.put("tools", new JSONObject().put("listChanged", false));

        JSONObject serverInfo = new JSONObject();
        serverInfo.put("name", "FusionApp IDE");
        serverInfo.put("version", serverVersion);

        JSONObject result = new JSONObject();
        result.put("protocolVersion", negotiated);
        result.put("capabilities", capabilities);
        result.put("serverInfo", serverInfo);
        result.put("instructions",
                "FusionApp IDE 本地 MCP 服务。project 参数是项目目录名（来自 list_projects），"
                        + "path 参数是项目内相对路径。工具支持项目列表、文件读写、AndroidManifest.xml、"
                        + "打包配置与签名配置读取。");
        return result;
    }

    private JSONObject callTool(JSONObject params) throws JSONException {
        String name = params.optString("name", "");
        if (name.isEmpty()) {
            return toolError("Missing tool name");
        }
        JSONObject arguments = params.optJSONObject("arguments");
        if (arguments == null) arguments = new JSONObject();
        Log.i(TAG, "tools/call " + name);
        try {
            JSONObject result = McpTools.call(appContext, name, arguments);
            if (result == null) return toolError("工具无返回: " + name);
            if (!result.has("isError")) result.put("isError", false);
            return result;
        } catch (Throwable error) {
            Log.w(TAG, "Tool failed: " + name, error);
            return toolError("工具执行失败: " + message(error));
        }
    }

    private static JSONObject toolError(String message) throws JSONException {
        JSONObject result = new JSONObject();
        JSONArray content = new JSONArray();
        content.put(new JSONObject().put("type", "text").put("text", message));
        result.put("content", content);
        result.put("isError", true);
        return result;
    }

    private static JSONObject resultResponse(Object id, JSONObject result) {
        JSONObject response = new JSONObject();
        try {
            response.put("jsonrpc", "2.0");
            response.put("id", id == null ? JSONObject.NULL : id);
            response.put("result", result);
        } catch (JSONException ignored) {
        }
        return response;
    }

    public static JSONObject errorResponse(Object id, int code, String message) {
        JSONObject response = new JSONObject();
        try {
            response.put("jsonrpc", "2.0");
            response.put("id", id == null ? JSONObject.NULL : id);
            response.put("error", new JSONObject().put("code", code).put("message", message));
        } catch (JSONException ignored) {
        }
        return response;
    }

    private static String message(Throwable error) {
        String message = error.getMessage();
        return message == null || message.isEmpty()
                ? error.getClass().getSimpleName() : message;
    }
}
