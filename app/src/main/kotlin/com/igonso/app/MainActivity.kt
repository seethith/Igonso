package com.igonso.app

import android.Manifest
import android.app.Application
import android.app.KeyguardManager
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
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModelProvider
import com.igonso.app.ui.components.BorderlessFeatheredBottomBar
import com.igonso.app.ui.components.MainAppTab
import com.igonso.app.ui.components.specularRimBrush
import com.igonso.app.ui.screens.AccountLoginScreen
import com.igonso.app.ui.screens.BrowseScreen
import com.igonso.app.ui.screens.DetailScreen
import com.igonso.app.ui.screens.DevTestConsoleScreen
import com.igonso.app.ui.screens.FavoritesScreen
import com.igonso.app.ui.screens.NetworkLabScreen
import com.igonso.app.ui.screens.ReaderScreen
import com.igonso.app.ui.screens.SearchScreen
import com.igonso.app.ui.screens.UserCenterScreen
import com.igonso.app.ui.screens.WebLoginScreen
import com.igonso.app.ui.screens.prepareLookupImageBytes
import com.igonso.app.ui.theme.IgonsoTheme
import com.igonso.app.ui.theme.OledColors
import com.igonso.app.ui.viewmodel.IgonsoController
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Allows screens launching system photo/document pickers to suppress the 2.5s auto-lock once. */
val LocalSuppressAutoLock = staticCompositionLocalOf<() -> Unit> { {} }

/** Checks whether the device has a lockscreen PIN/pattern/biometric configured. */
val LocalCanUseDeviceAuth = staticCompositionLocalOf<() -> Boolean> { { false } }

/** Requests POST_NOTIFICATIONS on Android 13+ (once) when starting offline downloads so live progress displays. */
val LocalRequestNotificationPermission = staticCompositionLocalOf<() -> Unit> { {} }

sealed interface IgonsoRoute {
    data object MainTabs : IgonsoRoute
    data object Search : IgonsoRoute
    data class Detail(val gid: Long, val token: String, val coverUrl: String = "") : IgonsoRoute
    data object Reader : IgonsoRoute
    data object NetworkLab : IgonsoRoute
    data object DevConsole : IgonsoRoute
    data object AccountLogin : IgonsoRoute
    data object WebLogin : IgonsoRoute
}

class IgonsoAppViewModel(application: Application) : AndroidViewModel(application) {
    val controller: IgonsoController = IgonsoController((application as IgonsoApplication).engine)

    // Survives Activity recreation (rotation / fold / orientation lock) so navigation & App Lock NEVER reset!
    val backStack = mutableStateListOf<IgonsoRoute>(IgonsoRoute.MainTabs)
    var activeTab by mutableStateOf(MainAppTab.EXPLORE)

    val isAppLocked = MutableStateFlow(false)
    val lockErrorMessage = MutableStateFlow("")
    var pendingExternalIntent: Intent? = null
    var needsInitialLockCheck: Boolean = true
    var backgroundedAtElapsedMs: Long = 0L
    var suppressLockUntilElapsedMs: Long = 0L

    override fun onCleared() {
        controller.dispose()
        super.onCleared()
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
                    if (appVm.backStack.lastOrNull() != route) {
                        appVm.backStack.add(route)
                    }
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
                            if (appVm.backStack.lastOrNull() != IgonsoRoute.Reader) {
                                appVm.backStack.add(IgonsoRoute.Reader)
                            }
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
                    appVm.controller.searchByImageBytes(
                        bytes = prepared.first,
                        fileName = prepared.second,
                        useSimilarity = true,
                    )
                    appVm.activeTab = MainAppTab.EXPLORE
                    appVm.backStack.clear()
                    appVm.backStack.add(IgonsoRoute.MainTabs)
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
        appVm = ViewModelProvider(
            this,
            ViewModelProvider.AndroidViewModelFactory.getInstance(application),
        )[IgonsoAppViewModel::class.java]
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
                        if (errorCode == BiometricPrompt.BIOMETRIC_ERROR_NO_BIOMETRICS ||
                            errorCode == BiometricPrompt.BIOMETRIC_ERROR_NO_DEVICE_CREDENTIAL ||
                            errorCode == BiometricPrompt.BIOMETRIC_ERROR_HW_NOT_PRESENT
                        ) {
                            // Never trap user if device security was removed externally
                            appVm.isAppLocked.value = false
                            appVm.lockErrorMessage.value = ""
                            consumePendingExternalIntentIfUnlocked()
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
                            if (errorCode != BiometricPrompt.BIOMETRIC_ERROR_USER_CANCELED &&
                                errorCode != BiometricPrompt.BIOMETRIC_ERROR_CANCELED
                            ) {
                                appVm.lockErrorMessage.value = errString?.toString().orEmpty()
                            }
                        }
                    },
                )
            }.onFailure {
                appVm.lockErrorMessage.value = "生物识别调用失败，请重试（${t.message ?: "ROM 错误"}）"
            }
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
    val backStack = appVm.backStack
    val activeTab = appVm.activeTab
    var browseScrollTopNonce by remember { mutableIntStateOf(0) }
    var favScrollTopNonce by remember { mutableIntStateOf(0) }
    var userScrollTopNonce by remember { mutableIntStateOf(0) }
    val saveableStateHolder = rememberSaveableStateHolder()

    val currentRoute = backStack.lastOrNull() ?: IgonsoRoute.MainTabs

    fun detailStateKey(route: IgonsoRoute.Detail, depth: Int): String = "detail_${route.gid}_$depth"

    fun pushRoute(next: IgonsoRoute) {
        if (backStack.lastOrNull() != next) {
            backStack.add(next)
        }
    }

    fun popRoute() {
        if (backStack.size > 1) {
            val popped = backStack.removeAt(backStack.lastIndex)
            if (popped is IgonsoRoute.Detail) {
                saveableStateHolder.removeState(detailStateKey(popped, backStack.size + 1))
            }
        } else if (appVm.activeTab != MainAppTab.EXPLORE) {
            appVm.activeTab = MainAppTab.EXPLORE
        }
    }

    fun popToMainTab(tab: MainAppTab) {
        appVm.activeTab = tab
        for (i in backStack.lastIndex downTo 1) {
            val popped = backStack[i]
            if (popped is IgonsoRoute.Detail) {
                saveableStateHolder.removeState(detailStateKey(popped, i + 1))
            }
        }
        backStack.clear()
        backStack.add(IgonsoRoute.MainTabs)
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
            when (val current = currentRoute) {
                IgonsoRoute.MainTabs -> {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .systemBarsPadding(),
                    ) {
                        saveableStateHolder.SaveableStateProvider(key = activeTab.name) {
                            when (activeTab) {
                                MainAppTab.EXPLORE -> BrowseScreen(
                                    controller = controller,
                                    scrollToTopNonce = browseScrollTopNonce,
                                    onOpenDetail = { gid, token, coverUrl ->
                                        pushRoute(IgonsoRoute.Detail(gid, token, coverUrl))
                                    },
                                    onOpenSearch = { pushRoute(IgonsoRoute.Search) },
                                    onOpenDevConsole = { pushRoute(IgonsoRoute.DevConsole) },
                                    onOpenLogin = { pushRoute(IgonsoRoute.AccountLogin) },
                                )
                                MainAppTab.FAVORITES -> FavoritesScreen(
                                    controller = controller,
                                    scrollToTopNonce = favScrollTopNonce,
                                    onOpenDetail = { gid, token, coverUrl ->
                                        pushRoute(IgonsoRoute.Detail(gid, token, coverUrl))
                                    },
                                    onOpenOfflineRead = { task, startPage ->
                                        controller.openOfflineReader(task, startPage)
                                        pushRoute(IgonsoRoute.Reader)
                                    },
                                    onOpenBookmark = { bm ->
                                        controller.openBookmarkDirectly(
                                            bookmark = bm,
                                            onOpenReaderRoute = { pushRoute(IgonsoRoute.Reader) },
                                            onOpenDetailFallback = { g, t, c -> pushRoute(IgonsoRoute.Detail(g, t, c)) },
                                        )
                                    },
                                    onOpenLogin = { pushRoute(IgonsoRoute.AccountLogin) },
                                )
                                MainAppTab.USER -> UserCenterScreen(
                                    controller = controller,
                                    scrollToTopNonce = userScrollTopNonce,
                                    onOpenLogin = { pushRoute(IgonsoRoute.AccountLogin) },
                                    onOpenLab = { pushRoute(IgonsoRoute.NetworkLab) },
                                    onOpenDevConsole = { pushRoute(IgonsoRoute.DevConsole) },
                                )
                            }
                        }

                        BorderlessFeatheredBottomBar(
                            selectedTab = activeTab,
                            onTabSelected = { appVm.activeTab = it },
                            onActiveTabReselected = {
                                when (activeTab) {
                                    MainAppTab.EXPLORE -> browseScrollTopNonce++
                                    MainAppTab.FAVORITES -> favScrollTopNonce++
                                    MainAppTab.USER -> userScrollTopNonce++
                                }
                            },
                            modifier = Modifier.align(Alignment.BottomCenter),
                        )
                    }
                }

                IgonsoRoute.Search -> Box(Modifier.fillMaxSize().systemBarsPadding()) {
                    SearchScreen(
                        controller = controller,
                        onBack = { popRoute() },
                        onSearchSubmitted = { popToMainTab(MainAppTab.EXPLORE) },
                        onOpenGallery = { nextGid, nextToken, nextCover ->
                            pushRoute(IgonsoRoute.Detail(nextGid, nextToken, nextCover))
                        },
                    )
                }

                is IgonsoRoute.Detail -> {
                    val stateKey = detailStateKey(current, backStack.size)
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
                                    controller.submitSearch(tagQuery)
                                    popToMainTab(MainAppTab.EXPLORE)
                                },
                            )
                        }
                    }
                }

                // ReaderScreen is 100% edge-to-edge true immersive fullscreen (handles its own insets & HUD safe areas!)
                IgonsoRoute.Reader -> ReaderScreen(
                    controller = controller,
                    volumeKeyEvents = volumeKeyEvents,
                    onBack = { popRoute() },
                    onOpenLogin = { pushRoute(IgonsoRoute.AccountLogin) },
                    onReverseImageSearchDone = { popToMainTab(MainAppTab.EXPLORE) },
                )

                IgonsoRoute.NetworkLab -> Box(Modifier.fillMaxSize().systemBarsPadding()) {
                    NetworkLabScreen(
                        controller = controller,
                        onBack = { popRoute() },
                        onOpenWebLogin = { pushRoute(IgonsoRoute.WebLogin) },
                        onOpenDevConsole = { pushRoute(IgonsoRoute.DevConsole) },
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

            // Pure-Black OLED Privacy App Lock Curtain with full touch-pass-through blocking
            if (isLocked) {
                AppLockOverlay(
                    errorText = lockError,
                    onRequestUnlock = onRequestUnlock,
                )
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
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.primaryContainer,
                border = BorderStroke(1.dp, specularRimBrush(accent = MaterialTheme.colorScheme.primary)),
                modifier = Modifier.size(76.dp).clip(CircleShape),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        Icons.Rounded.Fingerprint,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(40.dp),
                    )
                }
            }
            Text("Igonso 已锁定", color = OledColors.TextPrimary, fontWeight = FontWeight.Bold, fontSize = 20.sp)
            Text("隐私应用锁保护中，验证身份后继续阅读", color = OledColors.TextSecondary, fontSize = 12.sp)
            if (errorText.isNotBlank()) {
                Text(errorText, color = OledColors.Danger, fontSize = 12.sp)
            }
            Spacer(Modifier.height(6.dp))
            Button(
                onClick = onRequestUnlock,
                shape = RoundedCornerShape(12.dp),
            ) {
                Text("点击验证解锁", fontWeight = FontWeight.SemiBold)
            }
        }
    }
}
