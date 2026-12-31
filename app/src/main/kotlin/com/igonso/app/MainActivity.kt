package com.igonso.app

import android.Manifest
import android.app.Application
import android.app.KeyguardManager
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color as AndroidColor
import android.hardware.biometrics.BiometricManager
import android.hardware.biometrics.BiometricPrompt
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.CancellationSignal
import android.os.SystemClock
import android.view.KeyEvent
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.igonso.app.data.QuickSearchBookmark
import com.igonso.app.data.store.IgonsoStoreJson
import com.igonso.app.ui.components.BorderlessFeatheredBottomBar
import com.igonso.app.ui.components.MainAppTab
import com.igonso.app.ui.screens.AccountLoginScreen
import com.igonso.app.ui.screens.BookmarksScreen
import com.igonso.app.ui.screens.BrowseScreen
import com.igonso.app.ui.screens.CommunityToplistScreen
import com.igonso.app.ui.screens.ContentFilterScreen
import com.igonso.app.ui.screens.DetailScreen
import com.igonso.app.ui.screens.DevTestConsoleScreen
import com.igonso.app.ui.screens.DownloadsScreen
import com.igonso.app.ui.screens.FavoritesScreen
import com.igonso.app.ui.screens.GalleryListScreen
import com.igonso.app.ui.screens.GalleryListSessionRegistry
import com.igonso.app.ui.screens.HistoryScreen
import com.igonso.app.ui.screens.ImageLookupRequestPayload
import com.igonso.app.ui.screens.NetworkLabScreen
import com.igonso.app.ui.screens.ReaderScreen
import com.igonso.app.ui.screens.SearchScreen
import com.igonso.app.ui.screens.SettingsScreen
import com.igonso.app.ui.screens.UserCenterScreen
import com.igonso.app.ui.screens.WebLoginScreen
import com.igonso.app.ui.screens.prepareLookupImageBytes
import com.igonso.app.ui.theme.IgonsoTheme
import com.igonso.app.ui.theme.OledColors
import com.igonso.app.ui.viewmodel.IgonsoController
import com.igonso.eh.model.EhCategory
import com.igonso.eh.model.SearchTab
import kotlin.math.abs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer

/** Allows screens launching system photo/document pickers to suppress the 2.5s auto-lock once. */
val LocalSuppressAutoLock = staticCompositionLocalOf<() -> Unit> { {} }

/** Checks whether the device has a lockscreen PIN/pattern/biometric configured. */
val LocalCanUseDeviceAuth = staticCompositionLocalOf<() -> Boolean> { { false } }

/** Requests POST_NOTIFICATIONS on Android 13+ (once) when starting offline downloads so live progress displays. */
val LocalRequestNotificationPermission = staticCompositionLocalOf<() -> Unit> { {} }

sealed interface IgonsoRoute {
    data object MainTabs : IgonsoRoute
    data class Search(
        val initialKeyword: String? = null,
        val categoryNames: List<String>? = null,
        val minRating: Int? = null,
        val minPages: Int? = null,
        val maxPages: Int? = null,
        val showExpunged: Boolean? = null,
        val editingBookmarkId: String? = null,
    ) : IgonsoRoute
    data class GalleryList(
        val title: String,
        val keyword: String = "",
        val categoryNames: List<String> = emptyList(),
        val minRating: Int = 0,
        val minPages: Int = 0,
        val maxPages: Int = 0,
        val showExpunged: Boolean = false,
        val onlyChineseOverride: Boolean? = null,
        val hideAiOverride: Boolean? = null,
        val jump: String? = null,
        val range: Int? = null,
        val resumeCursor: String? = null,
        val imageLookupSessionId: String = "",
    ) : IgonsoRoute
    data class Detail(val gid: Long, val token: String, val coverUrl: String = "") : IgonsoRoute
    data object Reader : IgonsoRoute
    data object Downloads : IgonsoRoute
    data object Bookmarks : IgonsoRoute
    data object History : IgonsoRoute
    data object CommunityToplist : IgonsoRoute
    data object Settings : IgonsoRoute
    data object ContentFilter : IgonsoRoute
    data object NetworkLab : IgonsoRoute
    data object DevConsole : IgonsoRoute
    data object AccountLogin : IgonsoRoute
    data object WebLogin : IgonsoRoute
}

@Serializable
sealed interface SavedRouteDto {
    @Serializable @SerialName("main") data object MainTabs : SavedRouteDto
    @Serializable @SerialName("search") data class Search(
        val initialKeyword: String? = null,
        val categoryNames: List<String>? = null,
        val minRating: Int? = null,
        val minPages: Int? = null,
        val maxPages: Int? = null,
        val showExpunged: Boolean? = null,
        val editingBookmarkId: String? = null,
    ) : SavedRouteDto
    @Serializable @SerialName("gallery_list") data class GalleryList(
        val title: String,
        val keyword: String = "",
        val categoryNames: List<String> = emptyList(),
        val minRating: Int = 0,
        val minPages: Int = 0,
        val maxPages: Int = 0,
        val showExpunged: Boolean = false,
        val onlyChineseOverride: Boolean? = null,
        val hideAiOverride: Boolean? = null,
        val jump: String? = null,
        val range: Int? = null,
        val resumeCursor: String? = null,
    ) : SavedRouteDto
    @Serializable @SerialName("detail") data class Detail(val gid: Long, val token: String, val coverUrl: String = "") : SavedRouteDto
    @Serializable @SerialName("reader") data object Reader : SavedRouteDto
    @Serializable @SerialName("downloads") data object Downloads : SavedRouteDto
    @Serializable @SerialName("bookmarks") data object Bookmarks : SavedRouteDto
    @Serializable @SerialName("history") data object History : SavedRouteDto
    @Serializable @SerialName("community_toplist") data object CommunityToplist : SavedRouteDto
    @Serializable @SerialName("settings") data object Settings : SavedRouteDto
    @Serializable @SerialName("content_filter") data object ContentFilter : SavedRouteDto
    @Serializable @SerialName("lab") data object NetworkLab : SavedRouteDto
    @Serializable @SerialName("dev") data object DevConsole : SavedRouteDto
    @Serializable @SerialName("login") data object AccountLogin : SavedRouteDto
}

internal object IgonsoRouteSerializer {
    private val listSer = ListSerializer(SavedRouteDto.serializer())

    fun encode(routes: List<IgonsoRoute>): String {
        val dtos = buildList {
            routes.forEach { r ->
                when (r) {
                    IgonsoRoute.MainTabs -> add(SavedRouteDto.MainTabs)
                    is IgonsoRoute.Search -> add(
                        SavedRouteDto.Search(
                            initialKeyword = r.initialKeyword,
                            categoryNames = r.categoryNames,
                            minRating = r.minRating,
                            minPages = r.minPages,
                            maxPages = r.maxPages,
                            showExpunged = r.showExpunged,
                            editingBookmarkId = r.editingBookmarkId,
                        )
                    )
                    is IgonsoRoute.GalleryList -> if (r.imageLookupSessionId.isBlank()) {
                        add(
                            SavedRouteDto.GalleryList(
                                title = r.title,
                                keyword = r.keyword,
                                categoryNames = r.categoryNames,
                                minRating = r.minRating,
                                minPages = r.minPages,
                                maxPages = r.maxPages,
                                showExpunged = r.showExpunged,
                                onlyChineseOverride = r.onlyChineseOverride,
                                hideAiOverride = r.hideAiOverride,
                                jump = r.jump,
                                range = r.range,
                                resumeCursor = r.resumeCursor,
                            )
                        )
                    }
                    is IgonsoRoute.Detail -> add(SavedRouteDto.Detail(r.gid, r.token, r.coverUrl))
                    IgonsoRoute.Reader -> add(SavedRouteDto.Reader)
                    IgonsoRoute.Downloads -> add(SavedRouteDto.Downloads)
                    IgonsoRoute.Bookmarks -> add(SavedRouteDto.Bookmarks)
                    IgonsoRoute.History -> add(SavedRouteDto.History)
                    IgonsoRoute.CommunityToplist -> add(SavedRouteDto.CommunityToplist)
                    IgonsoRoute.Settings -> add(SavedRouteDto.Settings)
                    IgonsoRoute.ContentFilter -> add(SavedRouteDto.ContentFilter)
                    IgonsoRoute.NetworkLab -> add(SavedRouteDto.NetworkLab)
                    IgonsoRoute.DevConsole -> add(SavedRouteDto.DevConsole)
                    IgonsoRoute.AccountLogin -> add(SavedRouteDto.AccountLogin)
                    IgonsoRoute.WebLogin -> Unit // Transient WebView flow never survives process death
                }
            }
        }
        val normalized = if (dtos.firstOrNull() == SavedRouteDto.MainTabs) {
            dtos.takeLast(24).let { tail ->
                if (tail.firstOrNull() == SavedRouteDto.MainTabs) tail else listOf(SavedRouteDto.MainTabs) + tail
            }
        } else {
            listOf(SavedRouteDto.MainTabs) + dtos.filter { it != SavedRouteDto.MainTabs }.takeLast(23)
        }
        return IgonsoStoreJson.encodeToString(listSer, normalized)
    }

    fun decode(raw: String?): List<IgonsoRoute> {
        if (raw.isNullOrBlank()) return listOf(IgonsoRoute.MainTabs)
        val parsed = runCatching { IgonsoStoreJson.decodeFromString(listSer, raw) }.getOrNull()
            ?: return listOf(IgonsoRoute.MainTabs)
        val routes = parsed.map { dto ->
            when (dto) {
                SavedRouteDto.MainTabs -> IgonsoRoute.MainTabs
                is SavedRouteDto.Search -> IgonsoRoute.Search(
                    initialKeyword = dto.initialKeyword,
                    categoryNames = dto.categoryNames,
                    minRating = dto.minRating,
                    minPages = dto.minPages,
                    maxPages = dto.maxPages,
                    showExpunged = dto.showExpunged,
                    editingBookmarkId = dto.editingBookmarkId,
                )
                is SavedRouteDto.GalleryList -> IgonsoRoute.GalleryList(
                    title = dto.title,
                    keyword = dto.keyword,
                    categoryNames = dto.categoryNames,
                    minRating = dto.minRating,
                    minPages = dto.minPages,
                    maxPages = dto.maxPages,
                    showExpunged = dto.showExpunged,
                    onlyChineseOverride = dto.onlyChineseOverride,
                    hideAiOverride = dto.hideAiOverride,
                    jump = dto.jump,
                    range = dto.range,
                    resumeCursor = dto.resumeCursor,
                )
                is SavedRouteDto.Detail -> IgonsoRoute.Detail(dto.gid, dto.token, dto.coverUrl)
                SavedRouteDto.Reader -> IgonsoRoute.Reader
                SavedRouteDto.Downloads -> IgonsoRoute.Downloads
                SavedRouteDto.Bookmarks -> IgonsoRoute.Bookmarks
                SavedRouteDto.History -> IgonsoRoute.History
                SavedRouteDto.CommunityToplist -> IgonsoRoute.CommunityToplist
                SavedRouteDto.Settings -> IgonsoRoute.Settings
                SavedRouteDto.ContentFilter -> IgonsoRoute.ContentFilter
                SavedRouteDto.NetworkLab -> IgonsoRoute.NetworkLab
                SavedRouteDto.DevConsole -> IgonsoRoute.DevConsole
                SavedRouteDto.AccountLogin -> IgonsoRoute.AccountLogin
            }
        }
        return if (routes.firstOrNull() == IgonsoRoute.MainTabs) {
            routes
        } else {
            listOf(IgonsoRoute.MainTabs) + routes.filter { it != IgonsoRoute.MainTabs }
        }
    }
}

class IgonsoAppViewModel(
    application: Application,
    private val savedStateHandle: SavedStateHandle,
) : AndroidViewModel(application) {
    val controller: IgonsoController = IgonsoController((application as IgonsoApplication).engine)

    // Survives both configuration changes AND Android Process Death via SavedStateHandle!
    val backStack = mutableStateListOf<IgonsoRoute>().apply {
        addAll(IgonsoRouteSerializer.decode(savedStateHandle[KEY_BACK_STACK]))
    }
    var activeTab by mutableStateOf(
        runCatching {
            MainAppTab.valueOf(savedStateHandle.get<String>(KEY_ACTIVE_TAB) ?: MainAppTab.EXPLORE.name)
        }.getOrDefault(MainAppTab.EXPLORE)
    )
        private set

    private val _isRestoringReader = MutableStateFlow(false)
    val isRestoringReader = _isRestoringReader.asStateFlow()

    // Security-critical lock state intentionally stays in-memory only (NEVER saved in SavedStateHandle)
    val isAppLocked = MutableStateFlow(false)
    val lockErrorMessage = MutableStateFlow("")
    /** EhViewer-style Clipboard Gallery URL Sniffer banner state `(gid, token, rawText)`. */
    val clipboardGalleryHint = MutableStateFlow<Triple<Long, String, String>?>(null)
    var lastHandledClipboardText: String = ""
    var pendingExternalIntent: Intent? = null
    var needsInitialLockCheck: Boolean = true
    var backgroundedAtElapsedMs: Long = 0L
    var suppressLockUntilElapsedMs: Long = 0L

    init {
        // Mirror live Reader session identifiers to SavedStateHandle for seamless Process Death recovery
        viewModelScope.launch {
            controller.reader
                .map { r -> listOf(r.gid, r.token, r.currentPage, r.isOfflineSession) }
                .distinctUntilChanged()
                .collect {
                    val r = controller.reader.value
                    if (backStack.lastOrNull() is IgonsoRoute.Reader && r.gid > 0L) {
                        savedStateHandle[KEY_READER_GID] = r.gid
                        savedStateHandle[KEY_READER_TOKEN] = r.token
                        savedStateHandle[KEY_READER_PAGE] = r.currentPage
                        savedStateHandle[KEY_READER_OFFLINE] = r.isOfflineSession
                    }
                }
        }

        // If restored after Process Death directly onto Reader route, restore the exact gallery & page!
        ensureReaderSessionRestoredIfNeeded()
    }

    /** Restores an interrupted Reader session if `IgonsoRoute.Reader` is top of stack with empty state. */
    fun ensureReaderSessionRestoredIfNeeded() {
        if (backStack.lastOrNull() !is IgonsoRoute.Reader) return
        if (controller.reader.value.gid > 0L || _isRestoringReader.value) return
        val gid = savedStateHandle.get<Long>(KEY_READER_GID) ?: 0L
        val token = savedStateHandle.get<String>(KEY_READER_TOKEN).orEmpty()
        val savedPage = savedStateHandle.get<Int>(KEY_READER_PAGE) ?: 1
        val preferOffline = savedStateHandle.get<Boolean>(KEY_READER_OFFLINE) ?: false
        if (gid <= 0L) {
            popRoute()
            return
        }
        _isRestoringReader.value = true
        viewModelScope.launch {
            val ok = runCatching {
                controller.restoreReaderSession(gid, token, savedPage, preferOffline)
            }.getOrDefault(false)
            _isRestoringReader.value = false
            if (!ok && backStack.lastOrNull() is IgonsoRoute.Reader) {
                popRoute()
                if (token.isNotBlank() && backStack.lastOrNull() !is IgonsoRoute.Detail) {
                    pushRoute(IgonsoRoute.Detail(gid, token))
                }
            }
        }
    }

    fun selectMainTab(tab: MainAppTab) {
        activeTab = tab
        savedStateHandle[KEY_ACTIVE_TAB] = tab.name
    }

    fun pushRoute(next: IgonsoRoute) {
        if (backStack.lastOrNull() != next) {
            backStack.add(next)
            if (next is IgonsoRoute.Reader) {
                val r = controller.reader.value
                if (r.gid > 0L) {
                    savedStateHandle[KEY_READER_GID] = r.gid
                    savedStateHandle[KEY_READER_TOKEN] = r.token
                    savedStateHandle[KEY_READER_PAGE] = r.currentPage
                    savedStateHandle[KEY_READER_OFFLINE] = r.isOfflineSession
                }
            }
            persistNavState()
        }
    }

    fun popRoute(): IgonsoRoute? {
        if (backStack.size > 1) {
            val popped = backStack.removeAt(backStack.lastIndex)
            if (popped is IgonsoRoute.Reader && backStack.none { it is IgonsoRoute.Reader }) {
                controller.onReaderExited()
                savedStateHandle[KEY_READER_GID] = 0L
                _isRestoringReader.value = false
            }
            persistNavState()
            return popped
        } else if (activeTab != MainAppTab.EXPLORE) {
            selectMainTab(MainAppTab.EXPLORE)
        }
        return null
    }

    fun popToMainTab(tab: MainAppTab): List<Pair<IgonsoRoute, Int>> {
        selectMainTab(tab)
        val removed = mutableListOf<Pair<IgonsoRoute, Int>>()
        for (i in backStack.lastIndex downTo 1) {
            removed += backStack[i] to (i + 1)
        }
        if (removed.any { it.first is IgonsoRoute.Reader }) {
            controller.onReaderExited()
        }
        backStack.clear()
        backStack.add(IgonsoRoute.MainTabs)
        savedStateHandle[KEY_READER_GID] = 0L
        _isRestoringReader.value = false
        persistNavState()
        return removed
    }

    private fun persistNavState() {
        savedStateHandle[KEY_BACK_STACK] = IgonsoRouteSerializer.encode(backStack)
    }

    override fun onCleared() {
        controller.dispose()
        super.onCleared()
    }

    private companion object {
        const val KEY_BACK_STACK = "nav_back_stack_json"
        const val KEY_ACTIVE_TAB = "nav_active_tab"
        const val KEY_READER_GID = "reader_gid"
        const val KEY_READER_TOKEN = "reader_token"
        const val KEY_READER_PAGE = "reader_page"
        const val KEY_READER_OFFLINE = "reader_is_offline"
    }
}

class MainActivity : ComponentActivity() {
    private val volumeKeyEvents = MutableSharedFlow<Int>(extraBufferCapacity = 8)
    private val activityScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var appVm: IgonsoAppViewModel
    private var requestedNotifPermissionThisSession = false

    private val notifPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { /* Live notification will automatically display once granted */ }

    @Volatile
    private var readerActive: Boolean = false
    @Volatile
    private var volumePagingEnabled: Boolean = true
    @Volatile
    private var appLockEnabled: Boolean = false
    private var activeCancellation: CancellationSignal? = null

    private fun requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        if (requestedNotifPermissionThisSession) return
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) {
            return
        }
        requestedNotifPermissionThisSession = true
        appVm.suppressLockUntilElapsedMs = SystemClock.elapsedRealtime() + 20_000L
        notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (::appVm.isInitialized) {
            // Android invokes onNewIntent() BEFORE onStart(): enforce background timeout lock first
            // so external deep links / share intents can NEVER bypass the privacy lock!
            enforceBackgroundTimeoutLockIfNeeded()
            dispatchOrDeferExternalIntent(intent)
        }
    }

    private fun dispatchOrDeferExternalIntent(intent: Intent?) {
        if (intent == null) return
        if ((intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY) != 0) return
        if (appVm.isAppLocked.value) {
            appVm.pendingExternalIntent = Intent(intent)
            return
        }
        handleExternalIntent(intent)
    }

    private fun consumePendingExternalIntentIfUnlocked() {
        if (appVm.isAppLocked.value) return
        val pending = appVm.pendingExternalIntent ?: return
        appVm.pendingExternalIntent = null
        handleExternalIntent(pending)
    }

    private fun handleExternalIntent(intent: Intent?) {
        if (intent == null) return
        when (intent.action) {
            Intent.ACTION_VIEW -> {
                val uri = intent.data ?: return
                // If user opens an exhentai.org link and already has ExHentai access, switch site seamlessly
                if (uri.host.equals("exhentai.org", ignoreCase = true) &&
                    appVm.controller.lab.value.authCookie.hasExAccess &&
                    appVm.controller.lab.value.config.site != com.igonso.eh.model.EhSite.EX_HENTAI
                ) {
                    appVm.controller.updateSite(com.igonso.eh.model.EhSite.EX_HENTAI)
                }
                val path = uri.path.orEmpty()
                val galleryMatch = DEEP_LINK_GALLERY_REGEX.find(path)
                if (galleryMatch != null) {
                    val gid = galleryMatch.groupValues[1].toLongOrNull() ?: return
                    val token = galleryMatch.groupValues[2].lowercase()
                    val route = IgonsoRoute.Detail(gid, token)
                    appVm.pushRoute(route)
                    return
                }
                val pageMatch = DEEP_LINK_SINGLE_PAGE_REGEX.find(path)
                if (pageMatch != null) {
                    val ptoken = pageMatch.groupValues[1].lowercase()
                    val gid = pageMatch.groupValues[2].toLongOrNull() ?: return
                    val pageIdx = pageMatch.groupValues[3].toIntOrNull()?.coerceAtLeast(1) ?: 1
                    Toast.makeText(this, "正在解析画廊 #$gid 第 $pageIdx 页...", Toast.LENGTH_SHORT).show()
                    appVm.controller.openSinglePageDeepLink(
                        gid = gid,
                        ptoken = ptoken,
                        pageIndex = pageIdx,
                        onOpenReaderRoute = {
                            appVm.pushRoute(IgonsoRoute.Reader)
                        },
                        onError = { msg -> Toast.makeText(this, msg, Toast.LENGTH_LONG).show() },
                    )
                }
            }
            Intent.ACTION_SEND -> {
                if (intent.type?.startsWith("image/", ignoreCase = true) != true) return
                val imageUri: Uri? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableExtra(Intent.EXTRA_STREAM)
                }
                if (imageUri == null) return
                Toast.makeText(this, "正在用分享的图片反查 E 站原画廊...", Toast.LENGTH_SHORT).show()
                activityScope.launch {
                    val prepared = withContext(Dispatchers.IO) {
                        prepareLookupImageBytes(applicationContext, imageUri)
                    }
                    if (prepared == null) {
                        Toast.makeText(this@MainActivity, "无法读取分享的图片", Toast.LENGTH_LONG).show()
                        return@launch
                    }
                    val sessionId = GalleryListSessionRegistry.putImageLookup(
                        ImageLookupRequestPayload(
                            bytes = prepared.first,
                            fileName = prepared.second,
                            useSimilarity = true,
                        )
                    )
                    appVm.pushRoute(
                        IgonsoRoute.GalleryList(
                            title = "以图搜本结果",
                            imageLookupSessionId = sessionId,
                        )
                    )
                }
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Always force dark system bar style so white icons are legible on pure-black OLED even in system Light Mode
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT),
        )
        appVm = ViewModelProvider(this)[IgonsoAppViewModel::class.java]
        val controller = appVm.controller

        val initialPrefs = controller.uiPrefs.value
        appLockEnabled = initialPrefs.appLockEnabled
        applySecureWindowFlag(appLockEnabled)
        // Fresh ViewModel = cold launch OR process death -> always enforce lock (never bypassed by savedInstanceState!)
        if (appVm.needsInitialLockCheck) {
            appVm.needsInitialLockCheck = false
            if (appLockEnabled && canUseDeviceAuthentication()) {
                appVm.isAppLocked.value = true
            }
            if (savedInstanceState == null) {
                dispatchOrDeferExternalIntent(intent)
            }
        }

        setContent {
            val uiPrefs by controller.uiPrefs.collectAsState()
            val locked by appVm.isAppLocked.collectAsState()
            val lockErr by appVm.lockErrorMessage.collectAsState()

            LaunchedEffect(uiPrefs.appLockEnabled) {
                appLockEnabled = uiPrefs.appLockEnabled
                applySecureWindowFlag(uiPrefs.appLockEnabled)
                if (!uiPrefs.appLockEnabled && appVm.isAppLocked.value) {
                    appVm.isAppLocked.value = false
                }
            }
            LaunchedEffect(locked) {
                if (!locked) {
                    consumePendingExternalIntentIfUnlocked()
                }
            }
            SideEffect {
                volumePagingEnabled = uiPrefs.volumeKeyPaging
            }

            CompositionLocalProvider(
                LocalSuppressAutoLock provides {
                    appVm.suppressLockUntilElapsedMs = SystemClock.elapsedRealtime() + 20_000L
                },
                LocalCanUseDeviceAuth provides { canUseDeviceAuthentication() },
                LocalRequestNotificationPermission provides { requestNotificationPermissionIfNeeded() },
            ) {
                IgonsoAppRoot(
                    appVm = appVm,
                    volumeKeyEvents = volumeKeyEvents,
                    isLocked = locked,
                    lockError = lockErr,
                    onRequestUnlock = { triggerBiometricUnlock() },
                    onReaderActiveChanged = { readerActive = it },
                )
            }
        }
    }

    private fun applySecureWindowFlag(secure: Boolean) {
        if (secure) {
            window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
    }

    override fun onStop() {
        super.onStop()
        if (!isChangingConfigurations) {
            appVm.backgroundedAtElapsedMs = SystemClock.elapsedRealtime()
            appVm.controller.engine.settings.flushPendingWrites(sync = true)
        }
    }

    override fun onStart() {
        super.onStart()
        enforceBackgroundTimeoutLockIfNeeded()
    }

    private fun enforceBackgroundTimeoutLockIfNeeded() {
        val now = SystemClock.elapsedRealtime()
        val elapsedBg = if (appVm.backgroundedAtElapsedMs > 0L) now - appVm.backgroundedAtElapsedMs else 0L
        appVm.backgroundedAtElapsedMs = 0L
        if (now <= appVm.suppressLockUntilElapsedMs) {
            appVm.suppressLockUntilElapsedMs = 0L
            return
        }
        appVm.suppressLockUntilElapsedMs = 0L
        if (appLockEnabled && elapsedBg >= 2_500L && canUseDeviceAuthentication()) {
            appVm.isAppLocked.value = true
            appVm.lockErrorMessage.value = ""
        }
    }

    override fun onResume() {
        super.onResume()
        appVm.suppressLockUntilElapsedMs = 0L
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus && !appVm.isAppLocked.value) {
            sniffClipboardGalleryUrl()
        }
    }

    private fun sniffClipboardGalleryUrl() {
        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
        val clip = runCatching { cm.primaryClip }.getOrNull() ?: return
        if (clip.itemCount <= 0) return
        val text = clip.getItemAt(0)?.coerceToText(this)?.toString()?.trim().orEmpty()
        if (text.isBlank() || text == appVm.lastHandledClipboardText) return
        val match = CLIPBOARD_GALLERY_REGEX.find(text) ?: return
        val gid = match.groupValues[1].toLongOrNull()?.takeIf { it > 0L } ?: return
        val token = match.groupValues[2].lowercase()
        val currentTop = appVm.backStack.lastOrNull()
        if (currentTop is IgonsoRoute.Detail && currentTop.gid == gid) {
            appVm.lastHandledClipboardText = text
            return
        }
        appVm.clipboardGalleryHint.value = Triple(gid, token, text)
    }

    override fun onDestroy() {
        activeCancellation?.cancel()
        activityScope.cancel()
        super.onDestroy()
    }

    private fun canUseDeviceAuthentication(): Boolean {
        val km = getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
        if (km?.isDeviceSecure == true) return true
        val bm = getSystemService(Context.BIOMETRIC_SERVICE) as? BiometricManager ?: return false
        val authenticators = BiometricManager.Authenticators.BIOMETRIC_WEAK or
            BiometricManager.Authenticators.DEVICE_CREDENTIAL
        return bm.canAuthenticate(authenticators) == BiometricManager.BIOMETRIC_SUCCESS
    }

    private fun triggerBiometricUnlock() {
        if (!canUseDeviceAuthentication()) {
            appVm.isAppLocked.value = false
            return
        }
        activeCancellation?.cancel()
        val signal = CancellationSignal()
        activeCancellation = signal
        appVm.lockErrorMessage.value = ""

        val authenticators = BiometricManager.Authenticators.BIOMETRIC_STRONG or
            BiometricManager.Authenticators.DEVICE_CREDENTIAL
        try {
            val prompt = BiometricPrompt.Builder(this)
                .setTitle("解锁 Igonso")
                .setSubtitle("请验证指纹、面容或设备锁屏密码")
                .setAllowedAuthenticators(authenticators)
                .build()
            prompt.authenticate(
                signal,
                mainExecutor,
                object : BiometricPrompt.AuthenticationCallback() {
                    override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult?) {
                        appVm.isAppLocked.value = false
                        appVm.lockErrorMessage.value = ""
                        consumePendingExternalIntentIfUnlocked()
                    }

                    override fun onAuthenticationError(errorCode: Int, errString: CharSequence?) {
                        val km = getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
                        if (errorCode == BiometricPrompt.BIOMETRIC_ERROR_NO_DEVICE_CREDENTIAL || !canUseDeviceAuthentication()) {
                            // Never trap user if device security was removed externally
                            appVm.isAppLocked.value = false
                            appVm.lockErrorMessage.value = ""
                            consumePendingExternalIntentIfUnlocked()
                        } else if ((errorCode == BiometricPrompt.BIOMETRIC_ERROR_NO_BIOMETRICS ||
                                errorCode == BiometricPrompt.BIOMETRIC_ERROR_HW_NOT_PRESENT) &&
                            km?.isDeviceSecure == true
                        ) {
                            // Fail-closed on PIN/Pattern-only devices: fall back to DEVICE_CREDENTIAL instead of unlocking!
                            triggerDeviceCredentialFallback(signal, errString?.toString().orEmpty())
                        } else if (errorCode == BiometricPrompt.BIOMETRIC_ERROR_USER_CANCELED ||
                            errorCode == BiometricPrompt.BIOMETRIC_ERROR_CANCELED ||
                            errorCode == 13 // BIOMETRIC_ERROR_NEGATIVE_BUTTON
                        ) {
                            appVm.lockErrorMessage.value = ""
                        } else {
                            appVm.lockErrorMessage.value = errString?.toString().orEmpty()
                        }
                    }

                    override fun onAuthenticationFailed() {
                        appVm.lockErrorMessage.value = "验证未通过，请重试"
                    }
                },
            )
        } catch (t: Throwable) {
            // Fail-closed: NEVER silently bypass the lock screen on unexpected ROM errors;
            // fall back once to DEVICE_CREDENTIAL-only prompt, or display retry error.
            triggerDeviceCredentialFallback(signal, t.message ?: "ROM 错误")
        }
    }

    private fun triggerDeviceCredentialFallback(signal: CancellationSignal, originalErr: String) {
        runCatching {
            val fallbackPrompt = BiometricPrompt.Builder(this)
                .setTitle("解锁 Igonso")
                .setSubtitle("请使用设备锁屏密码解锁")
                .setAllowedAuthenticators(BiometricManager.Authenticators.DEVICE_CREDENTIAL)
                .build()
            fallbackPrompt.authenticate(
                signal,
                mainExecutor,
                object : BiometricPrompt.AuthenticationCallback() {
                    override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult?) {
                        appVm.isAppLocked.value = false
                        appVm.lockErrorMessage.value = ""
                        consumePendingExternalIntentIfUnlocked()
                    }

                    override fun onAuthenticationError(errorCode: Int, errString: CharSequence?) {
                        if (errorCode == BiometricPrompt.BIOMETRIC_ERROR_NO_DEVICE_CREDENTIAL || !canUseDeviceAuthentication()) {
                            appVm.isAppLocked.value = false
                            appVm.lockErrorMessage.value = ""
                            consumePendingExternalIntentIfUnlocked()
                        } else if (errorCode != BiometricPrompt.BIOMETRIC_ERROR_USER_CANCELED &&
                            errorCode != BiometricPrompt.BIOMETRIC_ERROR_CANCELED
                        ) {
                            appVm.lockErrorMessage.value = errString?.toString().orEmpty()
                        }
                    }
                },
            )
        }.onFailure {
            appVm.lockErrorMessage.value = "生物识别调用失败，请重试（${originalErr.ifBlank { "ROM 错误" }}）"
        }
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (!appVm.isAppLocked.value && readerActive && volumePagingEnabled) {
            if (event.keyCode == KeyEvent.KEYCODE_VOLUME_DOWN || event.keyCode == KeyEvent.KEYCODE_VOLUME_UP) {
                if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) {
                    volumeKeyEvents.tryEmit(if (event.keyCode == KeyEvent.KEYCODE_VOLUME_DOWN) 1 else -1)
                }
                // Consume both ACTION_DOWN and ACTION_UP so Android system volume HUD never flashes!
                return true
            }
        }
        return super.dispatchKeyEvent(event)
    }

    private companion object {
        val DEEP_LINK_GALLERY_REGEX = Regex("^/g/(\\d+)/([0-9a-fA-F]{6,16})/?", RegexOption.IGNORE_CASE)
        val DEEP_LINK_SINGLE_PAGE_REGEX = Regex("^/s/([0-9a-fA-F]{6,16})/(\\d+)-(\\d+)/?", RegexOption.IGNORE_CASE)
        val CLIPBOARD_GALLERY_REGEX = Regex("https?://(?:e-hentai|exhentai)\\.org/g/(\\d+)/([0-9a-fA-F]{6,16})/?", RegexOption.IGNORE_CASE)
    }
}

@Composable
fun IgonsoAppRoot(
    appVm: IgonsoAppViewModel,
    volumeKeyEvents: SharedFlow<Int>,
    isLocked: Boolean = false,
    lockError: String = "",
    onRequestUnlock: () -> Unit = {},
    onReaderActiveChanged: (Boolean) -> Unit = {},
) {
    val controller = appVm.controller
    val labState by controller.lab.collectAsState()
    val uiPrefs by controller.uiPrefs.collectAsState()
    val readerState by controller.reader.collectAsState()
    val restoringReader by appVm.isRestoringReader.collectAsState()
    val backStack = appVm.backStack
    val activeTab = appVm.activeTab
    var browseScrollTopNonce by remember { mutableIntStateOf(0) }
    var favScrollTopNonce by remember { mutableIntStateOf(0) }
    var userScrollTopNonce by remember { mutableIntStateOf(0) }
    var favSelectionMode by remember { mutableStateOf(false) }
    var devConsoleUnlocked by rememberSaveable { mutableStateOf(BuildConfig.DEBUG) }
    val saveableStateHolder = rememberSaveableStateHolder()

    LaunchedEffect(Unit) {
        if (controller.uiPrefs.value.webDavAutoSyncOnStart && controller.webDavConfig.value.isConfigured) {
            controller.syncWebDavTwoWay()
        }
    }

    val currentRoute = backStack.lastOrNull() ?: IgonsoRoute.MainTabs
    val stackDepth = backStack.size

    fun detailStateKey(route: IgonsoRoute.Detail, depth: Int): String = "detail_${route.gid}_$depth"
    fun galleryListStateKey(route: IgonsoRoute.GalleryList, depth: Int): String =
        "glist_${depth}_${route.title}_${route.keyword}_${route.resumeCursor.orEmpty()}_${route.imageLookupSessionId}"

    fun formatTagDisplayTitle(rawQuery: String): String {
        val cleaned = rawQuery.trim()
        val tokens = com.igonso.app.ui.screens.parseSearchQueryTokens(cleaned)
        if (tokens.size > 1) {
            return tokens.take(3).joinToString(" + ") { tok ->
                val (label, negated) = com.igonso.app.ui.screens.formatSearchTokenLabel(tok, controller.engine.tagTranslator)
                if (negated) "排除:$label" else label
            } + if (tokens.size > 3) "…" else ""
        }
        if (cleaned.startsWith("uploader:", ignoreCase = true)) {
            return cleaned.substringAfter(":").trim().trim('"').ifBlank { cleaned }
        }
        val colonIdx = cleaned.indexOf(':')
        if (colonIdx > 0 && ' ' !in cleaned.substring(0, colonIdx)) {
            val ns = cleaned.substring(0, colonIdx)
            val rawTag = cleaned.substring(colonIdx + 1).trim().trim('"').removeSuffix("$")
            val zh = controller.engine.tagTranslator.translateTag(ns, rawTag)
            if (zh.isNotBlank()) return zh
        }
        return cleaned.removeSuffix("$")
    }

    fun pushRoute(next: IgonsoRoute) {
        appVm.pushRoute(next)
    }

    fun popRoute() {
        val prevDepth = backStack.size
        val popped = appVm.popRoute()
        when (popped) {
            is IgonsoRoute.Detail -> saveableStateHolder.removeState(detailStateKey(popped, prevDepth))
            is IgonsoRoute.GalleryList -> {
                val k = galleryListStateKey(popped, prevDepth)
                saveableStateHolder.removeState(k)
                GalleryListSessionRegistry.remove(k, popped.imageLookupSessionId)
            }
            else -> Unit
        }
    }

    fun popToMainTab(tab: MainAppTab) {
        val removed = appVm.popToMainTab(tab)
        removed.forEach { (popped, depth) ->
            when (popped) {
                is IgonsoRoute.Detail -> saveableStateHolder.removeState(detailStateKey(popped, depth))
                is IgonsoRoute.GalleryList -> {
                    val k = galleryListStateKey(popped, depth)
                    saveableStateHolder.removeState(k)
                    GalleryListSessionRegistry.remove(k, popped.imageLookupSessionId)
                }
                else -> Unit
            }
        }
    }

    fun openQuickSearchBookmark(bm: QuickSearchBookmark, preferStackedList: Boolean) {
        val tab = runCatching { SearchTab.valueOf(bm.tabName) }.getOrDefault(SearchTab.FRONT)
        val isHomePureFeed = (tab == SearchTab.POPULAR || tab == SearchTab.TOPLIST) &&
            bm.keyword.isBlank() && bm.categoryNames.isEmpty() && bm.minRating == 0 &&
            bm.minPages == 0 && bm.maxPages == 0 && !bm.showExpunged
        if (!preferStackedList || isHomePureFeed) {
            controller.applyQuickSearchBookmark(bm)
            popToMainTab(MainAppTab.EXPLORE)
        } else {
            pushRoute(
                IgonsoRoute.GalleryList(
                    title = bm.name,
                    keyword = bm.keyword,
                    categoryNames = bm.categoryNames,
                    minRating = bm.minRating,
                    minPages = bm.minPages,
                    maxPages = bm.maxPages,
                    showExpunged = bm.showExpunged,
                    onlyChineseOverride = bm.onlyChinese,
                    hideAiOverride = bm.hideAi,
                    jump = bm.jump,
                    range = bm.range,
                    resumeCursor = bm.nextCursor,
                )
            )
        }
    }

    fun openEditQuickSearchBookmark(bm: QuickSearchBookmark) {
        pushRoute(
            IgonsoRoute.Search(
                initialKeyword = bm.keyword,
                categoryNames = bm.categoryNames,
                minRating = bm.minRating,
                minPages = bm.minPages,
                maxPages = bm.maxPages,
                showExpunged = bm.showExpunged,
                editingBookmarkId = bm.id,
            )
        )
    }

    LaunchedEffect(currentRoute) {
        onReaderActiveChanged(currentRoute is IgonsoRoute.Reader)
    }

    BackHandler(enabled = !isLocked && (backStack.size > 1 || activeTab != MainAppTab.EXPLORE)) {
        popRoute()
    }

    IgonsoTheme(palette = labState.palette) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(OledColors.Background),
        ) {
            AnimatedContent(
                targetState = currentRoute to stackDepth,
                transitionSpec = {
                    val (fromRoute, fromDepth) = initialState
                    val (toRoute, toDepth) = targetState
                    when {
                        toRoute is IgonsoRoute.Reader -> {
                            (fadeIn(tween(260, easing = FastOutSlowInEasing)) +
                                scaleIn(tween(260, easing = FastOutSlowInEasing), initialScale = 0.95f)) togetherWith
                                (fadeOut(tween(180)) + scaleOut(tween(200), targetScale = 1.02f))
                        }
                        fromRoute is IgonsoRoute.Reader -> {
                            (fadeIn(tween(220, easing = FastOutSlowInEasing)) +
                                scaleIn(tween(220, easing = FastOutSlowInEasing), initialScale = 1.02f)) togetherWith
                                (fadeOut(tween(200)) + scaleOut(tween(200), targetScale = 0.95f))
                        }
                        toDepth >= fromDepth -> {
                            (fadeIn(tween(240, easing = FastOutSlowInEasing)) +
                                slideInHorizontally(tween(260, easing = FastOutSlowInEasing)) { it / 10 }) togetherWith
                                (fadeOut(tween(190)) + scaleOut(tween(220), targetScale = 0.97f) +
                                    slideOutHorizontally(tween(220)) { -it / 22 })
                        }
                        else -> {
                            (fadeIn(tween(220, easing = FastOutSlowInEasing)) +
                                scaleIn(tween(240, easing = FastOutSlowInEasing), initialScale = 0.97f) +
                                slideInHorizontally(tween(240, easing = FastOutSlowInEasing)) { -it / 22 }) togetherWith
                                (fadeOut(tween(180)) + slideOutHorizontally(tween(200)) { it / 10 })
                        }
                    }
                },
                label = "igonso_nav_transition",
            ) { (current, depth) ->
                when (current) {
                    IgonsoRoute.MainTabs -> {
                        val tabScope = rememberCoroutineScope()
                        val pagerState = rememberPagerState(
                            initialPage = activeTab.index,
                            pageCount = { MainAppTab.ordered.size },
                        )

                        // Sync user swipe -> ViewModel activeTab
                        LaunchedEffect(pagerState) {
                            snapshotFlow { pagerState.settledPage }
                                .distinctUntilChanged()
                                .collect { page ->
                                    val tab = MainAppTab.fromIndex(page)
                                    if (appVm.activeTab != tab) {
                                        appVm.selectMainTab(tab)
                                    }
                                }
                        }

                        // Sync programmatic activeTab change (e.g. Back button / popToMainTab) -> pagerState
                        LaunchedEffect(activeTab) {
                            if (pagerState.currentPage != activeTab.index && !pagerState.isScrollInProgress) {
                                pagerState.animateScrollToPage(
                                    page = activeTab.index,
                                    animationSpec = tween(durationMillis = 260, easing = FastOutSlowInEasing),
                                )
                            }
                        }

                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .systemBarsPadding(),
                        ) {
                            HorizontalPager(
                                state = pagerState,
                                beyondViewportPageCount = 2,
                                modifier = Modifier.fillMaxSize(),
                            ) { page ->
                                val tab = MainAppTab.fromIndex(page)
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .graphicsLayer {
                                            val pageOffset = abs(
                                                (pagerState.currentPage - page) + pagerState.currentPageOffsetFraction
                                            ).coerceIn(0f, 1f)
                                            val scale = 1f - 0.016f * pageOffset
                                            scaleX = scale
                                            scaleY = scale
                                        },
                                ) {
                                    val mainBottomPad = if (uiPrefs.hideBottomNavBar) 14 else 78
                                    saveableStateHolder.SaveableStateProvider(key = tab.name) {
                                        when (tab) {
                                            MainAppTab.EXPLORE -> BrowseScreen(
                                                controller = controller,
                                                scrollToTopNonce = browseScrollTopNonce,
                                                onOpenDetail = { gid, token, coverUrl ->
                                                    pushRoute(IgonsoRoute.Detail(gid, token, coverUrl))
                                                },
                                                onOpenSearch = { pushRoute(IgonsoRoute.Search()) },
                                                onOpenDevConsole = { pushRoute(IgonsoRoute.NetworkLab) },
                                                onOpenLogin = { pushRoute(IgonsoRoute.AccountLogin) },
                                                onOpenBookmark = { bm -> openQuickSearchBookmark(bm, preferStackedList = false) },
                                                onEditBookmark = { bm -> openEditQuickSearchBookmark(bm) },
                                                bottomPaddingDp = mainBottomPad,
                                            )
                                            MainAppTab.FAVORITES -> FavoritesScreen(
                                                controller = controller,
                                                scrollToTopNonce = favScrollTopNonce,
                                                onOpenDetail = { gid, token, coverUrl ->
                                                    pushRoute(IgonsoRoute.Detail(gid, token, coverUrl))
                                                },
                                                onOpenLogin = { pushRoute(IgonsoRoute.AccountLogin) },
                                                bottomPaddingDp = mainBottomPad,
                                                onSelectionModeChanged = { favSelectionMode = it },
                                            )
                                            MainAppTab.USER -> UserCenterScreen(
                                                controller = controller,
                                                scrollToTopNonce = userScrollTopNonce,
                                                onOpenLogin = { pushRoute(IgonsoRoute.AccountLogin) },
                                                onOpenSettings = { pushRoute(IgonsoRoute.Settings) },
                                                onOpenDownloads = { pushRoute(IgonsoRoute.Downloads) },
                                                onOpenBookmarks = { pushRoute(IgonsoRoute.Bookmarks) },
                                                onOpenHistory = { pushRoute(IgonsoRoute.History) },
                                                onOpenCommunityToplist = { pushRoute(IgonsoRoute.CommunityToplist) },
                                                onOpenContentFilter = { pushRoute(IgonsoRoute.ContentFilter) },
                                                bottomPaddingDp = mainBottomPad,
                                            )
                                        }
                                    }
                                }
                            }

                            val showBottomBar = !uiPrefs.hideBottomNavBar &&
                                !(MainAppTab.fromIndex(pagerState.currentPage) == MainAppTab.FAVORITES && favSelectionMode)
                            AnimatedVisibility(
                                visible = showBottomBar,
                                enter = fadeIn(tween(160)),
                                exit = fadeOut(tween(120)),
                                modifier = Modifier.align(Alignment.BottomCenter),
                            ) {
                                val livePagerPos = (pagerState.currentPage + pagerState.currentPageOffsetFraction)
                                    .coerceIn(0f, MainAppTab.ordered.lastIndex.toFloat())
                                BorderlessFeatheredBottomBar(
                                    selectedTab = MainAppTab.fromIndex(pagerState.currentPage),
                                    pagerPosition = livePagerPos,
                                    onTabSelected = { target ->
                                        appVm.selectMainTab(target)
                                        tabScope.launch {
                                            pagerState.animateScrollToPage(
                                                page = target.index,
                                                animationSpec = tween(durationMillis = 260, easing = FastOutSlowInEasing),
                                            )
                                        }
                                    },
                                    onActiveTabReselected = {
                                        when (MainAppTab.fromIndex(pagerState.currentPage)) {
                                            MainAppTab.EXPLORE -> browseScrollTopNonce++
                                            MainAppTab.FAVORITES -> favScrollTopNonce++
                                            MainAppTab.USER -> userScrollTopNonce++
                                        }
                                    },
                                )
                            }
                        }
                    }

                    IgonsoRoute.Downloads -> Box(Modifier.fillMaxSize().systemBarsPadding()) {
                        DownloadsScreen(
                            controller = controller,
                            onBack = { popRoute() },
                            onOpenDetail = { gid, token, coverUrl ->
                                pushRoute(IgonsoRoute.Detail(gid, token, coverUrl))
                            },
                            onOpenOfflineRead = { task, startPage ->
                                controller.openOfflineReader(task, startPage)
                                pushRoute(IgonsoRoute.Reader)
                            },
                        )
                    }

                    IgonsoRoute.Bookmarks -> Box(Modifier.fillMaxSize().systemBarsPadding()) {
                        BookmarksScreen(
                            controller = controller,
                            onBack = { popRoute() },
                            onOpenBookmark = { bm ->
                                controller.openBookmarkDirectly(
                                    bookmark = bm,
                                    onOpenReaderRoute = { pushRoute(IgonsoRoute.Reader) },
                                    onOpenDetailFallback = { g, t, c -> pushRoute(IgonsoRoute.Detail(g, t, c)) },
                                )
                            },
                            onApplyQuickSearch = { bm ->
                                openQuickSearchBookmark(bm, preferStackedList = true)
                            },
                            onEditQuickSearch = { bm ->
                                openEditQuickSearchBookmark(bm)
                            },
                        )
                    }

                    IgonsoRoute.History -> Box(Modifier.fillMaxSize().systemBarsPadding()) {
                        HistoryScreen(
                            controller = controller,
                            onBack = { popRoute() },
                            onOpenDetail = { gid, token, coverUrl ->
                                pushRoute(IgonsoRoute.Detail(gid, token, coverUrl))
                            },
                        )
                    }

                    IgonsoRoute.Settings -> Box(Modifier.fillMaxSize().systemBarsPadding()) {
                        SettingsScreen(
                            controller = controller,
                            devConsoleUnlocked = devConsoleUnlocked,
                            onUnlockDevConsole = { devConsoleUnlocked = true },
                            onBack = { popRoute() },
                            onOpenLab = { pushRoute(IgonsoRoute.NetworkLab) },
                            onOpenDevConsole = { pushRoute(IgonsoRoute.DevConsole) },
                        )
                    }

                    IgonsoRoute.ContentFilter -> Box(Modifier.fillMaxSize().systemBarsPadding()) {
                        ContentFilterScreen(
                            controller = controller,
                            onBack = { popRoute() },
                        )
                    }

                    IgonsoRoute.CommunityToplist -> Box(Modifier.fillMaxSize().systemBarsPadding()) {
                        CommunityToplistScreen(
                            controller = controller,
                            onBack = { popRoute() },
                            onOpenUploader = { uploaderQuery, uploaderName ->
                                pushRoute(
                                    IgonsoRoute.GalleryList(
                                        title = uploaderName,
                                        keyword = uploaderQuery,
                                    )
                                )
                            },
                        )
                    }

                    is IgonsoRoute.Search -> Box(Modifier.fillMaxSize().systemBarsPadding()) {
                        SearchScreen(
                            controller = controller,
                            initialKeyword = current.initialKeyword,
                            initialCategories = current.categoryNames?.mapNotNull { n ->
                                runCatching { EhCategory.valueOf(n) }.getOrNull()
                            }?.toSet(),
                            initialMinRating = current.minRating,
                            initialMinPages = current.minPages,
                            initialMaxPages = current.maxPages,
                            initialShowExpunged = current.showExpunged,
                            editingBookmarkId = current.editingBookmarkId,
                            onBack = { popRoute() },
                            onSearchSubmitted = { query, categories, minRating, minPages, maxPages, showExpunged ->
                                val title = if (query.isNotBlank()) formatTagDisplayTitle(query) else "筛选结果"
                                pushRoute(
                                    IgonsoRoute.GalleryList(
                                        title = title,
                                        keyword = query.trim(),
                                        categoryNames = categories.map { it.name },
                                        minRating = minRating,
                                        minPages = minPages,
                                        maxPages = maxPages,
                                        showExpunged = showExpunged,
                                    )
                                )
                            },
                            onImageLookupSubmitted = { sessionId ->
                                pushRoute(
                                    IgonsoRoute.GalleryList(
                                        title = "以图搜本结果",
                                        imageLookupSessionId = sessionId,
                                    )
                                )
                            },
                            onOpenGallery = { nextGid, nextToken, nextCover ->
                                pushRoute(IgonsoRoute.Detail(nextGid, nextToken, nextCover))
                            },
                        )
                    }

                    is IgonsoRoute.GalleryList -> {
                        val stateKey = galleryListStateKey(current, depth)
                        key(stateKey) {
                            saveableStateHolder.SaveableStateProvider(key = stateKey) {
                                Box(Modifier.fillMaxSize().systemBarsPadding()) {
                                    GalleryListScreen(
                                        controller = controller,
                                        sessionKey = stateKey,
                                        title = current.title,
                                        keyword = current.keyword,
                                        initialCategories = current.categoryNames.mapNotNull { n ->
                                            runCatching { EhCategory.valueOf(n) }.getOrNull()
                                        }.toSet(),
                                        initialMinRating = current.minRating,
                                        initialMinPages = current.minPages,
                                        initialMaxPages = current.maxPages,
                                        initialShowExpunged = current.showExpunged,
                                        initialOnlyChinese = current.onlyChineseOverride,
                                        initialHideAi = current.hideAiOverride,
                                        initialJump = current.jump,
                                        initialRange = current.range,
                                        initialResumeCursor = current.resumeCursor,
                                        imageLookupSessionId = current.imageLookupSessionId,
                                        onBack = { popRoute() },
                                        onOpenDetail = { nextGid, nextToken, nextCover ->
                                            pushRoute(IgonsoRoute.Detail(nextGid, nextToken, nextCover))
                                        },
                                        onOpenSearchWithContext = { kw, cats, rating, minP, maxP, expunged ->
                                            pushRoute(
                                                IgonsoRoute.Search(
                                                    initialKeyword = if (kw.isBlank()) "" else "${kw.trim()} ",
                                                    categoryNames = cats.map { it.name },
                                                    minRating = rating,
                                                    minPages = minP,
                                                    maxPages = maxP,
                                                    showExpunged = expunged,
                                                )
                                            )
                                        },
                                        onOpenBookmark = { bm -> openQuickSearchBookmark(bm, preferStackedList = true) },
                                        onEditBookmark = { bm -> openEditQuickSearchBookmark(bm) },
                                        onOpenLogin = { pushRoute(IgonsoRoute.AccountLogin) },
                                    )
                                }
                            }
                        }
                    }

                    is IgonsoRoute.Detail -> {
                        val stateKey = detailStateKey(current, depth)
                        key(stateKey) {
                            saveableStateHolder.SaveableStateProvider(key = stateKey) {
                                DetailScreen(
                                    controller = controller,
                                    gid = current.gid,
                                    token = current.token,
                                    initialCoverUrl = current.coverUrl,
                                    onBack = { popRoute() },
                                    onOpenGallery = { nextGid, nextToken, nextCover ->
                                        pushRoute(IgonsoRoute.Detail(nextGid, nextToken, nextCover))
                                    },
                                    onStartRead = { detail, startPage ->
                                        controller.openReader(detail, startPage)
                                        pushRoute(IgonsoRoute.Reader)
                                    },
                                    onSearchTag = { tagQuery ->
                                        pushRoute(
                                            IgonsoRoute.GalleryList(
                                                title = formatTagDisplayTitle(tagQuery),
                                                keyword = tagQuery,
                                            )
                                        )
                                    },
                                    onOpenSearchWithQuery = { seedQuery ->
                                        pushRoute(IgonsoRoute.Search(initialKeyword = seedQuery))
                                    },
                                    onOpenLogin = { pushRoute(IgonsoRoute.AccountLogin) },
                                )
                            }
                        }
                    }

                    // ReaderScreen is 100% edge-to-edge true immersive fullscreen (handles its own insets & HUD safe areas!)
                    IgonsoRoute.Reader -> {
                        if (restoringReader || readerState.gid == 0L) {
                            LaunchedEffect(readerState.gid, restoringReader) {
                                if (readerState.gid == 0L && !restoringReader) {
                                    appVm.ensureReaderSessionRestoredIfNeeded()
                                }
                            }
                            ReaderRestoringPlaceholder(onCancel = { popRoute() })
                        } else {
                            key(readerState.gid) {
                                ReaderScreen(
                                    controller = controller,
                                    volumeKeyEvents = volumeKeyEvents,
                                    onBack = { popRoute() },
                                    onOpenLogin = { pushRoute(IgonsoRoute.AccountLogin) },
                                    onReverseImageSearchSession = { sessionId ->
                                        pushRoute(
                                            IgonsoRoute.GalleryList(
                                                title = "以图搜本结果",
                                                imageLookupSessionId = sessionId,
                                            )
                                        )
                                    },
                                    onOpenSimilarSearch = { query ->
                                        pushRoute(
                                            IgonsoRoute.GalleryList(
                                                title = formatTagDisplayTitle(query),
                                                keyword = query,
                                            )
                                        )
                                    },
                                    onOpenVersionGallery = { nextGid, nextToken ->
                                        pushRoute(IgonsoRoute.Detail(nextGid, nextToken))
                                    },
                                )
                            }
                        }
                    }

                    IgonsoRoute.NetworkLab -> Box(Modifier.fillMaxSize().systemBarsPadding()) {
                        NetworkLabScreen(
                            controller = controller,
                            onBack = { popRoute() },
                            onOpenLogin = { pushRoute(IgonsoRoute.AccountLogin) },
                        )
                    }

                    IgonsoRoute.DevConsole -> Box(Modifier.fillMaxSize().systemBarsPadding()) {
                        DevTestConsoleScreen(
                            controller = controller,
                            onBack = { popRoute() },
                            onOpenNetworkSettings = { pushRoute(IgonsoRoute.NetworkLab) },
                        )
                    }

                    IgonsoRoute.AccountLogin -> Box(Modifier.fillMaxSize().systemBarsPadding()) {
                        AccountLoginScreen(
                            controller = controller,
                            onBack = { popRoute() },
                            onOpenWebLogin = { pushRoute(IgonsoRoute.WebLogin) },
                        )
                    }

                    IgonsoRoute.WebLogin -> Box(Modifier.fillMaxSize().systemBarsPadding()) {
                        WebLoginScreen(
                            onCookiesExtracted = { raw ->
                                controller.saveCookieString(raw)
                                popRoute()
                            },
                            onBack = { popRoute() },
                        )
                    }
                }
            }

            // EhViewer-style Clipboard Gallery Link Sniffer Pill (non-intrusive, hidden inside Reader & Lock)
            val clipHint by appVm.clipboardGalleryHint.collectAsState()
            AnimatedVisibility(
                visible = clipHint != null && !isLocked && currentRoute !is IgonsoRoute.Reader,
                enter = fadeIn(tween(180)),
                exit = fadeOut(tween(150)),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(horizontal = 14.dp, vertical = if (currentRoute is IgonsoRoute.MainTabs) 72.dp else 16.dp),
            ) {
                clipHint?.let { (clipGid, clipToken, rawText) ->
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        shadowElevation = 6.dp,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 12.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(
                                Icons.Rounded.Link,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp),
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "检测到剪贴板画廊链接",
                                    color = OledColors.TextPrimary,
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                Text(
                                    text = "#$clipGid",
                                    color = OledColors.TextSecondary,
                                    fontSize = 11.sp,
                                )
                            }
                            TextButton(
                                onClick = {
                                    appVm.lastHandledClipboardText = rawText
                                    appVm.clipboardGalleryHint.value = null
                                    pushRoute(IgonsoRoute.Detail(clipGid, clipToken))
                                },
                            ) {
                                Text("打开", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                            }
                            IconButton(
                                onClick = {
                                    appVm.lastHandledClipboardText = rawText
                                    appVm.clipboardGalleryHint.value = null
                                },
                                modifier = Modifier.size(30.dp),
                            ) {
                                Icon(Icons.Rounded.Close, contentDescription = "忽略", tint = OledColors.TextSecondary, modifier = Modifier.size(16.dp))
                            }
                        }
                    }
                }
            }

            // Pure-Black OLED Privacy App Lock Curtain: instant lock on enter (zero leak), silky fade on unlock
            AnimatedVisibility(
                visible = isLocked,
                enter = EnterTransition.None,
                exit = fadeOut(tween(180)),
            ) {
                AppLockOverlay(
                    errorText = lockError,
                    onRequestUnlock = onRequestUnlock,
                )
            }
        }
    }
}

@Composable
private fun ReaderRestoringPlaceholder(onCancel: () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(OledColors.Background)
            .systemBarsPadding(),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            CircularProgressIndicator(
                color = MaterialTheme.colorScheme.primary,
                strokeWidth = 2.5.dp,
                modifier = Modifier.size(28.dp),
            )
            Text("正在恢复上次阅读进度...", color = OledColors.TextSecondary, fontSize = 13.sp)
            TextButton(onClick = onCancel) {
                Text("返回", color = OledColors.TextMuted, fontSize = 12.sp)
            }
        }
    }
}

@Composable
private fun AppLockOverlay(
    errorText: String,
    onRequestUnlock: () -> Unit,
) {
    LaunchedEffect(Unit) {
        onRequestUnlock()
    }
    val primary = MaterialTheme.colorScheme.primary
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(OledColors.Background)
            .pointerInput(Unit) {
                // Consume ALL pointer events (taps, swipes, pinches) so locked screen is 100% impenetrable
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent()
                        event.changes.forEach { it.consume() }
                    }
                }
            }
            .systemBarsPadding()
            .padding(32.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surfaceContainer,
                modifier = Modifier.size(80.dp).clip(CircleShape),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        Icons.Rounded.Fingerprint,
                        contentDescription = null,
                        tint = primary,
                        modifier = Modifier.size(40.dp),
                    )
                }
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("IGONSO", color = primary, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 2.sp)
                Text("隐私画廊已锁定", color = OledColors.TextPrimary, fontWeight = FontWeight.Bold, fontSize = 20.sp)
                Text("生物识别或系统密码验证后恢复阅读", color = OledColors.TextSecondary, fontSize = 12.sp)
            }
            if (errorText.isNotBlank()) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = OledColors.Danger.copy(alpha = 0.14f),
                ) {
                    Text(
                        text = errorText,
                        color = OledColors.Danger,
                        fontSize = 12.sp,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    )
                }
            }
            Spacer(Modifier.height(4.dp))
            Button(
                onClick = onRequestUnlock,
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.height(44.dp),
            ) {
                Text("验证身份解锁", fontWeight = FontWeight.SemiBold, fontSize = 13.5.sp)
            }
        }
    }
}
