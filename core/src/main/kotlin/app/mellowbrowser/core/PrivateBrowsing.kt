package app.mellowbrowser.core

/** Only presentation and explicit search choices cross the boundary. */
fun Preferences.privateSession(): Profile {
    val state = Sidebar.fresh()
    return Profile(
        sidebar = state.editSpace(state.current, "Private", "🔒", null),
        preferences = Preferences(
            rightSide = rightSide,
            controls = controls,
            reduceMotion = reduceMotion,
            readerSize = readerSize,
            wideSidebar = wideSidebar,
            hideBottomToolbar = hideBottomToolbar,
            railWidth = railWidth,
            separateEssentials = separateEssentials,
            mod = mod,
            glance = glance.copy(crossSite = false, action = GlanceAction.TAB),
            toolbar = toolbar - setOf(BarAction.BOOKMARK, BarAction.CLOSED, BarAction.EXTENSIONS),
            extensionShortcuts = emptyList(),
            search = search,
            engineKey = engineKey,
            customEngines = customEngines,
            askForSpace = false,
            stripParameters = stripParameters,
            autofill = false,
            rememberHistory = false,
            syncMode = SyncMode.PAUSED,
            backgroundSync = false,
        ),
    )
}
