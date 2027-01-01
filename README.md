# FusionApp+

在 Android 设备上学习、构建、启动应用的 Lua IDE。界面以 Kotlin + Jetpack Compose 重写，复用 Lua（AndroLua / LuaJava）运行时与原生打包能力，并从零重建了 APK 打包模板。

当前版本：**10.5.47 (1073)** · 包名 `com.android.aluaide` · minSdk 23 / targetSdk 34 / compileSdk 35

## 特性

- **项目与页面**：新建 / 导入 / 导出 / 删除项目；页面模板（基础、侧滑、底栏、标签栏）；`view.json`、`control.json`、主题与应用图标编辑
- **编辑器**：Lua 代码编辑（Sora Editor）、文件树、自动保存、快捷功能栏（自定义分组 / 动作 / 排序）、编辑器主题配色
- **页面调试**：网页调试器（元素选中、可视化改内容 / 样式 / 间距 / 宽高、插入点击事件与 HTML、面板分区折叠、调试态拦截点击穿透）、JS 控制器
- **原生打包**：把工程、Lua 页面、图标、主题注入自建模板，输出可独立安装的 APK（.fap 项目包导出 / 导入）
- **运行时调色板**：项目主题 JSON 在运行时驱动 Compose 与原生 Material 控件换肤，编辑器中运行仅当前页面生效、打包后全局生效
- **工具页**：手册、JS 调试器、项目修复、MCP 服务、设计中心（Matisse 图片选择、图标设计器与图标仓库、图片查看）
- **MCP 服务**：内置 Streamable HTTP（JSON-RPC 2.0）服务端，默认 `127.0.0.1:8765`，支持 SSE、批量请求、局域网、Token 鉴权与前台服务
- **更新检查**：启动 / 回到前台自动检查，底栏与“我的 → 检查更新”红点同步，首页 `ModalBottomSheet` 弹出（支持“不再提示”，升级后自动重新提示）
- **关于页**：应用信息、QQ 群（1136938846）、反馈邮箱、技术栈

## 主要改造

### 1. 剥离旧库与资源瘦身

- **资源清理（10.2.0）**：`res/` 中大量 AAR 编译残留按资源名去重，删除 533 个文件 / 4950 个条目，再按引用闭包删 130 个死资源；`res` 从 1168 文件 / 6.3MB 降到 518 文件 / 3.0MB，并用 `tools/stable-ids.txt` 锁定资源 ID。随后补回被误删的 GMS / Crashlytics 必需字符串（10.2.1 / 10.2.2）。
- **运行库旧实现替换**（不再反编译修改，而是用源码重写 + 字节码补丁）：
  | 旧实现 | 处理 |
  | --- | --- |
  | 内置 Lua 模块残留的 `net.fusionapp.*` 包名 | 改为 `com.android.aluaide.*`（10.1.0） |
  | 运行库旧清单页 `d` 类 | 删除旧类，`d.kt`（Compose）重写并双向同步版本（10.5.6） |
  | 运行库旧 `FusionActivity` | Kotlin 重写模板 `FusionActivity`，移除旧字节码（10.5.29） |
  | 模板旧调试器 `DebugConsole*` | 全部删除，打包产物不带调试器（10.5.28） |
  | 模板旧 `core/e`、`core/f`、旧图片查看器 | 删除；共享 `ImageViewer.kt` 重写（10.5.10 / 10.5.11） |
  | 运行库旧 `AppUpdater`（10 个类 + 启动调用） | `tools/PatchRemoveAppUpdater.java` 移除，重写 `UpdateChecker`（10.5.42） |
- **模板不再沿用旧 APK 模板**：改为自建 `:template` 模块，只保留运行框架必需类与资源（10.5.2）。
- `tools/` 下的 ASM 补丁脚本用于精确改动 jar 内运行库：
  - `PatchFusionActivity.java`、`PatchRunHooks.java`（运行页主题钩子）、`PatchWebControl.java`（网页控制只注入一次）、`PatchTemplateClean.java`（模板清理调试器）、`PatchRemoveAppUpdater.java`。

### 2. 原生 Material 3 与界面重写

- 10.3.0 起全部界面去掉自定义主题覆盖，改用 Material 3 原生主题。
- 用 Kotlin / Compose 重写：手册页、项目修复页、MCP 配置页、签名配置页、AndroidManifest 配置页、JS 调试器、编辑器主题页、ImportActivity、Matisse 选择器、图片查看、图标设计器与图标仓库、项目修复、关于页。
- 首页采用标准 Material 3 `NavigationBar`；列表使用 `SaveableStateHolder` 保留各 Tab 状态，滚动位置不丢；卡片改扁平风格（无嵌套阴影）。

### 3. 自建 APK 模板与打包链路

- `:template` 模块：裁剪 runtime jar、按 core 资源闭包生成 `res`、固定资源 ID 与 attr/styleable 对齐、View + Material 3 启动页 `WelcomeActivity`、`FusionApplication`；构建出的 release APK 替换 IDE 内嵌 `assets/app.apk`。
- 打包稳定性修复：模板 APK 释放与缓存、ARSCLib `android-35.apk` 框架资源、旧清单残留 provider 清理、打包产物崩溃拦截页（`:crash` 独立进程）、`magicindicator` 缺失资源补齐等。

### 4. 编辑态与打包态一致

- 新增 `shared/` 共享源集，IDE 与模板编译同一份 `ImageViewer.kt`、`Theme.kt`，从根源避免“编辑器里一个样、打包后另一个样”。
- 资源解析兼容打包后的包名改写，并带内置文案兜底；模板接入 Compose。

### 5. 运行时调色板与主题资源消费

目标：项目主题 JSON 只作用原本的 Lua 层，无法影响模板原生组件；现在让主题真正“消费”到原生控件上。

- **解析**：`FusionPalette` 读取项目 `app.json` 的 `theme` → `theme/<name>.json`（兼容 `assets/theme/` 与默认 `Default_Light.json`），解析旧字段并派生 Material 3 语义 token，生成 Compose `ColorScheme` 与映射表。
- **作用域**：在 IDE 内运行项目时，仅对当前 Lua 运行页这一 Activity 生效当前项目主题；打包后的应用全局生效。
- **原生控件换肤**：`FusionViewTheme` 在运行期替换编译期固化的 Material 默认色，覆盖按钮、卡片、输入框、标签、导航、Toolbar、对话框、Slider / RangeSlider、进度条、单选框、开关、文本与图标等；只替换仍等于基线色的值，保证幂等。
- **对话框**：`FusionDialog` 提供 `MaterialAlertDialogBuilder` 等的兼容子类，并在 `import.lua` 里通过 `CLASS_ALIASES` + `luajava.bindClass` 重定向 Lua 侧类名，使脚本里直接 new 的 Material 对话框也套用调色板。
- **IDE 内运行页挂载**：`RunHooks` + ASM（`PatchRunHooks`）在旧运行库 `FusionActivity` 的 `onCreate` / `onResume` / Lua 加载完成处注入，配合 `OnGlobalLayoutListener` 补扫与 `refresh()`，覆盖延迟 inflate 的页面。
- **稳健性**：滑块轨道分 active/inactive 读取（避开会抛异常的 `getTrackTintList()`）；`safe` 隔离单控件异常；反射 `autoTint` 兜底并跳过 `TrackTintList` / `TickTintList` 等危险属性；次级色 `secondary` 改由主色派生，不再误用指示器 `lineColors[0]`。
- **不覆盖**：硬编码 `textColor` / 十六进制色、WebView 内 HTML/CSS、系统 Toast、输入框选区手柄。

### 6. 模型/工具与导入导出

- 快捷功能栏支持分组、自定义动作、短按/长按、`↑/↓` 点按式排序、设置入口放在右上角菜单。
- 首页菜单提供“导入项目 / 导入模块”；项目导出为 `项目名_版本名.fap`（`ACTION_CREATE_DOCUMENT` + `*/*`，避免被追加 `.zip`）。
- 手册页复用 Sora `LuaEditor` 只读模式；网页调试器支持可视化编辑、高级样式、点击事件与 HTML 插入。

### 7. MCP 服务

- 协议对齐标准 MCP Streamable HTTP：JSON-RPC 2.0、`initialize` 协议版本协商、`ping`、`tools/list`、`tools/call`、通知；支持 `Transfer-Encoding: chunked`、`Expect: 100-continue`、SSE、批量请求、`GET /health`、`GET /mcp` 405。
- 三种鉴权：`X-MCP-Token`、`Authorization: Bearer`、`?token=`；局域网地址与本机地址分开显示；设置页 Compose 化，一键复制地址、端口校验（1024–65535）、开关即时生效。
- 前台服务使用 `FOREGROUND_SERVICE_TYPE_SPECIAL_USE`；`onResume` 依据开关自动拉起；停止时关闭活动连接。

### 8. 更新检查与关于页

- 自研 `UpdateChecker`：读取 `app_update_info`，按 `.` 分段数字比较版本；下载交给系统浏览器 / 下载器。
- 启动与回到前台静默检查；发现新版后点亮“我的”与“检查更新”红点，并弹出首页 `ModalBottomSheet`（立即更新 / 不再提示 / 稍后再说；强制更新不可关闭）。
- “不再提示”同时记录远端版本与当前应用版本：应用升级后旧记录自动失效，重新提示。
- 关于页独立为 `AboutActivity`：应用信息卡、QQ 群（1136938846，优先拉起手 Q 加群，失败回退网页 / 复制群号）、邮箱 `vip8865@yeah.net`、技术栈卡片。

### 9. 性能、存储与隐私

- 首页：去掉嵌套阴影卡片；用 `SharedFlow` 刷新信号 + `SaveableStateHolder` 避免整页重组；启动预热图标。
- 日志：`CrashRecorder` 改为后台单线程批量落盘；彻底移除 `MediaStore.Downloads` 写入，仅保留私有 `files/logs`。
- 资源释放：启动时释放 `assets/core.apk`、`assets/modules.zip`、`assets/templates.zip` 到私有目录；以 `versionCode + lastUpdateTime + 资源长度` 为指纹，安装或升级后自动重解压覆盖。

## 版本记录

完整的逐版本明细见 [CHANGELOG.md](CHANGELOG.md)。几个关键节点：

| 版本 | 说明 |
| --- | --- |
| 10.2.0 | 清理 res 旧库残留（1168 → 518 个文件） |
| 10.3.0 / 10.3.1 | 全面切换 Material 3 原生主题并修样式 |
| 10.4.0 – 10.4.9 | 重写工具页 / 调试器 / 图片选择器 / 图标页 |
| 10.5.2 | 自建 `:template` APK 模板 |
| 10.5.6 – 10.5.10 | 打包清单同步、崩溃拦截页、模板资源与图片查看器修复 |
| 10.5.11 | `shared/` 统一编辑态与打包态 |
| 10.5.20 – 10.5.25 | 快捷栏、`.fap` 导出、ImportActivity、首页性能、主题编辑页 |
| 10.5.27 – 10.5.29 | 修复切换深浅色崩溃、删模板调试器、重写 FusionActivity |
| 10.5.30 – 10.5.35 | 运行时调色板与全控件换肤 |
| 10.5.36 | 首页性能优化与标准底部导航栏 |
| 10.5.38 | `modules.zip` 释放与升级刷新指纹修复 |
| 10.5.40 | MCP 协议与实现全面重写 |
| 10.5.41 | 新建页面模板释放修复 |
| 10.5.42 – 10.5.44 | 移除旧 AppUpdater、重写更新检查、自动检测与红点 |
| 10.5.45 – 10.5.47 | 关于页、联系方式与技术栈、更新检测修复 |

## 工程结构

```
app/        主应用（Kotlin + Compose 界面、运行时钩子、MCP、更新、崩溃记录）
shared/     IDE 与模板共用代码（主题 / 调色板 / 对话框 / 图片查看）
template/   打包模板运行时（欢迎页、启动壳、崩溃拦截、FusionActivity）
tools/      ASM 补丁脚本、稳定资源 ID 表等构建辅助
```

关键源码位置：

- `app/src/main/java/com/android/aluaide/next/`：首页、工具页、编辑器、关于页、更新检查
- `app/src/main/java/com/android/aluaide/next/editor/`：快捷功能栏
- `app/src/main/java/com/android/aluaide/mcp/`：MCP 协议、服务、设置、自动启动
- `shared/src/main/java/com/android/aluaide/next/`：`FusionPalette`、`FusionViewTheme`、`FusionDialog`、`Theme`
- `template/src/main/java/com/android/aluaide/core/`：模板入口、`FusionActivity`、崩溃页
- `app/libs/aluaide-runtime.jar`：复用运行库（部分类由 `tools/Patch*.java` 修改）
- `app/src/main/assets/`：内嵌模板 `app.apk`、模板库 `templates.zip`、模块库 `modules.zip`

## 构建

环境要求：JDK 17+、Android SDK（compileSdk 35）、Gradle Wrapper。

```bash
export ANDROID_HOME=/path/to/android-sdk

# IDE
./gradlew :app:assembleRelease
# 模板（更新后需替换 app/src/main/assets/app.apk）
./gradlew :template:assembleRelease
```

输出：`app/build/outputs/apk/release/app-release.apk`

## 签名

`tools/fusion-debug.jks` **不提交到仓库**。本地需要固定签名时，把它放回 `tools/` 目录即可；密码默认与 `build.gradle.kts` 中占位一致，可通过 Gradle 属性覆盖：

```bash
./gradlew :app:assembleRelease \
  -Pfusion.storePassword=你的库密码 \
  -Pfusion.keyAlias=你的别名 \
  -Pfusion.keyPassword=你的密钥密码
```

没有该文件时，构建自动回退到 Android 默认 debug 签名（可正常编译安装，但签名与正式分发包不同）。

## 说明

- 更新检查地址配置在 `app/src/main/java/com/android/aluaide/next/UpdateChecker.kt` 的 `UPDATE_URL`。
- 修改内置模板库 / 模块库 / 模板 APK 后，请同步提升版本号或更新时间，以便客户端按指纹重新解压。
