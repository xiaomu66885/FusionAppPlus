package com.android.aluaide.project;

import android.content.Context;

import com.android.aluaide.core.config.AppConfig;

import org.w3c.dom.Comment;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NamedNodeMap;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;
import org.xml.sax.Attributes;
import org.xml.sax.ErrorHandler;
import org.xml.sax.InputSource;
import org.xml.sax.Locator;
import org.xml.sax.SAXParseException;
import org.xml.sax.helpers.DefaultHandler;

import java.io.File;
import java.io.InputStream;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.parsers.SAXParser;
import javax.xml.parsers.SAXParserFactory;

/**
 * Per-project complete {@code AndroidManifest.xml} support: template generation,
 * app.json synchronization, validation, formatting, permission dictionary insertion
 * and final compilation to the binary manifest placed into the packaged APK.
 */
public final class ProjectManifest {

    public static final String FILE_NAME = "AndroidManifest.xml";
    public static final String LEGACY_FILE_NAME = "permission.xml";
    public static final String DEFAULT_ASSET = "pm/AndroidManifest_default.xml";

    public static final String[] DEFAULT_PERMISSIONS = {
            "android.permission.INTERNET",
            "android.permission.ACCESS_NETWORK_STATE",
            "android.permission.ACCESS_WIFI_STATE",
            "android.permission.REQUEST_INSTALL_PACKAGES"
    };

    private static final String PLACEHOLDER_APP_NAME = "{{APP_NAME}}";
    private static final String PLACEHOLDER_PACKAGE = "{{PACKAGE_NAME}}";
    private static final String PLACEHOLDER_VERSION_CODE = "{{VERSION_CODE}}";
    private static final String PLACEHOLDER_VERSION_NAME = "{{VERSION_NAME}}";
    private static final String PLACEHOLDER_PERMISSIONS = "{{USES_PERMISSIONS}}";

    private static final Pattern PACKAGE_PATTERN =
            Pattern.compile("^[a-zA-Z][a-zA-Z0-9_]*(\\.[a-zA-Z][a-zA-Z0-9_]*)+$");
    private static final Pattern AUTHORITY_SUFFIX =
            Pattern.compile("^(.*)\\.(FileProvider|DownloadFileProvider|lifecycle-process)$");
    private static final Pattern LEGACY_PERMISSION =
            Pattern.compile("<uses-permission[^>]*android:name=\"([^\"]+)\"");

    private ProjectManifest() {
    }

    public static final class Info {
        public String text;
        public String packageName;
        public int permissionCount;
        public byte[] binary;
    }

    public static final class ValidationResult {
        public final boolean valid;
        public final String message;
        public final int line;
        public final int column;
        public final List<String> permissions;

        ValidationResult(boolean valid, String message, int line, int column,
                         List<String> permissions) {
            this.valid = valid;
            this.message = message;
            this.line = line;
            this.column = column;
            this.permissions = permissions;
        }
    }

    public static File fileFor(File projectDir) {
        return new File(projectDir, FILE_NAME);
    }

    public static boolean isValidPackage(String pkg) {
        return pkg != null && PACKAGE_PATTERN.matcher(pkg).matches();
    }

    // ------------------------------------------------------------------ template / ensure

    public static void ensure(Context context, File projectDir, AppConfig config) {
        if (projectDir == null) {
            return;
        }
        File file = fileFor(projectDir);
        if (file.isFile()) {
            return;
        }
        try {
            Util.writeText(file, buildDefaultText(context, projectDir, config));
        } catch (Throwable ignored) {
            // caller will report when compiling
        }
    }

    public static String resetToDefault(Context context, File projectDir, AppConfig config) {
        try {
            String text = buildDefaultText(context, projectDir, config);
            Util.writeText(fileFor(projectDir), text);
            return text;
        } catch (Throwable error) {
            return null;
        }
    }

    private static String buildDefaultText(Context context, File projectDir, AppConfig config)
            throws Exception {
        String template = readTemplate(context);
        List<String> permissions = readPermissionNames(projectDir, config, true);
        String packageName = config != null && config.getPackageName() != null
                ? config.getPackageName().trim() : "";
        String appName = config != null && config.getName() != null
                ? config.getName() : "";
        String versionName = config != null && config.getVersionName() != null
                ? config.getVersionName() : "1.0.0";
        int versionCode = config != null && config.getVersionCode() > 0
                ? config.getVersionCode() : 1;
        StringBuilder permissionXml = new StringBuilder();
        for (String permission : permissions) {
            permissionXml.append("    <uses-permission android:name=\"")
                    .append(escapeAttr(permission)).append("\" />\n");
        }
        String text = template
                .replace(PLACEHOLDER_APP_NAME, escapeAttr(appName))
                .replace(PLACEHOLDER_PACKAGE, escapeAttr(packageName))
                .replace(PLACEHOLDER_VERSION_NAME, escapeAttr(versionName))
                .replace(PLACEHOLDER_VERSION_CODE, String.valueOf(versionCode))
                .replace(PLACEHOLDER_PERMISSIONS, permissionXml.toString());
        try {
            return format(text);
        } catch (Throwable ignored) {
            return text;
        }
    }

    private static String readTemplate(Context context) throws Exception {
        try (InputStream in = context.getAssets().open(DEFAULT_ASSET)) {
            return new String(Util.readAll(in), StandardCharsets.UTF_8);
        }
    }

    private static List<String> readPermissionNames(File projectDir, AppConfig config,
                                                    boolean includeDefaults) {
        LinkedHashSet<String> names = new LinkedHashSet<>();
        File legacy = new File(projectDir, LEGACY_FILE_NAME);
        if (legacy.isFile()) {
            try {
                Matcher matcher = LEGACY_PERMISSION.matcher(Util.readText(legacy));
                while (matcher.find()) {
                    addNormalized(names, matcher.group(1));
                }
            } catch (Throwable ignored) {
                // ignore
            }
        }
        if (config != null && config.getUserPermission() != null) {
            for (String raw : config.getUserPermission()) {
                addNormalized(names, raw);
            }
        }
        if (names.isEmpty() && includeDefaults) {
            Collections.addAll(names, DEFAULT_PERMISSIONS);
        }
        return new ArrayList<>(names);
    }

    private static void addNormalized(Set<String> out, String raw) {
        if (raw == null) {
            return;
        }
        String name = raw.trim();
        if (name.isEmpty() || name.startsWith("<")) {
            return;
        }
        if (!name.contains(".")) {
            name = "android.permission." + name;
        }
        out.add(name);
    }

    // ------------------------------------------------------------------ editor helpers

    /** Ensures the manifest exists, syncs app.json values into it and returns the text. */
    public static String loadForEditor(Context context, File projectDir, AppConfig config) {
        ensure(context, projectDir, config);
        try {
            return effectiveText(context, projectDir, config, false, null);
        } catch (Throwable error) {
            try {
                return Util.readText(fileFor(projectDir));
            } catch (Throwable ignored) {
                return "";
            }
        }
    }

    public static void syncFromConfig(Context context, File projectDir, AppConfig config) {
        if (projectDir == null || config == null) {
            return;
        }
        try {
            ensure(context, projectDir, config);
            File file = fileFor(projectDir);
            String old = file.isFile() ? Util.readText(file) : "";
            String updated = effectiveText(context, projectDir, config, true, null);
            if (!updated.equals(old)) {
                Util.writeText(file, updated);
            }
        } catch (Throwable ignored) {
            // app.json sync must never crash the editor
        }
    }

    /**
     * 把 app.json（项目配置）里的包名、版本代码、版本名与应用名称同步到项目 AndroidManifest.xml。
     * 只有属性值确实不同才写文件，避免无意义的重新排版；返回是否发生了修改。
     */
    public static boolean syncConfigAttributes(File projectDir, AppConfig config) {
        if (projectDir == null || config == null) {
            return false;
        }
        try {
            File file = fileFor(projectDir);
            if (!file.isFile()) {
                return false;
            }
            String text = Util.readText(file);
            DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
            factory.setNamespaceAware(false);
            factory.setExpandEntityReferences(false);
            Document doc = factory.newDocumentBuilder()
                    .parse(new InputSource(new StringReader(text)));
            Element root = doc.getDocumentElement();
            if (root == null || !"manifest".equals(root.getTagName())) {
                return false;
            }
            boolean changed = false;
            String pkg = config.getPackageName() == null ? "" : config.getPackageName().trim();
            if (isValidPackage(pkg) && !pkg.equals(root.getAttribute("package"))) {
                root.setAttribute("package", pkg);
                changed = true;
            }
            int code = config.getVersionCode();
            if (code > 0 && !String.valueOf(code).equals(root.getAttribute("android:versionCode"))) {
                root.setAttribute("android:versionCode", String.valueOf(code));
                changed = true;
            }
            String versionName = config.getVersionName();
            if (versionName != null && !versionName.isEmpty()
                    && !versionName.equals(root.getAttribute("android:versionName"))) {
                root.setAttribute("android:versionName", versionName);
                changed = true;
            }
            String appName = config.getName();
            if (appName != null && !appName.isEmpty()) {
                NodeList apps = root.getElementsByTagName("application");
                for (int i = 0; i < apps.getLength(); i++) {
                    Element app = (Element) apps.item(i);
                    if (!app.hasAttribute("android:label")) {
                        continue;
                    }
                    String label = app.getAttribute("android:label");
                    if (label != null && label.startsWith("@")) {
                        continue;
                    }
                    if (!appName.equals(label)) {
                        app.setAttribute("android:label", appName);
                        changed = true;
                    }
                }
            }
            if (isValidPackage(pkg)) {
                NodeList providers = root.getElementsByTagName("provider");
                for (int i = 0; i < providers.getLength(); i++) {
                    Element provider = (Element) providers.item(i);
                    String authorities = provider.getAttribute("android:authorities");
                    if (authorities == null || authorities.isEmpty()) {
                        continue;
                    }
                    Matcher matcher = AUTHORITY_SUFFIX.matcher(authorities);
                    if (matcher.matches()) {
                        String expected = pkg + "." + matcher.group(2);
                        if (!expected.equals(authorities)) {
                            provider.setAttribute("android:authorities", expected);
                            changed = true;
                        }
                    }
                }
            }
            if (!changed) {
                return false;
            }
            StringBuilder sb = new StringBuilder();
            sb.append("<?xml version=\"1.0\" encoding=\"utf-8\"?>\n");
            printNode(root, 0, sb);
            Util.writeText(file, sb.toString());
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

    public static ValidationResult validate(String text) {
        final List<String> permissions = new ArrayList<>();
        final int[] line = {1};
        final int[] column = {1};
        try {
            DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
            factory.setNamespaceAware(false);
            factory.setExpandEntityReferences(false);
            DocumentBuilder builder = factory.newDocumentBuilder();
            builder.setErrorHandler(new ErrorHandler() {
                @Override
                public void warning(SAXParseException e) {
                }

                @Override
                public void error(SAXParseException e) throws SAXParseException {
                    throw e;
                }

                @Override
                public void fatalError(SAXParseException e) throws SAXParseException {
                    throw e;
                }
            });
            Document doc = builder.parse(new InputSource(new StringReader(text)));
            Element root = doc.getDocumentElement();
            if (root == null || !"manifest".equals(root.getTagName())) {
                return new ValidationResult(false, "根元素必须是 <manifest>", 1, 1, permissions);
            }
            String pkg = root.getAttribute("package");
            if (pkg != null && !pkg.trim().isEmpty() && !isValidPackage(pkg.trim())) {
                return new ValidationResult(false,
                        "package 属性不合法: " + pkg + "（应类似 com.example.app）", 1, 1, permissions);
            }
            NodeList nodes = root.getElementsByTagName("uses-permission");
            for (int i = 0; i < nodes.getLength(); i++) {
                Element element = (Element) nodes.item(i);
                String name = element.getAttribute("android:name");
                if (name != null && !name.isEmpty()) {
                    permissions.add(name);
                }
            }
            // targetSdk 31+: components with an intent-filter must declare android:exported,
            // otherwise the platform rejects the APK at install time (manifest malformed).
            String[] componentTags = {"activity", "activity-alias", "service", "receiver", "provider"};
            for (String tag : componentTags) {
                NodeList components = root.getElementsByTagName(tag);
                for (int i = 0; i < components.getLength(); i++) {
                    Element component = (Element) components.item(i);
                    if (!hasIntentFilter(component)) {
                        continue;
                    }
                    String exported = component.getAttribute("android:exported");
                    if (exported == null || exported.trim().isEmpty()) {
                        String name = component.getAttribute("android:name");
                        return new ValidationResult(false,
                                "<" + tag + "> " + (name == null || name.trim().isEmpty()
                                        ? "(未命名)" : name.trim())
                                        + " 含 intent-filter 但缺少 android:exported，"
                                        + "targetSdk 31+ 会拒绝安装",
                                0, 0, permissions);
                    }
                }
            }
            // secondary pass to capture line/column of uses-permission
            try {
                SAXParserFactory saxFactory = SAXParserFactory.newInstance();
                saxFactory.setNamespaceAware(false);
                SAXParser sax = saxFactory.newSAXParser();
                DefaultHandler handler = new DefaultHandler() {
                    @Override
                    public void setDocumentLocator(Locator locator) {
                        // not used
                    }

                    @Override
                    public void startElement(String uri, String localName, String qName,
                                             Attributes attributes) {
                        if ("uses-permission".equals(qName) && line[0] == 1 && column[0] == 1) {
                            line[0] = 0;
                        }
                    }
                };
                sax.parse(new InputSource(new StringReader(text)), handler);
            } catch (Throwable ignored) {
                // line tracking is best effort
            }
            return new ValidationResult(true, "XML 合法，共 " + permissions.size() + " 项权限",
                    0, 0, permissions);
        } catch (SAXParseException e) {
            return new ValidationResult(false, e.getMessage(), e.getLineNumber(),
                    e.getColumnNumber(), permissions);
        } catch (Throwable e) {
            return new ValidationResult(false, String.valueOf(e.getMessage()), 0, 0, permissions);
        }
    }

    private static boolean hasIntentFilter(Element component) {
        NodeList children = component.getChildNodes();
        for (int i = 0; i < children.getLength(); i++) {
            Node child = children.item(i);
            if (child.getNodeType() == Node.ELEMENT_NODE
                    && "intent-filter".equals(((Element) child).getTagName())) {
                return true;
            }
        }
        return false;
    }

    public static String format(String text) throws Exception {
        DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
        factory.setNamespaceAware(false);
        factory.setExpandEntityReferences(false);
        DocumentBuilder builder = factory.newDocumentBuilder();
        builder.setErrorHandler(null);
        Document doc = builder.parse(new InputSource(new StringReader(text)));
        StringBuilder sb = new StringBuilder();
        sb.append("<?xml version=\"1.0\" encoding=\"utf-8\"?>\n");
        printNode(doc.getDocumentElement(), 0, sb);
        return sb.toString();
    }

    /**
     * Inserts a uses-permission element right before the application block without
     * reformatting the rest of the document (the user's own layout stays intact).
     *
     * @return new text, or null when the permission already exists
     */
    public static String insertPermission(String text, String permission) throws Exception {
        return insertPermission(text, permission, null);
    }

    /** Same as {@link #insertPermission(String, String)} with an optional Chinese comment above it. */
    public static String insertPermission(String text, String permission, String label)
            throws Exception {
        String source = text == null ? "" : text;
        String full = permission == null ? "" : permission.trim();
        if (full.isEmpty()) {
            return null;
        }
        if (!full.contains(".")) {
            full = "android.permission." + full;
        }
        ValidationResult check = validate(source);
        if (!check.valid) {
            String reason = check.message + (check.line > 0 ? "（第 " + check.line + " 行）" : "");
            throw new IllegalArgumentException("当前清单校验未通过：" + reason);
        }
        if (check.permissions != null && check.permissions.contains(full)) {
            return null;
        }
        int insertAt = -1;
        String indent = "    ";
        int application = source.indexOf("<application");
        if (application >= 0) {
            int lineStart = source.lastIndexOf('\n', application - 1) + 1;
            String prefix = source.substring(lineStart, application);
            if (prefix.trim().isEmpty()) {
                insertAt = lineStart;
                if (!prefix.isEmpty()) {
                    indent = prefix;
                }
            }
        }
        if (insertAt < 0) {
            int close = source.lastIndexOf("</manifest>");
            if (close >= 0) {
                int lineStart = source.lastIndexOf('\n', close - 1) + 1;
                String prefix = source.substring(lineStart, close);
                if (prefix.trim().isEmpty()) {
                    insertAt = lineStart;
                    if (!prefix.isEmpty()) {
                        indent = prefix;
                    }
                } else {
                    insertAt = close;
                }
            }
        }
        if (insertAt < 0) {
            throw new IllegalArgumentException("未找到 <application> 或 </manifest> 标签");
        }
        StringBuilder addition = new StringBuilder();
        if (insertAt > 0 && source.charAt(insertAt - 1) != '\n') {
            addition.append('\n');
        }
        String safeLabel = label == null ? "" : label
                .replace("--", "- -").replace('\r', ' ').replace('\n', ' ').trim();
        if (!safeLabel.isEmpty()) {
            addition.append(indent).append("<!-- ").append(safeLabel).append(" -->\n");
        }
        addition.append(indent).append("<uses-permission android:name=\"")
                .append(escapeAttr(full)).append("\" />\n");
        // span>insertion point always ends with a newline; an inline </manifest> stays on its own line
        return source.substring(0, insertAt) + addition + source.substring(insertAt);
    }

    // ------------------------------------------------------------------ compile for packaging

    public static byte[] compile(Context context, File projectDir, AppConfig config,
                                 byte[] resourcesArsc) throws Exception {
        Info info = effective(context, projectDir, config, resourcesArsc);
        return info.binary;
    }

    public static Info effective(Context context, File projectDir, AppConfig config,
                                 byte[] resourcesArsc) throws Exception {
        Info info = new Info();
        info.text = effectiveText(context, projectDir, config, true, resourcesArsc);
        ValidationResult check = validate(info.text);
        if (!check.valid) {
            throw new IllegalArgumentException("AndroidManifest.xml 校验失败: " + check.message);
        }
        try {
            DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
            factory.setNamespaceAware(false);
            Document doc = factory.newDocumentBuilder()
                    .parse(new InputSource(new StringReader(info.text)));
            info.packageName = doc.getDocumentElement().getAttribute("package").trim();
            info.permissionCount = check.permissions.size();
        } catch (Throwable ignored) {
            // validate already parsed successfully
        }
        if (!isValidPackage(info.packageName)) {
            throw new IllegalArgumentException("包名无效: " + info.packageName
                    + "，请在项目配置或 AndroidManifest.xml 中设置");
        }
        if (resourcesArsc != null) {
            File workDir = null;
            try {
                workDir = context == null ? null : context.getCacheDir();
            } catch (Throwable ignored) {
                // fall back to the JVM temp directory
            }
            info.binary = Axml.compile(info.text, resourcesArsc, workDir);
        }
        return info;
    }

    private static String effectiveText(Context context, File projectDir, AppConfig config,
                                       boolean syncToText, byte[] unusedAsrc) throws Exception {
        ensure(context, projectDir, config);
        File file = fileFor(projectDir);
        String text = file.isFile() ? Util.readText(file) : buildDefaultText(context, projectDir, config);
        // Resolve any leftover placeholders (e.g. user copied the template manually).
        StringBuilder permissionXml = new StringBuilder();
        for (String permission : readPermissionNames(projectDir, config, true)) {
            permissionXml.append("    <uses-permission android:name=\"")
                    .append(escapeAttr(permission)).append("\" />\n");
        }
        text = text.replace(PLACEHOLDER_APP_NAME,
                        escapeAttr(config != null && config.getName() != null ? config.getName() : ""))
                .replace(PLACEHOLDER_PACKAGE,
                        escapeAttr(config != null && config.getPackageName() != null
                                ? config.getPackageName().trim() : ""))
                .replace(PLACEHOLDER_VERSION_NAME,
                        escapeAttr(config != null && config.getVersionName() != null
                                ? config.getVersionName() : "1.0.0"))
                .replace(PLACEHOLDER_VERSION_CODE,
                        String.valueOf(config != null && config.getVersionCode() > 0
                                ? config.getVersionCode() : 1))
                .replace(PLACEHOLDER_PERMISSIONS, permissionXml.toString());

        DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
        factory.setNamespaceAware(false);
        factory.setExpandEntityReferences(false);
        Document doc = factory.newDocumentBuilder()
                .parse(new InputSource(new StringReader(text)));
        Element root = doc.getDocumentElement();
        if (root == null || !"manifest".equals(root.getTagName())) {
            throw new IllegalArgumentException("AndroidManifest.xml 根元素必须是 <manifest>");
        }
        String pkg = root.getAttribute("package");
        if (config != null && config.getPackageName() != null
                && !config.getPackageName().trim().isEmpty()) {
            pkg = config.getPackageName().trim();
            root.setAttribute("package", pkg);
        }
        if (!isValidPackage(pkg)) {
            throw new IllegalArgumentException("包名无效: " + pkg
                    + "，请在项目配置或 AndroidManifest.xml 中设置");
        }
        if (config != null) {
            if (config.getVersionCode() > 0) {
                root.setAttribute("android:versionCode", String.valueOf(config.getVersionCode()));
            }
            if (config.getVersionName() != null && !config.getVersionName().isEmpty()) {
                root.setAttribute("android:versionName", config.getVersionName());
            }
            String appName = config.getName();
            if (appName != null && !appName.isEmpty()) {
                NodeList apps = root.getElementsByTagName("application");
                for (int i = 0; i < apps.getLength(); i++) {
                    Element app = (Element) apps.item(i);
                    if (app.hasAttribute("android:label")) {
                        app.setAttribute("android:label", appName);
                    }
                }
            }
        }
        // Keep provider authorities derived from the current application package.
        NodeList providers = root.getElementsByTagName("provider");
        for (int i = 0; i < providers.getLength(); i++) {
            Element provider = (Element) providers.item(i);
            String authorities = provider.getAttribute("android:authorities");
            if (authorities == null || authorities.isEmpty()) {
                continue;
            }
            Matcher matcher = AUTHORITY_SUFFIX.matcher(authorities);
            if (matcher.matches()) {
                provider.setAttribute("android:authorities", pkg + "." + matcher.group(2));
            }
        }
        // 旧模板壳遗留的组件在 10.5.5 自建模板中已不存在，保留会导致打包 APK 启动即崩
        // （provider 在 Application 创建前实例化，ClassNotFoundException 直接闪退），
        // 这里统一从旧项目清单里剔除，打包时也会同步回项目文件。
        removeComponentsByName(root, "provider", "androidx.lifecycle.ProcessLifecycleOwnerInitializer");
        removeComponentsByName(root, "activity", "com.android.aluaide.CrashActivity");
        // 自建模板内置崩溃拦截页（独立 :crash 进程），旧项目清单缺少声明时自动补上
        ensureCrashActivity(root);
        StringBuilder sb = new StringBuilder();
        sb.append("<?xml version=\"1.0\" encoding=\"utf-8\"?>\n");
        printNode(root, 0, sb);
        return sb.toString();
    }

    // ------------------------------------------------------------------ XML printing

    private static final String CRASH_ACTIVITY = "com.android.aluaide.core.CrashActivity";

    private static void ensureCrashActivity(Element root) {
        NodeList activities = root.getElementsByTagName("activity");
        for (int i = 0; i < activities.getLength(); i++) {
            Node node = activities.item(i);
            if (node instanceof Element
                    && CRASH_ACTIVITY.equals(((Element) node).getAttribute("android:name"))) {
                return;
            }
        }
        NodeList apps = root.getElementsByTagName("application");
        if (apps.getLength() == 0 || !(apps.item(0) instanceof Element)) {
            return;
        }
        Element app = (Element) apps.item(0);
        Document doc = root.getOwnerDocument();
        if (doc == null) {
            return;
        }
        Element activity = doc.createElement("activity");
        activity.setAttribute("android:name", CRASH_ACTIVITY);
        activity.setAttribute("android:theme", "@style/AppTheme");
        activity.setAttribute("android:exported", "false");
        activity.setAttribute("android:process", ":crash");
        activity.setAttribute("android:launchMode", "singleInstance");
        activity.setAttribute("android:excludeFromRecents", "true");
        activity.setAttribute("android:configChanges", "orientation|screenSize|keyboardHidden");
        app.appendChild(activity);
    }

    private static void removeComponentsByName(Element root, String tag, String className) {
        NodeList nodes = root.getElementsByTagName(tag);
        List<Element> stale = new ArrayList<>();
        for (int i = 0; i < nodes.getLength(); i++) {
            Node node = nodes.item(i);
            if (node instanceof Element) {
                Element element = (Element) node;
                if (className.equals(element.getAttribute("android:name"))) {
                    stale.add(element);
                }
            }
        }
        for (Element element : stale) {
            Node parent = element.getParentNode();
            if (parent != null) {
                parent.removeChild(element);
            }
        }
    }

    private static void printNode(Node node, int indent, StringBuilder sb) {
        switch (node.getNodeType()) {
            case Node.ELEMENT_NODE:
                printElement((Element) node, indent, sb);
                break;
            case Node.COMMENT_NODE:
                indent(sb, indent);
                sb.append("<!--")
                        .append(((Comment) node).getData().replace("\n", " ").trim())
                        .append("-->\n");
                break;
            case Node.TEXT_NODE:
            case Node.CDATA_SECTION_NODE: {
                String value = node.getNodeValue();
                if (value != null && !value.trim().isEmpty()) {
                    indent(sb, indent);
                    sb.append(escapeText(value.trim())).append('\n');
                }
                break;
            }
            default:
                break;
        }
    }

    private static void printElement(Element element, int indent, StringBuilder sb) {
        StringBuilder open = new StringBuilder();
        open.append('<').append(element.getTagName());
        NamedNodeMap attributes = element.getAttributes();
        List<String> attrTexts = new ArrayList<>();
        for (int i = 0; i < attributes.getLength(); i++) {
            Node attr = attributes.item(i);
            String name = attr.getNodeName();
            if (name == null) {
                continue;
            }
            attrTexts.add(name + "=\"" + escapeAttr(attr.getNodeValue()) + "\"");
        }
        int inlineOpenLength = indent * 4 + open.length();
        for (String attrText : attrTexts) {
            inlineOpenLength += attrText.length() + 1;
        }
        boolean multiLineAttrs = !attrTexts.isEmpty() && inlineOpenLength > 96;
        if (multiLineAttrs) {
            for (String attrText : attrTexts) {
                open.append('\n');
                indent(open, indent + 1);
                open.append(attrText);
            }
        } else {
            for (String attrText : attrTexts) {
                open.append(' ').append(attrText);
            }
        }

        List<Node> childElements = new ArrayList<>();
        List<Node> comments = new ArrayList<>();
        StringBuilder textContent = new StringBuilder();
        NodeList children = element.getChildNodes();
        for (int i = 0; i < children.getLength(); i++) {
            Node child = children.item(i);
            short type = child.getNodeType();
            if (type == Node.ELEMENT_NODE) {
                childElements.add(child);
            } else if (type == Node.COMMENT_NODE) {
                comments.add(child);
            } else if (type == Node.TEXT_NODE || type == Node.CDATA_SECTION_NODE) {
                String value = child.getNodeValue();
                if (value != null && !value.trim().isEmpty()) {
                    textContent.append(value.trim());
                }
            }
        }
        boolean hasStructure = !childElements.isEmpty() || !comments.isEmpty();
        if (!hasStructure && textContent.length() == 0) {
            indent(sb, indent);
            sb.append(open).append(" />\n");
            return;
        }
        if (!hasStructure) {
            indent(sb, indent);
            sb.append(open).append('>').append(escapeText(textContent.toString()))
                    .append("</").append(element.getTagName()).append(">\n");
            return;
        }
        indent(sb, indent);
        sb.append(open).append(">\n");
        for (int i = 0; i < children.getLength(); i++) {
            printNode(children.item(i), indent + 1, sb);
        }
        indent(sb, indent);
        sb.append("</").append(element.getTagName()).append(">\n");
    }

    private static void indent(StringBuilder sb, int level) {
        for (int i = 0; i < level; i++) {
            sb.append("    ");
        }
    }

    private static String escapeAttr(String value) {
        if (value == null) {
            return "";
        }
        return value.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
                .replace("\"", "&quot;");
    }

    private static String escapeText(String value) {
        if (value == null) {
            return "";
        }
        return value.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }
}
