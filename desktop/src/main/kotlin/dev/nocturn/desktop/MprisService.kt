package dev.nocturn.desktop

import org.freedesktop.dbus.DBusPath
import org.freedesktop.dbus.TypeRef
import org.freedesktop.dbus.annotations.DBusInterfaceName
import org.freedesktop.dbus.annotations.DBusProperty
import org.freedesktop.dbus.annotations.DBusProperty.Access
import org.freedesktop.dbus.annotations.PropertiesEmitsChangedSignal.EmitChangeSignal.CONST
import org.freedesktop.dbus.annotations.PropertiesEmitsChangedSignal.EmitChangeSignal.FALSE
import org.freedesktop.dbus.connections.impl.DBusConnection
import org.freedesktop.dbus.connections.impl.DBusConnectionBuilder
import org.freedesktop.dbus.errors.InvalidMethodArgument
import org.freedesktop.dbus.errors.PropertyReadOnly
import org.freedesktop.dbus.errors.UnknownInterface
import org.freedesktop.dbus.errors.UnknownProperty
import org.freedesktop.dbus.interfaces.DBusInterface
import org.freedesktop.dbus.interfaces.Properties
import org.freedesktop.dbus.messages.DBusSignal
import org.freedesktop.dbus.types.Variant
import javax.swing.SwingUtilities

/** TypeRef side-channel so introspection sees Metadata as MPRIS's `a{sv}`, not an erased Map. */
interface MprisMetadataMap : TypeRef<Map<String, Variant<Any>>>

/** TypeRef side-channel for MPRIS string arrays (`as`); List.class alone would introspect as `av`. */
interface MprisStringArray : TypeRef<Array<String>>

@DBusInterfaceName(MPRIS_ROOT_INTERFACE)
@DBusProperty(name = "Identity", type = String::class, access = Access.READ, emitChangeSignal = CONST)
@DBusProperty(name = "DesktopEntry", type = String::class, access = Access.READ, emitChangeSignal = CONST)
@DBusProperty(name = "CanQuit", type = Boolean::class, access = Access.READ, emitChangeSignal = CONST)
@DBusProperty(name = "CanRaise", type = Boolean::class, access = Access.READ, emitChangeSignal = CONST)
@DBusProperty(name = "HasTrackList", type = Boolean::class, access = Access.READ, emitChangeSignal = CONST)
@DBusProperty(name = "SupportedUriSchemes", type = MprisStringArray::class, access = Access.READ, emitChangeSignal = CONST)
@DBusProperty(name = "SupportedMimeTypes", type = MprisStringArray::class, access = Access.READ, emitChangeSignal = CONST)
interface MprisRootInterface : DBusInterface {
    fun Raise()
    fun Quit()
}

@DBusInterfaceName(MPRIS_PLAYER_INTERFACE)
@DBusProperty(name = "PlaybackStatus", type = String::class, access = Access.READ)
@DBusProperty(name = "LoopStatus", type = String::class, access = Access.READ_WRITE)
@DBusProperty(name = "Rate", type = Double::class, access = Access.READ_WRITE)
@DBusProperty(name = "Shuffle", type = Boolean::class, access = Access.READ_WRITE)
@DBusProperty(name = "Metadata", type = MprisMetadataMap::class, access = Access.READ)
@DBusProperty(name = "Volume", type = Double::class, access = Access.READ_WRITE)
@DBusProperty(name = "Position", type = Long::class, access = Access.READ, emitChangeSignal = FALSE)
@DBusProperty(name = "MinimumRate", type = Double::class, access = Access.READ, emitChangeSignal = CONST)
@DBusProperty(name = "MaximumRate", type = Double::class, access = Access.READ, emitChangeSignal = CONST)
@DBusProperty(name = "CanGoNext", type = Boolean::class, access = Access.READ)
@DBusProperty(name = "CanGoPrevious", type = Boolean::class, access = Access.READ)
@DBusProperty(name = "CanPlay", type = Boolean::class, access = Access.READ)
@DBusProperty(name = "CanPause", type = Boolean::class, access = Access.READ)
@DBusProperty(name = "CanSeek", type = Boolean::class, access = Access.READ)
@DBusProperty(name = "CanControl", type = Boolean::class, access = Access.READ)
interface MprisPlayerInterface : DBusInterface {
    fun Next()
    fun Previous()
    fun Pause()
    fun PlayPause()
    fun Stop()
    fun Play()
    fun Seek(offset: Long)
    fun SetPosition(trackId: DBusPath, position: Long)
    fun OpenUri(uri: String)

    /** org.mpris.MediaPlayer2.Player.Seeked(x position in microseconds). */
    class Seeked(path: String, position: Long) : DBusSignal(path, position)
}

internal val MPRIS_ROOT_PROPERTIES: Map<String, Variant<*>> = linkedMapOf(
    "Identity" to Variant<Any>(APP_DISPLAY_NAME, "s"),
    "DesktopEntry" to Variant<Any>(APP_ID, "s"),
    "CanQuit" to Variant<Any>(false, "b"),
    "CanRaise" to Variant<Any>(true, "b"),
    "HasTrackList" to Variant<Any>(false, "b"),
    "SupportedUriSchemes" to Variant<Any>(emptyArray<String>(), "as"),
    "SupportedMimeTypes" to Variant<Any>(emptyArray<String>(), "as"),
)

/**
 * The exported MPRIS object. dbus-java invokes these methods on D-Bus threads.
 * It must implement the exact org.freedesktop.dbus.interfaces.Properties type: dbus-java
 * intercepts Properties.Get and rejects it unless that interface is present on the object.
 */
internal class MprisObject(private val service: MprisService) :
    MprisRootInterface, MprisPlayerInterface, Properties {

    override fun getObjectPath(): String = MPRIS_OBJECT_PATH

    override fun Raise() = service.raise()
    override fun Quit() = Unit

    override fun Next() = service.next()
    override fun Previous() = service.previous()
    override fun Pause() = service.pause()
    override fun PlayPause() = service.playPause()
    override fun Stop() = service.stop()
    override fun Play() = service.play()
    override fun Seek(offset: Long) = service.seek(offset)
    override fun SetPosition(trackId: DBusPath, position: Long) = service.setPosition(trackId.path, position)
    override fun OpenUri(uri: String) = Unit

    @Suppress("UNCHECKED_CAST")
    override fun <A : Any?> Get(interfaceName: String, propertyName: String): A =
        service.getProperty(interfaceName, propertyName) as A

    override fun <A : Any?> Set(interfaceName: String, propertyName: String, value: A) {
        service.setProperty(interfaceName, propertyName, value)
    }

    override fun GetAll(interfaceName: String): Map<String, Variant<*>> = service.getAll(interfaceName)
}

/**
 * Owns the session-bus connection and the MPRIS state cache. [publish] runs on the Compose/EDT
 * side; property reads happen on D-Bus threads and only touch [state].
 */
internal class MprisService(
    private val player: DesktopPlayer,
    private val onRaise: () -> Unit = {},
) : AutoCloseable {
    private val lock = Any()
    private var connection: DBusConnection? = null
    private var closed = false

    @Volatile
    private var state: MprisState = EMPTY_MPRIS_STATE

    /** Returns false (never throws) when no session bus is reachable or the name is taken. */
    fun start(): Boolean {
        synchronized(lock) {
            if (closed) return false
            if (connection != null) return true
            var candidate: DBusConnection? = null
            return try {
                val opened = DBusConnectionBuilder.forSessionBus().withShared(false).build()
                candidate = opened
                if (closed) {
                    runCatching { opened.close() }
                    return false
                }
                opened.exportObject(MPRIS_OBJECT_PATH, MprisObject(this))
                opened.requestBusName(MPRIS_BUS_NAME)
                connection = opened
                true
            } catch (_: Throwable) {
                candidate?.let { runCatching { it.close() } }
                false
            }
        }
    }

    override fun close() {
        val open: DBusConnection?
        synchronized(lock) {
            closed = true
            open = connection
            connection = null
        }
        if (open != null) runCatching { open.disconnect() }
    }

    /** Called with each observed player snapshot. Emits PropertiesChanged only for real changes. */
    fun publish(next: MprisState) {
        synchronized(lock) {
            val previous = state
            if (previous == next) return
            val changed = next.toProperties().changedFrom(previous.toProperties())
            state = next
            if (changed.isEmpty()) return
            val open = connection ?: return
            runCatching {
                open.sendMessage(
                    Properties.PropertiesChanged(
                        MPRIS_OBJECT_PATH,
                        MPRIS_PLAYER_INTERFACE,
                        changed,
                        emptyList(),
                    ),
                )
            }
        }
    }

    fun getProperty(interfaceName: String, propertyName: String): Variant<*> = when (interfaceName) {
        MPRIS_ROOT_INTERFACE -> MPRIS_ROOT_PROPERTIES[propertyName] ?: throw UnknownProperty(propertyName)
        MPRIS_PLAYER_INTERFACE -> state.toDbusProperties()[propertyName] ?: throw UnknownProperty(propertyName)
        else -> throw UnknownInterface(interfaceName)
    }

    fun getAll(interfaceName: String): Map<String, Variant<*>> = when (interfaceName) {
        MPRIS_ROOT_INTERFACE -> MPRIS_ROOT_PROPERTIES
        MPRIS_PLAYER_INTERFACE -> state.toDbusProperties()
        else -> throw UnknownInterface(interfaceName)
    }

    /** dbus-java unwraps the D-Bus variant argument of Properties.Set before calling this. */
    fun setProperty(interfaceName: String, propertyName: String, raw: Any?) {
        when (interfaceName) {
            MPRIS_ROOT_INTERFACE -> throw if (MPRIS_ROOT_PROPERTIES.containsKey(propertyName)) {
                PropertyReadOnly("$interfaceName.$propertyName is read-only")
            } else {
                UnknownProperty(propertyName)
            }
            MPRIS_PLAYER_INTERFACE -> Unit
            else -> throw UnknownInterface(interfaceName)
        }
        when (propertyName) {
            "LoopStatus" -> {
                val status = raw as? String ?: throw InvalidMethodArgument("LoopStatus must be a string")
                if (modeForLoopStatus(status, PlayMode.Order) == null) {
                    throw InvalidMethodArgument("Unknown LoopStatus: $status")
                }
                later {
                    modeForLoopStatus(status, player.mode)?.let { player.mode = it }
                }
            }
            "Shuffle" -> {
                val enabled = raw as? Boolean ?: throw InvalidMethodArgument("Shuffle must be a boolean")
                later { player.mode = modeForShuffle(enabled, player.mode) }
            }
            "Rate" -> {
                val rate = (raw as? Number)?.toDouble() ?: throw InvalidMethodArgument("Rate must be a number")
                val speed = mprisRateToSpeed(rate) ?: throw InvalidMethodArgument("Rate must be finite")
                later { player.setPlaybackSpeed(speed) }
            }
            "Volume" -> {
                val volume = (raw as? Number)?.toDouble() ?: throw InvalidMethodArgument("Volume must be a number")
                val level = mprisVolumeToPlayer(volume) ?: throw InvalidMethodArgument("Volume must be finite")
                later { player.setVolume(level) }
            }
            else -> {
                if (state.toDbusProperties().containsKey(propertyName)) {
                    throw PropertyReadOnly("$MPRIS_PLAYER_INTERFACE.$propertyName is read-only")
                }
                throw UnknownProperty(propertyName)
            }
        }
    }

    fun next() = later { player.next() }
    fun previous() = later { player.previous() }
    fun pause() = later { player.pause() }
    fun play() = later { player.play() }
    fun playPause() = later { player.toggle() }

    /** DesktopPlayer has no stop/cancel API, so Stop pauses; paused audio reports Paused. */
    fun stop() = later { player.pause() }

    /** MPRIS Raise: restore and focus the main window on the Swing EDT. */
    fun raise() = later(onRaise)

    fun seek(offsetUs: Long) {
        if (offsetUs == 0L) return
        val snapshot = state
        if (!snapshot.toProperties().canSeek) return
        val target = seekTargetMicros(
            positionMicros(snapshot.positionMs),
            offsetUs,
            durationMicros(snapshot.durationMs),
        )
        later {
            player.seek(microsToMillis(target))
            sendSeeked(target)
        }
    }

    fun setPosition(trackId: String, positionUs: Long) {
        val snapshot = state
        if (trackId != trackObjectPath(snapshot.track)) return
        if (!snapshot.toProperties().canSeek) return
        val target = setPositionTargetMicros(positionUs, durationMicros(snapshot.durationMs)) ?: return
        later {
            player.seek(microsToMillis(target))
            sendSeeked(target)
        }
    }

    private fun sendSeeked(positionUs: Long) {
        val open = connection ?: return
        runCatching {
            open.sendMessage(MprisPlayerInterface.Seeked(MPRIS_OBJECT_PATH, positionUs))
        }
    }

    /** Player state is Compose state: every mutation is marshalled onto the Swing EDT. */
    private fun later(action: () -> Unit) {
        SwingUtilities.invokeLater { action() }
    }
}
