package dev.nocturn.desktop

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.withContext
import org.freedesktop.dbus.DBusPath
import org.freedesktop.dbus.Struct
import org.freedesktop.dbus.Tuple
import org.freedesktop.dbus.TypeRef
import org.freedesktop.dbus.annotations.DBusInterfaceName
import org.freedesktop.dbus.annotations.DBusProperty
import org.freedesktop.dbus.annotations.DBusProperty.Access
import org.freedesktop.dbus.annotations.Position
import org.freedesktop.dbus.annotations.PropertiesEmitsChangedSignal.EmitChangeSignal.CONST
import org.freedesktop.dbus.connections.impl.DBusConnection
import org.freedesktop.dbus.connections.impl.DBusConnectionBuilder
import org.freedesktop.dbus.errors.PropertyReadOnly
import org.freedesktop.dbus.errors.UnknownInterface
import org.freedesktop.dbus.errors.UnknownProperty
import org.freedesktop.dbus.interfaces.DBusInterface
import org.freedesktop.dbus.interfaces.Properties
import org.freedesktop.dbus.messages.DBusSignal
import org.freedesktop.dbus.types.UInt32
import org.freedesktop.dbus.types.Variant
import javax.swing.SwingUtilities

internal const val SNI_BUS_PREFIX = "org.kde.StatusNotifierItem"
internal const val SNI_ITEM_PATH = "/StatusNotifierItem"
internal const val SNI_MENU_PATH = "/MenuBar"
internal const val SNI_INTERFACE = "org.kde.StatusNotifierItem"
internal const val DBUSMENU_INTERFACE = "com.canonical.dbusmenu"

internal data class TrayMenuSnapshot(
    val title: String?,
    val artist: String?,
    val playing: Boolean,
    val loading: Boolean,
    val canSkip: Boolean,
    val hasTrack: Boolean,
    val liked: Boolean,
)

internal data class TrayMenuItem(
    val id: Int,
    val label: String,
    val enabled: Boolean,
    val separator: Boolean = false,
)

internal fun trayMenuItems(snapshot: TrayMenuSnapshot): List<TrayMenuItem> = listOf(
    TrayMenuItem(
        1,
        if (snapshot.hasTrack) "${snapshot.title.orEmpty()} — ${snapshot.artist.orEmpty()}" else "尚未播放",
        enabled = false,
    ),
    TrayMenuItem(2, "", enabled = true, separator = true),
    TrayMenuItem(3, "上一首", enabled = snapshot.canSkip),
    TrayMenuItem(4, if (snapshot.playing) "暂停" else "播放", enabled = !snapshot.loading),
    TrayMenuItem(5, "下一首", enabled = snapshot.canSkip),
    TrayMenuItem(6, if (snapshot.liked) "取消喜欢" else "喜欢", enabled = snapshot.hasTrack),
    TrayMenuItem(7, "", enabled = true, separator = true),
    TrayMenuItem(8, "显示主窗口", enabled = true),
    TrayMenuItem(9, "退出 $APP_DISPLAY_NAME", enabled = true),
)

internal fun trayTitle(snapshot: TrayMenuSnapshot): String =
    snapshot.title?.takeIf { it.isNotBlank() }?.let { "$APP_DISPLAY_NAME · $it" } ?: APP_DISPLAY_NAME

interface TrayStringArray : TypeRef<Array<String>>

internal class TrayMenuLayout(
    @field:Position(0) val id: Int,
    @field:Position(1) val properties: Map<String, Variant<*>>,
    @field:Position(2) val children: List<Variant<*>>,
) : Struct()

internal class TrayMenuLayoutResult<A, B>(
    @field:Position(0) val first: A,
    @field:Position(1) val second: B,
) : Tuple()

internal class TrayMenuGroupEntry(
    @field:Position(0) val id: Int,
    @field:Position(1) val properties: Map<String, Variant<*>>,
) : Struct()

internal class TrayMenuEventEntry(
    @field:Position(0) val id: Int,
    @field:Position(1) val eventId: String,
    @field:Position(2) val data: Variant<*>,
    @field:Position(3) val timestamp: UInt32,
) : Struct()

@DBusInterfaceName(SNI_INTERFACE)
@DBusProperty(name = "Category", type = String::class, access = Access.READ, emitChangeSignal = CONST)
@DBusProperty(name = "Id", type = String::class, access = Access.READ, emitChangeSignal = CONST)
@DBusProperty(name = "Title", type = String::class, access = Access.READ)
@DBusProperty(name = "Status", type = String::class, access = Access.READ, emitChangeSignal = CONST)
@DBusProperty(name = "WindowId", type = Int::class, access = Access.READ, emitChangeSignal = CONST)
@DBusProperty(name = "IconName", type = String::class, access = Access.READ, emitChangeSignal = CONST)
@DBusProperty(name = "IconPixmap", type = IconPixmapArray::class, access = Access.READ, emitChangeSignal = CONST)
@DBusProperty(name = "ItemIsMenu", type = Boolean::class, access = Access.READ, emitChangeSignal = CONST)
@DBusProperty(name = "Menu", type = DBusPath::class, access = Access.READ, emitChangeSignal = CONST)
internal interface SniInterface : DBusInterface {
    fun Activate(x: Int, y: Int)
    fun SecondaryActivate(x: Int, y: Int)
    fun ContextMenu(x: Int, y: Int)
    fun Scroll(delta: Int, orientation: String)

    class NewTitle(path: String) : DBusSignal(path)
}

internal interface IconPixmapArray : TypeRef<Array<SnIconPixmap>>

@DBusInterfaceName(DBUSMENU_INTERFACE)
@DBusProperty(name = "Version", type = UInt32::class, access = Access.READ, emitChangeSignal = CONST)
@DBusProperty(name = "TextDirection", type = String::class, access = Access.READ, emitChangeSignal = CONST)
@DBusProperty(name = "Status", type = String::class, access = Access.READ, emitChangeSignal = CONST)
@DBusProperty(name = "IconThemePath", type = TrayStringArray::class, access = Access.READ, emitChangeSignal = CONST)
internal interface TrayMenuInterface : DBusInterface {
    fun GetLayout(
        parentId: Int,
        recursionDepth: Int,
        propertyNames: Array<String>,
    ): TrayMenuLayoutResult<UInt32, TrayMenuLayout>
    fun GetGroupProperties(ids: IntArray, propertyNames: Array<String>): List<TrayMenuGroupEntry>
    fun GetProperty(id: Int, name: String): Variant<*>
    fun Event(id: Int, eventId: String, data: Variant<*>, timestamp: UInt32)
    fun EventGroup(events: List<TrayMenuEventEntry>): IntArray
    fun AboutToShow(id: Int): Boolean

    class LayoutUpdated(path: String, revision: UInt32, parent: Int) : DBusSignal(path, revision, parent)
}

@DBusInterfaceName("org.kde.StatusNotifierWatcher")
internal interface StatusNotifierWatcher : DBusInterface {
    fun RegisterStatusNotifierItem(service: String)
}

@DBusInterfaceName("org.freedesktop.StatusNotifierWatcher")
internal interface LegacyStatusNotifierWatcher : DBusInterface {
    fun RegisterStatusNotifierItem(service: String)
}

internal class SniObject(private val service: LinuxTrayService) : SniInterface, Properties {
    override fun getObjectPath(): String = SNI_ITEM_PATH

    override fun Activate(x: Int, y: Int) = service.activate()
    override fun SecondaryActivate(x: Int, y: Int) = service.activate()
    override fun ContextMenu(x: Int, y: Int) = Unit
    override fun Scroll(delta: Int, orientation: String) = service.scroll(delta)

    @Suppress("UNCHECKED_CAST")
    override fun <A : Any?> Get(interfaceName: String, propertyName: String): A =
        service.getProperty(interfaceName, propertyName) as A

    override fun <A : Any?> Set(interfaceName: String, propertyName: String, value: A) =
        service.setProperty(interfaceName, propertyName)

    override fun GetAll(interfaceName: String): Map<String, Variant<*>> = service.getAll(interfaceName)
}

internal class TrayMenuObject(private val service: LinuxTrayService) : TrayMenuInterface, Properties {
    override fun getObjectPath(): String = SNI_MENU_PATH

    override fun GetLayout(
        parentId: Int,
        recursionDepth: Int,
        propertyNames: Array<String>,
    ): TrayMenuLayoutResult<UInt32, TrayMenuLayout> =
        service.getLayout(parentId, recursionDepth, propertyNames)

    override fun GetGroupProperties(ids: IntArray, propertyNames: Array<String>): List<TrayMenuGroupEntry> =
        service.getGroupProperties(ids, propertyNames)

    override fun GetProperty(id: Int, name: String): Variant<*> = service.getMenuProperty(id, name)
    override fun Event(id: Int, eventId: String, data: Variant<*>, timestamp: UInt32) = service.event(id, eventId)

    override fun EventGroup(events: List<TrayMenuEventEntry>): IntArray {
        events.forEach { if (it.eventId == "clicked") service.event(it.id, it.eventId) }
        return intArrayOf()
    }

    override fun AboutToShow(id: Int): Boolean = false

    @Suppress("UNCHECKED_CAST")
    override fun <A : Any?> Get(interfaceName: String, propertyName: String): A =
        service.getProperty(interfaceName, propertyName) as A

    override fun <A : Any?> Set(interfaceName: String, propertyName: String, value: A) =
        service.setProperty(interfaceName, propertyName)

    override fun GetAll(interfaceName: String): Map<String, Variant<*>> = service.getAll(interfaceName)
}

/**
 * Native StatusNotifierItem + DBusMenu tray for KDE Plasma/GNOME AppIndicator hosts.
 * D-Bus keeps clicks and menus working on Wayland and avoids the AWT/XEmbed tray.
 */
internal class LinuxTrayService(
    private val onShowWindow: () -> Unit,
    private val onQuit: () -> Unit,
    private val onPrevious: () -> Unit,
    private val onNext: () -> Unit,
    private val onToggle: () -> Unit,
    private val onLike: () -> Unit,
) : AutoCloseable {
    private val lock = Any()
    private var connection: DBusConnection? = null
    private var closed = false

    @Volatile
    private var snapshot = TrayMenuSnapshot(null, null, false, false, false, false, false)

    @Volatile
    private var items: List<TrayMenuItem> = trayMenuItems(snapshot)
    private var revision = 1L

    fun start(): Boolean {
        synchronized(lock) {
            if (closed) return false
            if (connection != null) return true
            var candidate: DBusConnection? = null
            return try {
                val opened = DBusConnectionBuilder.forSessionBus().withShared(false).build()
                candidate = opened
                val busName = "$SNI_BUS_PREFIX-${ProcessHandle.current().pid()}-1"
                opened.exportObject(SNI_ITEM_PATH, SniObject(this))
                opened.exportObject(SNI_MENU_PATH, TrayMenuObject(this))
                opened.requestBusName(busName)
                if (closed) {
                    runCatching { opened.close() }
                    return false
                }
                connection = opened
                registerWatcher(opened, busName)
                true
            } catch (_: Throwable) {
                candidate?.let { runCatching { it.close() } }
                false
            }
        }
    }

    private fun registerWatcher(opened: DBusConnection, busName: String) {
        runCatching {
            opened.getRemoteObject(
                "org.kde.StatusNotifierWatcher", "/StatusNotifierWatcher", StatusNotifierWatcher::class.java,
            ).RegisterStatusNotifierItem(busName)
            return
        }
        runCatching {
            opened.getRemoteObject(
                "org.freedesktop.StatusNotifierWatcher", "/StatusNotifierWatcher",
                LegacyStatusNotifierWatcher::class.java,
            ).RegisterStatusNotifierItem(busName)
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

    fun publish(next: TrayMenuSnapshot) {
        if (snapshot == next) return
        val previousTitle = trayTitle(snapshot)
        val changedItems = trayMenuItems(next)
        synchronized(lock) {
            snapshot = next
            items = changedItems
            revision += 1
            val open = connection ?: return
            runCatching { open.sendMessage(SniInterface.NewTitle(SNI_ITEM_PATH)) }
            if (previousTitle != trayTitle(next) || changedItems.isNotEmpty()) {
                runCatching {
                    open.sendMessage(TrayMenuInterface.LayoutUpdated(SNI_MENU_PATH, UInt32(revision), 0))
                }
            }
        }
    }

    fun activate() = later(onShowWindow)
    fun scroll(delta: Int) = Unit

    private fun dispatch(id: Int) {
        when (id) {
            3 -> later(onPrevious)
            4 -> later(onToggle)
            5 -> later(onNext)
            6 -> later(onLike)
            8 -> later(onShowWindow)
            9 -> later(onQuit)
        }
    }

    fun event(id: Int, eventId: String) {
        if (eventId == "clicked") dispatch(id)
    }

    fun getLayout(
        parentId: Int,
        recursionDepth: Int,
        propertyNames: Array<String>,
    ): TrayMenuLayoutResult<UInt32, TrayMenuLayout> {
        val layout = layoutFor(parentId, recursionDepth, propertyNames)
        return TrayMenuLayoutResult(UInt32(revision), layout)
    }

    private fun layoutFor(id: Int, depth: Int, propertyNames: Array<String>): TrayMenuLayout {
        val filter = propertyNames.toSet()
        fun pick(properties: Map<String, Variant<*>>) =
            if (filter.isEmpty()) properties else properties.filterKeys { it in filter }
        if (id == 0) {
            val children = if (depth == 0) emptyList() else items.map { item ->
                Variant<Any>(layoutFor(item.id, 0, propertyNames), "(ia{sv}av)")
            }
            return TrayMenuLayout(0, pick(mapOf("children-display" to Variant<Any>("submenu", "s"))), children)
        }
        val item = items.firstOrNull { it.id == id } ?: return TrayMenuLayout(id, emptyMap(), emptyList())
        return TrayMenuLayout(id, pick(itemProperties(item)), emptyList())
    }

    private fun itemProperties(item: TrayMenuItem): Map<String, Variant<*>> {
        if (item.separator) {
            return linkedMapOf(
                "type" to Variant<Any>("separator", "s"),
                "visible" to Variant<Any>(true, "b"),
            )
        }
        return linkedMapOf(
            "label" to Variant<Any>(item.label, "s"),
            "enabled" to Variant<Any>(item.enabled, "b"),
            "visible" to Variant<Any>(true, "b"),
            "type" to Variant<Any>("standard", "s"),
        )
    }

    fun getGroupProperties(ids: IntArray, propertyNames: Array<String>): List<TrayMenuGroupEntry> {
        val filter = propertyNames.toSet()
        fun pick(properties: Map<String, Variant<*>>) =
            if (filter.isEmpty()) properties else properties.filterKeys { it in filter }
        val requested = if (ids.isEmpty()) items.map { it.id } else ids.toList()
        return requested.mapNotNull { id ->
            if (id == 0) {
                TrayMenuGroupEntry(0, pick(mapOf("children-display" to Variant<Any>("submenu", "s"))))
            } else {
                items.firstOrNull { it.id == id }?.let { TrayMenuGroupEntry(id, pick(itemProperties(it))) }
            }
        }
    }

    fun getMenuProperty(id: Int, name: String): Variant<*> {
        val properties = if (id == 0) {
            mapOf("children-display" to Variant<Any>("submenu", "s"))
        } else {
            items.firstOrNull { it.id == id }?.let(::itemProperties) ?: emptyMap()
        }
        return properties[name] ?: throw UnknownProperty(name)
    }

    fun getProperty(interfaceName: String, propertyName: String): Variant<*> = when (interfaceName) {
        SNI_INTERFACE -> sniProperties()[propertyName] ?: throw UnknownProperty(propertyName)
        DBUSMENU_INTERFACE -> menuProperties()[propertyName] ?: throw UnknownProperty(propertyName)
        else -> throw UnknownInterface(interfaceName)
    }

    fun getAll(interfaceName: String): Map<String, Variant<*>> = when (interfaceName) {
        SNI_INTERFACE -> sniProperties()
        DBUSMENU_INTERFACE -> menuProperties()
        else -> throw UnknownInterface(interfaceName)
    }

    fun setProperty(interfaceName: String, propertyName: String) {
        when (interfaceName) {
            SNI_INTERFACE, DBUSMENU_INTERFACE -> throw PropertyReadOnly("$interfaceName.$propertyName is read-only")
            else -> throw UnknownInterface(interfaceName)
        }
    }

    private fun sniProperties(): Map<String, Variant<*>> {
        val current = snapshot
        return linkedMapOf(
            "Category" to Variant<Any>("ApplicationStatus", "s"),
            "Id" to Variant<Any>(APP_ID, "s"),
            "Title" to Variant<Any>(trayTitle(current), "s"),
            "Status" to Variant<Any>("Active", "s"),
            "WindowId" to Variant<Any>(0, "i"),
            "IconName" to Variant<Any>("nocturn", "s"),
            "IconPixmap" to Variant<Any>(AppIconResources.trayPixmaps(), "a(iiay)"),
            "ItemIsMenu" to Variant<Any>(false, "b"),
            "Menu" to Variant<Any>(DBusPath(SNI_MENU_PATH), "o"),
        )
    }

    private fun menuProperties(): Map<String, Variant<*>> = linkedMapOf(
        "Version" to Variant<Any>(UInt32(3), "u"),
        "TextDirection" to Variant<Any>("ltr", "s"),
        "Status" to Variant<Any>("normal", "s"),
        "IconThemePath" to Variant<Any>(emptyArray<String>(), "as"),
    )

    private fun later(action: () -> Unit) = SwingUtilities.invokeLater(action)
}

@Composable
internal fun LinuxTrayBridge(ui: DesktopState, onShowWindow: () -> Unit, onQuit: () -> Unit) {
    val player = ui.player
    val service = remember(player) {
        LinuxTrayService(
            onShowWindow = onShowWindow,
            onQuit = onQuit,
            onPrevious = player::previous,
            onNext = player::next,
            onToggle = player::toggle,
            onLike = { player.current?.let(ui::like) },
        )
    }
    DisposableEffect(service) {
        onDispose { service.close() }
    }
    LaunchedEffect(service) {
        val started = withContext(Dispatchers.IO) { service.start() }
        if (!started) return@LaunchedEffect
        snapshotFlow {
            val current = player.current
            TrayMenuSnapshot(
                title = current?.title,
                artist = current?.artist,
                playing = player.playing,
                loading = player.loading,
                canSkip = player.queue.size > 1,
                hasTrack = current != null,
                liked = current != null && ui.liked(current),
            )
        }.distinctUntilChanged().collect { service.publish(it) }
    }
}
