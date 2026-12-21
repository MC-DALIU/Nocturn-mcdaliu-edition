# Nocturn 桌面预览版 · Windows x64 / Linux x64

## Windows x64 使用免安装版

播放器优先在 `%LOCALAPPDATA%\Nocturn` 存放音乐库和缓存。如果该目录无法写入，会使用应用文件夹同级的 `Nocturn-data`。在线音频会先缓存到临时文件再播放，单曲上限为 128 MiB。切换歌曲时会尝试清理，仍被 Windows 占用的文件在程序退出后再次清理。

本地音乐服务优先使用 `%LOCALAPPDATA%\Nocturn\local-api`。若随包的 Node 无法写入该目录，会使用与应用文件夹同级的 `Nocturn-data\local-api`。请将应用解压到自己的可写目录，分享程序时不要附带该数据目录。

在生成的 `desktop\build\windows-x64\Nocturn` 中打开 `Nocturn.exe`。复制应用时请保留整个目录，包含 `app` 和 `runtime`。应用已带 Java 和 Node.js 运行时，无需另行安装。此脚本生成的本地构建未进行 Windows 代码签名。

打开应用后可以在「发现音乐」播放新歌，也可以输入歌名或歌手后按回车搜索。选择一首歌曲会将当前列表作为播放队列。播放至最后一首后自动停止。右下角的歌词按钮可以展开或收起歌词，点击歌词可跳转。窄窗下歌词占用内容区，底部播放控件仍然可用。

全屏播放器和歌词面板共用平板的 Accompanist Lyrics UI。逐字歌词按音节扫光，普通 LRC 按行高亮。鼠标滚轮可浏览歌词，停止滚动 3.5 秒后恢复跟随，也可以点击「回到当前歌词」。

「打开音乐」支持多选 MP3、WAV、M4A。实际解码取决于文件编码和 Windows 媒体支持。与歌曲同目录同名的 UTF-8 `.lrc` 文件会自动载入。本地音乐可在断网或音乐服务不可用时播放。

在「我的音乐」扫码登录后，应用用当前 Windows 用户的 DPAPI 加密保存登录状态。下次启动会联网验证，网络故障时保留记录。退出登录会删除本地登录记录。请勿分享数据目录。发现页加载 24 首新歌，搜索展示首批最多 30 首，在线歌曲可播放范围和试听时长由音乐服务决定。

点击播放模式按钮或当前歌曲的更多菜单，选择「倍速与定时停止」。可选择 0.5× 至 2.0× 播放速度、15/30/60/90 分钟定时或播完本首停止。侧栏与全屏共用译文和音译开关。队列面板支持定位当前歌曲。

| 快捷键 | 操作 |
| --- | --- |
| Ctrl + F、Ctrl + O | 搜索、打开音乐 |
| Ctrl + 1 至 4 | 发现、搜索、本地音乐、队列 |
| F5 或 Ctrl + R | 刷新推荐或搜索结果 |
| 空格、Ctrl + M | 暂停或继续、静音或恢复 |
| ← / → | 快退或快进 5 秒，按住 Shift 改为 30 秒 |
| Ctrl + ← / → | 上一首或下一首 |
| Esc | 退出输入或关闭歌词 |

## 从源码运行

在 Windows x64 上准备 JDK 21、x64 Node.js 18+ 和 npm。沿用仓库的 Gradle 与 Android SDK 配置。首次构建需要联网下载依赖。以下命令均在仓库根目录执行。

```powershell
.\gradlew.bat :desktop:run
```

若本机 JDK 与根目录 `gradle.properties` 中的路径不同，可将 `JAVA_HOME` 指向已安装的 JDK 21 并运行以下命令。

```powershell
.\gradlew.bat "-Dorg.gradle.java.home=$env:JAVA_HOME" :desktop:run
```

## 构建免安装目录

```powershell
powershell.exe -NoProfile -File .\desktop\package.ps1
```

脚本使用 JDK 21 的 `jpackage`，将应用和运行时写入 `desktop\build\windows-x64\Nocturn`。请先关闭正在使用该目录的应用。再次打包时，旧目录会加上时间戳保留。清理 Gradle 构建目录前请先复制需要保留的版本。脚本会尝试附带当前 Node.js 版本的许可文件，如出现许可下载警告，分发前需补齐该文件。

## Linux x64 构建与运行

前置：Linux x86_64、JDK 21（含 `jpackage`）、x64 Node.js 18+ 与 npm、python3；仓库现有的 Android SDK / Gradle 环境用于生成 LocalAPI 资源。首次构建需要联网下载依赖。

```bash
./gradlew :desktop:run            # 开发运行
./gradlew :desktop:test           # 离线单元测试
./gradlew :desktop:audioSmoke     # 需要可用的音频输出设备
./desktop/package.sh              # 完整构建并生成免安装镜像
./desktop/package.sh --skip-build # 复用已有的 installDist 与 LocalAPI assets
```

`./desktop/package.sh` 生成 `desktop/build/linux-x64/Nocturn`，运行其中的 `bin/Nocturn`。镜像自带 JDK 运行时：`lib/app` 保存应用 jar，`lib/runtime` 为内置 Java 运行时；`app/node` 包含 LocalAPI 资源、Linux x64 Node 二进制和 `NODE-LICENSE.txt`，`app/skiko` 包含从 Skiko 运行时 jar 提取的 `libskiko-linux-x64.so`。镜像根目录附带 `Nocturn.desktop` 与 `Nocturn.png`；`.desktop` 中的 `Exec` / `Icon` 是生成时的绝对路径，移动镜像后需要修改。再次打包时旧目录会重命名为 `Nocturn-<时间戳>`。

Linux 运行时依赖系统已有的 GTK 3、X11（Wayland 下通过 XWayland）、OpenGL 与 GStreamer 1.0 音频组件；JavaFX Media 在 Linux 上只走 ALSA 输出，使用前需确保 ALSA 的 `default` 设备指向可用的声音服务（例如 PipeWire 的 ALSA 插件或 PulseAudio 的 ALSA 插件）。若播放时提示 `Could not open audio device for playback`，可先用 `-Djfxmedia.loglevel=debug` 查看日志；常见修复是安装 `pipewire-alsa` / `pulseaudio-alsa`，或在 `~/.asoundrc` 中把 `pcm.!default` 与 `ctl.!default` 设为 `pipewire`（或 `pulse`）。

JavaFX 21 的 Linux Media 后端只识别 FFmpeg `libavcodec` 54–60（MP3 / M4A 解码依赖其随附的 avplugin）。当宿主系统只有更新的 FFmpeg（例如 Arch 的 9.x 提供 `libavcodec.so.63`）时，`desktop/linux/prepare-media-libs.sh` 会自动下载 Arch 官方 `ffmpeg4.4` 与 `libmfx` 包中的兼容运行库到构建目录；`package.sh` 把它们放入镜像 `app/media-libs`，并由 `bin/Nocturn` 包装脚本注入 `LD_LIBRARY_PATH`。Gradle 的 `:desktop:run` 与 `:desktop:audioSmoke` 也会自动执行该准备任务并设置环境。需要自行管理媒体库时可设置 `NOCTURN_SKIP_MEDIA_LIBS=1` 跳过。

Linux 用户数据位于 `$XDG_DATA_HOME/nocturn`（默认 `~/.local/share/nocturn`），`NOCTURN_LIBRARY_DIR` 仍可覆盖音乐库目录。登录会话以 AES-256-GCM 加密保存在 `session.enc`，随附的 `session.enc.key` 为仅当前用户可读的 32 字节密钥；Windows 端继续使用 DPAPI（`session.dpapi`）。两端都不会把明文凭据写入库文件或备份。

Linux 界面按 `Xft.dpi` 检测系统缩放比例（也可用 `GDK_SCALE` 或 `NOCTURN_UI_SCALE` 覆盖，`NOCTURN_UI_SCALE=1` 可强制 1×），同时缩放窗口与 Compose 内容。宽窗口下底部播放条把上一首 / 播放 / 下一首放在进度条左侧，鼠标滚轮在播放条或全屏播放器的音量区每次调节 1%；全屏播放器在任何窗口宽度下居中显示。

播放状态保存在用户数据目录的 `playback.json`：当前歌曲、播放队列、进度、音量、静音、倍速、循环模式和退出时是否正在播放。下次启动会恢复这些状态；上次为播放中时自动从保存位置继续播放，否则恢复为暂停状态，按播放继续。播放中每 5 秒保存一次进度，切歌 / 播放暂停 / 音量或队列变化后也会保存，正常退出时写入最终位置。

音量百分比是感知音量（0–100 均匀控制）：界面值先按 36 dB 对数曲线映射为音频增益（50% 约为 −18 dB，100% 为满幅），再交给 JavaFX/ALSA，避免原先 0–100 线性振幅造成的先陡后缓。底部播放条和全屏播放器音量区会直接显示当前百分比（静音时显示 0%）。

Linux 会话总线提供 MPRIS 支持（总线名 `org.mpris.MediaPlayer2.Nocturn`，对象路径 `/org/mpris/MediaPlayer2`）：可查询和设置播放状态、元数据、音量、倍速、循环与随机模式，并支持播放 / 暂停 / 上一首 / 下一首 / Seek / SetPosition 以及 `PropertiesChanged`、`Seeked` 信号。`CanRaise` 为 true，`Raise` 会恢复并前置主窗口，KDE 媒体控件的“置顶”按钮可正常使用。依赖随应用打包的 dbus-java 与原生 Unix socket 传输。可用 `busctl --user introspect org.mpris.MediaPlayer2.Nocturn /org/mpris/MediaPlayer2` 查看。当前 `Stop` 映射为暂停，加载中的曲目无法通过 MPRIS 取消加载。

Linux 托盘使用原生 StatusNotifierItem（`org.kde.StatusNotifierItem-<pid>-1`）与 DBusMenu（`/MenuBar`），不再依赖 AWT/XEmbed 托盘。左键点击托盘图标恢复主窗口，右键菜单提供当前歌曲、上一首 / 播放暂停 / 下一首、喜欢 / 取消喜欢、显示主窗口与退出。关闭主窗口只会隐藏窗口，音乐与 MPRIS 继续运行；请使用托盘菜单的「退出 Nocturn」真正退出。Windows 端仍使用 Compose/AWT 托盘。

左侧导航和「我的」页面的「我喜欢的音乐」指向当前登录网易云账号的喜欢歌单，曲目顺序与网易云官方「我喜欢的音乐」歌单完全一致；未登录时页面显示「请登录网易云音乐账号后查看」。歌曲的爱心与托盘菜单的喜欢 / 取消喜欢会同步到网易云账号（本地文件仍回退到本机喜欢）。

## 架构和验证

桌面模块使用 Compose Desktop 和 JavaFX Media，复用 Android 工程的平台无关主题、歌曲行尺寸，以及 `:local-api` 的 JVM 目标。构建按宿主系统选择 Compose 的本地图形产物与 JavaFX 的 `win` / `linux` 分类器，同一套源码同时支持 Windows 与 Linux。启动时使用现有 `:local-api-android:buildNodeAssets` 任务的服务资源。桌面端独立启动 Node 子进程，服务仅监听 `127.0.0.1` 的随机端口，API 请求使用每次启动新生成的令牌。服务数据位于 `%LOCALAPPDATA%\Nocturn\local-api`（Linux 为 `$XDG_DATA_HOME/nocturn/local-api`）。关闭窗口会释放播放器、客户端和服务进程。

```powershell
.\gradlew.bat :desktop:test :local-api:hostTest
.\gradlew.bat :desktop:audioSmoke
```

本地测试使用固定曲目、临时文件和真实本地服务，不依赖在线曲库。不同窗口宽度的离屏渲染保存在 `desktop\build\screenshots`。音频检查要求有可用的 Windows 音频输出设备，使用自动生成的静音 WAV 验证播放、暂停、定位、续播和结束。
