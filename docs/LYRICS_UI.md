# 歌词界面与渲染

桌面端全屏播放器和侧栏共用从原共享布局迁入的 `LyricsView`、歌词转换与插值时钟，源码位于 `desktop/src/main/kotlin/dev/nocturn/app/ui/screens/player/`，JVM 平台适配位于同包下的 `DesktopLyricsPlatform.kt` 等文件。

## 引擎来源与构建

- `:lyrics-ui` 固定使用 Maven Central 的 `com.mocharealm.accompanist:lyrics-ui-jvm:2.0.0-rc.3` 源码包。
- 构建时从该源码包同时提取 `commonMain` 与 `jvmMain`，对 `commonMain` 应用 Nocturn 的本地补丁（字幕间距、颜色、点击交互与场景替换逻辑），再仅编译 JVM 目标。
- Nocturn 不再保留 Android 目标；`lyrics-ui-jvm` 产物供 `desktop` 依赖。
- 本地补丁包括：字幕使用样式颜色、调整字幕测量与绘制间距（`captionGap = 5f`）、保留行点击交互、宽度/字体变化时原子替换场景。

## 播放时钟与渲染

- JavaFX 在投递到 Swing 之前使用 `System.nanoTime()` 标记采样；跳转时递增当前曲目的序号。拖动预览期间暂停插值。
- 单个 Compose 时钟状态接收约 500 ms 的播放采样，逐帧只推进高亮时钟；歌曲内容转换、字体样式、跟随参数与时间回调缓存。
- 时间轴修正：采样附带取样时刻、播放速度与位置跳变序号，完整传递到歌词时钟；绘制帧读取同一单调时钟补偿采样到 UI 的延迟。普通采样取已显示位置与修正位置的较大值；拖动预览与明确 seek/repeat/item transition 才允许重置位置。
- 换行使用 580 ms Apple Music 风格流体缓动曲线 `CubicBezierEasing(0.25f, 0.1f, 0.25f, 1f)` 配合高阻尼弹簧链：stiffness 200、damping 28、coupling 0.15、minResponse 0.75。
- 当检测到歌词倒退跳转（进度条快退、点选上一句或重播）时，旁路逐行弹簧链，避免负向 offset 引发行间重叠碰撞，保持整体平移对齐阅读锚点。
- 全屏歌词将阅读锚点设在视口上部，主歌词使用主题 `headlineLarge`，紧凑视口使用 `headlineMedium`；译文与音译沿用主题文字色，以 68% 不透明度紧贴原文显示。

## 验证

```bash
./gradlew :desktop:test --tests "*DesktopLyricsTest"
```

测试使用固定预览歌曲，验证 296dp 与 640dp 宽度下的歌词布局、译文/音译、播放时钟和离屏渲染；截图输出到 `desktop/build/screenshots/lyrics-296.png`、`lyrics-640.png`。桌面歌词渲染不依赖在线曲库。
