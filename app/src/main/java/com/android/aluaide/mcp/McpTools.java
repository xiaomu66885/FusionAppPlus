package com.android.aluaide.mcp;

import android.content.Context;

import com.android.aluaide.core.config.AppConfig;
import com.android.aluaide.project.BuildConfig;
import com.android.aluaide.project.ProjectManifest;
import com.android.aluaide.project.ProjectSigningConfig;
import com.android.aluaide.project.Util;

import org.json.JSONArray;
import org.json.JSONObject;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;
import org.xml.sax.InputSource;

import java.io.File;
import java.io.StringReader;
import java.util.ArrayList;
import java.util.List;

import javax.xml.parsers.DocumentBuilderFactory;

/** MCP tool definitions + handlers. All file operations are confined to one project. */
final class McpTools {

    private McpTools() {
    }

    // ------------------------------------------------------------------ schema

    static JSONArray toolList() throws Exception {
        JSONArray tools = new JSONArray();
        tools.put(tool("list_projects", "列出 IDE 中的所有项目（名称、包名、版本、路径）",
                schema(null), null));
        tools.put(tool("get_project_info", "获取项目信息：app.json、打包配置、签名配置、清单状态",
                schema(null), null));
        tools.put(tool("list_files", "列出项目目录树及文件大小（可选 dir 子目录）",
                schema(null, "dir"), null));
        tools.put(tool("read_file", "读取项目内文本文件",
                schema(null, "path"), new String[]{"path"}));
        tools.put(tool("write_file", "写入项目内文件（自动创建目录）",
                schema(null, "path", "content"), new String[]{"path", "content"}));
        tools.put(tool("delete_file", "删除项目内文件或目录",
                schema(null, "path"), new String[]{"path"}));
        tools.put(tool("get_manifest", "读取项目完整 AndroidManifest.xml 文本",
                schema(null), null));
        tools.put(tool("set_manifest", "替换项目完整 AndroidManifest.xml（校验 XML 并同步到 app.json）",
                schema(null, "content"), new String[]{"content"}));
        tools.put(tool("insert_manifest_permission", "向项目 AndroidManifest.xml 插入一条权限",
                schema(null, "permission"), new String[]{"permission"}));
        tools.put(tool("get_build_config", "读取项目打包配置",
                schema(null), null));
        tools.put(tool("set_build_config", "修改项目打包配置（只传需要修改的字段）",
                schema(null, "encryption_lua", "page_package_guard", "optimize_apk",
                        "apk_performance_optimize", "dex_migration", "lua_to_so", "auto_install"),
                null));
        tools.put(tool("get_signing_config", "读取项目签名配置（不返回密码）",
                schema(null), null));
        return tools;
    }

    private static JSONObject schema(String ignored, String... extraProps) throws Exception {
        JSONObject properties = new JSONObject();
        properties.put("project", prop("string", "项目目录名（可选；仅有一个项目时可省略）"));
        for (String key : extraProps) {
            if ("path".equals(key) || "dir".equals(key)) {
                properties.put(key, prop("string", "项目内相对路径"));
            } else if ("content".equals(key)) {
                properties.put(key, prop("string", "文件/清单完整内容"));
            } else if ("permission".equals(key)) {
                properties.put(key, prop("string", "权限名，如 CAMERA 或 android.permission.CAMERA"));
            } else {
                properties.put(key, prop("boolean", key + "（可选）"));
            }
        }
        return new JSONObject().put("type", "object").put("properties", properties);
    }

    private static JSONObject props() {
        try {
            return new JSONObject().put("type", "object").put("properties", new JSONObject());
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    private static JSONObject withProject(JSONObject props) {
        try {
            props.getJSONObject("properties").put("project",
                    prop("string", "项目目录名（可选；仅有一个项目时可省略）"));
            return props;
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    private static JSONObject withRequired(JSONObject props, String... required) {
        try {
            JSONArray arr = new JSONArray();
            // keep original required list if present
            JSONArray old = props.optJSONArray("required");
            if (old != null) {
                for (int i = 0; i < old.length(); i++) {
                    arr.put(old.optString(i));
                }
            }
            for (String r : required) {
                boolean exists = false;
                for (int i = 0; i < arr.length(); i++) {
                    if (r.equals(arr.optString(i))) {
                        exists = true;
                    }
                }
                if (!exists) {
                    arr.put(r);
                }
            }
            props.put("required", arr);
            return props;
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    private static JSONObject prop(String type, String desc) throws Exception {
        return new JSONObject().put("type", type).put("description", desc);
    }

    private static JSONObject tool(String name, String desc, JSONObject inputSchema,
                                   String[] required) throws Exception {
        JSONObject tool = new JSONObject().put("name", name).put("description", desc)
                .put("inputSchema", inputSchema);
        if (required != null && required.length > 0) {
            JSONArray arr = new JSONArray();
            for (String r : required) arr.put(r);
            tool.put("required", arr);
        }
        return tool;
    }

    // ------------------------------------------------------------------ dispatch

    static JSONObject call(Context context, String name, JSONObject args) {
        try {
            JSONObject argsObj = args == null ? new JSONObject() : args;
            switch (name) {
                case "list_projects":
                    return ok(listProjects(context));
                case "get_project_info":
                    return ok(projectInfo(context, requireProject(context, argsObj)));
                case "list_files":
                    return ok(listFiles(context, requireProject(context, argsObj), argsObj.optString("dir", "")));
                case "read_file":
                    return ok(readFile(context, requireProject(context, argsObj), requireArg(argsObj, "path")));
                case "write_file":
                    return ok(writeFile(context, requireProject(context, argsObj), requireArg(argsObj, "path"),
                            argsObj.optString("content", "")));
                case "delete_file":
                    return ok(deleteFile(context, requireProject(context, argsObj), requireArg(argsObj, "path")));
                case "get_manifest":
                    return ok(getManifest(context, requireProject(context, argsObj)));
                case "set_manifest":
                    return ok(setManifest(context, requireProject(context, argsObj),
                            requireArg(argsObj, "content")));
                case "insert_manifest_permission":
                    return ok(insertPermission(context, requireProject(context, argsObj),
                            requireArg(argsObj, "permission")));
                case "get_build_config":
                    return ok(buildConfigJson(context, requireProject(context, argsObj)));
                case "set_build_config":
                    return ok(setBuildConfig(context, requireProject(context, argsObj), argsObj));
                case "get_signing_config":
                    return ok(signingConfigJson(requireProject(context, argsObj)));
                default:
                    return err("未知工具: " + name);
            }
        } catch (Throwable error) {
            return err(error.getMessage() == null ? error.toString() : error.getMessage());
        }
    }

    private static JSONObject ok(String text) {
        try {
            JSONObject result = new JSONObject();
            JSONArray content = new JSONArray();
            content.put(new JSONObject().put("type", "text").put("text", text));
            result.put("content", content);
            result.put("isError", false);
            return result;
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    private static JSONObject err(String message) {
        try {
            JSONObject result = ok(message);
            result.put("isError", true);
            return result;
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    private static String requireArg(JSONObject args, String key) {
        String value = args.optString(key, null);
        if (value == null) {
            throw new IllegalArgumentException("缺少参数: " + key);
        }
        return value;
    }

    // ------------------------------------------------------------------ project resolution

    private static List<File> projectDirs(Context context) {
        List<File> out = new ArrayList<>();
        File root = context.getExternalFilesDir("projects");
        if (root == null) {
            root = new File(context.getFilesDir(), "projects");
        }
        File[] children = root.listFiles();
        if (children != null) {
            for (File child : children) {
                if (child.isDirectory() && new File(child, "app.json").isFile()) {
                    out.add(child);
                }
            }
        }
        return out;
    }

    private static File requireProject(Context context, JSONObject args) {
        String name = args.optString("project", "").trim();
        File root = context.getExternalFilesDir("projects");
        if (root == null) {
            root = new File(context.getFilesDir(), "projects");
        }
        if (!name.isEmpty()) {
            if (name.contains("/") || name.contains("\\") || name.contains("..")) {
                throw new IllegalArgumentException("项目名不合法");
            }
            File dir = new File(root, name);
            if (!dir.isDirectory()) {
                throw new IllegalArgumentException("项目不存在: " + name);
            }
            return dir;
        }
        List<File> dirs = projectDirs(context);
        if (dirs.size() == 1) {
            return dirs.get(0);
        }
        if (dirs.isEmpty()) {
            throw new IllegalArgumentException("没有可用项目");
        }
        StringBuilder names = new StringBuilder();
        for (File dir : dirs) {
            if (names.length() > 0) {
                names.append(", ");
            }
            names.append(dir.getName());
        }
        throw new IllegalArgumentException("存在多个项目，请通过 project 参数指定: " + names);
    }

    private static File resolveFile(File projectDir, String relativePath) {
        String path = relativePath == null ? "" : relativePath.trim().replace('\\', '/');
        if (path.isEmpty()) {
            throw new IllegalArgumentException("路径不能为空");
        }
        File file = new File(projectDir, path);
        try {
            String rootPath = projectDir.getCanonicalPath();
            String filePath = file.getCanonicalPath();
            if (!filePath.equals(rootPath) && !filePath.startsWith(rootPath + File.separator)) {
                throw new IllegalArgumentException("路径越界: " + relativePath);
            }
        } catch (IllegalArgumentException e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalArgumentException("路径不合法: " + relativePath);
        }
        return file;
    }

    private static String relative(File root, File file) throws Exception {
        return file.getCanonicalPath().substring(root.getCanonicalPath().length() + 1)
                .replace(File.separatorChar, '/');
    }

    // ------------------------------------------------------------------ app.json helpers

    private static JSONObject readAppJson(File projectDir) {
        try {
            File file = new File(projectDir, "app.json");
            if (file.isFile()) {
                return new JSONObject(Util.readText(file));
            }
        } catch (Throwable ignored) {
            // fall through
        }
        return new JSONObject();
    }

    private static void writeAppJson(File projectDir, JSONObject json) throws Exception {
        Util.writeText(new File(projectDir, "app.json"), json.toString(2));
    }

    private static AppConfig toAppConfig(JSONObject json) {
        AppConfig config = new AppConfig();
        config.setName(json.optString("name", "App"));
        config.setPackageName(json.optString("packageName", ""));
        config.setVersionCode(json.optInt("versionCode", 1));
        config.setVersionName(json.optString("versionName", "1.0.0"));
        config.setTheme(json.optString("theme", "Default_Light.json"));
        List<String> modules = new ArrayList<>();
        JSONArray moduleArray = json.optJSONArray("modules");
        if (moduleArray != null) {
            for (int i = 0; i < moduleArray.length(); i++) {
                modules.add(moduleArray.optString(i));
            }
        }
        config.setModules(modules);
        List<String> permissions = new ArrayList<>();
        JSONArray permArray = json.optJSONArray("userPermission");
        if (permArray != null) {
            for (int i = 0; i < permArray.length(); i++) {
                permissions.add(permArray.optString(i));
            }
        }
        config.setUserPermission(permissions);
        return config;
    }

    private static JSONObject buildConfigJsonObject(BuildConfig config) throws Exception {
        return new JSONObject()
                .put("encryption_lua", config.encryptionLua)
                .put("page_package_guard", config.pagePackageGuard)
                .put("optimize_apk", config.optimizeApk)
                .put("apk_performance_optimize", config.apkPerformance)
                .put("dex_migration", config.dexMigration)
                .put("lua_to_so", config.luaToSo)
                .put("auto_install", config.autoInstall);
    }

    // ------------------------------------------------------------------ tool implementations

    private static String listProjects(Context context) throws Exception {
        JSONArray array = new JSONArray();
        for (File dir : projectDirs(context)) {
            JSONObject app = readAppJson(dir);
            array.put(new JSONObject()
                    .put("project", dir.getName())
                    .put("name", app.optString("name", ""))
                    .put("packageName", app.optString("packageName", ""))
                    .put("versionName", app.optString("versionName", ""))
                    .put("versionCode", app.optInt("versionCode", 0))
                    .put("path", dir.getAbsolutePath()));
        }
        return array.toString(2);
    }

    private static String projectInfo(Context context, File projectDir) throws Exception {
        JSONObject app = readAppJson(projectDir);
        BuildConfig config = BuildConfig.load(context, projectDir);
        File manifest = ProjectManifest.fileFor(projectDir);
        return new JSONObject()
                .put("project", projectDir.getName())
                .put("path", projectDir.getAbsolutePath())
                .put("app", app)
                .put("buildConfig", buildConfigJsonObject(config))
                .put("signing", new JSONObject(signingConfigJson(projectDir)))
                .put("manifestFile", manifest.getAbsolutePath())
                .put("manifestExists", manifest.isFile())
                .toString(2);
    }

    private static String listFiles(Context context, File projectDir, String dir) throws Exception {
        File start = dir == null || dir.trim().isEmpty() ? projectDir : resolveFile(projectDir, dir);
        if (!start.isDirectory()) {
            throw new IllegalArgumentException("目录不存在: " + dir);
        }
        List<String> lines = new ArrayList<>();
        walk(projectDir, start, lines, 0);
        StringBuilder sb = new StringBuilder();
        for (String line : lines) {
            sb.append(line).append('\n');
        }
        return sb.toString();
    }

    private static void walk(File root, File dir, List<String> out, int depth) throws Exception {
        if (out.size() >= 600 || depth > 12) {
            return;
        }
        File[] children = dir.listFiles();
        if (children == null) {
            return;
        }
        java.util.Arrays.sort(children, (a, b) -> a.getName().compareToIgnoreCase(b.getName()));
        for (File child : children) {
            if (out.size() >= 600) {
                return;
            }
            if (child.isDirectory()) {
                out.add(relative(root, child) + "/");
                walk(root, child, out, depth + 1);
            } else {
                out.add(relative(root, child) + "  (" + child.length() + " B)");
            }
        }
    }

    private static String readFile(Context context, File projectDir, String path) throws Exception {
        File file = resolveFile(projectDir, path);
        if (!file.isFile()) {
            throw new IllegalArgumentException("文件不存在: " + path);
        }
        if (file.length() > 1024 * 1024) {
            throw new IllegalArgumentException("文件超过 1MB，拒绝读取: " + path);
        }
        return Util.readText(file);
    }

    private static String writeFile(Context context, File projectDir, String path, String content)
            throws Exception {
        File file = resolveFile(projectDir, path);
        if (file.isDirectory()) {
            throw new IllegalArgumentException("目标是目录: " + path);
        }
        Util.writeText(file, content);
        return "已写入 " + path + "（" + content.getBytes("UTF-8").length + " 字节）";
    }

    private static String deleteFile(Context context, File projectDir, String path) throws Exception {
        File file = resolveFile(projectDir, path);
        if (!file.exists()) {
            throw new IllegalArgumentException("文件不存在: " + path);
        }
        if (file.isDirectory()) {
            Util.deleteRecursive(file);
        } else {
            //noinspection ResultOfMethodCallIgnored
            file.delete();
        }
        return "已删除 " + path;
    }

    private static String getManifest(Context context, File projectDir) throws Exception {
        AppConfig config = toAppConfig(readAppJson(projectDir));
        return ProjectManifest.loadForEditor(context, projectDir, config);
    }

    private static String setManifest(Context context, File projectDir, String content)
            throws Exception {
        ProjectManifest.ValidationResult result = ProjectManifest.validate(content);
        if (!result.valid) {
            throw new IllegalArgumentException("清单校验失败: " + result.message
                    + (result.line > 0 ? "（第 " + result.line + " 行）" : ""));
        }
        String normalized = content.endsWith("\n") ? content : content + "\n";
        Util.writeText(ProjectManifest.fileFor(projectDir), normalized);
        syncManifestToAppJson(projectDir, normalized);
        return "已保存 AndroidManifest.xml，共 " + result.permissions.size() + " 项权限";
    }

    private static String insertPermission(Context context, File projectDir, String permission)
            throws Exception {
        AppConfig config = toAppConfig(readAppJson(projectDir));
        String text = ProjectManifest.loadForEditor(context, projectDir, config);
        String updated = ProjectManifest.insertPermission(text, permission);
        if (updated == null) {
            return "权限已存在: " + permission;
        }
        Util.writeText(ProjectManifest.fileFor(projectDir), updated);
        syncManifestToAppJson(projectDir, updated);
        return "已插入权限: " + permission;
    }

    private static void syncManifestToAppJson(File projectDir, String manifestText) {
        try {
            DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
            factory.setNamespaceAware(false);
            Document doc = factory.newDocumentBuilder()
                    .parse(new InputSource(new StringReader(manifestText)));
            Element root = doc.getDocumentElement();
            JSONObject app = readAppJson(projectDir);
            String pkg = root.getAttribute("package");
            if (ProjectManifest.isValidPackage(pkg.trim())) {
                app.put("packageName", pkg.trim());
            }
            String code = root.getAttribute("android:versionCode").trim();
            if (!code.isEmpty()) {
                try {
                    app.put("versionCode", Integer.parseInt(code));
                } catch (NumberFormatException ignored) {
                    // ignore
                }
            }
            String name = root.getAttribute("android:versionName").trim();
            if (!name.isEmpty()) {
                app.put("versionName", name);
            }
            NodeList apps = root.getElementsByTagName("application");
            if (apps.getLength() > 0) {
                String label = ((Element) apps.item(0)).getAttribute("android:label");
                if (label != null && !label.isEmpty() && !label.startsWith("@")) {
                    app.put("name", label);
                }
            }
            JSONArray perms = new JSONArray();
            NodeList nodes = root.getElementsByTagName("uses-permission");
            for (int i = 0; i < nodes.getLength(); i++) {
                String perm = ((Element) nodes.item(i)).getAttribute("android:name");
                if (perm != null && !perm.isEmpty()) {
                    perms.put(perm);
                }
            }
            app.put("userPermission", perms);
            writeAppJson(projectDir, app);
        } catch (Throwable ignored) {
            // sync is best-effort
        }
    }

    private static String buildConfigJson(Context context, File projectDir) throws Exception {
        return buildConfigJsonObject(BuildConfig.load(context, projectDir)).toString(2);
    }

    private static String setBuildConfig(Context context, File projectDir, JSONObject args)
            throws Exception {
        BuildConfig config = BuildConfig.load(context, projectDir);
        if (args.has("encryption_lua")) {
            config.encryptionLua = args.optBoolean("encryption_lua", config.encryptionLua);
        }
        if (args.has("page_package_guard")) {
            config.pagePackageGuard = args.optBoolean("page_package_guard", config.pagePackageGuard);
        }
        if (args.has("optimize_apk")) {
            config.optimizeApk = args.optBoolean("optimize_apk", config.optimizeApk);
        }
        if (args.has("apk_performance_optimize")) {
            config.apkPerformance = args.optBoolean("apk_performance_optimize", config.apkPerformance);
        }
        if (args.has("dex_migration")) {
            config.dexMigration = args.optBoolean("dex_migration", config.dexMigration);
        }
        if (args.has("lua_to_so")) {
            config.luaToSo = args.optBoolean("lua_to_so", config.luaToSo);
        }
        if (args.has("auto_install")) {
            config.autoInstall = args.optBoolean("auto_install", config.autoInstall);
        }
        config.save(projectDir);
        return buildConfigJsonObject(config).toString(2);
    }

    private static String signingConfigJson(File projectDir) throws Exception {
        ProjectSigningConfig.Data data = ProjectSigningConfig.load(projectDir);
        return new JSONObject()
                .put("mode", data.mode)
                .put("scheme", data.scheme)
                .put("schemeLabel", data.schemeEnum().label)
                .put("alias", data.keyAlias == null ? "" : data.keyAlias)
                .put("originalName", data.originalName == null ? "" : data.originalName)
                .put("hasKeystore", ProjectSigningConfig.keyFileFor(projectDir).isFile())
                .toString();
    }
}
