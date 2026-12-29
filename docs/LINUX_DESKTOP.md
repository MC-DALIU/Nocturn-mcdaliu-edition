# Nocturn MC-DALIU Edition · Linux 桌面架构与验证

更新时间：2026-12-21

Nocturn MC-DALIU Edition 当前分支已收敛为 Linux x86_64 专用桌面客户端：移除 Android 客户端、Android 原生 Node 运行时、Windows DPAPI/托盘/启动器与对应构建配置。共享界面源码已迁入 `desktop/src/main/kotlin/dev/nocturn/app`，`local-api` 与 `lyrics-ui` 只保留 JVM/host 目标。窗口标题、托盘、MPRIS Identity 与 `.desktop` 显示名为 `Nocturn MC-DALIU Edition`，内部可执行文件与总线名保持 `Nocturn`。

## 构建与打包

- `desktop` 固定使用 Compose `desktop-jvm-linux-x64:1.13.0` 与 JavaFX `linux` 分类器，不再按宿主系统切换产物。
- `desktop/package.sh` 自动查找 JDK 21，构建 `:desktop:installDist` 与 `:desktop:buildNodeAssets`，调用 jpackage 生成 `desktop/build/linux-x64/Nocturn`，并打入 Skiko、Node.js、LocalAPI 资源、兼容媒体库、新版本 Logo 与许可证。
- `local-api-node` 只输出 `dist/`；其构建不再复制到 Android 资产目录。`desktop` 的 `buildNodeAssets` 任务负责 npm 安装与 bundle 构建。
- 镜像内 `bin/Nocturn` 是包装脚本，为真实 jpackage 启动器 `bin/Nocturn.bin` 设置媒体库搜索路径；对应生成 `lib/app/Nocturn.bin.cfg`。
- Node 二进制固定解析为镜像 `assets/node/node`；jpackage 布局解析为 `<image>/bin/Nocturn` 的上两级。额外资源目录不叫 `app`，避免被 jpackage 包启动器误认成应用目录。
- 用户数据目录为 `$XDG_DATA_HOME/nocturn`（默认 `~/.local/share/nocturn`），`NOCTURN_LIBRARY_DIR` 可覆盖音乐库目录。

## 会话存储

- `SessionStore` 接口由 `LinuxSessionStore` 实现；`createSessionStore` 直接返回该实现。
- 会话使用 AES-256-GCM 加密保存为 `session.enc`，随机 32 字节密钥位于 `session.enc.key`，文件权限 0600、目录 0700，不依赖 keyring 守护进程。
- 会话损坏、密钥缺失或认证失败抛出 `IOException`，不会静默丢弃登录状态。

## 音频播放

- 默认优先启动系统 `mpv` 作为音频后端，通过私有 Unix Socket 发送 `loadfile` / `seek` / `pause` / `speed` / `volume` 等 IPC 命令，并通过属性事件同步进度；支持 FLAC 等无损格式。
- 未找到 `mpv` 可执行文件时回退 JavaFX Media；`NOCTURN_AUDIO_BACKEND=javafx` 或 `mpv` 可强制指定后端。
- JavaFX 21 Media 在 Linux 只识别 FFmpeg `libavcodec` 54–60；宿主只有更新的 FFmpeg（如 Arch 的 9.x / `libavcodec.so.63`）时，`desktop/linux/prepare-media-libs.sh` 准备面向 glibc 2.28+ 的 BtbN FFmpeg 6.1 LGPL 共享库。
- Gradle 的 `:desktop:run` / `:desktop:audioSmoke` 自动准备媒体库并设置 `LD_LIBRARY_PATH`；打包镜像放在 `assets/media-libs` 并由启动器包装脚本注入。
- 设置 `NOCTURN_SKIP_MEDIA_LIBS=1` 可跳过自动准备。
- 系统需要可用的 ALSA 默认输出（例如 PipeWire 的 ALSA 插件）；此要求记录在 `desktop/README.md`。
- 音量使用 36 dB 对数感知曲线；界面 0–100% 均匀映射为增益，底部条与全屏播放器显示百分比。

## 界面与交互

- `DesktopScale.kt` 读取 `Xft.dpi`，也支持 `GDK_SCALE` / `NOCTURN_UI_SCALE`，同时缩放窗口尺寸与 Compose 内容。
- 宽窗口下底部播放条将上一首 / 播放 / 下一首放在进度条左侧，并缩小封面与上下内边距；窄窗口保持两行布局。
- 全屏播放器通过 `Modifier.fillMaxSize()` 让共享 `NowPlayingLayout` 的居中约束生效，窗口最大化或拉宽时内容保持居中。
- 鼠标滚轮在底部播放条与全屏播放器音量区每次调节 1%。
- 共享界面源码位于 `desktop/src/main/kotlin/dev/nocturn/app`，JVM 适配位于 `desktop/src/main/kotlin/dev/nocturn/desktop` 及同包下的 `Desktop*` 文件。
- JVM 使用 `-Xms32m -Xmx256m -XX:ActiveProcessorCount=2 -XX:+UseSerialGC -XX:TieredStopAtLevel=1`，默认使用 OpenGL 加速；XFCE 环境默认软件渲染，设置页可切换。软件渲染会禁用动画效果。窗口初始尺寸与最小尺寸按可用屏幕钳制。Coil 图片内存缓存上限 64 MiB；Node 子进程使用 `--optimize-for-size --max-old-space-size=256`。

## 播放状态记忆

- `PlaybackStore.kt` 将当前歌曲、队列、进度、音量、静音、倍速与循环模式写入 `playback.json`。
- 异步合并写入，状态变化 250ms 防抖，播放中每 5 秒保存，正常退出时写最终位置。
- 启动时恢复队列、曲目、进度与界面状态，但始终恢复为暂停状态，不自动开始播放；用户点击播放后从保存的进度继续。

## MPRIS

- 使用 dbus-java 5.2.2 与 native Unix socket 传输；总线名 `org.mpris.MediaPlayer2.Nocturn`，对象路径 `/org/mpris/MediaPlayer2`。
- 支持属性：`PlaybackStatus`、`LoopStatus`、`Shuffle`、`Rate`、`Metadata`、`Volume`、`Position`、能力布尔值等。
- 支持方法：`Play`、`Pause`、`PlayPause`、`Stop`、`Next`、`Previous`、`Seek`、`SetPosition`、`Raise` 等；发送 `PropertiesChanged` 与 `Seeked` 信号。
- `CanRaise=true`，`Raise()` 经 `MprisBridge` 恢复并前置主窗口。
- 无 session bus 或总线名被占用时不影响应用运行。
- 已知限制：`Stop` 映射为暂停，加载中的曲目无法通过 MPRIS 取消加载。

## 托盘与后台

- 使用原生 StatusNotifierItem + DBusMenu：总线 `org.kde.StatusNotifierItem-<pid>-1`，对象 `/StatusNotifierItem`、`/MenuBar`，向 `org.kde.StatusNotifierWatcher` 注册。
- 菜单项 ID：1 当前歌曲（禁用）、3 上一首、4 播放/暂停、5 下一首、6 喜欢/取消喜欢、8 显示主窗口、9 退出 Nocturn MC-DALIU Edition。
- 关闭主窗口仅隐藏（`Window(visible=windowVisible)`），进程、播放、MPRIS 与托盘继续；托盘左键或菜单项 8 恢复窗口。
- AWT Tray 与 Windows DPAPI/启动器代码已删除。

## 账号喜欢与歌词

- 「我喜欢的音乐」读取账号中 `specialType == 5` 的官方喜欢歌单 ID（复用账号歌单请求缓存），通过 `playlistSongPage` 先加载首屏 100 首并立即显示，再在后台自动继续加载后续页，边加载边追加列表；正在播放且未改动的对应队列会同步追加后续歌曲，保证播放队列完整。找不到官方歌单时回退 `likelist` + 歌曲详情。
- 账号头像从 `AccountProfile.avatarUrl` 自动加载，按显示尺寸请求并圆形裁切，显示在侧栏账号卡片与「我的」页头部；未登录或加载失败时回退账号图标。
- 未登录时页面显示「请登录网易云音乐账号后查看」；已登录空列表显示「还没有喜欢的歌曲」。
- 在线歌曲爱心写入网易云账号；本地文件回退本机喜欢。
- `lyrics-ui` 从固定版本 `lyrics-ui-jvm:2.0.0-rc.3` 源码包提取 `commonMain` 与 `jvmMain`，应用本地补丁后仅编译 JVM 目标。

## 验证记录

- `./gradlew :desktop:test :local-api:hostTest :lyrics-ui:jvmTest` 通过；桌面测试 76 项、LocalAPI 客户端测试 65 项、歌词 UI 7 项，0 失败 0 跳过。
- `local-api-node`：`npm ci && npm test`，62 项通过。
- `./gradlew :desktop:audioSmoke` 通过。
- `./desktop/package.sh` 生成镜像并通过启动脚本验证。
- 真实界面验证：
  - 1.5× KDE 缩放下窗口与界面正确放大。
  - 底部播放条三键位于进度条左侧，滚轮音量与百分比显示正常。
  - 全屏播放器在宽窗口中保持居中。
  - MPRIS 通过 `busctl` 实测 `Play` / `PlayPause` / `Next` / `Volume`、`Raise` 与 `PropertiesChanged` 信号。
  - 托盘通过 SNI `Activate`、DBusMenu Event id 8/4/9、`LayoutUpdated` 信号与面板图标验证。
  - 账号喜欢歌单实测 883 首，顺序与官方一致。
  - 退出保存播放状态，重启后恢复为暂停状态；点击播放后从保存的进度继续。

## 内存优化

- 默认 JVM 参数改为 `-Xms32m -Xmx256m -XX:ActiveProcessorCount=2 -XX:+UseSerialGC -XX:TieredStopAtLevel=1`；默认使用 OpenGL 加速，软件渲染可在设置页切换，并自动禁用动画效果。
- Coil 图片内存缓存限制为 64 MiB；Node 子进程使用 `--optimize-for-size --max-old-space-size=256`。
- 实测空闲内存：默认 OpenGL 模式下 JVM RSS 约 289MB；软件渲染模式下约 212MB（PSS 约 195MB），Node 子进程约 110MB。软件渲染会自动禁用动画效果，避免帧率下降。
- 设置页可在软件渲染与 OpenGL 之间切换（重启后生效）；软件渲染会自动禁用动画效果。

## 本机环境备注

- JDK 21 安装在 `~/.jdks/temurin-21`。
- 本机 `~/.asoundrc` 将 ALSA 默认设备指向 PipeWire；迁移到其他 Linux 机器时需确认 ALSA 默认输出可用。
- 不再需要 Android SDK、NDK、CMake 或 Node.js Mobile 运行时。
- 未提交构建产物、镜像、Node 依赖或下载缓存（均由 `.gitignore` 排除）。

## 上游同步

- 保留 `upstream` remote 指向 `https://github.com/XSong1205/Nocturn.git`。
- 上游仍有 Android/Windows 代码；合并其更新时应挑选与 `local-api-node`、LocalAPI 合约或共享逻辑相关的提交，避免直接覆盖本分支已删除的目录与构建结构。
