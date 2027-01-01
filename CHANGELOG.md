# 更新日志 · 改造记录

按时间顺序记录 FusionApp+ 从 `10.0.7` 到 `10.5.47` 的改造。每个版本对应一次独立构建与签名校验（SHA-256 `c091409e…`）。

> 早期版本（10.0.7 – 10.3.1）是对运行环境的修复与去旧库；10.4.x 起开始大量用 Kotlin / Jetpack Compose 重写界面；10.5.x 重点是自建打包模板、编辑态/打包态统一、运行时调色板、MCP 与更新体系。

---

## 10.0.x – 10.2.x：运行时修复、内置模块与旧资源剥离

- **10.0.7** 修复 `TemplatePreview` 尺寸（`fillMaxWidth` → `fillMaxSize`）。
- **10.0.8** 运行项目报 `module 'import' not found`：补齐 `app/src/main/resources/lua/` 下 22 个内置 Lua 模块（import、loadlayout、util 等）。
- **10.0.9** 新增 `NextApp.extractBuiltinLuaModules()`：首次启动从 APK 的 `lua/` 条目释放内置模块到私有目录，供 `require` 查找。
- **10.1.0** 修正内置 Lua 模块中残留的旧包名：`net.fusionapp.core.util.ThreadSupport` → `com.android.aluaide.core.util.ThreadSupport` 等 3 处（import.lua / loadlayout.lua / util.lua）。
- **10.2.0（剥离旧库资源）**
  - 清理 `res/` 中大量 AAR 编译残留：先按资源名去重，删除 **533 个文件 / 4950 个条目**；再按引用闭包删除 **130 个死资源**。
  - `res` 从 **1168 文件 / 6.3MB → 518 文件 / 3.0MB**；以 `tools/stable-ids.txt` 保持资源 ID 稳定。
- **10.2.1** 恢复被误删但启动必需的 GMS 字符串资源，修复 `FirebaseInitProvider` 的 `Resources$NotFoundException`（#0x7f11005e）。
- **10.2.2** 恢复 `com.crashlytics.android.build_id`，修复启动时 Crashlytics build ID missing。

## 10.3.x：统一到原生 Material 3 主题

- **10.3.0** 全部界面改用 Material 3 原生主题、去掉自定义配色覆盖：重写 `Theme.kt`、`NextMainActivity.kt`、`CreateProjectSheet.kt`、清单页相关样式、`styles.xml`、`colors.xml`、`values-night`、`Ui.java`。
- **10.3.1** 修复编辑页顶栏“黑字压紫底”和抽屉选中项残留青绿：`colorPrimaryDark` 改为 Surface，统一状态栏样式，重做 `navigation_item_*` 等旧样式。

## 10.4.x：Kotlin / Compose 重写界面与调试器

- **10.4.0** 全面重写工具与配置页面：手册页、项目修复页、MCP 配置页、签名配置页、AndroidManifest 配置页；新增 `NextUi.kt`（`FusionPage` 页面骨架、`FusionCard`、`setFusionPage` 等）。
- **10.4.1** JS 调试页（网页调试器）从 Compose `AndroidView` 改为纯 Kotlin + 原生 View，修复真机顶栏下方整块空白。
- **10.4.2** 修复调试模式点击穿透：开启调试后点击元素不再触发网页自身的点击事件。
- **10.4.3** 调试面板由右侧抽屉改为底部面板。
- **10.4.4** 可视化内容编辑：按当前元素类型显示可编辑字段（文本、属性等），直接修改页面内容。
- **10.4.5** 高级调试能力：内边距 / 外边距 / 宽度 / 高度编辑，插入点击事件，以及在元素上方、下方、内部插入 HTML。
- **10.4.6** 调试面板功能分区，各分区可折叠。
- **10.4.7** 手册页复用项目内置的 Sora `LuaEditor` 只读代码编辑器，不再使用手搓高亮。
- **10.4.8** 修复长按拖动选择光标与系统手势冲突的问题。
- **10.4.9** 重写 Matisse 图片选择器、图片浏览弹窗、图标设计器、图标仓库；图标仓库菜单新增“编辑图标”入口（选中图标后进入图标编辑）。

## 10.5.0 – 10.5.10：图片体验、自建 APK 模板与打包可用性

- **10.5.0** 图片选择器流畅度优化；图片查看改为从底部升起的全高面板。
- **10.5.1** 继续优化图片选择器掉帧。
- **10.5.2（自建模板）** 不再沿用旧 APK 模板（内含老库与自定义主题），新建 `:template` 模块：
  - 裁剪 runtime jar，按 core 资源闭包生成 `res`，固定资源 ID 并与 attr / styleable 对齐；
  - 编写 `WelcomeActivity` / `FusionApplication` 启动壳（View + Material 3，不用旧自定义主题）；
  - 构建独立 release 模板 APK，并替换 IDE 内嵌的 `app/src/main/assets/app.apk`。
- **10.5.3** 修复“核心模板 APK 不存在，无法打包”：`NextApp` 增加 `ensureCoreApk()` 释放与缓存逻辑。
- **10.5.4** 修复打包第 2 步 `Axml.compile` 报 `No resource found for version: 0`：补充 ARSCLib 的 `frameworks/android/android-35.apk`。
- **10.5.5** 修复打包产物闪退：清理旧清单遗留的 `ProcessLifecycleOwnerInitializer` provider 声明，补模板根 `lua/` 内置模块。
- **10.5.6** 清单页版本与 AndroidManifest.xml 双向同步：移除运行库中的旧清单页 `d` 类，用 `d.kt`（Compose）重写；新增 `ProjectManifest.syncConfigAttributes()`，处理 `ManifestEditorActivity` 保存回写。
- **10.5.7** 修复重写后清单页底部保存按钮被截断：取消 Toolbar 折叠滚动。
- **10.5.8** 模板新增崩溃拦截页：`CrashHandler` + `CrashActivity`（独立 `:crash` 进程，保存崩溃信息、可复制/重启），并在 `ProjectManifest.effectiveText()` 中自动注入声明。
- **10.5.9** 修复打包产物在 `magicindicator` 的空指针崩溃：为模板补齐 `pager_navigator_layout*` 布局、id 与字符串资源。
- **10.5.10** 修复打包产物 `NoClassDefFoundError: core.ui.n.m`：模板新增 View + Material 3 的 `ImageViewer`，并删除模板 jar 中引用已不存在类的旧 `core/e`、`core/f`。

## 10.5.11 – 10.5.17：编辑态 / 打包态统一，编辑器与首页功能还原

- **10.5.11** 新增 `shared/` 共享源集：模板接入 Compose，两边编译同一份 `ImageViewer.kt` / `Theme.kt`，保证编辑器中运行与打包产物完全一致。
- **10.5.12** 修复打包态“图片信息”弹窗空白：资源解析兼容改写后的包名，并加入内置文案兜底。
- **10.5.13 / 10.5.14** 修复网页控制脚本重复注入：用 ASM 修补模板 jar 的 `FusionCoreWebView`，最终只在 `onPageFinished` 注入一次。
- **10.5.15** 编辑器重做 + 底部快捷输入（快捷功能栏）支持自定义配置：新增 `QuickBarConfig`、`QuickBarActions`、`QuickBarRecyclerView`、`QuickBarSettingsActivity`，支持增删、分组、长短按动作等。
- **10.5.16** 首页去掉搜索、改为菜单，并新增“导入项目 / 导入模块”两项（新增 `ProjectImport.kt`，逻辑对齐原版 `ImportActivity`）。
- **10.5.17** 恢复重做快捷栏时丢失的原版模块入口逻辑（“动作”入口与类名快捷项）。

## 10.5.18 – 10.5.29：快捷栏交互、导入导出、主题编辑页与模板运行时

- **10.5.18** 快捷栏设置入口移至右上角菜单。
- **10.5.19** 修复快捷栏拖拽排序错乱（先修）。
- **10.5.20** 拖拽交互难用，改为 ↑ / ↓ 点按式排序。
- **10.5.21** 工具页 / 我的页移除“签名配置”入口；首页项目菜单新增“导出项目”（压缩为 `.fap`）。
- **10.5.22** 修复导出文件仍是 `.zip`：对齐原版逻辑，使用 `ACTION_CREATE_DOCUMENT` + `CATEGORY_OPENABLE` + `*/*`，文件名 `项目名_版本名.fap`。
- **10.5.23** 用 Kotlin 重写原版 `ImportActivity`。
- **10.5.24** 首页性能优化（列表与重组开销）。
- **10.5.25** 用 Kotlin + Compose 重写编辑器主题编辑页（`EditorThemeActivity.kt`）。
- **10.5.26 / 10.5.27** 修复打包应用切换系统深浅色时崩溃（`No instantiated fragment` 于 `FusionActivity`）：从 `SavedStateRegistry` 的嵌套 Bundle 中精准剥离失配的 Fragment 状态。
- **10.5.28** 模板不再包含运行期调试器：删除全部 `DebugConsole*` 类及调用点。
- **10.5.29** 用 Kotlin 重写模板 `FusionActivity`，移除旧字节码与 lambda 类。

## 10.5.30 – 10.5.35：运行时调色板与主题资源消费

- **10.5.30（运行时调色板）**
  - 新增 `FusionPalette`：解析项目 `app.json → theme` 指向的主题 JSON（兼容旧字段），派生 Material 3 语义色，并生成 Compose `ColorScheme`。
  - 窗口 / 系统栏 / 模板启动页 / 崩溃页按 Activity 挂载调色板。
  - 作用域区分：**在 FA IDE 内运行项目时只对当前 Lua 运行页生效当前项目主题；打包后的应用全局生效**。
- **10.5.31** 新增 `FusionViewTheme`：运行时把 MaterialButton / Card / TextInput 等控件的编译期 M3 默认色替换为当前调色板语义色。
- **10.5.32**
  - 对话框全套换肤：新增 `FusionDialog`（`FusionMaterialAlertDialogBuilder`、`FusionAppCompatAlertDialogBuilder`、`FusionFrameworkAlertDialogBuilder`、`FusionBottomSheetDialog` 等兼容子类）。
  - `import.lua` 增加 `CLASS_ALIASES` 与 `luajava.bindClass` 包装，把 `MaterialAlertDialogBuilder`、`AlertDialog.Builder`、`BottomSheetDialog` 等重定向到 `Fusion*` 兼容类（三处 lua 同步）。
  - 补 Chip / TabLayout / Navigation / ProgressIndicator 等控件覆盖；主题加载增强回退（`theme/`、`assets/theme/`、默认 `Default_Light.json`）。
- **10.5.33** 修复换肤回归（改为按单个 View 的 context 解析调色板失败）：改为 `RootInfo` 统一传参 + 整树补扫。
- **10.5.34** 修复“FA 内运行仍不换肤”：发现编辑器运行页加载的是运行库中旧 `FusionActivity`；新增 `RunHooks` 与 ASM 补丁 `PatchRunHooks.java`，在三处生命周期注入，并在挂载后布局补扫 + `refresh()`。
- **10.5.35**
  - 重写 `FusionViewTheme.apply`：每一步 `safe` 隔离，单控件异常不再中断整段换肤。
  - 补齐 Slider / RangeSlider / TextInputLayout / 底部导航等；Slider 改用 active/inactive tintList 分读取，绝不调用会抛异常的 `getTrackTintList()`。
  - 新增反射兜底 `autoTint`（按 `getXxx/setXxx` 批量匹配颜色属性，跳过 `TrackTintList` / `TickTintList` 等易炸属性）。
  - 修正 `FusionPalette`：`secondary` 不再取 `indicatorStyle.lineColors[0]`，改由 `primary` 派生（修复滑块轨道发黄、指示器串色）。

## 10.5.36 – 10.5.47：首页、资源释放、MCP、更新与关于页

- **10.5.36** 首页性能与标准底栏：
  - 底栏换为标准 Material 3 `NavigationBar`（去掉自定义 container/colors/字号）；
  - 列表用 `SaveableStateHolder` 保留各 Tab 状态与滚动位置；刷新改用 `SharedFlow` 信号，避免整页重组；
  - 去掉嵌套带阴影 Card（改扁平 `surfaceContainerLow`、0dp elevation）；
  - 图标图标预热 `PerfWarmup`；`CrashRecorder` 改为后台批量写；内置 Lua 模块按指纹只解压一次。
- **10.5.37** 移除 `MediaStore.Downloads` 写入：崩溃日志只写私有目录 `files/logs`，不在公共 Download 留日志。
- **10.5.38** 修复升级不刷新内置资源：`NextApp.extractBundledModules()` 真正把 `assets/modules.zip` 解压到 `files/modules/`；`modules`、`templates`、`core.apk` 指纹统一为 `versionCode + lastUpdateTime + 资源长度`。
- **10.5.39** 修复 MCP 自启动：`NextMainActivity.onResume` 调用 `McpAutoStart.ensure`；补专用通知图标；修正 endpoint 显示。
- **10.5.40** 对照参考实现重写 MCP：
  - 协议层 `McpProtocol`：JSON-RPC 2.0、`initialize`（协议版本协商）、`ping`、`tools/list`、`tools/call`、通知无 id；
  - 服务层 `McpServer`：Streamable HTTP，支持 chunked、`Expect: 100-continue`、SSE、批量请求、`GET /health`、`GET /mcp` 405、三种鉴权（Header / Bearer / query token），停止时关闭活动 socket；
  - `McpPrefs` / `McpAutoStart` / `McpServerService`（前台服务 `specialUse`）/ `McpSettingsActivity`（Compose，地址复制按钮、开关即时生效、端口校验）。
- **10.5.41** 新建页面报“工程不可用!”：补 `extractBundledTemplates()` 把 `assets/templates.zip` 释放到 `files/templates/`，写 `.templates_stamp` 指纹并设置 `template_library_version = 5`。
- **10.5.42** 移除运行库旧 `AppUpdater`（`PatchRemoveAppUpdater` 删除 10 个类及 `MainActivity` 调用）；新增自研 `UpdateChecker.kt`（JSON 接口、版本比较、`ACTION_VIEW` 打开下载），“我的 → 检查更新”。
- **10.5.43** 更新地址沿用旧版 `https://cloud.166855.xyz/fa.json`。
- **10.5.44** 自动检测更新：启动静默检查、底栏“我的”与“检查更新”红点角标、首页 `ModalBottomSheet`（立即更新 / 不再提示 / 稍后再说，强制更新不可关闭）；“不再提示”按远端版本记录。
- **10.5.45** “关于”改为独立 `AboutActivity`：应用信息卡（图标、标语、版本）、链接卡、杂项卡。
- **10.5.46** 关于页：网站 → QQ 群（1136938846，支持拉起 QQ 加群 / 回退浏览器 / 复制群号）；更新接口 → 邮箱 `vip8865@yeah.net`（mailto / 复制）；杂项 → 技术栈（界面 / 运行时 / 服务 / 构建）。
- **10.5.47** 修复自动检测更新失效：
  - “不再提示”记录绑定应用版本（`update_skipped_app_version`），应用升级后旧跳过记录失效，重新提示；
  - 请求超时 10s → 15s、失败重试一次、补 User-Agent；
  - `onResume` 回到前台也静默复查（60 秒节流，同一进程只自动弹一次）。
