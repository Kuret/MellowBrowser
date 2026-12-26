package app.mellowbrowser.android

import android.content.*
import android.os.Bundle
import android.os.SystemClock
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.WindowManager
import androidx.activity.*
import androidx.activity.compose.*
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts.RequestMultiplePermissions
import androidx.activity.result.contract.ActivityResultContracts.StartIntentSenderForResult
import org.mozilla.geckoview.GeckoRuntime
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.*
import app.mellowbrowser.core.Address
import org.mozilla.geckoview.GeckoSession

class MainActivity : ComponentActivity() {
    internal val model by viewModels<BrowserModel>()
    internal val picker = DocumentPicker(this)
    internal var edgeTouches: EdgeTouches? = null
    private var touchDown: Long? = null
    internal val siteAccess = registerForActivityResult(RequestMultiplePermissions()) { result ->
        model.pool.permissions.androidResult(result)
    }
    private val unlock = UnlockPrompt(this) { model.locks }
    private val credentials = registerForActivityResult(StartIntentSenderForResult()) { result ->
        model.passkeys.finish(result.resultCode, result.data)
    }
    private val geckoActivity = GeckoRuntime.ActivityDelegate { pending ->
        model.passkeys.start { credentials.launch(IntentSenderRequest.Builder(pending).build()) }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        enableEdgeToEdge(statusBarStyle = SystemBarStyle.dark(0), navigationBarStyle = SystemBarStyle.dark(0))
        if (savedInstanceState == null && intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY == 0) {
            receive(intent)
        }
        if (intent.action != Intent.ACTION_MAIN) setIntent(Intent(this, MainActivity::class.java).setAction(Intent.ACTION_MAIN))
        setContent {
            val ticket = model.locks.pending
            LaunchedEffect(ticket) { if (ticket != null) unlock.show(ticket) }
            val space = model.sidebar.space
            val prefs = model.prefs
            val appearance = remember(space, prefs.tints, prefs.mod) { Appearance(prefs.colors(space), prefs.mod) }
            MellowTheme(appearance) {
                val login = model.sync.signingIn != null
                val secure = !model.ready || login || model.privateMode || model.locks.secure
                val fullscreen = model.pool.active?.fullscreen == true && !login && !model.shielded
                val view = LocalView.current
                DisposableEffect(secure, fullscreen) {
                    val systemBars = WindowInsetsCompat.Type.systemBars()
                    val controller = WindowCompat.getInsetsController(window, view)
                    if (secure) window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
                    else window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
                    if (fullscreen) {
                        controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                        controller.hide(systemBars)
                    }
                    onDispose {
                        if (fullscreen) controller.show(systemBars)
                    }
                }
                when {
                    model.shielded -> LockScreen(model)
                    model.privateMode -> PrivateWindow { BrowserWindow(model) }
                    else -> BrowserWindow(model)
                }
            }
        }
    }

    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> touchDown = event.downTime
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> touchDown = null
        }
        edgeTouches?.observe(window.decorView, event)
        return super.dispatchTouchEvent(event)
    }

    override fun onPause() {
        // An app switch can interrupt a press without delivering CANCEL. Don't let a
        // late UP finish it after resume or count this cancellation as a system Back.
        touchDown?.let { down ->
            touchDown = null
            val cancel = MotionEvent.obtain(down, SystemClock.uptimeMillis(), MotionEvent.ACTION_CANCEL, 0f, 0f, 0)
            try { super.dispatchTouchEvent(cancel) } finally { cancel.recycle() }
        }
        edgeTouches?.clear()
        super.onPause()
    }

    override fun onStart() {
        super.onStart()
        (application as MellowBrowser).runtime.activityDelegate = geckoActivity
        model.foreground(true)
    }

    override fun onStop() {
        val runtime = (application as MellowBrowser).runtime
        if (runtime.activityDelegate === geckoActivity) runtime.activityDelegate = null
        model.foreground(false)
        unlock.cancel()
        super.onStop()
    }

    private fun receive(intent: Intent) {
        // A task created by an older release can still carry its original VIEW or SEND.
        when (intent.action) {
            Intent.ACTION_MAIN -> LinkActivity.take(intent)?.let(model::receive)
            WebAlerts.OPEN, OPEN_DOWNLOADS, OPEN_PLAYER, RECOVER -> model.receive(intent)
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        receive(intent)
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        model.pool.memoryPressure(level == ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN)
    }

    override fun onKeyShortcut(keyCode: Int, event: KeyEvent): Boolean {
        if (!event.isCtrlPressed || !model.ready || model.shielded || model.recovering || model.sync.signingIn != null ||
            model.addons.popup != null || model.glances.current != null || model.panel != null) return super.onKeyShortcut(keyCode, event)
        val command = event.controlKey()?.let(model.prefs.controls::command)
            ?: return super.onKeyShortcut(keyCode, event)
        if (event.repeatCount == 0) model.shortcut(command)
        return true
    }
}

@Composable
private fun BrowserWindow(model: BrowserModel) {
    model.startupIssue?.let { issue ->
        StartupRecovery(issue, model.sync.snapshots, model::retryOpen)
        return
    }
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
        if (model.privateMode && !full) PrivateBar(model)
        if (model.ready && model.storageError) Note("Couldn’t save changes on this device. Check available storage.", Danger)
        when {
            !model.ready -> {
                Box(Modifier.fillMaxSize(), Alignment.Center) { MellowMark(104.dp) }
            }
            login != null -> BrowserViewport {
                SafeOverlay { Column { SecondaryPage("accounts.firefox.com", login.session, model.sync::cancelLogin) } }
            }
            else -> BrowserViewport {
                Box(Modifier.fillMaxSize()) {
                    val obscured = finder != null || model.glances.current != null || popup != null
                    Box(Modifier.fillMaxSize().then(if (obscured) Modifier.semantics { hideFromAccessibility() } else Modifier)) {
                        BrowserCanvas(model, tab, full)
                    }
                    val undo = model.undo
                    if (undo != null && finder == null && model.panel == null) {
                        val timeout = LocalAccessibilityManager.current?.calculateRecommendedTimeoutMillis(
                            6_000L, containsText = true, containsControls = true,
                        ) ?: 6_000L
                        LaunchedEffect(undo, timeout) {
                            kotlinx.coroutines.delay(timeout)
                            if (model.undo === undo) model.undo = null
                        }
                        Snackbar(Modifier.align(Alignment.BottomCenter).padding(horizontal = 16.dp, vertical = 68.dp)
                            .widthIn(max = 430.dp).semantics { liveRegion = LiveRegionMode.Polite },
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
                        val remote = remember(devices, model.prefs.syncTabs, model.sync.connected, model.restricted) {
                            if (!model.restricted && model.prefs.syncTabs && model.sync.connected) devices.flatMap { device ->
                                device.tabs.map { app.mellowbrowser.core.RemotePage(device.device, it) }
                            } else emptyList()
                        }
                        SafeOverlay { FloatingFinder(finder.value, model.combinedLibrary.copy(preferences = model.spacePrefs), { model.finder = null }, model::submit,
                            pick = { match ->
                                when {
                                    match.tabId != null -> model.select(requireNotNull(match.tabId))
                                    match.remoteDevice != null -> {
                                        model.dismiss()
                                        model.panel = Panel.PickSpace(match.page.url)
                                    }
                                    else -> model.submit(match.page.url)
                                }
                            }, remote = remote, privateMode = model.privateMode, scan = { model.finder = null; model.panel = Panel.Scan() }) }
                    }
                    model.glances.current?.let { preview -> key(preview) { SafeOverlay { GlanceCard(model, preview) } } }
                    if (popup != null) key(popup) { ExtensionPopup(model, popup) }
                }
                val panel = model.panelEntry
                val prompt = model.pool.prompts.current
                val permission = model.addons.prompt
                when {
                    popup != null -> Unit
                    // Keep the preview in place while saving a file or opening a saved PDF.
                    model.glances.current != null -> when (panel?.panel) {
                        Panel.Downloads, is Panel.Document -> BrowserPanelWindow(model, panel)
                        else -> key(model.file) { DownloadSheet(model) }
                    }
                    permission != null -> key(permission) { PermissionSheet(permission) }
                    panel != null -> BrowserPanelWindow(model, panel)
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
internal fun WebSurface(session: GeckoSession, tab: LiveTab? = null, autofill: Boolean = true, pull: PagePull? = null) {
    val activity = LocalActivity.current
    AndroidView(
        modifier = Modifier.fillMaxSize(),
        factory = { context -> PageView(context).apply {
            setActivityContextDelegate { activity?.takeUnless { it.isFinishing || it.isDestroyed } }
        } },
        update = { it.bind(session, tab, autofill, pull) },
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
internal fun ErrorPage(tab: LiveTab, retry: () -> Unit) {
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
