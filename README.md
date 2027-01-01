# FusionApp+

在 Android 设备上学习、构建、启动应用的 Lua IDE。界面使用 Kotlin + Jetpack Compose 重写，复用原有的 Lua（AndroLua / LuaJava）运行时与打包能力。

当前版本：`10.5.47 (1073)`

## 功能

- **项目与页面**：新建 / 导入 / 导出 / 删除项目，页面模板（基础、侧滑、底栏、标签栏），`view.json` 配置与主题
- **原生打包**：把工程、资源、图标与 Lua 页面注入模板引擎，输出可独立安装的 APK
- **工具**：手册、JS 调试器、项目修复、MCP 服务
- **MCP 服务**：内置 Streamable HTTP（JSON-RPC 2.0）MCP 服务端，默认 `127.0.0.1:8765`，支持局域网访问与 Token 鉴权
- **更新检查**：启动 / 回到前台自动检查更新，底栏与「我的 → 检查更新」红点提示，底部弹出更新面板（支持「不再提示」）
- **关于页**：应用信息、QQ 群、反馈邮箱与技术栈

## 工程结构

```
app/       主应用（Compose 界面、MCP、更新检查、崩溃记录等）
shared/    界面主题与公共代码
template/  打包模板运行时
tools/     字节码补丁脚本、稳定资源 ID 表等
```

## 构建

环境要求：JDK 17+、Android SDK（compileSdk 35）、Gradle Wrapper。

```bash
export ANDROID_HOME=/path/to/android-sdk
./gradlew :app:assembleRelease
```

输出：`app/build/outputs/apk/release/app-release.apk`

## 签名

`tools/fusion-debug.jks` **不提交到仓库**。本地需要固定签名时，把它放回 `tools/` 目录即可；密码默认与 `build.gradle.kts` 中的占位一致，可通过 Gradle 属性覆盖：

```bash
./gradlew :app:assembleRelease \
  -Pfusion.storePassword=你的库密码 \
  -Pfusion.keyAlias=你的别名 \
  -Pfusion.keyPassword=你的密钥密码
```

没有该文件时，构建自动回退到 Android 默认 debug 签名（可正常编译安装，但签名与正式分发包不同）。

## 说明

- 更新检查地址配置在 `app/src/main/java/com/android/aluaide/next/UpdateChecker.kt` 的 `UPDATE_URL`。
- 旧运行库中的 `AppUpdater` 已通过 `tools/PatchRemoveAppUpdater.java` 移除，更新逻辑由 `UpdateChecker` 实现。
