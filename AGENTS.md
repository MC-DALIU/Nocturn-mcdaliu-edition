# Repository Guidelines

Nocturn MC-DALIU Edition 当前分支是 Linux x86_64 桌面客户端：Compose Desktop 界面、JavaFX Media 播放、Node.js LocalAPI 子进程，以及 Kotlin Multiplatform 客户端库。Android 客户端和 Windows 构建已从本分支移除；上游仓库仍作为只读参考保留在 `upstream` remote。显示名称为 `Nocturn MC-DALIU Edition`，可执行文件、数据目录、MPRIS 总线名和代码包名保持 `Nocturn` 兼容。

## 1. 模块结构

- `desktop/`：桌面应用（`dev.nocturn.desktop`）。
  - `src/main/kotlin/dev/nocturn/desktop`：播放、运行时、MPRIS、Linux 托盘、会话、播放状态、路径与界面状态。
  - `src/main/kotlin/dev/nocturn/app`：从原共享 UI 抽出的平台无关源码（模型、主题、`NowPlayingLayout`、`PlayerControls`、`LyricsView`、歌词播放时钟等）及 JVM 平台适配。不要再从 `app/` 引用源码。
  - `src/test`：Kotlin 单元测试、离屏渲染与音频冒烟测试。
  - `linux/`：媒体库准备脚本与 PNG 应用图标。
- `local-api/`：KMP 客户端，当前只保留 JVM `host` 目标。
  - `src/commonMain`：HTTP 客户端、端点、操作封装、数据模型与歌词解析。
  - `src/commonTest`：契约与解析测试。
- `lyrics-ui/`：固定版本的 Accompanist Lyrics UI（`2.0.0-rc.3`）JVM 引擎与本地补丁。
- `local-api-node/`：Node.js LocalAPI。
  - `src/`：端点白名单、Provider 适配与服务入口。
  - `test/`：`node:test` 离线测试。
  - `dist/`：构建产物，不提交。
- `docs/`：桌面架构、歌词引擎与 LocalAPI 合约文档。

## 2. 工具链

- Linux x86_64
- JDK 21（含 `jpackage`）
- Node.js 18+ 与 npm
- python3
- 运行依赖：GTK 3、X11/XWayland、OpenGL、GStreamer 1.0、可用的 ALSA 默认设备；默认 OpenGL 加速，软件渲染可在设置页启用

常用命令（在仓库根目录执行）：

```bash
./gradlew :desktop:run
./gradlew :desktop:test
./gradlew :desktop:audioSmoke
./gradlew :desktop:installDist
./gradlew :desktop:buildNodeAssets
./gradlew :local-api:hostTest

cd local-api-node
npm ci
npm test
```

打包：

```bash
./desktop/package.sh
./desktop/package.sh --skip-build
./desktop/package-pacman.sh
./desktop/package-deb.sh
./desktop/package-rpm.sh
```

Gradle 的 `:desktop:run`、`:desktop:test` 依赖 `:desktop:buildNodeAssets`。`local-api-node` 构建输出固定为 `local-api-node/dist`，桌面端通过 `nocturn.nodeDir` 系统属性定位；不要再引入 Android 资产目录或移动运行时下载脚本。

## 3. 平台与代码风格

- 只支持 Linux x86_64；JavaFX 使用 `linux` 分类器，Compose 使用 `desktop-jvm-linux-x64`。
- 不新增 Windows/Android 条件分支、DPAPI、AWT 托盘或移动端构建逻辑。
- 桌面 JVM 默认限制为 `-Xms32m -Xmx256m -XX:ActiveProcessorCount=2 -XX:+UseSerialGC -XX:TieredStopAtLevel=1`（`package.sh` 同步），默认使用 OpenGL 加速；软件渲染在设置页切换，会使用 Skia/JavaFX 软件管线并通过 `LocalAnimationsEnabled` 禁用动画（也可用 `SKIKO_RENDER_API` 覆盖）。Coil 内存缓存上限 64 MiB，Node 子进程使用 `--optimize-for-size --max-old-space-size=256`。调整这些参数后重新运行测试并测量常驻内存。
- Kotlin：4 空格缩进；类/接口 PascalCase，函数/变量 camelCase，Compose `@Composable` 函数 PascalCase。
- JavaScript：2 空格缩进、单引号、分号、ESM `.mjs` 与 CommonJS `.cjs` 后缀。
- 注释解释不明显的约束与原因，不写与代码重复的说明。

## 4. UI 与交互

- 沿用 Material 3 Expressive 语义令牌：颜色从 `MaterialTheme.colorScheme` 获取，字体与圆角使用主题 token；不在界面中硬编码颜色。
- 共享播放器布局位于 `desktop/src/main/kotlin/dev/nocturn/app/ui/screens/player/`；平台适配放在 `desktop/src/main/kotlin/dev/nocturn/desktop/`，不要把平台代码写回共享 composable。
- 歌曲列表密度由 `SongListDensity.kt` 统一控制，列表行通过共享布局组件渲染，避免各页面自定义行高。
- 底部播放条、全屏播放器和侧栏歌词共用同一套播放状态；宽屏布局调整时同时检查窄窗、宽窗与全屏。
- 关闭主窗口只隐藏窗口，进程、播放、MPRIS 与托盘保持运行；真正退出使用托盘菜单或应用退出流程。
- 交互控件保持 48dp 点击区域、明确 `contentDescription` 与足够的文本对比度。
- 修改共享 UI 后运行 `:desktop:test`；需要目视检查时保留 `desktop/build/screenshots` 中的离屏截图。

## 5. 播放、歌词与 Linux 集成

- 音频播放走 JavaFX Media，`DesktopAudio.kt` 负责增益；UI 音量使用 `DesktopVolume.kt` 的感知曲线。
- 歌词使用 `lyrics-ui` 的共源引擎与 `DesktopLyricsPlatform` 的 JVM 时钟适配；播放采样、拖动和跳转不得破坏单调时钟或反向跳转旁路。
- 会话由 `LinuxSessionStore` 加密到 `session.enc`，路径与权限要求见该类注释；不要在日志或异常中输出明文会话或 Cookie。
- MPRIS 总线为 `org.mpris.MediaPlayer2.Nocturn`；托盘通过 StatusNotifierItem + DBusMenu。无 session bus 或 D-Bus 名被占用时应用仍需正常运行。
- 兼容 FFmpeg 库由 `desktop/linux/prepare-media-libs.sh` 准备；打包脚本负责注入 `LD_LIBRARY_PATH`。

## 6. LocalAPI 合约

- 保持仅监听 `127.0.0.1`、Bearer Token 鉴权、参数白名单与结果脱敏。
- 修改端点时同步更新 Node `src/endpoints.mjs`、`src/provider.cjs`、Kotlin `LocalApiEndpoint` 与操作封装、契约测试和文档。
- 歌单歌曲增删必须使用 `playlist-tracks.cjs`，保持单次提交、扁平业务结果和 code 512 不重试。
- 不提交账号 Cookie、生成的 bundle、本地数据目录或依赖缓存。

## 7. 测试

- Kotlin 测试使用 `kotlin.test`、Ktor `MockEngine` 与 `kotlinx-coroutines-test`；Node 测试使用 `node:test`。
- 离线测试必须可重复；`local-api-node` 测试前会构建 bundle。
- 音频冒烟测试使用合成静音 WAV，需要真实可用的音频输出设备。
- 新增播放、会话、歌词时钟、MPRIS 或路径逻辑时补对应单元测试；提交前至少运行 `:desktop:test :local-api:hostTest` 与 `local-api-node` 的 `npm test`。

## 8. Git、发布与许可证

- 提交主题使用简洁祈使句，可带 scope，例如 `fix(desktop): restore playback position on startup`。
- 发布打包由 `desktop/package.sh` 完成；CI 的 Linux 构建流程见 `.github/workflows/release.yml`。
- 保留原项目 MIT 许可证与作者署名；不要删除 `LICENSE` 或改写版权信息。
- 保留 `upstream` remote 以便查阅上游；合并上游改动时手动挑选与 Node/LocalAPI/共享逻辑相关的提交，避免直接覆盖本分支删除 Android/Windows 后的目录结构。
