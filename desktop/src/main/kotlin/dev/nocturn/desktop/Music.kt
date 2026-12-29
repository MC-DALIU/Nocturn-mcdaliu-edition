package dev.nocturn.desktop

import dev.nocturn.app.data.model.FreeListenClaimResult
import dev.nocturn.app.data.model.FreeListenRights
import dev.nocturn.app.data.model.AlbumRef
import dev.nocturn.app.data.model.ArtistRef
import dev.nocturn.app.data.model.ArtistDetail
import dev.nocturn.app.data.model.AlbumDetail
import dev.nocturn.app.data.model.Song as UiSong
import dev.nocturn.localapi.client.*
import kotlinx.serialization.json.*
import androidx.compose.runtime.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.net.URI
import java.util.Locale

internal data class Track(
    val title: String,
    val artist: String,
    val durationMs: Long = 0,
    val cover: String? = null,
    val id: Long? = null,
    val file: File? = null,
    val album: String = "",
    val fee: Int? = null,
    val artists: List<ArtistRef> = emptyList(),
) {
    val key = id?.toString() ?: requireNotNull(file).absolutePath

    companion object {
        fun local(file: File) = Track(file.nameWithoutExtension, "本地音乐 · " + file.extension.uppercase(), file = file)

        fun online(song: Song, artwork: String? = null) = Track(
            song.name, song.artists.joinToString(" / ") { it.name }.ifBlank { "未知歌手" },
            song.durationMs, mediaUri(artwork ?: song.album?.coverUrl)?.toString(), id = song.id,
            album = song.album?.name.orEmpty(), fee = song.fee,
            artists = song.artists.map { ArtistRef(it.id, it.name) },
        )

        fun online(song: UiSong) = Track(
            song.name, song.artistText,
            song.durationMs, mediaUri(song.cover)?.toString(), id = song.id,
            album = song.album?.name.orEmpty(), fee = song.fee,
            artists = song.artists,
        )
    }
}

internal fun formatDuration(ms: Long): String {
    val seconds = ms.coerceAtLeast(0) / 1_000
    return "%d:%02d".format(Locale.ROOT, seconds / 60, seconds % 60)
}

// Only a file explicitly chosen by the listener can reach the local-file playback path.
internal fun mediaUri(value: String?): URI? {
    val url = value?.trim()?.let { if (it.startsWith("http://")) "https://" + it.removePrefix("http://") else it }
    return url?.let { runCatching { URI(it) }.getOrNull() }
        ?.takeIf { it.scheme == "https" && it.host != null && it.userInfo == null }
}

internal fun parseNewSongs(response: JsonObject): List<Track> {
    check((response["code"] as? JsonPrimitive)?.intOrNull == 200)
    val results = (response["result"] ?: response["data"]) as JsonArray
    return results.mapNotNull { entry ->
        val item = entry as? JsonObject ?: return@mapNotNull null
        val song = Song.fromJson(item["song"] as? JsonObject ?: item) ?: return@mapNotNull null
        Track.online(song, (item["picUrl"] as? JsonPrimitive)?.contentOrNull)
    }.distinctBy { it.key }
}

internal class AudioSource(val uri: URI, val trial: Boolean = false)

internal fun AudioQuality.displayName(): String = when (this) {
    AudioQuality.Standard -> "标准"
    AudioQuality.Higher -> "较高"
    AudioQuality.Exhigh -> "极高"
    AudioQuality.Lossless -> "无损"
    AudioQuality.Hires -> "Hi-Res"
    AudioQuality.Jyeffect -> "沉浸声"
    AudioQuality.Dolby -> "杜比"
    AudioQuality.Vivid -> "臻品"
    AudioQuality.Jymaster -> "母带"
    AudioQuality.Sky -> "超清"
}

internal fun audioFileSuffix(uri: URI): String {
    val extension = uri.path.substringAfterLast('.', "").lowercase(Locale.ROOT)
    return if (extension in setOf("mp3", "m4a", "flac", "aac", "wav")) ".$extension" else ".mp3"
}

internal fun parseSource(response: JsonObject): AudioSource? {
    if ((response["code"] as? JsonPrimitive)?.intOrNull != 200) return null
    val data = (response["data"] as? JsonArray)?.firstOrNull() as? JsonObject ?: return null
    val uri = mediaUri((data["url"] as? JsonPrimitive)?.contentOrNull) ?: return null
    return AudioSource(uri, data["freeTrialInfo"] is JsonObject)
}

internal data class Playlist(val id: Long, val name: String, val cover: String?, val subtitle: String = "")

internal data class LikedPage(val tracks: List<Track>, val nextOffset: Int?)
internal data class ArtistSongsPage(val tracks: List<Track>, val nextOffset: Int?, val total: Int)

internal fun JsonObject.string(key: String) = (get(key) as? JsonPrimitive)?.contentOrNull
internal fun JsonObject.objects(key: String) = (get(key) as? JsonArray).orEmpty().filterIsInstance<JsonObject>()
internal fun JsonObject.payload() = get("data") as? JsonObject ?: this
internal fun JsonObject.success(): JsonObject {
    val code = string("code")?.toIntOrNull()
    if (code != 200) throw MusicServiceException(code ?: -1)
    return this
}

internal fun JsonObject.playlists(key: String) = success().objects(key).mapNotNull { item ->
    val id = item.string("id")?.toLongOrNull()?.takeIf { it > 0 } ?: return@mapNotNull null
    val cover = mediaUri(item.string("picUrl") ?: item.string("coverImgUrl"))?.toString()
    val count = item.string("trackCount")?.toIntOrNull()
    Playlist(id, item.string("name") ?: return@mapNotNull null, cover,
        item.string("updateFrequency") ?: count?.let { "$it 首" }.orEmpty())
}.distinctBy { it.id }

internal class Music(
    private val sessions: SessionStore? = null,
    private val guestSessions: SessionStore? = null,
    private val start: suspend () -> LocalApiClient,
) {
    constructor(start: suspend () -> LocalApiClient) : this(null, null, start)

    private var cookie: String? = null
    private var guestCookie: String? = null
    var profile by mutableStateOf<AccountProfile?>(null)
        private set

    var sessionSaved by mutableStateOf(false)
        private set
    var rememberLogin = true
    private var accountRevision = 0
    private var likedPlaylistIdCache: Long? = null
    private val artistCache = mutableMapOf<Long, List<ArtistRef>>()

    fun logout(): Boolean {
        accountRevision++
        cookie = null
        profile = null
        sessionSaved = false
        likedPlaylistIdCache = null
        return runCatching { sessions?.clear() }.isSuccess
    }

    suspend fun restore(validate: suspend (String) -> AccountProfile? = { start().restoreSession(it).profile }): Boolean {
        val revision = accountRevision
        likedPlaylistIdCache = null
        val saved = withContext(Dispatchers.IO) { sessions?.read() } ?: return false
        val account = validate(saved)
        currentCoroutineContext().ensureActive()
        if (revision != accountRevision) return false
        if (account == null) {
            sessions?.clear()
            return false
        }
        cookie = saved
        profile = account
        sessionSaved = true
        return true
    }

    suspend fun qr(): Pair<String, ByteArray> {
        val api = start()
        val key = requireNotNull(api.loginQrKey().payload().string("unikey"))
        val image = requireNotNull(api.loginQrCreate(key).payload().string("qrimg"))
        return key to java.util.Base64.getDecoder().decode(image.substringAfter(','))
    }

    suspend fun poll(key: String): QrLoginState {
        val api = start()
        val result = api.pollQrLogin(key)
        if (result.state == QrLoginState.Authorized) {
            acceptSession(requireNotNull(result.cookie), api)
        }
        return result.state
    }

    suspend fun sendVerificationCode(phone: String, countryCode: String = "86") {
        start().sendVerificationCode(phone, countryCode).success()
    }

    suspend fun loginWithCode(phone: String, captcha: String, countryCode: String = "86"): Boolean {
        val body = start().loginWithCode(phone, captcha, countryCode).success()
        val session = body.string("cookie")?.takeIf { it.isNotBlank() } ?: return false
        acceptSession(session)
        return true
    }

    suspend fun loginWithPassword(phone: String, password: String, countryCode: String = "86"): Boolean {
        val body = start().loginWithPassword(phone, password, countryCode).success()
        val session = body.string("cookie")?.takeIf { it.isNotBlank() } ?: return false
        acceptSession(session)
        return true
    }

    private suspend fun acceptSession(session: String, api: LocalApiClient? = null) {
        val client = api ?: start()
        val account = requireNotNull(client.restoreSession(session).profile)
        currentCoroutineContext().ensureActive()
        accountRevision++
        sessionSaved = rememberLogin && sessions != null && try {
            sessions.save(session)
            true
        } catch (_: Exception) {
            runCatching { sessions?.clear() }
            false
        } catch (_: LinkageError) {
            false
        }
        if (!rememberLogin) runCatching { sessions?.clear() }
        cookie = session
        profile = account
        likedPlaylistIdCache = null
    }

    suspend fun discover() = parseNewSongs(start().personalizedNewSongs(24, cookie))
    suspend fun homeSongs(): List<Track> = start().homeRecommendations(cookie).songs.mapNotNull { song ->
        Song.fromJson(song)
    }.map { Track.online(it) }

    suspend fun daily(): List<Track> = start().dailySongs(requireNotNull(cookie)).success()
        .payload().objects("dailySongs").mapNotNull(Song::fromJson).map { Track.online(it) }

    suspend fun charts() = start().request(LocalApiEndpoint.Toplist).playlists("list").take(10)

    suspend fun recommendations(): List<Playlist> {
        val session = cookie
        if (session != null) return start().recommendPlaylists(session).playlists("recommend")
        return start().request(LocalApiEndpoint.Personalized, buildJsonObject { put("limit", 12) }).playlists("result")
    }

    suspend fun library(): List<Playlist> {
        val body = start().userPlaylists(requireNotNull(profile).id, page = ApiPage(200, 0), cookie = cookie)
        findLikedPlaylistId(body)?.let { likedPlaylistIdCache = it }
        return body.playlists("playlist")
    }

    suspend fun playlist(id: Long, offset: Int) = start().playlistSongPage(id, ApiPage(100, offset), cookie)

    suspend fun hot() = start().searchHotDetail().objects("data").mapNotNull { it.string("searchWord") }.take(12)

    suspend fun search(query: String, offset: Int = 0) = start().searchSongPage(query, ApiPage(30, offset), cookie)
    suspend fun searchCollections(query: String, tab: SearchTab, offset: Int = 0): SearchCollectionPage {
        val type = when (tab) {
            SearchTab.Playlists -> SearchType.Playlist
            SearchTab.Albums -> SearchType.Album
            SearchTab.Artists -> SearchType.Artist
            SearchTab.Songs -> SearchType.Song
        }
        return parseSearchCollectionsPage(
            start().search(query, type, ApiPage(30, offset), cookie = cookie),
            tab,
            offset,
        )
    }

    /**
     * Identity and hot songs come from `/artists`; detail, albums and follow count enrich it.
     * Any enrichment failure leaves a usable page, matching the upstream repository contract.
     */
    suspend fun artistDetail(id: Long): ArtistDetail {
        require(id > 0) { "A positive artist id is required." }
        val api = start()
        val session = cookie
        val identityParameters = buildJsonObject {
            put("id", id.toString())
            session?.let { put("cookie", it) }
        }
        val albumParameters = buildJsonObject {
            put("id", id.toString())
            put("limit", 30)
            put("offset", 0)
            session?.let { put("cookie", it) }
        }
        return coroutineScope {
            val artistJob = async { attempt { api.request(LocalApiEndpoint.Artists, identityParameters) } }
            val detailJob = async { attempt { api.request(LocalApiEndpoint.ArtistDetail, identityParameters) } }
            val albumsJob = async { attempt { api.request(LocalApiEndpoint.ArtistAlbum, albumParameters) } }
            val followCountJob = async { attempt { api.artistFollowCount(id, session) } }
            val artist = artistJob.await()
            val detail = detailJob.await()
            val albums = albumsJob.await()
            val followCount = followCountJob.await()
            if (artist.isFailure && detail.isFailure) {
                throw (artist.exceptionOrNull() ?: detail.exceptionOrNull()!!)
            }
            parseArtistDetail(
                artistBody = artist.getOrNull(),
                detailBody = detail.getOrNull(),
                albumBody = albums.getOrNull(),
                followCountBody = followCount.getOrNull(),
            ) ?: error("没有找到该歌手")
        }
    }

    /** Resolve artist IDs for tracks restored from older playback files that only stored names. */
    suspend fun artistsForTrack(id: Long): List<ArtistRef> {
        require(id > 0) { "A positive song id is required." }
        artistCache[id]?.let { return it }
        val body = start().songDetail(listOf(id), cookie).success()
        val song = (body["songs"] as? JsonArray).orEmpty()
            .firstNotNullOfOrNull { element -> (element as? JsonObject)?.let(Song::fromJson) }
            ?: return emptyList()
        val artists = song.artists.map { ArtistRef(it.id, it.name) }
            .filter { it.id > 0L }.distinctBy { it.id }
        if (artists.isNotEmpty()) artistCache[id] = artists
        return artists
    }

    suspend fun albumDetail(id: Long): AlbumDetail {
        require(id > 0) { "A positive album id is required." }
        val body = start().request(LocalApiEndpoint.Album, buildJsonObject {
            put("id", id.toString())
            cookie?.let { put("cookie", it) }
        })
        return parseAlbumDetail(body) ?: error("没有找到该专辑")
    }

    suspend fun artistSongs(id: Long, offset: Int = 0, limit: Int = 100): ArtistSongsPage {
        require(id > 0) { "A positive artist id is required." }
        require(offset >= 0) { "Artist songs offset cannot be negative." }
        return parseArtistSongsPage(
            start().artistSongs(id, ArtistSongOrder.Hot, ApiPage(limit, offset), cookie),
            offset,
        )
    }

    private suspend fun likedIds(session: String, uid: Long): List<Long> {
        val body = start().request(LocalApiEndpoint.LikeList, buildJsonObject {
            put("uid", uid.toString())
            put("cookie", session)
        })
        body.success()
        val entries = (body["ids"] as? JsonArray)
            ?: ((body["data"] as? JsonObject)?.get("ids") as? JsonArray)
            ?: return emptyList()
        return entries.mapNotNull { (it as? JsonPrimitive)?.contentOrNull?.trim()?.toLongOrNull() }
            .filter { it > 0 }
            .reversed()
            .distinct()
    }

    /** Finds the special "liked music" playlist id (specialType=5) in a user playlist response. */
    internal fun findLikedPlaylistId(body: JsonObject): Long? {
        val entries = (body["playlist"] as? JsonArray)
            ?: ((body["data"] as? JsonObject)?.get("playlist") as? JsonArray)
            ?: return null
        return entries.firstNotNullOfOrNull { element ->
            val item = element as? JsonObject ?: return@firstNotNullOfOrNull null
            val specialType = (item["specialType"] as? JsonPrimitive)?.contentOrNull?.toIntOrNull()
            val id = (item["id"] as? JsonPrimitive)?.contentOrNull?.toLongOrNull()
            if (specialType == 5 && id != null && id > 0) id else null
        }
    }

    /** NetEase "liked songs" ids for the signed-in account, newest first. */
    suspend fun likedSongIds(): Set<Long> {
        val session = cookie ?: error("Not signed in to NetEase Cloud Music")
        val uid = profile?.id ?: error("Not signed in to NetEase Cloud Music")
        return likedIds(session, uid).toSet()
    }

    private suspend fun likedPlaylistId(session: String, uid: Long): Long? {
        likedPlaylistIdCache?.let { return it }
        val body = start().userPlaylists(uid, page = ApiPage(200, 0), cookie = session)
        return findLikedPlaylistId(body)?.also { likedPlaylistIdCache = it }
    }

    /**
     * Loads one page of the signed-in account's "liked songs" playlist using the same
     * playlistSongPage path as ordinary playlist cards. The full liked list is not fetched
     * up front; each next page is requested explicitly by the UI.
     */
    suspend fun likedSongsPage(offset: Int = 0): LikedPage {
        require(offset >= 0) { "Liked page offset cannot be negative." }
        val session = cookie ?: error("Not signed in to NetEase Cloud Music")
        val uid = profile?.id ?: error("Not signed in to NetEase Cloud Music")
        val playlistId = likedPlaylistId(session, uid)
        if (playlistId != null) {
            // The special playlist's track order is the account's real liked order. The likelist
            // endpoint returns ids in a different order, so don't sort it locally.
            val page = start().playlistSongPage(playlistId, ApiPage(100, offset), session)
            return LikedPage(page.songs.map(Track::online), page.nextOffset)
        }
        // Fallback for accounts without the special playlist: build tracks from likelist ids.
        if (offset > 0) return LikedPage(emptyList(), null)
        return LikedPage(likedSongsFallback(session, uid), null)
    }

    private suspend fun likedSongsFallback(session: String, uid: Long): List<Track> {
        val ids = likedIds(session, uid)
        if (ids.isEmpty()) return emptyList()
        val api = start()
        val byId = mutableMapOf<Long, Song>()
        for (chunk in ids.chunked(200)) {
            val body = api.request(LocalApiEndpoint.SongDetail, buildJsonObject {
                put("ids", chunk.joinToString(","))
                put("cookie", session)
            })
            body.success()
            (body["songs"] as? JsonArray).orEmpty().forEach { element ->
                val song = (element as? JsonObject)?.let(Song::fromJson) ?: return@forEach
                byId[song.id] = song
            }
        }
        return ids.mapNotNull { byId[it] }.map { Track.online(it) }
    }

    /** Likes or unlikes a song on the signed-in NetEase account. */
    suspend fun setLiked(songId: Long, liked: Boolean): Boolean {
        require(songId > 0) { "A positive song id is required." }
        val session = cookie ?: error("Not signed in to NetEase Cloud Music")
        profile ?: error("Not signed in to NetEase Cloud Music")
        start().likeSong(songId, liked, session).success()
        return liked
    }

    suspend fun freeListenRights(): FreeListenRights {
        val body = start().adListeningRights(freeListenCookie())
        return parseFreeListenRights(body)
    }

    suspend fun claimFreeListen(): FreeListenClaimResult {
        val session = freeListenCookie() ?: error("Unable to create a guest session")
        val api = start()
        runCatching { api.registerCheckToken(refresh = true) }
        var body = api.adListeningRightsGain(cookie = session)
        if (cookie == null && body.string("code")?.toIntOrNull() == 301) {
            guestCookie = null
            runCatching { guestSessions?.clear() }
            val refreshed = freeListenCookie(refresh = true) ?: return parseFreeListenClaim(body)
            runCatching { api.registerCheckToken(refresh = true) }
            body = api.adListeningRightsGain(cookie = refreshed)
        }
        return parseFreeListenClaim(body)
    }

    private suspend fun freeListenCookie(refresh: Boolean = false): String? {
        cookie?.let { return it }
        if (!refresh) {
            guestCookie?.let { return it }
            val saved = withContext(Dispatchers.IO) {
                runCatching { guestSessions?.read() }.getOrNull()
            }
            if (!saved.isNullOrBlank()) {
                guestCookie = saved
                return saved
            }
        }
        return runCatching {
            val value = start().guestLogin().string("cookie")?.takeIf { it.isNotBlank() }
                ?: return@runCatching null
            guestCookie = value
            withContext(Dispatchers.IO) { runCatching { guestSessions?.save(value) } }
            value
        }.getOrNull()
    }

    suspend fun source(track: Track, quality: AudioQuality = AudioQuality.Standard): AudioSource? {
        track.file?.let { return AudioSource(it.toURI()) }
        return parseSource(start().songUrl(requireNotNull(track.id), level = quality, cookie = cookie))
    }

    suspend fun lyrics(track: Track): List<LyricLine> {
        val lines = if (track.file != null) {
            withContext(Dispatchers.IO) {
                val lrc = track.file.resolveSibling(track.file.nameWithoutExtension + ".lrc")
                if (lrc.isFile && lrc.length() <= 2_000_000) LyricParser.parseLrc(lrc.readText()) else emptyList()
            }
        } else {
            start().songLyrics(requireNotNull(track.id), cookie).lines
        }
        return lines.filter { it.text.isNotBlank() }
    }
}

internal fun parseArtistSongsPage(body: JsonObject, offset: Int): ArtistSongsPage {
    val success = body.success()
    val songs = ((success["songs"] ?: (success["data"] as? JsonObject)?.get("songs")) as? JsonArray).orEmpty()
        .mapNotNull { (it as? JsonObject)?.let(Song::fromJson) }
        .map(Track::online)
        .distinctBy { it.key }
    val total = success.string("total")?.toIntOrNull()?.coerceAtLeast(0) ?: 0
    val more = success.string("more")?.toBooleanStrictOrNull() ?: (total > offset + songs.size)
    val nextOffset = (offset + songs.size).takeIf {
        songs.isNotEmpty() && (more || (total > 0 && it < total))
    }
    return ArtistSongsPage(songs, nextOffset, total)
}

private suspend fun <T> attempt(block: suspend () -> T): Result<T> = try {
    Result.success(block())
} catch (cancelled: CancellationException) {
    throw cancelled
} catch (failure: Exception) {
    Result.failure(failure)
}

internal fun parseFreeListenRights(body: JsonObject): FreeListenRights {
    val data = body["data"] as? JsonObject ?: body
    val remainingMs = data.string("rightsRemainingTime")?.toLongOrNull()?.coerceAtLeast(0L) ?: 0L
    val endTimeMs = data.string("rightsEndTime")?.toLongOrNull()?.coerceAtLeast(0L) ?: 0L
    val coverToday = data.string("rightsCoverToday")?.toBooleanStrictOrNull() ?: false
    val upperLimit = data.string("rightsUpperLimit")?.toBooleanStrictOrNull() ?: false
    val status = data.string("status").orEmpty()
    val rawTitle = data.string("title")?.trim().orEmpty()
    val title = when {
        rawTitle.isEmpty() || rawTitle.contains("看视频") || rawTitle.contains("免费听") -> "免费听"
        else -> rawTitle
    }
    val vipInfoContent = data.string("vipInfoContent").orEmpty()
        .replace("看视频免费听歌", "免费听")
        .replace("看视频免费听", "免费听")
    val rawActionTitle = (data["cardContent"] as? JsonObject)?.string("actionTitle")?.trim().orEmpty()
    val actionTitle = when {
        rawActionTitle.isEmpty() || rawActionTitle.contains("30分钟") -> "领取 30 分钟"
        rawActionTitle.contains("看视频") -> "免费听"
        else -> rawActionTitle
    }
    return FreeListenRights(
        remainingMs = remainingMs,
        endTimeMs = endTimeMs,
        coverToday = coverToday,
        upperLimit = upperLimit,
        status = status,
        title = title,
        vipInfoContent = vipInfoContent,
        actionTitle = actionTitle,
    )
}

internal fun parseFreeListenClaim(body: JsonObject): FreeListenClaimResult {
    val data = body["data"] as? JsonObject ?: body
    val gainFlag = data.string("gainFlag")?.toBooleanStrictOrNull()
        ?: (body.string("code")?.toIntOrNull() == 200)
    val showContent = (data.string("showContent") ?: body.string("message")
        ?: (if (gainFlag) "领取成功" else "领取失败"))
        .replace("看视频免费听歌", "免费听")
        .replace("看视频免费听", "免费听")
    val gainRightsDuration = data.string("gainRightsDuration")?.toLongOrNull()?.coerceAtLeast(0L) ?: 0L
    val upperLimit = data.string("rightsUpperLimit")?.toBooleanStrictOrNull() ?: false
    return FreeListenClaimResult(
        success = gainFlag,
        message = showContent,
        durationMs = gainRightsDuration,
        upperLimit = upperLimit,
    )
}
