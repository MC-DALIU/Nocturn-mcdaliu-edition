# Linux 桌面版移植进度

更新时间：2026-12-20

本文档记录 Nocturn 桌面模块向 Linux x64 移植的阶段性进度，作为 fork 仓库前的检查点。

## 已完成

### 构建与运行

- `desktop` 模块按宿主系统选择 Compose 本地图形产物与 JavaFX 分类器，Windows 与 Linux 共用同一套 Kotlin 源码。
- 新增 Linux x64 免安装镜像打包脚本 `desktop/package.sh`：自动查找 JDK 21、构建 `:desktop:installDist` 与 `:local-api-android:buildNodeAssets`、调用 jpackage，并打入 Skiko、Node.js、LocalAPI 资源与许可证。
- 镜像内的 `bin/Nocturn` 是包装脚本，负责为真实 jpackage 启动器 `bin/Nocturn.bin` 设置媒体库搜索路径；对应生成 `lib/app/Nocturn.bin.cfg`。
- Linux 数据目录为 `$XDG_DATA_HOME/nocturn`（默认 `~/.local/share/nocturn`），可通过 `NOCTURN_LIBRARY_DIR` 覆盖音乐库目录。
- 通过 `jpackage.app-path` 正确解析 Windows 与 Linux 不同的镜像目录布局，并使用平台对应的 Node 二进制文件名。

### 会话存储

- 新增 `SessionStore` 接口与 `createSessionStore` 工厂。
- Windows 继续使用 DPAPI（`WindowsSessionStore`）。
- Linux 新增 `LinuxSessionStore`：AES-256-GCM 加密，密钥与密文均限制为当前用户读写（0600），不依赖 keyring 守护进程。
- Linux 会话文件为 `session.enc`，Windows 仍为 `session.dpapi`。

### 音频播放

- Linux 上 JavaFX 21 Media 只识别 FFmpeg `libavcodec` 54–60；当系统只有更新的 FFmpeg（例如 Arch 的 9.x / `libavcodec.so.63`）时，`desktop/linux/prepare-media-libs.sh` 会从 Arch 官方包准备兼容的 `ffmpeg4.4` 与 `libmfx` 运行库。
- Gradle 的 `:desktop:run` / `:desktop:audioSmoke` 会自动准备媒体库并设置 `LD_LIBRARY_PATH`；打包镜像将其放在 `app/media-libs` 并由启动器包装脚本注入。
- 通过设置 `NOCTURN_SKIP_MEDIA_LIBS=1` 可跳过自动准备。
- 本机另需保证 ALSA 的 `default` 输出指向可用服务（当前机器创建了 `~/.asoundrc` 指向 PipeWire）；该要求已写入 `desktop/README.md`。

### 系统缩放与界面

- 新增 `DesktopScale.kt`，读取 `Xft.dpi`（也支持 `GDK_SCALE` / `NOCTURN_UI_SCALE`），同时缩放窗口尺寸与 Compose 内容。
- 宽窗口下底部播放条将上一首 / 播放 / 下一首放在进度条左侧，并缩小封面与上下内边距；窄窗口保持两行布局。
- 全屏播放器通过 `Modifier.fillMaxSize()` 让共享 `NowPlayingLayout` 的居中约束生效，窗口最大化或拉宽时内容保持居中。
- 鼠标滚轮在底部播放条与全屏播放器音量区每次调节 1% 音量。
- 桌面播放器新增 `play()`、`pause()`、`adjustVolume()` 等接口，供滚轮与 MPRIS 使用。

### MPRIS

- 新增 `Mpris.kt`、`MprisService.kt`、`MprisBridge.kt`，使用 dbus-java 5.2.2 与 native Unix socket 传输。
- 总线名 `org.mpris.MediaPlayer2.Nocturn`，对象路径 `/org/mpris/MediaPlayer2`。
- 支持属性：`PlaybackStatus`、`LoopStatus`、`Shuffle`、`Rate`、`Metadata`、`Volume`、`Position`、能力布尔值等。
- 支持方法：`Play`、`Pause`、`PlayPause`、`Stop`、`Next`、`Previous`、`Seek`、`SetPosition` 等；发送 `PropertiesChanged` 与 `Seeked` 信号。
- 非 Linux 平台自动禁用；无 session bus 或总线名被占用时不影响应用运行。
- 已知限制：当前 `Stop` 映射为暂停，加载中的曲目无法通过 MPRIS 取消加载。

## 验证记录

- `./gradlew :desktop:test :desktop:audioSmoke`：42 项测试，0 失败，1 项既有 Windows 专属测试跳过；JavaFX 音频冒烟通过。
- `local-api-node`：`npm ci && npm test`，62 项通过。
- 真实界面验证：
  - 1.5× KDE 缩放下窗口与界面正确放大（约 1850×1194）。
  - 底部播放条三键位于进度条左侧，滚轮 10 格音量从 65% 调到 75%，播放进度正常推进。
  - 全屏播放器在 2500×1450 窗口下保持居中。
  - MPRIS 通过 `busctl` 实测 `Play` / `PlayPause` / `Next` / `Volume` 与 `PropertiesChanged` 信号。

## 本机环境备注

- JDK 21 安装在 `~/.jdks/temurin-21`。
- Android SDK 位于 `~/Android/Sdk`（cmdline-tools、platform-tools、platforms;android-37.0、build-tools;37.0.0；Gradle 配置时自动安装了 NDK 28.2.13676358）。
- 本机 `~/.asoundrc` 将 ALSA 默认设备指向 PipeWire；若迁移到其他 Linux 机器，请确认系统 ALSA 默认输出可用。
- 未提交构建产物、镜像、Node 依赖或下载缓存（均由 `.gitignore` 排除）。

## 后续计划（本检查点之后）

- 系统托盘与后台播放：关闭主窗口不退出，托盘提供当前歌曲、播放控制、喜欢/取消喜欢与退出。
- 将左侧导航与“我的”中的“我喜欢的音乐”改为网易云账号的喜欢歌单；未登录时提示“请登录网易云音乐账号后查看”。

## 后续更新（未包含在 6910ce1 中）

- 关闭主窗口改为隐藏窗口，播放与 MPRIS 保持运行；Linux 托盘改用原生 StatusNotifierItem + DBusMenu（`/StatusNotifierItem`、`/MenuBar`），支持恢复窗口、当前歌曲、上一首 / 播放暂停 / 下一首、喜欢 / 取消喜欢与退出。
- 左侧导航与“我的”中的“我喜欢的音乐”改为网易云账号喜欢歌单，曲目直接读取账号中 `specialType=5` 的官方喜欢歌单（与网易云官方顺序一致，而非 `likelist` 的 ID 顺序）；未登录显示“请登录网易云音乐账号后查看”；歌曲爱心与托盘喜欢操作改为调用网易云 `liked` 接口，本地文件保留本机喜欢回退。
- 播放状态持久化到 `playback.json`（歌曲、队列、进度、音量、静音、倍速、循环模式、是否播放中），启动时恢复并自动续播；音量改为 36 dB 对数感知曲线（每格 1%，50% 约 −18 dB），底部条与全屏播放器显示百分比。
