# Nocturn MC-DALIU Edition LocalAPI Kotlin 客户端

`local-api` 是 Kotlin Multiplatform 客户端模块，当前只保留 JVM `host` 目标，供桌面端和共享 HTTP 契约测试使用。本地 Node 服务由桌面端 `DesktopRuntime` 启动；本模块只负责已认证的 loopback 请求、类型化操作、分页与数据归一化。

桌面端使用示例：

```kotlin
val runtime = DesktopRuntime()
try {
    val api = runtime.start() // 启动本地 Node 子进程并完成 /health 校验
    val page = api.searchSongPage("夜曲")
    val lyrics = api.songLyrics(page.songs.first().id)
    val url = api.songUrl(page.songs.first().id, AudioQuality.Standard, cookie = accountCookie)
    val status = api.health()
} finally {
    runtime.close()
}
```

`start()` 每次启动都会生成新的随机 token 与本地端口；`DesktopRuntime.close()` 停止本地服务。直接构造 `LocalApiClient` 时，调用方负责传入 bearer token、loopback 地址与 Ktor `HttpClient`。

## 安全与错误约定

- 客户端只接受显式 HTTP loopback 地址与端口，禁用重定向；`/health` 不需要鉴权。
- HTTP 传输错误抛 `LocalApiException`，包含稳定错误码与可选状态码；不会把服务端响应正文或凭证放入异常信息。
- 业务 `code`、二维码轮询状态、试听限制与 `url: null` 由调用方判断。
- Cookie 按请求显式传递，本层不持久化；调用方不得在日志中输出 Cookie 或明文会话。
- `LocalApiClient` 接管传入的 `HttpClient`，`close()` 同时关闭其 source client 与共享 engine。

## 类型化操作

- `searchSongPage` / `playlistSongPage` 返回类型化分页数据；`playlistSongPage` 通过完整 `trackIds` 选择一页再取详情并恢复顺序。
- `songUrls` 支持 1–200 个 ID，ID 以字符串传输避免精度丢失；`AudioQuality` 覆盖十档音质，支持 `immerseType` 与 `unblock`。Dolby 请求自动附加 `os=pc` Cookie。
- `songLyrics` 解析 YRC 逐字时间并回退 LRC，对齐翻译/罗马音，跳过 JSON 元数据，区分纯音乐与未收录歌词。
- 登录支持二维码、验证码、手机号密码与游客注册；`pollQrLogin` 只在 803 时返回 Cookie，`restoreSession` 只校验已有会话。
- 歌单写操作通过显式方法提交：`createPlaylist`、`deletePlaylists`、`updatePlaylistTracks`、`renamePlaylist`、`updatePlaylistDescription`、`updatePlaylistTags`；歌曲增删保持单次提交与 code 512 不重试。
- `subscribePlaylist`、`subscribeAlbum`、`subscribeArtist` 映射 `t=1/2`；写操作与私有收藏列表需要非空账号 Cookie。
- 修改端点和参数白名单时，同步更新 Node 侧 `local-api-node/src/endpoints.mjs`、`src/provider.cjs`、Kotlin 枚举/操作、契约测试与文档。

## 测试

```bash
./gradlew :local-api:hostTest
```

离线测试使用 Ktor `MockEngine` 与固定 JSON，不访问在线账号或曲库。完整端点与参数说明见 [`docs/API_REFERENCE.md`](../docs/API_REFERENCE.md) 和 [`local-api-node/README.md`](../local-api-node/README.md)。
