package app.mellowbrowser.android

import android.content.*
import android.os.Bundle
import android.view.KeyEvent
import android.view.WindowManager
import androidx.activity.*
import androidx.activity.compose.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.*
import app.mellowbrowser.core.Address
import org.mozilla.geckoview.GeckoSession

class MainActivity : ComponentActivity() {
    internal val model by viewModels<BrowserModel>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(statusBarStyle = SystemBarStyle.dark(0), navigationBarStyle = SystemBarStyle.dark(0))
        if (savedInstanceState == null && intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY == 0) {
            model.receive(intent)
        }
        setContent {
            val space = model.sidebar.space
            val prefs = model.prefs
            val appearance = remember(space, prefs.tints, prefs.mod) { Appearance(prefs.colors(space), prefs.mod) }
            MellowTheme(appearance) {
                val login = model.sync.signingIn != null
                val fullscreen = model.pool.active?.fullscreen == true && !login
                val view = LocalView.current
                DisposableEffect(login, fullscreen) {
                    val systemBars = WindowInsetsCompat.Type.systemBars()
                    val controller = WindowCompat.getInsetsController(window, view)
                    if (login) window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
                    if (fullscreen) {
                        controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                        controller.hide(systemBars)
                    }
                    onDispose {
                        if (login) window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
                        if (fullscreen) controller.show(systemBars)
                    }
                }
                BrowserWindow(model)
            }
        }
    }

    override fun onStart() { super.onStart(); model.foreground(true) }
    override fun onStop() { model.foreground(false); super.onStop() }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        model.receive(intent)
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        model.pool.memoryPressure(level == ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN)
    }

    override fun onKeyShortcut(keyCode: Int, event: KeyEvent): Boolean {
        if (!event.isCtrlPressed || !model.ready || model.recovering || model.sync.signingIn != null ||
            model.addons.popup != null || model.glances.current != null || model.panel != null) return super.onKeyShortcut(keyCode, event)
        when (keyCode) {
            KeyEvent.KEYCODE_T -> if (event.isShiftPressed) model.reopen() else model.showFinder()
            KeyEvent.KEYCODE_F -> model.findInPage()
            KeyEvent.KEYCODE_L -> model.showFinder(edit = true)
            KeyEvent.KEYCODE_W -> model.sidebar.active?.let { model.pageClosed(it.id) }
            KeyEvent.KEYCODE_R -> model.pool.active?.refresh(model.pool)
            else -> return super.onKeyShortcut(keyCode, event)
        }
        return true
    }
}

@Composable
private fun BrowserWindow(model: BrowserModel) {
    if (model.recovering) {
        RecoveryPane(model)
        return
    }
    val tab = model.pool.active
    val login = model.sync.signingIn
    val popup = model.addons.popup
    val finder = model.finder
    val full = tab?.fullscreen == true
    LaunchedEffect(model.ready, tab) {
        if (model.ready) {
            val started = model.switchStarted
            withFrameNanos { }
            model.metrics.ready()
            if (tab?.persist == true && started > 0) model.metrics.switched(started)
            model.switchStarted = 0
        }
    }
    BackHandler(enabled = login != null || popup != null || finder != null || model.pageSearch != null || model.drawer || full || tab?.back == true) {
        when {
            login != null -> model.sync.cancelLogin()
            popup != null -> model.addons.closePopup()
            finder != null -> model.finder = null
            model.pageSearch != null -> model.pageSearch = null
            model.drawer -> model.drawer = false
            full -> tab.session.exitFullScreen()
            tab?.back == true -> tab.session.goBack()
        }
    }
    Column(Modifier.fillMaxSize().background(Ink).windowInsetsPadding(WindowInsets.safeDrawing)) {
        if (model.storageError) {
            Note(if (model.ready) "Couldn’t save changes on this device." else "Couldn’t open the encrypted browser profile.", Danger)
        }
        when {
            !model.ready -> if (!model.storageError) {
                Box(Modifier.fillMaxSize(), Alignment.Center) { MellowMark(104.dp) }
            }
            login != null -> SecondaryPage("accounts.firefox.com", login.session, model.sync::cancelLogin)
            popup != null -> SecondaryPage(popup.title, popup.session, model.addons::closePopup)
            else -> {
                Box(Modifier.fillMaxSize()) {
                    BrowserLayout(model, tab, full)
                    val undo = model.undo
                    if (undo != null && finder == null && model.panel == null) {
                        LaunchedEffect(undo) {
                            kotlinx.coroutines.delay(6000)
                            if (model.undo === undo) model.undo = null
                        }
                        Snackbar(Modifier.align(Alignment.BottomCenter).padding(horizontal = 16.dp, vertical = 68.dp)
                            .widthIn(max = 430.dp),
                            action = {
                                TextButton(onClick = {
                                    if (model.undo === undo) {
                                        model.undo = null
                                        undo.action()
                                    }
                                }) { Text("Undo", color = Peach) }
                            }, containerColor = Paper, contentColor = Bright) { Text(undo.label) }
                    }
                    if (finder != null) key(finder) {
                        val devices = model.library.snapshot.devices
                        val remote = remember(devices, model.prefs.syncTabs, model.sync.connected) {
                            if (model.prefs.syncTabs && model.sync.connected) devices.flatMap { device ->
                                device.tabs.map { app.mellowbrowser.core.RemotePage(device.device, it) }
                            } else emptyList()
                        }
                        FloatingFinder(finder.value, model.combinedLibrary, { model.finder = null }, model::submit,
                            pick = { match ->
                                when {
                                    match.tabId != null -> model.select(requireNotNull(match.tabId))
                                    match.remoteDevice != null -> {
                                        model.dismiss()
                                        model.panel = Panel.PickSpace(match.page.url)
                                    }
                                    else -> model.submit(match.page.url)
                                }
                            }, remote = remote, scan = { model.finder = null; model.panel = Panel.Scan() })
                    }
                    model.glances.current?.let { preview -> key(preview) { GlanceCard(model, preview) } }
                }
                val panel = model.panel
                val prompt = model.pool.prompts.current
                val permission = model.addons.prompt
                when {
                    model.glances.current != null -> Unit
                    permission != null -> key(permission) { PermissionSheet(permission) }
                    panel != null -> key(panel) { BrowserSheets(model, panel) }
                    model.links.pending != null -> AppLinkSheet(model.links, model.links.pending!!)
                    model.file != null -> key(model.file) { DownloadSheet(model) }
                    prompt != null && finder == null -> key(prompt) { PromptSheet(model, prompt) }
                    finder == null -> SitePermissionDialog(model.pool.permissions)
                }
            }
        }
    }
}

@Composable
private fun BrowserLayout(model: BrowserModel, tab: LiveTab?, full: Boolean) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val width = model.prefs.railWidth.coerceIn(220, 320).dp.coerceAtMost(maxWidth * .92f)
        val wide = maxWidth >= 700.dp && maxHeight >= 390.dp && !full
        val docked = wide && !model.compactRail
        val right = model.prefs.rightSide
        fun toggle() {
            if (wide) {
                model.compactRail = !model.compactRail
                model.drawer = false
            } else model.drawer = !model.drawer
        }
        LaunchedEffect(wide) { if (wide) model.drawer = false }
        val drawer = !wide && !full && model.drawer
        val motion = remember(right, wide, full) { SidebarMotion() }
        val visible = motion.openFraction(drawer, model.prefs.reduceMotion)
        val widthPx = with(LocalDensity.current) { width.toPx() }
        Row(Modifier.fillMaxSize()) {
            if (docked && !right) SidebarView(model, Modifier.width(width), ::toggle)
            Column(Modifier.weight(1f).fillMaxHeight().then(
                if (!wide && !full) Modifier.sidebarEdge(motion, model, false, widthPx) else Modifier,
            )) {
                Box(Modifier.weight(1f).fillMaxWidth()) {
                    when {
                        tab == null -> Welcome(model.sync.connected, { model.showFinder() }, { model.panel = Panel.Sync })
                        tab.failed -> ErrorPage(tab) { model.pool.retry(tab) }
                        else -> WebSurface(tab.session, tab, model.prefs.autofill)
                    }
                    if (tab != null && tab.progress < 100) {
                        LinearProgressIndicator({ tab.progress / 100f }, Modifier.fillMaxWidth().height(2.dp))
                    }
                }
                val search = model.pageSearch
                if (search != null && search.tab === tab) {
                    FindInPage(search) { model.pageSearch = null }
                } else if (!docked && !full) MobileBar(model, ::toggle)
            }
            if (docked && right) SidebarView(model, Modifier.width(width), ::toggle)
        }
        if (!wide && !full && (drawer || visible > 0f)) {
            Box(Modifier.matchParentSize().background(Color.Black.copy(.50f * visible))
                .clickable(interactionSource = null, indication = null, onClickLabel = "Hide sidebar") { toggle() })
            val align = if (right) Alignment.CenterEnd else Alignment.CenterStart
            SidebarView(model, Modifier.align(align).width(width)
                .offset { IntOffset(((1f - visible) * widthPx * if (right) 1 else -1).toInt(), 0) }
                .shadow(22.dp).sidebarEdge(motion, model, true, widthPx), ::toggle)
        }
    }
}

@Composable
internal fun WebSurface(session: GeckoSession, tab: LiveTab? = null, autofill: Boolean = true) {
    AndroidView(
        modifier = Modifier.fillMaxSize(),
        factory = ::PageView,
        update = { it.bind(session, tab, autofill) },
        onRelease = PageView::unbind,
    )
}

@Composable
private fun SecondaryPage(title: String, session: GeckoSession, close: () -> Unit) {
    Row(Modifier.fillMaxWidth().height(52.dp).padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically) {
        ActionIcon(Glyph.Close, "Close", onClick = close)
        OneLine(title, Modifier.padding(horizontal = 8.dp), Bright)
    }
    WebSurface(session)
}

@Composable
internal fun Welcome(connected: Boolean, open: () -> Unit, sync: () -> Unit) {
    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF171516), Ink, Ink))),
        Alignment.Center) {
        Column(Modifier.widthIn(max = 470.dp).fillMaxWidth().padding(horizontal = 25.dp)
            .verticalScroll(rememberScrollState()).padding(vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally) {
            MellowMark(118.dp)
            OneLine("Mellow Browser", color = Bright, size = 27.sp, weight = FontWeight.Medium)
            Spacer(Modifier.height(32.dp))
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(15.dp)).background(Tile)
                .border(1.dp, Hairline, RoundedCornerShape(15.dp)).clickable(role = Role.Button, onClick = open)
                .height(58.dp).padding(horizontal = 18.dp), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Symbol(Glyph.Find, Soft, 22.dp)
                OneLine("Search or enter address", color = Muted, size = 16.sp)
            }
            Spacer(Modifier.height(16.dp))
            if (!connected) TextButton(onClick = sync) { Text("Sync with Zen") }
            Spacer(Modifier.height(52.dp))
        }
    }
}

@Composable
private fun ErrorPage(tab: LiveTab, retry: () -> Unit) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(Modifier.padding(28.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Symbol(Glyph.Globe, Muted, 36.dp)
            Spacer(Modifier.height(16.dp))
            OneLine(if (tab.crashed) "This tab stopped responding" else "Couldn’t load this page",
                color = Bright, size = 19.sp)
            Note(Address.host(tab.page.url), Muted)
            TextButton(onClick = retry) { Text("Try again") }
        }
    }
}
