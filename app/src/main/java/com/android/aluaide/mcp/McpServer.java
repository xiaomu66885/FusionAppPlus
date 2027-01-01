package com.android.aluaide.mcp;

import android.content.Context;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.json.JSONTokener;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.SocketException;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Collections;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 极简的 MCP Streamable HTTP 服务端：只依赖 Android 自带 org.json 与标准 java.net。
 * 支持 POST /mcp（JSON 或 SSE 响应）、GET /health、Expect: 100-continue、
 * Transfer-Encoding: chunked、JSON-RPC 批量请求，以及 Bearer / X-MCP-Token / ?token= 鉴权。
 */
public final class McpServer {

    private static final String TAG = "McpServer";
    private static final int MAX_BODY = 2 * 1024 * 1024;
    private static final int MAX_LINE = 16 * 1024;
    private static final int MAX_HEADERS = 100;

    private static McpServer instance;
    private static volatile String lastError = "";

    private final Context appContext;
    private final McpPrefs prefs;
    private final int port;
    private final boolean allowLan;
    private final boolean requireAuth;
    private final String token;
    private final McpProtocol protocol;
    private final AtomicInteger workerIds = new AtomicInteger(1);
    private final Set<Socket> activeSockets =
            Collections.newSetFromMap(new ConcurrentHashMap<Socket, Boolean>());

    private volatile boolean running;
    private ServerSocket serverSocket;
    private ExecutorService executor;
    private Thread acceptThread;

    private McpServer(Context context, McpPrefs prefs) {
        this.appContext = context.getApplicationContext();
        this.prefs = prefs;
        this.port = prefs.port;
        this.allowLan = prefs.allowLan;
        this.requireAuth = prefs.requireAuth;
        this.token = prefs.token == null ? "" : prefs.token;
        this.protocol = new McpProtocol(this.appContext);
    }

    public static synchronized boolean start(Context context, McpPrefs prefs) {
        stopInternal(context);
        try {
            McpServer server = new McpServer(context, prefs);
            ServerSocket socket = new ServerSocket();
            try {
                socket.setReuseAddress(true);
                socket.bind(new InetSocketAddress(server.allowLan ? "0.0.0.0" : "127.0.0.1",
                        server.port));
            } catch (IOException bindError) {
                try { socket.close(); } catch (IOException ignored) { }
                throw bindError;
            }
            server.serverSocket = socket;
            server.running = true;
            server.executor = Executors.newFixedThreadPool(4, new ThreadFactory() {
                @Override
                public Thread newThread(Runnable runnable) {
                    Thread thread = new Thread(runnable,
                            "McpServer-Worker-" + server.workerIds.getAndIncrement());
                    thread.setDaemon(true);
                    return thread;
                }
            });
            server.acceptThread = new Thread(new Runnable() {
                @Override
                public void run() {
                    server.acceptLoop();
                }
            }, "McpServer-Accept");
            server.acceptThread.setDaemon(true);
            server.acceptThread.start();
            instance = server;
            lastError = "";
            Log.i(TAG, "MCP server started on " + McpPrefs.endpoint(context));
            log(context, "started listen=" + (prefs.allowLan ? "0.0.0.0" : "127.0.0.1")
                    + ":" + prefs.port + " endpoint=" + McpPrefs.endpoint(context));
            return true;
        } catch (Throwable error) {
            lastError = error.toString();
            Log.e(TAG, "failed to start MCP server", error);
            log(context, "start FAILED port=" + prefs.port + " error=" + error);
            return false;
        }
    }

    public static synchronized void stopServer() {
        stopInternal(null);
    }

    private static void stopInternal(Context context) {
        McpServer old = instance;
        instance = null;
        if (old != null) {
            old.running = false;
            try {
                if (old.serverSocket != null) old.serverSocket.close();
            } catch (Throwable ignored) {
            }
            // 客户端连接也占用本端端口，重启服务时若不关闭会导致 bind 失败（EADDRINUSE）
            for (Socket client : old.activeSockets.toArray(new Socket[0])) {
                closeQuietly(client);
            }
            old.activeSockets.clear();
            if (old.acceptThread != null) old.acceptThread.interrupt();
            if (old.executor != null) old.executor.shutdownNow();
            old.executor = null;
            old.acceptThread = null;
            old.serverSocket = null;
            log(context != null ? context : old.appContext, "stopped");
        }
    }

    public static boolean isRunning() {
        McpServer current = instance;
        return current != null && current.running;
    }

    public static int runningPort() {
        McpServer current = instance;
        return current == null ? -1 : current.port;
    }

    public static String lastError() {
        return lastError == null ? "" : lastError;
    }

    static void noteError(Context context, String message) {
        lastError = message == null ? "" : message;
        log(context, message);
    }

    private static void closeQuietly(Socket socket) {
        if (socket == null) return;
        try {
            socket.close();
        } catch (IOException ignored) {
        }
    }

    private void acceptLoop() {
        while (running) {
            try {
                ServerSocket listener = serverSocket;
                if (listener == null) break;
                final Socket socket = listener.accept();
                ExecutorService currentExecutor = executor;
                if (currentExecutor == null) {
                    closeQuietly(socket);
                    break;
                }
                activeSockets.add(socket);
                try {
                    currentExecutor.execute(new Runnable() {
                        @Override
                        public void run() {
                            try {
                                handleConnection(socket);
                            } finally {
                                activeSockets.remove(socket);
                            }
                        }
                    });
                } catch (RejectedExecutionException e) {
                    activeSockets.remove(socket);
                    closeQuietly(socket);
                    break;
                }
            } catch (SocketException e) {
                if (running) Log.w(TAG, "MCP accept socket closed", e);
                break;
            } catch (IOException e) {
                if (running) Log.w(TAG, "MCP accept failed", e);
            } catch (Throwable e) {
                if (running) Log.e(TAG, "MCP accept loop failed", e);
                break;
            }
        }
    }

    private void handleConnection(Socket socket) {
        try (Socket ignored = socket;
             BufferedInputStream input = new BufferedInputStream(socket.getInputStream());
             OutputStream output = socket.getOutputStream()) {
            socket.setSoTimeout(30000);
            HttpRequest request;
            try {
                request = readRequest(input, output);
            } catch (HttpError error) {
                sendHttpError(output, error);
                return;
            }
            if (request == null) return;
            handleRequest(request, output);
        } catch (Throwable error) {
            Log.w(TAG, "MCP connection failed", error);
        }
    }

    private void sendHttpError(OutputStream output, HttpError error) throws IOException {
        JSONObject body = new JSONObject();
        try {
            body.put("error", true);
            body.put("status", error.status);
            body.put("message", error.getMessage());
        } catch (JSONException ignored) {
        }
        Response response = new Response(error.status, error.getMessage(), body.toString(),
                "application/json; charset=utf-8");
        writeResponse(output, response);
    }

    private void handleRequest(HttpRequest request, OutputStream output) throws IOException {
        String path = request.path;
        if (path.endsWith("/") && path.length() > 1) {
            path = path.substring(0, path.length() - 1);
        }
        if ("OPTIONS".equalsIgnoreCase(request.method)) {
            Response response = new Response(204, "No Content", null, null);
            response.headers.put("Allow", "POST, GET, OPTIONS");
            writeResponse(output, response);
            return;
        }
        if (!isAuthorized(request)) {
            Response response = new Response(401, "Unauthorized",
                    "{\"error\":\"unauthorized\"}", "application/json; charset=utf-8");
            response.headers.put("WWW-Authenticate", "Bearer realm=\"FusionApp MCP\"");
            writeResponse(output, response);
            return;
        }
        if ("GET".equalsIgnoreCase(request.method)
                && ("/health".equals(path) || "/mcp".equals(path))) {
            if ("/health".equals(path)) {
                JSONObject body = new JSONObject();
                try {
                    body.put("ok", true);
                    body.put("name", "FusionApp IDE MCP");
                    body.put("port", port);
                    body.put("allowLan", allowLan);
                    body.put("requireAuth", requireAuth);
                    body.put("tools", McpTools.toolList().length());
                    body.put("transport", "streamable-http");
                } catch (Throwable ignored) {
                }
                writeResponse(output, new Response(200, "OK", body.toString(),
                        "application/json; charset=utf-8"));
                return;
            }
            Response response = new Response(405, "Method Not Allowed",
                    "{\"error\":\"Use POST /mcp for JSON-RPC requests\"}",
                    "application/json; charset=utf-8");
            response.headers.put("Allow", "POST, OPTIONS");
            writeResponse(output, response);
            return;
        }
        if (!"POST".equalsIgnoreCase(request.method) || !"/mcp".equals(path)) {
            writeResponse(output, new Response(404, "Not Found",
                    "{\"error\":\"not found\"}", "application/json; charset=utf-8"));
            return;
        }

        String rawBody = new String(request.body, StandardCharsets.UTF_8);
        if (!rawBody.isEmpty() && rawBody.charAt(0) == '\ufeff') {
            rawBody = rawBody.substring(1);
        }
        Object parsed;
        try {
            parsed = new JSONTokener(rawBody).nextValue();
        } catch (JSONException error) {
            sendRpcError(output, request, null, -32700, "Parse error");
            return;
        }
        Object responseBody;
        if (parsed instanceof JSONArray) {
            JSONArray requests = (JSONArray) parsed;
            JSONArray responses = new JSONArray();
            for (int i = 0; i < requests.length(); i++) {
                Object item = requests.opt(i);
                if (!(item instanceof JSONObject)) {
                    responses.put(McpProtocol.errorResponse(null, -32600, "Invalid Request"));
                    continue;
                }
                JSONObject result = protocol.handle((JSONObject) item);
                if (result != null) responses.put(result);
            }
            responseBody = responses.length() == 0 ? null : responses;
        } else if (parsed instanceof JSONObject) {
            responseBody = protocol.handle((JSONObject) parsed);
        } else {
            responseBody = McpProtocol.errorResponse(null, -32600, "Invalid Request");
        }
        if (responseBody == null) {
            writeResponse(output, new Response(202, "Accepted", null, null));
            return;
        }
        String compact = String.valueOf(responseBody);
        if (wantsSse(request.accept)) {
            String sse = "event: message\ndata: " + compact + "\n\n";
            Response response = new Response(200, "OK", sse,
                    "text/event-stream; charset=utf-8");
            response.headers.put("Cache-Control", "no-cache");
            writeResponse(output, response);
        } else {
            writeResponse(output, new Response(200, "OK", compact,
                    "application/json; charset=utf-8"));
        }
    }

    private void sendRpcError(OutputStream output, HttpRequest request, Object id, int code,
                              String message) throws IOException {
        Object error = McpProtocol.errorResponse(id, code, message);
        if (wantsSse(request.accept)) {
            String sse = "event: message\ndata: " + error + "\n\n";
            Response response = new Response(200, "OK", sse,
                    "text/event-stream; charset=utf-8");
            response.headers.put("Cache-Control", "no-cache");
            writeResponse(output, response);
        } else {
            writeResponse(output, new Response(200, "OK", String.valueOf(error),
                    "application/json; charset=utf-8"));
        }
    }

    private boolean wantsSse(String accept) {
        if (accept == null) return false;
        String lower = accept.toLowerCase(Locale.ROOT);
        return lower.contains("text/event-stream") && !lower.contains("application/json");
    }

    private boolean isAuthorized(HttpRequest request) {
        if (!requireAuth) return true;
        String provided = request.headers.get("x-mcp-token");
        if (provided == null) {
            String authorization = request.headers.get("authorization");
            if (authorization != null) {
                String trimmed = authorization.trim();
                if (trimmed.toLowerCase(Locale.ROOT).startsWith("bearer ")) {
                    provided = trimmed.substring(7).trim();
                }
            }
        }
        if ((provided == null || provided.isEmpty()) && request.query != null) {
            provided = queryParameter(request.query, "token");
        }
        if (provided == null) return false;
        try {
            return MessageDigest.isEqual(token.getBytes(StandardCharsets.UTF_8),
                    provided.getBytes(StandardCharsets.UTF_8));
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static String queryParameter(String query, String key) {
        if (query == null) return null;
        for (String part : query.split("&")) {
            int equals = part.indexOf('=');
            String name = equals >= 0 ? part.substring(0, equals) : part;
            if (!key.equals(name)) continue;
            try {
                return equals >= 0
                        ? URLDecoder.decode(part.substring(equals + 1), "UTF-8") : "";
            } catch (Exception ignored) {
                return null;
            }
        }
        return null;
    }

    private HttpRequest readRequest(InputStream input, OutputStream output)
            throws IOException, HttpError {
        String requestLine = readLine(input, MAX_LINE);
        if (requestLine == null || requestLine.isEmpty()) return null;
        String[] parts = requestLine.split(" ");
        if (parts.length < 3) throw new HttpError(400, "Bad Request");
        Map<String, String> headers = new HashMap<>();
        for (int i = 0; i < MAX_HEADERS; i++) {
            String line = readLine(input, MAX_LINE);
            if (line == null) throw new HttpError(400, "Bad Request");
            if (line.isEmpty()) break;
            int colon = line.indexOf(':');
            if (colon <= 0) throw new HttpError(400, "Bad Request");
            String name = line.substring(0, colon).trim().toLowerCase(Locale.ROOT);
            String value = line.substring(colon + 1).trim();
            String old = headers.get(name);
            headers.put(name, old == null ? value : old + "," + value);
        }
        if ("100-continue".equalsIgnoreCase(headers.get("expect"))) {
            output.write("HTTP/1.1 100 Continue\r\n\r\n".getBytes(StandardCharsets.US_ASCII));
            output.flush();
        }
        byte[] body = new byte[0];
        String contentLength = headers.get("content-length");
        String transferEncoding = headers.get("transfer-encoding");
        if (contentLength != null) {
            long length;
            try {
                length = Long.parseLong(contentLength.trim());
            } catch (NumberFormatException error) {
                throw new HttpError(400, "Bad Request");
            }
            if (length < 0 || length > MAX_BODY) throw new HttpError(413, "Payload Too Large");
            body = readFully(input, (int) length);
        } else if (transferEncoding != null
                && transferEncoding.toLowerCase(Locale.ROOT).contains("chunked")) {
            body = readChunked(input);
        }
        String target = parts[1];
        int question = target.indexOf('?');
        HttpRequest request = new HttpRequest();
        request.method = parts[0];
        request.path = question >= 0 ? target.substring(0, question) : target;
        request.query = question >= 0 ? target.substring(question + 1) : null;
        request.headers = headers;
        request.accept = headers.get("accept");
        request.body = body;
        return request;
    }

    private byte[] readChunked(InputStream input) throws IOException, HttpError {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        while (true) {
            String sizeLine = readLine(input, MAX_LINE);
            if (sizeLine == null) throw new HttpError(400, "Bad Request");
            int semicolon = sizeLine.indexOf(';');
            if (semicolon >= 0) sizeLine = sizeLine.substring(0, semicolon);
            int size;
            try {
                size = Integer.parseInt(sizeLine.trim(), 16);
            } catch (NumberFormatException error) {
                throw new HttpError(400, "Bad Request");
            }
            if (size < 0 || output.size() + size > MAX_BODY) {
                throw new HttpError(413, "Payload Too Large");
            }
            if (size == 0) {
                String trailer;
                do {
                    trailer = readLine(input, MAX_LINE);
                } while (trailer != null && !trailer.isEmpty());
                break;
            }
            output.write(readFully(input, size));
            String crlf = readLine(input, MAX_LINE);
            if (crlf == null || !crlf.isEmpty()) throw new HttpError(400, "Bad Request");
        }
        return output.toByteArray();
    }

    private byte[] readFully(InputStream input, int length) throws IOException, HttpError {
        byte[] data = new byte[length];
        int offset = 0;
        while (offset < length) {
            int read = input.read(data, offset, length - offset);
            if (read < 0) throw new HttpError(400, "Bad Request");
            offset += read;
        }
        return data;
    }

    private static String readLine(InputStream input, int maxLength) throws IOException, HttpError {
        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        while (true) {
            int value = input.read();
            if (value < 0) {
                return buffer.size() == 0 ? null
                        : new String(buffer.toByteArray(), StandardCharsets.UTF_8);
            }
            if (value == '\n') {
                return new String(buffer.toByteArray(), StandardCharsets.UTF_8);
            }
            if (value != '\r') {
                buffer.write(value);
                if (buffer.size() > maxLength) {
                    throw new HttpError(431, "Request Header Fields Too Large");
                }
            }
        }
    }

    private void writeResponse(OutputStream output, Response response) throws IOException {
        byte[] body = response.body == null ? new byte[0]
                : response.body.getBytes(StandardCharsets.UTF_8);
        StringBuilder head = new StringBuilder();
        head.append("HTTP/1.1 ").append(response.status).append(' ')
                .append(response.reason).append("\r\n");
        if (response.contentType != null) {
            head.append("Content-Type: ").append(response.contentType).append("\r\n");
        }
        head.append("Content-Length: ").append(body.length).append("\r\n");
        head.append("Connection: close\r\n");
        head.append("Cache-Control: no-store\r\n");
        head.append("Access-Control-Allow-Origin: *\r\n");
        head.append("Access-Control-Allow-Headers: Content-Type, Authorization, X-MCP-Token, "
                + "Accept, MCP-Protocol-Version, Mcp-Session-Id\r\n");
        head.append("Access-Control-Allow-Methods: POST, GET, OPTIONS\r\n");
        head.append("Access-Control-Expose-Headers: Mcp-Session-Id\r\n");
        for (Map.Entry<String, String> header : response.headers.entrySet()) {
            head.append(header.getKey()).append(": ").append(header.getValue()).append("\r\n");
        }
        head.append("\r\n");
        output.write(head.toString().getBytes(StandardCharsets.US_ASCII));
        if (body.length > 0) output.write(body);
        output.flush();
    }

    private static void log(Context context, String message) {
        try {
            if (context == null) return;
            File dir = context.getExternalFilesDir("logs");
            if (dir == null) dir = context.getFilesDir();
            if (dir == null) return;
            if (!dir.exists()) dir.mkdirs();
            File f = new File(dir, "mcp.log");
            if (f.length() > 128 * 1024) {
                //noinspection ResultOfMethodCallIgnored
                f.delete();
            }
            java.io.FileWriter w = new java.io.FileWriter(f, true);
            try {
                w.append(new java.text.SimpleDateFormat("MM-dd HH:mm:ss.SSS",
                        java.util.Locale.US).format(new java.util.Date()))
                        .append("  ").append(message).append('\n');
                w.flush();
            } finally {
                w.close();
            }
        } catch (Throwable ignored) {
        }
    }

    private static final class HttpRequest {
        String method;
        String path;
        String query;
        String accept;
        Map<String, String> headers;
        byte[] body;
    }

    private static final class Response {
        final int status;
        final String reason;
        final String body;
        final String contentType;
        final Map<String, String> headers = new HashMap<>();

        Response(int status, String reason, String body, String contentType) {
            this.status = status;
            this.reason = reason;
            this.body = body;
            this.contentType = contentType;
        }
    }

    private static final class HttpError extends Exception {
        final int status;

        HttpError(int status, String message) {
            super(message);
            this.status = status;
        }
    }
}
