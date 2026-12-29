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
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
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
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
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
import androidx.compose.runtime.saveable.rememberSaveable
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
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.igonso.app.data.store.IgonsoStoreJson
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
    data object Search : IgonsoRoute
    data class Detail(val gid: Long, val token: String, val coverUrl: String = "") : IgonsoRoute
    data object Reader : IgonsoRoute
    data object NetworkLab : IgonsoRoute
    data object DevConsole : IgonsoRoute
    data object AccountLogin : IgonsoRoute
    data object WebLogin : IgonsoRoute
}

@Serializable
sealed interface SavedRouteDto {
    @Serializable @SerialName("main") data object MainTabs : SavedRouteDto
    @Serializable @SerialName("search") data object Search : SavedRouteDto
    @Serializable @SerialName("detail") data class Detail(val gid: Long, val token: String, val coverUrl: String = "") : SavedRouteDto
    @Serializable @SerialName("reader") data object Reader : SavedRouteDto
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
                    IgonsoRoute.Search -> add(SavedRouteDto.Search)
                    is IgonsoRoute.Detail -> add(SavedRouteDto.Detail(r.gid, r.token, r.coverUrl))
                    IgonsoRoute.Reader -> add(SavedRouteDto.Reader)
                    IgonsoRoute.NetworkLab -> add(SavedRouteDto.NetworkLab)
                    IgonsoRoute.DevConsole -> add(SavedRouteDto.DevConsole)
                    IgonsoRoute.AccountLogin -> add(SavedRouteDto.AccountLogin)
                    IgonsoRoute.WebLogin -> Unit // Transient WebView flow never survives process death
                }
            }
        }
        val normalized = if (dtos.firstOrNull() == SavedRouteDto.MainTabs) {
            dtos.takeLast(20).let { tail ->
                if (tail.firstOrNull() == SavedRouteDto.MainTabs) tail else listOf(SavedRouteDto.MainTabs) + tail
            }
        } else {
            listOf(SavedRouteDto.MainTabs) + dtos.filter { it != SavedRouteDto.MainTabs }.takeLast(19)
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
                SavedRouteDto.Search -> IgonsoRoute.Search
                is SavedRouteDto.Detail -> IgonsoRoute.Detail(dto.gid, dto.token, dto.coverUrl)
                SavedRouteDto.Reader -> IgonsoRoute.Reader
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
        if (backStack.lastOrNull() is IgonsoRoute.Reader && controller.reader.value.gid == 0L) {
            val gid = savedStateHandle.get<Long>(KEY_READER_GID) ?: 0L
            val token = savedStateHandle.get<String>(KEY_READER_TOKEN).orEmpty()
            val savedPage = savedStateHandle.get<Int>(KEY_READER_PAGE) ?: 1
            val preferOffline = savedStateHandle.get<Boolean>(KEY_READER_OFFLINE) ?: false
            if (gid <= 0L) {
                popRoute()
            } else {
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
            if (popped is IgonsoRoute.Reader) {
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
                    appVm.controller.searchByImageBytes(
                        bytes = prepared.first,
                        fileName = prepared.second,
                        useSimilarity = true,
                    )
                    appVm.popToMainTab(MainAppTab.EXPLORE)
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
    val readerState by controller.reader.collectAsState()
    val restoringReader by appVm.isRestoringReader.collectAsState()
    val backStack = appVm.backStack
    val activeTab = appVm.activeTab
    var browseScrollTopNonce by remember { mutableIntStateOf(0) }
    var favScrollTopNonce by remember { mutableIntStateOf(0) }
    var userScrollTopNonce by remember { mutableIntStateOf(0) }
    var devConsoleUnlocked by rememberSaveable { mutableStateOf(BuildConfig.DEBUG) }
    val saveableStateHolder = rememberSaveableStateHolder()

    val currentRoute = backStack.lastOrNull() ?: IgonsoRoute.MainTabs
    val stackDepth = backStack.size

    fun detailStateKey(route: IgonsoRoute.Detail, depth: Int): String = "detail_${route.gid}_$depth"

    fun pushRoute(next: IgonsoRoute) {
        appVm.pushRoute(next)
    }

    fun popRoute() {
        val prevDepth = backStack.size
        val popped = appVm.popRoute()
        if (popped is IgonsoRoute.Detail) {
            saveableStateHolder.removeState(detailStateKey(popped, prevDepth))
        }
    }

    fun popToMainTab(tab: MainAppTab) {
        val removed = appVm.popToMainTab(tab)
        removed.forEach { (popped, depth) ->
            if (popped is IgonsoRoute.Detail) {
                saveableStateHolder.removeState(detailStateKey(popped, depth))
            }
        }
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
                            (fadeIn(tween(220)) + scaleIn(tween(220), initialScale = 0.965f)) togetherWith
                                fadeOut(tween(180))
                        }
                        fromRoute is IgonsoRoute.Reader -> {
                            fadeIn(tween(200)) togetherWith
                                (fadeOut(tween(180)) + scaleOut(tween(180), targetScale = 0.965f))
                        }
                        toDepth >= fromDepth -> {
                            (fadeIn(tween(210)) + slideInHorizontally(tween(220)) { it / 14 }) togetherWith
                                (fadeOut(tween(170)) + slideOutHorizontally(tween(180)) { -it / 24 })
                        }
                        else -> {
                            (fadeIn(tween(200)) + slideInHorizontally(tween(200)) { -it / 24 }) togetherWith
                                (fadeOut(tween(170)) + slideOutHorizontally(tween(180)) { it / 12 })
                        }
                    }
                },
                label = "igonso_nav_transition",
            ) { (current, depth) ->
                when (current) {
                    IgonsoRoute.MainTabs -> {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .systemBarsPadding(),
                        ) {
                            Crossfade(
                                targetState = activeTab,
                                animationSpec = tween(160),
                                label = "igonso_tab_crossfade",
                            ) { tab ->
                                saveableStateHolder.SaveableStateProvider(key = tab.name) {
                                    when (tab) {
                                        MainAppTab.EXPLORE -> BrowseScreen(
                                            controller = controller,
                                            scrollToTopNonce = browseScrollTopNonce,
                                            onOpenDetail = { gid, token, coverUrl ->
                                                pushRoute(IgonsoRoute.Detail(gid, token, coverUrl))
                                            },
                                            onOpenSearch = { pushRoute(IgonsoRoute.Search) },
                                            onOpenDevConsole = { pushRoute(IgonsoRoute.NetworkLab) },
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
                                            devConsoleUnlocked = devConsoleUnlocked,
                                            onUnlockDevConsole = { devConsoleUnlocked = true },
                                            onOpenLogin = { pushRoute(IgonsoRoute.AccountLogin) },
                                            onOpenLab = { pushRoute(IgonsoRoute.NetworkLab) },
                                            onOpenDevConsole = { pushRoute(IgonsoRoute.DevConsole) },
                                        )
                                    }
                                }
                            }

                            BorderlessFeatheredBottomBar(
                                selectedTab = activeTab,
                                onTabSelected = { appVm.selectMainTab(it) },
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
                                        controller.submitSearch(tagQuery)
                                        popToMainTab(MainAppTab.EXPLORE)
                                    },
                                    onOpenLogin = { pushRoute(IgonsoRoute.AccountLogin) },
                                )
                            }
                        }
                    }

                    // ReaderScreen is 100% edge-to-edge true immersive fullscreen (handles its own insets & HUD safe areas!)
                    IgonsoRoute.Reader -> {
                        if (restoringReader || readerState.gid == 0L) {
                            ReaderRestoringPlaceholder(onCancel = { popRoute() })
                        } else {
                            key(readerState.gid) {
                                ReaderScreen(
                                    controller = controller,
                                    volumeKeyEvents = volumeKeyEvents,
                                    onBack = { popRoute() },
                                    onOpenLogin = { pushRoute(IgonsoRoute.AccountLogin) },
                                    onReverseImageSearchDone = { popToMainTab(MainAppTab.EXPLORE) },
                                )
                            }
                        }
                    }

                    IgonsoRoute.NetworkLab -> Box(Modifier.fillMaxSize().systemBarsPadding()) {
                        NetworkLabScreen(
                            controller = controller,
                            showDevConsole = devConsoleUnlocked,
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
