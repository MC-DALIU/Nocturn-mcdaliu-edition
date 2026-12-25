# Nocturn MC-DALIU Edition · Linux 桌面版

Nocturn MC-DALIU Edition 使用 Compose Desktop 绘制界面、JavaFX Media 播放音频，并由独立 Node.js 子进程提供 LocalAPI。本分支只支持 Linux x86_64；可执行文件与数据目录仍保留 `Nocturn` 标识。

## 运行与打包

前置条件：Linux x86_64、JDK 21（含 `jpackage`）、x64 Node.js 18+ 与 npm、python3。首次构建需要联网下载 Gradle 依赖；运行界面需要 GTK 3、X11（Wayland 下通过 XWayland）、OpenGL 与 GStreamer 1.0 音频组件。默认使用 OpenGL 加速；XFCE 或未检测到可用 OpenGL 的环境默认软件渲染，可在设置页切换，软件渲染会自动禁用动画效果。

在仓库根目录：

```bash
./gradlew :desktop:run            # 开发运行
./gradlew :desktop:test           # 离线单元测试
./gradlew :desktop:audioSmoke     # 需要可用音频输出设备
./desktop/package.sh              # 完整构建并生成免安装镜像
./desktop/package.sh --skip-build # 复用已有 installDist 与 LocalAPI 产物
./desktop/package-pacman.sh       # Arch Linux：生成标准 pacman 安装包
./desktop/package-deb.sh          # Debian/Ubuntu：生成标准 .deb 安装包
./desktop/package-rpm.sh          # Fedora/RHEL：生成标准 .rpm 安装包
```

`:desktop:run` 与 `:desktop:test` 会自动通过 `:desktop:buildNodeAssets` 安装 npm 依赖并把 LocalAPI 构建到 `local-api-node/dist`。

`./desktop/package.sh` 生成 `desktop/build/linux-x64/Nocturn`，通过其中的 `bin/Nocturn` 启动。镜像自带 JDK 运行时：`lib/app` 保存应用 jar，`lib/runtime` 为内置 Java 运行时；`assets/node` 包含 LocalAPI 资源、Linux x64 Node 二进制与 `NODE-LICENSE.txt`；`assets/skiko` 包含 `libskiko-linux-x64.so`；`assets/media-libs` 保存兼容的 FFmpeg 运行库。镜像根目录附带 `Nocturn.desktop` 与 `Nocturn.png`；`.desktop` 中的 `Exec` / `Icon` 是生成时的绝对路径，移动镜像后需要修改。再次打包时旧目录会重命名为 `Nocturn-<时间戳>`。

### Arch Linux 安装包

`desktop/package-pacman.sh` 会调用 `desktop/package.sh` 构建免安装镜像，再用 `makepkg` 生成标准 `.pkg.tar.zst` 包，输出到 `desktop/build/packages/`。需要 Arch Linux、`base-devel`（`makepkg` 与 `fakeroot`）。安装内容：

- 应用镜像：`/opt/nocturn`
- 命令入口：`/usr/bin/nocturn`（指向 `/opt/nocturn/bin/Nocturn`）
- 桌面入口：`/usr/share/applications/Nocturn.desktop`
- 图标：`/usr/share/icons/hicolor/256x256/apps/nocturn.png`
- 许可证：`/usr/share/licenses/nocturn-mcdaliu-edition/LICENSE`

安装：

```bash
./desktop/package-pacman.sh
sudo pacman -U desktop/build/packages/nocturn-mcdaliu-edition-0.2.0-1-x86_64.pkg.tar.zst
```

### Debian / Ubuntu 与 Fedora / RHEL 安装包

`desktop/package-deb.sh` 使用 `dpkg-deb` 生成 `desktop/build/packages/nocturn-mcdaliu-edition_<version>-1_amd64.deb`；需要 Arch 上的 `dpkg` 包。`desktop/package-rpm.sh` 使用 `rpmbuild` 生成 `desktop/build/packages/nocturn-mcdaliu-edition-<version>-1.x86_64.rpm`；需要 `rpm-tools` 包。

```bash
./desktop/package-deb.sh
./desktop/package-rpm.sh
```

两个脚本都复用 `desktop/package.sh` 生成的免安装镜像和 `desktop/linux/stage-payload.sh` 的统一安装目录布局；`/opt/nocturn/assets` 存放 Node、Skiko 与媒体库，避免与 jpackage 的 `lib/app` 目录混淆。`.deb` 和 `.rpm` 分别维护目标发行版的依赖元数据。

已用一次性容器验证：

- Debian 12 / Ubuntu 24.04：`apt install` + Xvfb 启动
- Rocky Linux 9 / Amazon Linux 2023：`dnf install` + Xvfb 启动

容器验证不需要在宿主机安装 Debian 或 CentOS；只要宿主机有可用的 Docker 或 Podman 即可。仓库文档中的命令仅使用 `--rm` 容器，不会修改宿主系统。

## 音频与媒体库

JavaFX Media 在 Linux 上使用 ALSA 输出；使用前需确保 ALSA 的 `default` 设备可用（例如安装 `pipewire-alsa`，或在 `~/.asoundrc` 中把 `pcm.!default` 与 `ctl.!default` 指向 `pipewire` / `pulse`）。播放时若提示 `Could not open audio device for playback`，可先加 `-Djfxmedia.loglevel=debug` 查看日志。

JavaFX 21 的 Linux Media 后端只识别 FFmpeg `libavcodec` 54–60。宿主只有更新版本（如 Arch 的 FFmpeg 9 / `libavcodec.so.63`）时，`desktop/linux/prepare-media-libs.sh` 会自动下载面向 glibc 2.28+ 的 BtbN FFmpeg 6.1 LGPL 共享库到构建目录，避免不同发行版之间 FFmpeg 依赖 soname 或 glibc 版本不兼容。Gradle 的 `:desktop:run`、`:desktop:audioSmoke` 与 `package.sh` 都会自动处理并设置 `LD_LIBRARY_PATH`；设置 `NOCTURN_SKIP_MEDIA_LIBS=1` 可跳过自动准备。

应用使用感知音量：界面 0–100% 通过 36 dB 对数曲线映射为音频增益（50% 约 −18 dB，100% 为满幅），底部播放条与全屏播放器音量区直接显示百分比（静音为 0%）。

内存方面，桌面 JVM 默认使用 `-Xms32m -Xmx256m -XX:ActiveProcessorCount=2 -XX:+UseSerialGC -XX:TieredStopAtLevel=1`；Coil 图片内存缓存上限为 64 MiB，Node 子进程使用 `--optimize-for-size --max-old-space-size=256`。渲染默认使用 OpenGL 加速；XFCE 环境默认软件渲染。在设置页选择后需要重启，届时会使用对应的 Skia/JavaFX 管线。软件渲染会自动禁用动画效果；也可在启动前设置 `SKIKO_RENDER_API=SOFTWARE` 强制软件渲染。窗口初始尺寸和最小尺寸会按可用屏幕钳制，低分辨率或高缩放下不会超过屏幕。Compose/Skia、JavaFX 与 Node 的原生内存仍占基础常驻内存的主要部分；如果长时间使用后内存持续上涨而不是稳定在固定区间，再检查原生位图缓存与 JavaFX Media 资源。

设置页提供渲染模式切换（软件渲染 / OpenGL，重启生效）、播放设置、缓存上限与清理，以及版本、许可证与仓库链接。

## 数据与登录

用户数据位于 `$XDG_DATA_HOME/nocturn`（默认 `~/.local/share/nocturn`），`NOCTURN_LIBRARY_DIR` 可覆盖音乐库目录。

- `library.json`：本地音乐、喜欢、最近播放与设置。
- `playback.json`：当前歌曲、队列、进度、音量、静音、倍速与循环模式。下次启动恢复状态时保持暂停，不自动开始播放；点击播放后从保存的进度继续。
- `session.enc` / `session.enc.key`：AES-256-GCM 加密的登录会话，均限制为当前用户读写（0600），不依赖 keyring 守护进程。请勿分享数据目录。
- `cache/audio/`：在线歌曲的持久音频缓存；`cache/coil/` 为图片缓存。默认总缓存上限 512 MB，可在设置页调整或清除。

在线音频会先写入持久缓存目录，单曲下载上限 128 MiB；超过缓存上限时淘汰最久未使用的条目。打开本地音乐支持多选 MP3、WAV、M4A；同目录同名 UTF-8 `.lrc` 会自动载入。

## 界面与系统集成

- 界面按 `Xft.dpi` 检测缩放比例，也可用 `GDK_SCALE` 或 `NOCTURN_UI_SCALE` 覆盖（`NOCTURN_UI_SCALE=1` 强制 1×），同时缩放窗口与 Compose 内容。
- 宽窗口底部播放条将上一首 / 播放 / 下一首放在进度条左侧；鼠标滚轮在播放条或全屏播放器音量区每次调节 1%；全屏播放器在任何窗口宽度下居中显示。
- 关闭主窗口只会隐藏窗口，播放、MPRIS 与托盘继续运行；请使用托盘菜单的「退出 Nocturn MC-DALIU Edition」真正退出。

| 快捷键 | 操作 |
| --- | --- |
| Ctrl + F、Ctrl + O | 搜索、打开音乐 |
| Ctrl + 1 至 4 | 发现、搜索、本地音乐、队列 |
| F5 或 Ctrl + R | 刷新推荐或搜索结果 |
| 空格、Ctrl + M | 暂停或继续、静音或恢复 |
| ← / → | 快退或快进 5 秒，按住 Shift 改为 30 秒 |
| Ctrl + ← / → | 上一首或下一首 |
| Esc | 退出输入或关闭歌词 |

### 歌词

全屏播放器和歌词面板共用 Accompanist Lyrics UI 的 JVM 引擎。逐字歌词按音节扫光，普通 LRC 按行高亮；鼠标滚轮可浏览歌词，停止滚动 3.5 秒后恢复跟随，也可以点击「回到当前歌词」。侧栏与全屏共用译文和音译开关，点击歌词可跳转。

`:lyrics-ui` 从固定版本的 `lyrics-ui-jvm:2.0.0-rc.3` 源码包提取并编译带本地补丁的 `commonMain`，同时提取 `jvmMain` actual 实现；不再保留 Android 目标。

### MPRIS

会话总线提供 MPRIS 支持（总线名 `org.mpris.MediaPlayer2.Nocturn`，对象路径 `/org/mpris/MediaPlayer2`）：可查询与设置播放状态、元数据、音量、倍速、循环与随机模式，并支持播放 / 暂停 / 上一首 / 下一首 / Seek / SetPosition 以及 `PropertiesChanged`、`Seeked` 信号。`CanRaise` 为 true，`Raise` 会恢复并前置主窗口。可用：

```bash
busctl --user introspect org.mpris.MediaPlayer2.Nocturn /org/mpris/MediaPlayer2
```

当前 `Stop` 映射为暂停，加载中的曲目无法通过 MPRIS 取消加载。

### 托盘与喜欢

Linux 托盘使用原生 StatusNotifierItem（`org.kde.StatusNotifierItem-<pid>-1`）与 DBusMenu（`/MenuBar`）。左键点击托盘图标恢复主窗口，右键菜单提供当前歌曲、上一首 / 播放暂停 / 下一首、喜欢 / 取消喜欢、显示主窗口与退出。

左侧导航和「我的」页面中的「我喜欢的音乐」指向当前登录网易云账号的喜欢歌单，顺序与网易云官方一致；未登录时显示「请登录网易云音乐账号后查看」。歌曲爱心与托盘喜欢操作同步到网易云账号，本地文件回退到本机喜欢。

## 架构与测试

`desktop` 模块直接编译自身的共享 UI 源码（`desktop/src/main/kotlin/dev/nocturn/app/...`）；共享主题、模型、歌词解析与播放器组件已经从原 Android `app/` 模块迁出。`local-api` 只保留 JVM `host` 目标，`lyrics-ui` 只保留 JVM 目标。桌面端独立启动 Node 子进程，LocalAPI 只监听 `127.0.0.1` 的随机端口，每次启动生成新的 Bearer Token；服务数据位于 `$XDG_DATA_HOME/nocturn/local-api`，不可写时回退到镜像同级的 `Nocturn-data/local-api`。

```bash
./gradlew :desktop:test :local-api:hostTest
./gradlew :desktop:audioSmoke
```

本地测试使用固定曲目、临时文件和真实本地服务，不依赖在线曲库。不同窗口宽度的离屏渲染保存在 `desktop/build/screenshots`。音频检查需要可用音频输出设备，使用自动生成的静音 WAV 验证播放、暂停、定位、续播与结束。
