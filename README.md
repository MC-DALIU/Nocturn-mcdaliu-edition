# Nocturn MC-DALIU Edition

<p align="center">
  <strong>第三方网易云音乐 Linux 桌面客户端</strong><br />
  Compose Desktop · Material 3 Expressive · JavaFX Media · LocalAPI
</p>

<p align="center">
  <img src="docs/images/logo.png" alt="Nocturn MC-DALIU Edition Logo" width="180" />
</p>

<p align="center">
  <img src="https://img.shields.io/badge/Linux-x86__64-FCC624?style=flat&logo=linux&logoColor=black" alt="Linux x86_64" />
  <img src="https://img.shields.io/badge/Kotlin-2.4.21-7F52FF?style=flat&logo=kotlin&logoColor=white" alt="Kotlin 2.4.21" />
  <img src="https://img.shields.io/badge/UI-Compose%20Desktop-4285F4?style=flat" alt="Compose Desktop" />
  <img src="https://img.shields.io/badge/Playback-JavaFX%20Media-FF6F00?style=flat" alt="JavaFX Media" />
  <img src="https://img.shields.io/badge/Service-LocalAPI-00A86B?style=flat" alt="LocalAPI" />
  <img src="https://img.shields.io/badge/License-MIT-blue?style=flat" alt="MIT License" />
</p>

<p align="center">
  <img src="docs/images/readme/home.webp" alt="Nocturn MC-DALIU Edition 主界面，包含发现音乐、每日推荐、新歌推荐与底部播放栏" width="920" />
  <br />
  <sub>主界面：发现音乐、每日推荐、新歌推荐与底部播放栏</sub>
</p>

Nocturn MC-DALIU Edition 是基于 [XSong1205/Nocturn](https://github.com/XSong1205/Nocturn) 的 Linux 专用分支，仓库位于 [MC-DALIU/Nocturn-mcdaliu-edition](https://github.com/MC-DALIU/Nocturn-mcdaliu-edition)。它保留了原项目的音乐浏览、网易云账号、歌词与 LocalAPI 能力，并针对 Linux 桌面重做了系统集成和资源占用：

- Compose Desktop 负责界面，Material 3 Expressive 设计语言贯穿全应用
- 音频播放优先使用系统 mpv（Unix Socket IPC），未安装 mpv 时回退 JavaFX Media；独立 Node.js 子进程提供运行在 `127.0.0.1` 的 LocalAPI
- 只维护 Linux x86_64，不包含 Android 客户端与 Windows 构建
- 针对桌面环境加入原生托盘、MPRIS、HiDPI 适配与低内存默认配置

> 显示名称、窗口标题、托盘、MPRIS 身份与 `.desktop` 文件使用 **Nocturn MC-DALIU Edition**；可执行文件、数据目录、MPRIS 总线名与代码包名仍保留 `Nocturn` 标识，以兼容已有命令与用户数据。

## 功能亮点

- **发现与搜索**：每日推荐、新歌推荐、歌单、排行榜、歌手与专辑、关键词搜索；搜索结果支持单曲、歌单、专辑、歌手分类切换，并分别分页加载。
- **歌手页与专辑详情**：在歌曲列表、底部播放器或全屏播放器中点击歌手名进入歌手详情，查看头像、简介、粉丝/专辑/歌曲数量、热门歌曲与全部歌曲；专辑列表支持横向滚动、发行时间与“查看全部”，点击专辑进入专辑详情。多歌手歌曲会弹出歌手选择。
- **在线与本地播放**：网易云账号登录、在线歌曲播放、本地 MP3 / WAV / M4A 文件，以及同目录同名 UTF-8 `.lrc` 歌词。
- **音频后端**：优先使用系统 `mpv` 的 IPC 后端，支持 FLAC/APE/ALAC 等无损格式；未安装 mpv 时自动回退 JavaFX Media。可用 `NOCTURN_AUDIO_BACKEND=mpv|javafx` 强制指定。
- **在线音质**：设置页按账号会员等级提供标准、极高、无损、Hi-Res 等音质选择，下一首生效；缓存按音质分别保存。
- **账号与喜欢**：支持二维码、短信验证码、手机号密码登录，可选“在这台电脑上记住登录”；自动加载并圆形裁切网易云账号头像、账号喜欢歌单（顺序与网易云官方一致）、在线歌曲爱心同步；未登录时给出明确提示。
- **流体歌词**：YRC 逐字高亮与 LRC 逐行回退、译文与音译开关、点击歌词跳转、手动浏览后恢复跟随；采用新版歌词引擎的行级缩放/透明度动画、渐进模糊、字幕揭示动画与模糊缓存。
- **全屏播放器背景**：从当前封面提取 Monet 种子色，按深浅主题生成着色表面，而不是叠加模糊封面。
- **Linux 桌面集成**：
  - 原生 StatusNotifierItem + DBusMenu 托盘；关闭主窗口仅隐藏，音乐与托盘继续运行。
  - MPRIS（`org.mpris.MediaPlayer2.Nocturn`）控制播放、元数据、音量、倍速、循环与随机模式，`Raise` 可恢复并前置窗口。
  - 按 `Xft.dpi` / `GDK_SCALE` / `NOCTURN_UI_SCALE` 自适应 HiDPI。
  - JavaFX Media 缺少兼容 FFmpeg 时自动准备内置运行库。
- **播放状态记忆**：退出时保存当前歌曲、队列、进度、音量、静音、倍速与循环模式；再次启动恢复队列、曲目和进度，但始终处于暂停状态，点击播放后从保存位置继续。
- **感知音量**：界面 0–100% 采用 36 dB 对数曲线映射，底部播放条与全屏播放器直接显示百分比。
- **持久歌曲缓存**：在线歌曲与图片共享总缓存上限，默认 512 MB，其中图片缓存最多 64 MB，剩余额度用于音频缓存并预留约 8 MB 索引空间；音频超过额度时淘汰最久未使用的条目，可在设置页调整总上限或手动清除缓存。
- **渲染与内存**：默认启用 OpenGL 加速；XFCE 或未检测到可用 OpenGL 的环境默认使用软件渲染，避免 GLX 不可用的启动异常，也可在设置页切换。软件渲染会自动禁用动画效果以降低卡顿。窗口初始/最小尺寸按屏幕钳制，顶栏提供最大化/还原按钮。仍保留 Serial GC、受限的 JVM/Node 堆和 64 MiB 图片磁盘缓存。
- **设置与关于**：设置页支持深色模式、M3E / Nocturn / Amber / Ocean / Mint / Rose / M3 固定配色、切换软件渲染 / OpenGL（重启生效）、打开播放设置、清理图片缓存，并查看版本、许可证与项目链接。
- **自包含打包**：`desktop/package.sh` 生成包含 Java 运行时、Skiko、Node 与 LocalAPI 资源的 Linux 免安装镜像。

## 全屏播放与歌词

<p align="center">
  <img src="docs/images/readme/player.webp" alt="Nocturn MC-DALIU Edition 全屏播放与逐字歌词界面" width="920" />
  <br />
  <sub>全屏播放：封面、逐字歌词、译文与完整播放控制</sub>
</p>

桌面端全屏播放器和侧栏共用同一套歌词引擎与播放状态；支持逐字高亮、译文/音译、点句跳转、拖动进度和音量百分比显示。

## 项目结构

| 目录 | 职责 |
| --- | --- |
| `desktop/` | Linux 桌面应用：Compose Desktop 界面、JavaFX 音频、MPRIS、Linux 托盘、打包脚本与平台适配。 |
| `local-api/` | Kotlin Multiplatform 类型化客户端（当前使用 JVM `host` 目标）、分页、数据归一化与歌词解析。 |
| `lyrics-ui/` | 固定版本 Accompanist Lyrics UI JVM 引擎与本地补丁。 |
| `local-api-node/` | 独立 npm 工程：白名单端点、Provider 适配与 `dist/` bundle。 |
| `docs/` | Linux 桌面、歌词引擎与 LocalAPI 合约文档。 |

```text
desktop (Compose Desktop / JavaFX Media / MPRIS / 托盘)
   │ 类型化调用
   ▼
local-api (KMP 客户端, JVM host)
   │ Bearer Token / HTTP 127.0.0.1
   ▼
Node.js LocalAPI (local-api-node/dist)
   │ HTTPS
   ▼
网易云音乐服务
```

## 环境要求

- Linux x86_64
- JDK 21（含 `jpackage`；可通过 `JAVA_HOME` 指定）
- Node.js 18+ 与 npm
- python3
- 运行依赖：GTK 3、X11 / XWayland、OpenGL、GStreamer 1.0 音频组件；切换到软件渲染时不依赖 OpenGL 动画性能
- JavaFX Media 在 Linux 上使用 ALSA 输出；需要可用的 ALSA 默认设备（例如 `pipewire-alsa` 或 PulseAudio 的 ALSA 插件，或在 `~/.asoundrc` 中将默认 PCM 指向 `pipewire`）

## 构建与运行

```bash
./gradlew :desktop:run            # 开发运行；首次会构建 LocalAPI bundle 并准备媒体库
./gradlew :desktop:test           # 离线测试
./gradlew :desktop:audioSmoke     # 需要可用音频输出设备
./gradlew :desktop:installDist    # 生成 installDist 目录
./desktop/package.sh              # 构建并生成 Linux 免安装镜像
./desktop/package.sh --skip-build # 复用已有构建与 LocalAPI 产物
./desktop/package-pacman.sh       # 在 Arch Linux 上生成 pacman 安装包
./desktop/package-deb.sh          # 生成 Debian/Ubuntu .deb 安装包
./desktop/package-rpm.sh          # 生成 Fedora/RHEL .rpm 安装包
```

打包产物位于 `desktop/build/linux-x64/Nocturn`，通过 `bin/Nocturn` 启动；镜像名称与可执行文件名保留 `Nocturn`，窗口标题和桌面菜单显示名为 **Nocturn MC-DALIU Edition**。镜像自带 Java 运行时、Node 二进制、LocalAPI、Skiko 与兼容媒体库。

首次运行 `:desktop:run` / `:desktop:test` 会自动执行 npm 安装与 `local-api-node` bundle 构建。JavaFX 21 只支持 FFmpeg `libavcodec` 54–60；当宿主只有更新的 FFmpeg 时，`desktop/linux/prepare-media-libs.sh` 会下载面向 glibc 2.28+ 的 BtbN FFmpeg 6.1 LGPL 共享库到构建目录。设置 `NOCTURN_SKIP_MEDIA_LIBS=1` 可跳过自动准备。

### Arch Linux pacman 包

在 Arch Linux 上安装 `base-devel`（提供 `makepkg`、`fakeroot`）后执行：

```bash
./desktop/package-pacman.sh
# 或复用已有 Gradle/LocalAPI 产物
./desktop/package-pacman.sh --skip-build
sudo pacman -U desktop/build/packages/nocturn-mcdaliu-edition-0.2.0-1-x86_64.pkg.tar.zst
```

安装包文件名随版本变化，实际路径以脚本最后输出的路径为准。程序安装到 `/opt/nocturn`，提供 `/usr/bin/nocturn`、`Nocturn.desktop` 与 hicolor 图标，运行时依赖由 pacman 解析。

### Debian / Ubuntu .deb 包

在 Arch 上安装 `dpkg` 即可生成 `.deb`（无需安装 Debian 系统）：

```bash
./desktop/package-deb.sh
sudo apt install ./desktop/build/packages/nocturn-mcdaliu-edition_0.2.0-1_amd64.deb
```

安装路径与 pacman 包一致，依赖由 `apt` 解析。已在 Debian 12 和 Ubuntu 24.04 容器中验证安装、依赖解析与 Xvfb 启动。

### Fedora / RHEL / Rocky .rpm 包

在 Arch 上安装 `rpm-tools` 即可生成 `.rpm`：

```bash
./desktop/package-rpm.sh
sudo dnf install ./desktop/build/packages/nocturn-mcdaliu-edition-0.2.0-1.x86_64.rpm
```

已在 Rocky Linux 9 和 Amazon Linux 2023 容器中验证安装、依赖解析与 Xvfb 启动。Debian/Ubuntu 与 RHEL/Fedora 的依赖包名不同，脚本分别为 `.deb` 和 `.rpm` 维护对应的依赖元数据。

验证 LocalAPI：

```bash
./gradlew :local-api:hostTest
cd local-api-node && npm ci && npm test
```

## 数据与安全

- 用户数据目录：`$XDG_DATA_HOME/nocturn`，默认 `~/.local/share/nocturn`。
- 音乐库与播放状态：`library.json`、`playback.json`；设置 `NOCTURN_LIBRARY_DIR` 可覆盖音乐库目录。
- 登录会话：`session.enc` 使用 AES-256-GCM 加密，密钥保存在同目录 `session.enc.key`，均为仅当前用户可读写（0600），不依赖 keyring 守护进程。
- LocalAPI 仅监听 `127.0.0.1` 的随机端口，使用每次启动新生成的 Bearer Token；日志不输出请求凭据或响应正文。
- 应用不会把明文账号凭据写入音乐库或备份文件；请勿分享数据目录。

## LocalAPI

`local-api-node/` 生成单文件 bundle `dist/main.cjs` 与上游数据文件。桌面端 `DesktopRuntime` 将其作为子进程启动，并通过 `local-api` 的 JVM 客户端访问。接口、参数白名单与响应契约见 [`docs/API_REFERENCE.md`](docs/API_REFERENCE.md) 与 [`local-api-node/README.md`](local-api-node/README.md)。

## 工程文档

| 文档 | 内容 |
| --- | --- |
| [`docs/LINUX_DESKTOP.md`](docs/LINUX_DESKTOP.md) | Linux 桌面架构、功能、内存配置与验证记录。 |
| [`desktop/README.md`](desktop/README.md) | 桌面使用、打包、媒体库与数据位置说明。 |
| [`docs/LYRICS_UI.md`](docs/LYRICS_UI.md) | 歌词引擎、时钟与渲染说明。 |
| [`docs/API_REFERENCE.md`](docs/API_REFERENCE.md) | LocalAPI 合约、参数与上游实现对照。 |
| [`docs/DOCS_REFRESH_2026-11-01.md`](docs/DOCS_REFRESH_2026-11-01.md) | 上游 Docs 刷新与接口差异审计。 |
| [`local-api/README.md`](local-api/README.md) | Kotlin LocalAPI 客户端使用说明。 |
| [`local-api-node/README.md`](local-api-node/README.md) | Node LocalAPI 构建、启动协议与 HTTP 合约。 |

## 许可证与致谢

本项目沿用上游的 [MIT License](LICENSE)，原作者为 [XSong1205](https://github.com/XSong1205/Nocturn)。上游仍作为只读参考保留在 `upstream` remote，合并其更新时只挑选与 LocalAPI、共享逻辑或桌面端相关的内容。

`local-api-node` 使用 `@neteasecloudmusicapienhanced/api` 等第三方依赖，其许可证随 bundle 的 `THIRD_PARTY_NOTICES.txt` 一并分发。本项目为第三方客户端，与网易云音乐官方无关。
