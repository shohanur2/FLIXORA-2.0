package com.example.flixora20

import com.example.flixora20.data.FlixoraHomeSection
import com.example.flixora20.data.FlixoraMediaItem
import com.example.flixora20.data.SparkBoxCoreRepository
import com.example.flixora20.data.ComingSoonRequestRepository
import android.os.Bundle
import android.Manifest
import android.content.pm.PackageManager
import android.widget.Toast
import android.app.PictureInPictureParams
import android.content.res.Configuration
import android.os.Build
import android.util.Rational
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.common.Player
import android.content.Context
import androidx.activity.ComponentActivity
import androidx.core.view.WindowCompat
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.Canvas
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.draw.drawBehind
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalContext
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import coil.imageLoader
import coil.request.CachePolicy
import coil.request.ImageRequest
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.distinctUntilChanged
import androidx.compose.runtime.snapshotFlow
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.blur
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.foundation.Image
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import java.util.Calendar
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.google.mlkit.vision.codescanner.GmsBarcodeScanning
import com.google.mlkit.vision.codescanner.GmsBarcodeScannerOptions
import com.google.mlkit.vision.barcode.common.Barcode
import org.json.JSONObject
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton

private val RobotoSlabFont = FontFamily(
    Font(R.font.roboto_slab_variable, FontWeight.W100),
    Font(R.font.roboto_slab_variable, FontWeight.W200),
    Font(R.font.roboto_slab_variable, FontWeight.W300),
    Font(R.font.roboto_slab_variable, FontWeight.W400),
    Font(R.font.roboto_slab_variable, FontWeight.W500),
    Font(R.font.roboto_slab_variable, FontWeight.W600),
    Font(R.font.roboto_slab_variable, FontWeight.W700),
    Font(R.font.roboto_slab_variable, FontWeight.W800),
    Font(R.font.roboto_slab_variable, FontWeight.W900)
)
private val RobotoFont = RobotoSlabFont
private val OpenSansFont = RobotoSlabFont
private val BlackOpsOneFont = FontFamily(Font(R.font.black_ops_one_regular))

private val Background = Color(0xFF080808)
private val Panel = Color(0xFF191919)
private val Accent = Color(0xFFFFFFFF)
private val MainText = Color(0xFFFFFFFF)
private val MutedText = Color(0xFF9A9A9A)
private val NavigationPanel = Color(0xFF181818)
private val NavigationGold = Color(0xFFD6AD45)
private val NavigationGoldLight = Color(0xFFF2CF75)
private val NavigationInactive = Color(0x99FFFFFF)
private val NavigationDivider = Color(0x1AFFFFFF)

@Composable
internal fun FlixoraGoldenRating(
    value: String,
    fontSize: androidx.compose.ui.unit.TextUnit,
    modifier: Modifier = Modifier
) {
    Text(
        text = "★ $value",
        modifier = modifier,
        style = androidx.compose.ui.text.TextStyle(
            brush = Brush.linearGradient(
                listOf(
                    Color(0xFFFFF3C4),
                    Color(0xFFFFD76A),
                    Color(0xFFD6AD45),
                    Color(0xFFFFE9A3),
                    Color(0xFFB8860B)
                )
            ),
            fontSize = fontSize,
            fontWeight = FontWeight.Bold,
            shadow = androidx.compose.ui.graphics.Shadow(
                color = Color(0x99D6AD45),
                blurRadius = 7f
            )
        )
    )
}

class MainActivity : ComponentActivity() {
    private val refreshRateController by lazy { FlixoraRefreshRateController(this) }
    private var refreshConnectivity: (() -> Unit)? = null
    private var miniPlayerActive = false
    private var activePlayer: ExoPlayer? = null
    private var systemPipModeChanged: ((Boolean) -> Unit)? = null
    private var notificationNavigation: (() -> Unit)? = null

    fun setNotificationNavigation(action: (() -> Unit)?) {
        notificationNavigation = action
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent.getBooleanExtra("flixora_open_downloads", false)) notificationNavigation?.invoke()
    }

    fun setMiniPlayerActive(active: Boolean) {
        miniPlayerActive = active
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val params = PictureInPictureParams.Builder()
                .setAspectRatio(Rational(16, 9))
                .setAutoEnterEnabled(active)
                .build()
            setPictureInPictureParams(params)
        }
    }

    fun setActivePlayer(player: ExoPlayer?) {
        activePlayer = player
    }

    private fun keepScreenAwakeWhileAppIsVisible() {
        if (!isFinishing && !isDestroyed) {
            window.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    fun shouldStartPlayback(): Boolean {
        return miniPlayerActive || isInPictureInPictureMode ||
            lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED)
    }

    override fun onPause() {
        refreshRateController.stop()
        if (!miniPlayerActive && !isInPictureInPictureMode) activePlayer?.pause()
        super.onPause()
    }

    override fun onUserLeaveHint() {
        if (miniPlayerActive && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val params = PictureInPictureParams.Builder()
                .setAspectRatio(Rational(16, 9))
                .build()
            enterPictureInPictureMode(params)
        }
        super.onUserLeaveHint()
    }

    override fun onStop() {
        // If the system PiP window is dismissed or PiP could not be entered,
        // do not leave a hidden mini-player running in the background.
        if (miniPlayerActive && !isInPictureInPictureMode) activePlayer?.pause()
        window.clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        super.onStop()
    }

    override fun onPictureInPictureModeChanged(
        isInPictureInPictureMode: Boolean,
        newConfig: Configuration
    ) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        systemPipModeChanged?.invoke(isInPictureInPictureMode)
        if (isInPictureInPictureMode) keepScreenAwakeWhileAppIsVisible()
    }

    override fun onResume() {
        super.onResume()
        refreshRateController.start()
        keepScreenAwakeWhileAppIsVisible()
        window.decorView.postDelayed({ refreshConnectivity?.invoke() }, 1_200L)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        FlixoraNotifications.createChannels(this)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        window.statusBarColor = android.graphics.Color.TRANSPARENT
        window.navigationBarColor = android.graphics.Color.TRANSPARENT
        setContent {
            var authState by remember { mutableStateOf<FlixoraAuthState?>(null) }
            var authChecked by remember { mutableStateOf(false) }
            LaunchedEffect(Unit) {
                authState = FlixoraAuthRepository.restore(this@MainActivity)
                authChecked = true
            }
            val telemetryScope = rememberCoroutineScope()
            DisposableEffect(authState) {
                if (authState?.mode == "signed_in") {
                    val observer = LifecycleEventObserver { _, event ->
                        if (event == Lifecycle.Event.ON_START) {
                            telemetryScope.launch {
                                FlixoraAuthRepository.syncUsageTelemetry(this@MainActivity)
                            }
                        }
                    }
                    lifecycle.addObserver(observer)
                    onDispose { lifecycle.removeObserver(observer) }
                } else {
                    onDispose { }
                }
            }
            var isSystemPipMode by remember { mutableStateOf(isInPictureInPictureMode) }
            systemPipModeChanged = { active -> isSystemPipMode = active }
            var hasValidatedInternet by remember { mutableStateOf(OfflineConnectivity.hasValidatedInternet(this@MainActivity)) }
            refreshConnectivity = {
                hasValidatedInternet = OfflineConnectivity.hasValidatedInternet(this@MainActivity)
            }
            LaunchedEffect(Unit) {
                while (true) {
                    val isAppResumed = lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
                    if (isAppResumed) {
                        hasValidatedInternet = OfflineConnectivity.hasValidatedInternet(this@MainActivity)
                    }
                    // Connectivity is also refreshed immediately in onResume().
                    // Avoid waking the CPU every two seconds, especially in background.
                    delay(if (isAppResumed) 15_000L else 60_000L)
                }
            }
            MaterialTheme {
                Surface(modifier = Modifier.fillMaxSize(), color = Background) {
                    CompositionLocalProvider(
                        androidx.compose.material3.LocalTextStyle provides
                            androidx.compose.material3.LocalTextStyle.current.copy(fontFamily = RobotoFont)
                    ) {
                        when {
                            !authChecked -> Box(
                                Modifier.fillMaxSize().background(Background),
                                contentAlignment = Alignment.Center
                            ) {
                                androidx.compose.material3.CircularProgressIndicator(color = NavigationGold)
                            }
                            authState == null -> FlixoraLoginScreen(
                                onAuthenticated = { state -> authState = state }
                            )
                            else -> Box(Modifier.fillMaxSize()) {
                                HomeScreen(
                                    hasValidatedInternet = hasValidatedInternet,
                                    isSystemPipMode = isSystemPipMode,
                                    authState = authState!!,
                                    onLogout = {
                                        FlixoraAuthRepository.logout(this@MainActivity)
                                        authState = null
                                    },
                                    onOpenLogin = {
                                        FlixoraAuthRepository.logout(this@MainActivity)
                                        authState = null
                                    },
                                    onRetryConnectivity = {
                                        hasValidatedInternet = OfflineConnectivity.hasValidatedInternet(this@MainActivity)
                                    },
                                    onUsernameChanged = { updated -> authState = authState?.copy(username = updated) }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun OfflineStatusBanner(
    onRetry: () -> Unit,
    onWifiSettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(horizontal = 12.dp, vertical = 8.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(Color(0xFF19150B))
            .border(1.dp, NavigationGold.copy(alpha = 0.55f), RoundedCornerShape(14.dp))
            .padding(horizontal = 14.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier.size(8.dp).clip(CircleShape).background(NavigationGold)
        )
        Spacer(Modifier.width(9.dp))
        Column(Modifier.weight(1f)) {
            Text("You're offline", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold)
            Text("Some features may be unavailable", color = Color(0xFFBDB5A2), fontSize = 11.sp)
        }
        Text(
            "Retry",
            color = NavigationGoldLight,
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.clickable(onClick = onRetry).padding(horizontal = 8.dp, vertical = 8.dp)
        )
        Text(
            "Wi-Fi",
            color = Color.White,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.clickable(onClick = onWifiSettings).padding(start = 8.dp, top = 8.dp, bottom = 8.dp)
        )
    }
}

@Composable
private fun HomeScreen(
    hasValidatedInternet: Boolean,
    isSystemPipMode: Boolean,
    authState: FlixoraAuthState,
    onLogout: () -> Unit,
    onOpenLogin: () -> Unit,
    onRetryConnectivity: () -> Unit,
    onUsernameChanged: (String) -> Unit
) {
    val context = LocalContext.current
    val homeListState = rememberLazyListState()
    val isHomeScrolling = homeListState.isScrollInProgress
    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            com.google.firebase.messaging.FirebaseMessaging.getInstance().token
                .addOnSuccessListener { FlixoraDeviceRegistration.register(context, it) }
        } else {
            Toast.makeText(
                context,
                "Notifications permission was not granted.",
                Toast.LENGTH_LONG
            ).show()
        }
    }
    val categories = listOf("Movies", "Anime", "Web Series", "Drama", "TV Shows")
    var selectedCategory by remember { mutableIntStateOf(-1) }
    var selectedBrowseCategory by remember { mutableStateOf<String?>(null) }
    var selectedPlatform by remember { mutableStateOf<String?>(null) }
    val initialSelectedNavigation = if ((LocalContext.current as? MainActivity)?.intent?.getBooleanExtra("flixora_open_downloads", false) == true) 3 else 0
    var selectedNavigation by remember { mutableIntStateOf(initialSelectedNavigation) }
    var showMeSettings by remember { mutableStateOf(false) }
    var returnToMeFromSaved by remember { mutableStateOf(false) }
    var searchText by remember { mutableStateOf("") }
    var showSearch by remember { mutableStateOf(false) }
    var showSearchResultsPage by remember { mutableStateOf(false) }
    var searchReturnCategory by remember { mutableIntStateOf(-1) }
    var showOfflineSection by remember { mutableStateOf(false) }
    var homeSections by remember { mutableStateOf<List<FlixoraHomeSection>>(emptyList()) }
    var feedError by remember { mutableStateOf<String?>(null) }
    var selectedItem by remember { mutableStateOf<FlixoraMediaItem?>(null) }
    var offlinePlaybackFile by remember { mutableStateOf<String?>(null) }
    var selectedComingSoon by remember { mutableStateOf(false) }
    var showPlayer by remember { mutableStateOf(false) }
    val isHomeSurface = selectedNavigation == 0 && selectedCategory < 0 &&
        selectedBrowseCategory == null && !showSearch && selectedItem == null &&
        !showPlayer && !showMeSettings && !showOfflineSection
    var miniPlayerSession by remember { mutableStateOf<FlixoraMiniPlayerSession?>(null) }
    var restoredMiniPlayer by remember { mutableStateOf<FlixoraMiniPlayerSession?>(null) }
    val hostActivity = LocalContext.current as? MainActivity
    hostActivity?.setNotificationNavigation {
        selectedNavigation = 3
        selectedItem = null
        selectedComingSoon = false
        showPlayer = false
        showSearch = false
        showMeSettings = false
    }
    val expandMiniPlayer: (FlixoraMiniPlayerSession) -> Unit = { session ->
        miniPlayerSession = null
        restoredMiniPlayer = session
        selectedItem = session.item
        selectedComingSoon = false
        showPlayer = true
        hostActivity?.setMiniPlayerActive(false)
        hostActivity?.setActivePlayer(session.player)
    }
    val closeMiniPlayer: (FlixoraMiniPlayerSession) -> Unit = { session ->
        miniPlayerSession = null
        session.player.pause()
        session.player.release()
        hostActivity?.setMiniPlayerActive(false)
        hostActivity?.setActivePlayer(null)
    }
    var searchResults by remember { mutableStateOf<List<FlixoraMediaItem>?>(null) }
    var searchLoading by remember { mutableStateOf(false) }
    var searchError by remember { mutableStateOf<String?>(null) }
    var activeSearchRequest by remember { mutableIntStateOf(0) }
    var activeSearchJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    LaunchedEffect(hasValidatedInternet) {
        if (!hasValidatedInternet) {
            activeSearchJob?.cancel()
            activeSearchRequest += 1
            searchResults = null
            searchLoading = false
            searchError = null
        }
    }
    var pendingTvPairing by remember { mutableStateOf<Pair<String, String>?>(null) }
    var tvPairingBusy by remember { mutableStateOf(false) }
    var tvPairingResult by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val keyboard = LocalSoftwareKeyboardController.current
    val appContext = LocalContext.current.applicationContext
    var showAppUpdateDialog by remember {
        mutableStateOf(!FlixoraUpdateSession.dismissedThisLaunch)
    }
    val openTvScanner: () -> Unit = {
        if (authState.mode != "signed_in") {
            onOpenLogin()
        } else {
            val options = GmsBarcodeScannerOptions.Builder()
                .setBarcodeFormats(Barcode.FORMAT_QR_CODE)
                .build()
            GmsBarcodeScanning.getClient(appContext, options).startScan()
                .addOnSuccessListener { barcode ->
                    val raw = barcode.rawValue.orEmpty()
                    val payload = runCatching { JSONObject(raw) }.getOrNull()
                    val sessionId = payload?.optString("session_id").orEmpty()
                    val secret = payload?.optString("secret").orEmpty()
                    if (payload?.optString("type") == "flixora_tv_login" &&
                        sessionId.isNotBlank() && secret.length in 40..60
                    ) {
                        pendingTvPairing = sessionId to secret
                    } else {
                        Toast.makeText(appContext, "This is not a valid FLIXORA TV QR code.", Toast.LENGTH_LONG).show()
                    }
                }
                .addOnFailureListener { error ->
                    Toast.makeText(
                        appContext,
                        error.localizedMessage ?: "Could not open the QR scanner.",
                        Toast.LENGTH_LONG
                    ).show()
                }
        }
    }
    var savedItems by remember { mutableStateOf(SavedMediaRepository.load(appContext)) }
    var savedIds by remember { mutableStateOf(savedItems.map { it.id }.toSet()) }
    val refreshSavedItems = {
        val refreshed = SavedMediaRepository.hydrate(
            appContext,
            homeSections.flatMap { it.items }
        )
        savedItems = refreshed
        savedIds = refreshed.map { it.id }.toSet()
    }
    LaunchedEffect(homeSections) { refreshSavedItems() }

    // Silently check once per app process; only a genuinely newer release opens a popup.
    if (
        showAppUpdateDialog &&
        selectedNavigation == 0 &&
        selectedItem == null &&
        selectedBrowseCategory == null &&
        !showSearch &&
        !showMeSettings &&
        !showOfflineSection &&
        !showPlayer
    ) {
        FlixoraAppUpdateDialog(
            autoCheck = true,
            onDismiss = {
                FlixoraUpdateSession.dismissedThisLaunch = true
                showAppUpdateDialog = false
            }
        )
    }

    val showOfflineMessage = {
        showOfflineSection = true
    }
    val openHomeItem: (FlixoraMediaItem) -> Unit = { item ->
        if (!hasValidatedInternet) {
            showOfflineMessage()
        } else {
            selectedItem = item
            selectedComingSoon = isComingSoonItem(item)
            showPlayer = false
        }
    }
    val navPulseTransition = rememberInfiniteTransition(label = "flixoraLogoPulse")
    val navPulse by navPulseTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1900),
            repeatMode = RepeatMode.Reverse
        ),
        label = "flixoraLogoPulseValue"
    )
    var heroZoomTarget by remember { mutableStateOf(1f) }
    val heroZoom by animateFloatAsState(
        targetValue = heroZoomTarget,
        animationSpec = tween(durationMillis = 7000),
        label = "flixoraHeroZoom"
    )
    val navigateToSector: (Int) -> Unit = { index ->
        returnToMeFromSaved = false
        selectedNavigation = index.coerceIn(0, 4)
        showMeSettings = false
        selectedBrowseCategory = null
        selectedCategory = -1
        showSearch = false
        showSearchResultsPage = false
        searchText = ""
        searchResults = null
        searchLoading = false
        searchError = null
        keyboard?.hide()
    }

    BackHandler(
        enabled = showOfflineSection || showPlayer || selectedItem != null || showSearch || searchText.isNotBlank() ||
            selectedCategory >= 0 || selectedBrowseCategory != null || selectedPlatform != null || selectedNavigation != 0
    ) {
        when {
            showOfflineSection -> { showOfflineSection = false }
            // Keep the platform hub composed underneath poster details and playback.
            // Back unwinds Player -> Details -> Platform Hub -> Home in that order.
            showPlayer -> {
                if (offlinePlaybackFile != null) {
                    selectedItem = null
                    offlinePlaybackFile = null
                    showPlayer = false
                } else {
                    showPlayer = false
                }
            }
            selectedItem != null -> { selectedItem = null; selectedComingSoon = false }
            selectedPlatform != null -> { selectedPlatform = null }
            showSearch -> {
                showSearch = false
                showSearchResultsPage = false
                selectedCategory = searchReturnCategory
                searchText = ""
                searchResults = null
                searchError = null
                searchLoading = false
                keyboard?.hide()
            }
            searchText.isNotBlank() -> {
                searchText = ""
                searchResults = null
                searchError = null
                searchLoading = false
                keyboard?.hide()
            }
            showMeSettings -> showMeSettings = false
            selectedBrowseCategory != null -> { selectedBrowseCategory = null; selectedNavigation = 0 }
            selectedCategory >= 0 -> selectedCategory = -1
            selectedNavigation != 0 -> {
                if (selectedNavigation == 2 && returnToMeFromSaved) {
                    selectedNavigation = 4
                    returnToMeFromSaved = false
                } else {
                    selectedNavigation = 0
                    selectedBrowseCategory = null
                }
            }
        }
    }


    LaunchedEffect(Unit) {
        val cached = SparkBoxCoreRepository.loadCachedHome(appContext)
        if (cached.isNotEmpty()) {
            homeSections = cached
            feedError = null
        }
        if (!hasValidatedInternet && cached.isEmpty()) {
            feedError = "offline"
        }
    }

    LaunchedEffect(hasValidatedInternet) {
        if (!hasValidatedInternet) {
            if (homeSections.isEmpty()) feedError = "offline"
            return@LaunchedEffect
        }
        runCatching {
            SparkBoxCoreRepository.setSafeContentFilter()
            SparkBoxCoreRepository.refreshHome(appContext)
        }.onSuccess {
            homeSections = it
            feedError = null
        }.onFailure {
            if (homeSections.isEmpty()) feedError = "unavailable"
        }
    }

    if (showOfflineSection) {
        OfflineSectionScreen(
            onRetry = {
                onRetryConnectivity()
                if (OfflineConnectivity.hasValidatedInternet(appContext)) showOfflineSection = false
            },
            onSettings = { OfflineConnectivity.openWifiSettings(appContext) },
            onBack = { showOfflineSection = false }
        )
        return
    }

    if (selectedItem != null) {
        val currentItem = selectedItem!!
        if (selectedComingSoon) {
            val recommendations = remember(homeSections, currentItem.id) {
                homeSections.filter { !it.isBanner }.flatMap { section ->
                    section.items.map { if (it.sourceSection.isBlank()) it.copy(sourceSection = section.title) else it }
                }.distinctBy { it.id }
                    .filter { it.id != currentItem.id && !isComingSoonItem(it) }
            }
            ComingSoonScreen(
                item = currentItem,
                recommendations = recommendations,
                onBack = { selectedItem = null; selectedComingSoon = false },
                onItemClick = { next ->
                    if (!hasValidatedInternet) {
                        showOfflineSection = true
                    } else {
                        selectedItem = next
                        selectedComingSoon = isComingSoonItem(next)
                        showPlayer = false
                    }
                }
            )
        } else if (showPlayer) {
            MovieBoxPlayerScreen(
                item = currentItem,
                offlineFilePath = offlinePlaybackFile,
                onBack = {
                    if (offlinePlaybackFile != null) {
                        selectedItem = null
                        offlinePlaybackFile = null
                        showPlayer = false
                    } else {
                        refreshSavedItems()
                        showPlayer = false
                    }
                },
                onItemClick = { next ->
                    if (!hasValidatedInternet) {
                        showOfflineSection = true
                    } else {
                        selectedItem = next
                        selectedComingSoon = isComingSoonItem(next)
                        showPlayer = false
                    }
                },
                isOnline = hasValidatedInternet,
                onPlaybackProgress = { media, position, duration, season, episode ->
                    FlixoraWatchHistory.update(appContext, media, position, duration, season, episode)
                },
                existingSession = restoredMiniPlayer,
                onRestoreConsumed = { restoredMiniPlayer = null },
                onMinimize = { session ->
                    miniPlayerSession = session
                    // Keep the previous Details page visible beneath the mini player.
                    // The phone Back action then returns to Home without closing PiP.
                    showPlayer = false
                    hostActivity?.setMiniPlayerActive(true)
                    hostActivity?.setActivePlayer(session.player)
                },
                onOpenDownloads = {
                    showPlayer = false
                    selectedItem = null
                    selectedNavigation = 3
                }
            )
        } else {
            MovieBoxDetailsScreen(
                item = currentItem,
                onBack = { selectedItem = null; selectedComingSoon = false },
                onPlay = {
                    if (!hasValidatedInternet) {
                        showOfflineMessage()
                    } else {
                    val activeMini = miniPlayerSession
                    if (activeMini != null && activeMini.item.id == currentItem.id) {
                        expandMiniPlayer(activeMini)
                    } else {
                        // Match FLIXORA's original flow: warm the play-detail,
                        // season and stream requests before entering the Player.
                        SparkBoxCoreRepository.prewarmPlayback(currentItem)
                        activeMini?.let { session ->
                            session.player.pause()
                            session.player.release()
                            miniPlayerSession = null
                            hostActivity?.setMiniPlayerActive(false)
                            hostActivity?.setActivePlayer(null)
                        }
                        showPlayer = true
                    }
                    }
                }
            )
        }
        MiniPlayerLayer(
            session = miniPlayerSession,
            isSystemPipMode = isSystemPipMode,
            onExpand = expandMiniPlayer,
            onClose = closeMiniPlayer
        )
        return
    }

    if (selectedPlatform != null) {
        PlatformHubScreen(
            platform = selectedPlatform!!,
            sections = homeSections,
            onBack = { selectedPlatform = null },
            onItemClick = { openHomeItem(it) }
        )
        MiniPlayerLayer(session = miniPlayerSession, isSystemPipMode = isSystemPipMode, onExpand = expandMiniPlayer, onClose = closeMiniPlayer)
        return
    }

    if (selectedBrowseCategory != null) {
        BrowseSectorScreen(
            sections = homeSections,
            initialCategory = selectedBrowseCategory!!,
            onBack = { selectedBrowseCategory = null; selectedNavigation = 0 },
            onItemClick = { if (hasValidatedInternet) { selectedBrowseCategory = null; openHomeItem(it) } else showOfflineMessage() },
            navigationBar = {
                BottomNavigationBar(selectedNavigation = selectedNavigation, pulse = navPulse, onNavigate = navigateToSector)
            }
        )
        MiniPlayerLayer(
            session = miniPlayerSession,
            isSystemPipMode = isSystemPipMode,
            onExpand = expandMiniPlayer,
            onClose = closeMiniPlayer
        )
        return
    }

    if (showSearch) {
        SearchScreen(
            sections = homeSections,
            showResultsPage = showSearchResultsPage,
            onShowResultsPageChange = { showSearchResultsPage = it },
            searchText = searchText,
            onSearchTextChange = { value ->
                searchText = value
                searchResults = null
                searchError = null
            },
            searchResults = searchResults,
            searchLoading = searchLoading,
            searchError = searchError,
            onSearch = { query ->
                val normalizedQuery = query.trim()
                if (normalizedQuery.length >= 2) {
                    if (!hasValidatedInternet) {
                        activeSearchJob?.cancel()
                        searchResults = null
                        searchLoading = false
                        searchError = null
                    } else {
                        activeSearchRequest += 1
                        val requestId = activeSearchRequest
                        activeSearchJob?.cancel()
                        searchLoading = true
                        searchError = null
                        activeSearchJob = scope.launch {
                        try {
                            // Resolve common misspellings through the native title suggestion
                            // endpoint, then merge exact and suggested-title results.
                            val suggestedTitles = runCatching {
                                SparkBoxCoreRepository.suggest(normalizedQuery)
                            }.getOrDefault(emptyList())
                            val candidateQueries = (suggestedTitles.take(3) + normalizedQuery)
                                .map { it.trim() }
                                .filter { it.length >= 2 }
                                .distinctBy { it.lowercase() }
                            val collected = linkedMapOf<String, FlixoraMediaItem>()
                            for (candidate in candidateQueries) {
                                val batch = runCatching {
                                    SparkBoxCoreRepository.searchItems(candidate, 1, 30)
                                }.getOrDefault(emptyList())
                                batch.forEach { collected.putIfAbsent(it.id, it) }
                                if (collected.size >= 60) break
                            }
                            val results = collected.values
                                .sortedWith(
                                    compareByDescending<FlixoraMediaItem> {
                                        searchTitleMatchScore(normalizedQuery, it.title)
                                    }.thenByDescending {
                                        it.sourceSection.contains("trending", true) ||
                                            it.sourceSection.contains("popular", true)
                                    }.thenByDescending {
                                        it.rating.toDoubleOrNull() ?: 0.0
                                    }
                                )
                            if (requestId == activeSearchRequest) {
                                searchResults = results
                                searchError = null
                            }
                        } catch (error: kotlinx.coroutines.CancellationException) {
                            throw error
                        } catch (error: Exception) {
                            if (requestId == activeSearchRequest) {
                                searchError = error.message ?: "Search failed"
                            }
                        } finally {
                            if (requestId == activeSearchRequest) searchLoading = false
                        }
                    }
                    }
                }
            },
            onItemClick = { if (hasValidatedInternet) openHomeItem(it) else showOfflineMessage() },
            onBack = {
                showSearch = false
                showSearchResultsPage = false
                selectedCategory = searchReturnCategory
                searchText = ""
                searchResults = null
                searchError = null
                searchLoading = false
                keyboard?.hide()
            },
            navigationBar = {
                BottomNavigationBar(selectedNavigation = selectedNavigation, pulse = navPulse, onNavigate = navigateToSector)
            }
        )
        MiniPlayerLayer(
            session = miniPlayerSession,
            isSystemPipMode = isSystemPipMode,
            onExpand = expandMiniPlayer,
            onClose = closeMiniPlayer
        )
        return
    }

    if (selectedNavigation == 1 && selectedItem == null) {
        SportsScreen(
            navigationBar = { BottomNavigationBar(selectedNavigation = selectedNavigation, pulse = navPulse, onNavigate = navigateToSector) }
        )
        MiniPlayerLayer(session = miniPlayerSession, isSystemPipMode = isSystemPipMode, onExpand = expandMiniPlayer, onClose = closeMiniPlayer)
        return
    }

    if (selectedNavigation == 3 && selectedItem == null) {
        FlixoraDownloadsScreen(
            navigationBar = {
                BottomNavigationBar(selectedNavigation = selectedNavigation, pulse = navPulse, onNavigate = navigateToSector)
            },
            onPlayOffline = { download ->
                offlinePlaybackFile = download.filePath
                selectedItem = FlixoraMediaItem(
                    id = "offline_${download.id}",
                    title = download.title,
                    isSeries = download.contentType.contains("series", ignoreCase = true),
                    detailPath = "",
                    cover = download.poster,
                    backdrop = download.poster,
                    rating = download.rating,
                    year = "",
                    genre = "",
                    country = "",
                    description = "",
                    durationMin = (download.durationSeconds / 60L).toInt(),
                    subjectType = 0,
                    sourceSection = "Downloads"
                )
                selectedComingSoon = false
                showPlayer = true
            }
        )
        MiniPlayerLayer(
            session = miniPlayerSession,
            isSystemPipMode = isSystemPipMode,
            onExpand = expandMiniPlayer,
            onClose = closeMiniPlayer
        )
        return
    }

    if (selectedNavigation == 4 && showMeSettings) {
        Box(Modifier.fillMaxSize()) {
            FlixoraSettingsScreen(
                onBack = { showMeSettings = false },
                accountMode = authState.mode,
                onLogout = onLogout,
                onLogin = onOpenLogin,
                onNotificationToggle = { enabled ->
                    if (enabled) {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                            androidx.core.content.ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                        ) {
                            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        } else {
                            com.google.firebase.messaging.FirebaseMessaging.getInstance().token
                                .addOnSuccessListener { FlixoraDeviceRegistration.register(context, it) }
                        }
                    } else {
                        FlixoraNotifications.cancelAppNotifications(context)
                        com.google.firebase.messaging.FirebaseMessaging.getInstance().deleteToken()
                    }
                }
            )
            Box(
                modifier = Modifier.align(Alignment.BottomCenter),
                contentAlignment = Alignment.Center
            ) {
                BottomNavigationBar(selectedNavigation = selectedNavigation, pulse = navPulse, onNavigate = navigateToSector)
            }
        }
        MiniPlayerLayer(session = miniPlayerSession, isSystemPipMode = isSystemPipMode, onExpand = expandMiniPlayer, onClose = closeMiniPlayer)
        return
    }

    if (selectedNavigation == 4) {
        Box(Modifier.fillMaxSize()) {
            FlixoraMeScreen(
                savedItems = savedItems,
                onOpenSaved = {
                    returnToMeFromSaved = true
                    selectedNavigation = 2
                },
                onOpenItem = { item ->
                    if (!hasValidatedInternet) {
                        showOfflineSection = true
                    } else {
                        selectedItem = item
                        selectedComingSoon = isComingSoonItem(item)
                        if (selectedComingSoon) {
                            showPlayer = false
                        } else {
                            SparkBoxCoreRepository.prewarmPlayback(item)
                            showPlayer = true
                        }
                    }
                },
                onOpenSettings = { showMeSettings = true },
                onFeedback = {
                    val intent = android.content.Intent(android.content.Intent.ACTION_SENDTO).apply {
                        data = android.net.Uri.parse("mailto:")
                        putExtra(android.content.Intent.EXTRA_SUBJECT, "FLIXORA Feedback")
                    }
                    runCatching { appContext.startActivity(android.content.Intent.createChooser(intent, "Send feedback").addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) }
                        .onFailure { Toast.makeText(appContext, "No email app found", Toast.LENGTH_SHORT).show() }
                },
                onLogin = onOpenLogin,
                onLogout = onLogout,
                onConnectTv = openTvScanner,
                accountMode = authState.mode,
                username = authState.username,
                onUsernameChanged = onUsernameChanged
            )
            Box(
                modifier = Modifier.fillMaxWidth().align(Alignment.BottomCenter),
                contentAlignment = Alignment.Center
            ) {
                BottomNavigationBar(selectedNavigation = selectedNavigation, pulse = navPulse, onNavigate = navigateToSector)
            }
            pendingTvPairing?.let { request ->
                AlertDialog(
                    onDismissRequest = { if (!tvPairingBusy) pendingTvPairing = null },
                    title = { Text("Allow TV sign-in?") },
                    text = {
                        Text("Sign in to this TV using ${authState.email}? Only approve if this QR code is displayed on your own TV.")
                    },
                    confirmButton = {
                        TextButton(
                            enabled = !tvPairingBusy,
                            onClick = {
                                scope.launch {
                                    tvPairingBusy = true
                                    val result = FlixoraAuthRepository.approveTvPairing(
                                        appContext,
                                        request.first,
                                        request.second
                                    )
                                    tvPairingBusy = false
                                    pendingTvPairing = null
                                    tvPairingResult = result.fold(
                                        { "TV connected successfully. You can now enjoy FLIXORA on your TV." },
                                        { it.message ?: "Could not approve this TV sign-in." }
                                    )
                                }
                            }
                        ) {
                            Text(if (tvPairingBusy) "CONNECTING…" else "ALLOW")
                        }
                    },
                    dismissButton = {
                        TextButton(
                            enabled = !tvPairingBusy,
                            onClick = { pendingTvPairing = null }
                        ) { Text("CANCEL") }
                    }
                )
            }
            tvPairingResult?.let { message ->
                AlertDialog(
                    onDismissRequest = { tvPairingResult = null },
                    title = { Text("TV Sign-In") },
                    text = { Text(message) },
                    confirmButton = {
                        TextButton(onClick = { tvPairingResult = null }) { Text("DONE") }
                    }
                )
            }
        }
        MiniPlayerLayer(session = miniPlayerSession, isSystemPipMode = isSystemPipMode, onExpand = expandMiniPlayer, onClose = closeMiniPlayer)
        return
    }

    if (selectedNavigation == 2) {
        NavigationSectorScreen(
            title = "Saved",
            selectedNavigation = selectedNavigation,
            pulse = navPulse,
            savedItems = savedItems,
            onItemClick = { item ->
                if (!hasValidatedInternet) {
                    showOfflineSection = true
                } else {
                    selectedItem = item
                    selectedComingSoon = isComingSoonItem(item)
                    showPlayer = false
                }
            },
            onUnsave = { item ->
                SavedMediaRepository.remove(appContext, item.id)
                refreshSavedItems()
            },
            onNavigate = navigateToSector
        )
        MiniPlayerLayer(
            session = miniPlayerSession,
            isSystemPipMode = isSystemPipMode,
            onExpand = expandMiniPlayer,
            onClose = closeMiniPlayer
        )
        return
    }

    if (selectedCategory >= 0) {
        CategoryScreen(
            category = categories[selectedCategory],
            sections = homeSections,
            onBack = { selectedCategory = -1 },
            onItemClick = { openHomeItem(it) }
        )
        MiniPlayerLayer(
            session = miniPlayerSession,
            isSystemPipMode = isSystemPipMode,
            onExpand = expandMiniPlayer,
            onClose = closeMiniPlayer
        )
        return
    }

    val contentSections = remember(homeSections) { buildHomeDisplaySections(homeSections) }
    val homeDisplaySections = remember(homeSections, contentSections) {
        contentSections + buildAdditionalRecommendationSections(homeSections)
    }
    val heroItems = remember(homeSections) {
        val featuredSections = contentSections.filter { section ->
            section.ranked || listOf("trending", "popular", "featured", "hot", "top")
                .any { section.title.contains(it, ignoreCase = true) }
        }
        buildList {
            homeSections.filter { it.isBanner }.forEach { addAll(it.items) }
            featuredSections.forEach { addAll(it.items) }
            contentSections.forEach { addAll(it.items) }
        }.distinctBy { it.id }.filter { it.backdrop.isNotBlank() }
    }
    var heroIndex by remember { mutableIntStateOf(0) }
    LaunchedEffect(heroIndex, isHomeScrolling) {
        heroZoomTarget = 1f
        if (!isHomeScrolling) {
            delay(1_000)
            if (!isHomeScrolling) heroZoomTarget = 1.08f
        }
    }
    LaunchedEffect(heroItems.size) {
        heroIndex = 0
    }
    LaunchedEffect(heroItems.size, isHomeScrolling) {
        if (heroItems.size > 1 && !isHomeScrolling) {
            while (true) {
                delay(8_000)
                if (!isHomeScrolling) heroIndex = (heroIndex + 1) % heroItems.size
            }
        }
    }
    val heroItem = heroItems.getOrNull(heroIndex)
    val visibleSections = homeDisplaySections.filter { section ->
        val title = section.title.lowercase()
        if (selectedCategory < 0) true else when (selectedCategory) {
            0 -> title.contains("movie") || section.items.any { !it.isSeries }
            1 -> title.contains("anime") || section.items.any { it.genre.contains("anime", ignoreCase = true) }
            2 -> title.contains("series") && !title.contains("anime") && !title.contains("drama")
            3 -> title.contains("drama") || section.items.any { it.genre.contains("drama", ignoreCase = true) }
            else -> title.contains("tv") || title.contains("show")
        }
    }

    Box(Modifier.fillMaxSize().background(Background)) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
    ) {
        LazyColumn(
            state = homeListState,
            modifier = Modifier.fillMaxSize().fillMaxWidth(),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(bottom = 12.dp)
        ) {
            item {
                Column {
                    val logoShineTransition = rememberInfiniteTransition(label = "flixoraLogoShine")
                    val logoShine by logoShineTransition.animateFloat(
                        initialValue = -1f,
                        targetValue = 1f,
                        animationSpec = infiniteRepeatable(
                            animation = tween(durationMillis = 2400),
                            repeatMode = RepeatMode.Restart
                        ),
                        label = "flixoraLogoShineOffset"
                    )
                    Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "FLIXORA",
                        style = androidx.compose.ui.text.TextStyle(
                            brush = Brush.horizontalGradient(
                                colors = listOf(
                                    Color(0xFF8C6417),
                                    Color(0xFFFFD76A),
                                    Color(0xFFFFF6D5),
                                    Color(0xFFFFD76A),
                                    Color(0xFF8C6417)
                                ),
                                startX = logoShine * 220f,
                                endX = logoShine * 220f + 170f
                            )
                        ),
                        fontSize = 22.sp,
                        fontWeight = FontWeight.Normal,
                        fontFamily = BlackOpsOneFont
                    )
                    Spacer(Modifier.width(12.dp))
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .height(46.dp)
                            .clip(RoundedCornerShape(24.dp))
                            .background(Panel)
                            .clickable {
                                 searchReturnCategory = selectedCategory
                                 showSearch = true
                             }
                            .padding(horizontal = 11.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("⌕", color = MutedText, fontSize = 22.sp)
                        Spacer(Modifier.width(6.dp))
                        Text(
                            "Search movies, series, anime...",
                            color = MutedText,
                            fontSize = 12.sp,
                            maxLines = 1,
                            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
                    Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(520.dp)
                        .background(Background)
                        .clipToBounds()
                        .clickable {
                            heroItems.getOrNull(heroIndex)?.let(openHomeItem)
                        }
                        .pointerInput(heroItems.size) {
                            var dragDistance = 0f
                            detectHorizontalDragGestures(
                                onDragEnd = {
                                    if (kotlin.math.abs(dragDistance) > 48f && heroItems.size > 1) {
                                        heroIndex = if (dragDistance < 0f) {
                                            (heroIndex + 1) % heroItems.size
                                        } else {
                                            (heroIndex - 1 + heroItems.size) % heroItems.size
                                        }
                                    }
                                    dragDistance = 0f
                                },
                                onHorizontalDrag = { change, amount ->
                                    change.consume()
                                    dragDistance += amount
                                }
                            )
                        }
                ) {
                    if (heroItems.isNotEmpty()) {
                        AnimatedContent(
                            targetState = heroIndex,
                            transitionSpec = {
                                (slideInHorizontally(
                                    animationSpec = tween(650),
                                    initialOffsetX = { it }
                                ) + fadeIn(animationSpec = tween(450))) togetherWith
                                    (slideOutHorizontally(
                                        animationSpec = tween(650),
                                        targetOffsetX = { -it / 3 }
                                    ) + fadeOut(animationSpec = tween(450)))
                            },
                            label = "flixoraHeroSlide"
                        ) { page ->
                            val slideItem = heroItems.getOrNull(page)
                            if (slideItem != null) {
                                AsyncImage(
                                    model = ImageRequest.Builder(appContext)
                                        .data(slideItem.cover.ifBlank { slideItem.backdrop })
                                        .size(720, 960)
                                        .crossfade(false)
                                        .diskCachePolicy(CachePolicy.ENABLED)
                                        .memoryCachePolicy(CachePolicy.ENABLED)
                                        .build(),
                                    contentDescription = slideItem.title,
                                    contentScale = ContentScale.Crop,
                                    alignment = Alignment.Center,
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .graphicsLayer {
                                            scaleX = heroZoom
                                            scaleY = heroZoom
                                        }
                                )
                            }
                        }
                        Box(
                            Modifier
                                .fillMaxSize()
                                .background(
                                    Brush.verticalGradient(
                                        colorStops = arrayOf(
                                            0.00f to Color.Black.copy(alpha = 0.00f),
                                            0.34f to Color.Black.copy(alpha = 0.02f),
                                            0.48f to Color.Black.copy(alpha = 0.18f),
                                            0.62f to Color.Black.copy(alpha = 0.58f),
                                            0.76f to Color.Black.copy(alpha = 0.90f),
                                            0.88f to Color.Black.copy(alpha = 0.98f),
                                            1.00f to Color.Black
                                        )
                                    )
                                )
                        )
                        if (heroItem != null) {
                            Column(
                                modifier = Modifier
                                    .align(Alignment.BottomCenter)
                                    .fillMaxWidth()
                                    .padding(start = 28.dp, end = 28.dp, bottom = 24.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Text(
                                    heroItem.title.uppercase(),
                                    color = Color.White,
                                    fontSize = 30.sp,
                                    lineHeight = 34.sp,
                                    fontWeight = FontWeight.Black,
                                    fontFamily = OpenSansFont,
                                    maxLines = 2,
                                    textAlign = androidx.compose.ui.text.style.TextAlign.Center
                                )
                                Spacer(Modifier.height(10.dp))
                                val heroType = when (heroItem.subjectType) {
                                    1 -> "Movie"
                                    2 -> "Series"
                                    3 -> "Drama"
                                    4 -> "Anime"
                                    6 -> "TV Show"
                                    else -> if (heroItem.isSeries) "Series" else "Movie"
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.Center
                                ) {
                                    Text(
                                        "RELEASED",
                                        color = Color.White,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    heroItem.rating.takeIf { it.isNotBlank() }?.let {
                                        Spacer(Modifier.width(7.dp))
                                        FlixoraGoldenRating(it, 11.sp)
                                    }
                                    val heroMeta = listOf(
                                        heroType,
                                        heroItem.year.takeIf { it.isNotBlank() },
                                        heroItem.genre.takeIf { it.isNotBlank() }
                                    ).filterNotNull().joinToString("   |   ")
                                    if (heroMeta.isNotBlank()) {
                                        Spacer(Modifier.width(7.dp))
                                        Text(
                                            heroMeta,
                                            color = Color.White,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                                            maxLines = 1,
                                            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f, fill = false)
                                        )
                                    }
                                }
                                if (heroItem.description.isNotBlank()) {
                                    Spacer(Modifier.height(14.dp))
                                    Text(
                                        heroItem.description,
                                        color = Color.White.copy(alpha = 0.94f),
                                        fontSize = 12.sp,
                                        lineHeight = 18.sp,
                                        maxLines = 3,
                                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                                        textAlign = androidx.compose.ui.text.style.TextAlign.Center
                                    )
                                } else {
                                    Spacer(Modifier.height(14.dp))
                                }
                                Spacer(Modifier.height(18.dp))
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Box(
                                        Modifier
                                            .clip(RoundedCornerShape(40.dp))
                                            .background(Color.White)
                                            .clickable {
                                                if (!hasValidatedInternet) showOfflineMessage()
                                                else {
                                                    selectedItem = heroItem
                                                    selectedComingSoon = isComingSoonItem(heroItem)
                                                    showPlayer = !selectedComingSoon
                                                }
                                            }
                                            .padding(horizontal = 20.dp, vertical = 11.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            "▶   Watch now",
                                            color = Color.Black,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                    Box(
                                        Modifier
                                            .size(40.dp)
                                            .border(
                                                1.2.dp,
                                                if (savedIds.contains(heroItem.id)) NavigationGold else Color.White.copy(alpha = 0.82f),
                                                CircleShape
                                            )
                                            .clip(CircleShape)
                                            .clickable {
                                                if (savedIds.contains(heroItem.id)) {
                                                    SavedMediaRepository.remove(appContext, heroItem.id)
                                                } else {
                                                    SavedMediaRepository.add(appContext, heroItem)
                                                }
                                                refreshSavedItems()
                                            },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Canvas(Modifier.size(16.dp)) {
                                            val w = size.width
                                            val h = size.height
                                            val bookmark = Path().apply {
                                                moveTo(w * 0.2f, h * 0.08f)
                                                lineTo(w * 0.8f, h * 0.08f)
                                                lineTo(w * 0.8f, h * 0.92f)
                                                lineTo(w * 0.5f, h * 0.70f)
                                                lineTo(w * 0.2f, h * 0.92f)
                                                close()
                                            }
                                            val isHeroSaved = savedIds.contains(heroItem.id)
                                            drawPath(
                                                bookmark,
                                                color = if (isHeroSaved) NavigationGold else Color.White,
                                                style = if (isHeroSaved) androidx.compose.ui.graphics.drawscope.Fill
                                                    else Stroke(width = 1.8.dp.toPx(), cap = StrokeCap.Round)
                                            )
                                        }
                                    }
                                    Box(
                                        Modifier
                                            .size(40.dp)
                                            .border(1.2.dp, Color.White.copy(alpha = 0.82f), CircleShape)
                                            .clip(CircleShape)
                                            .clickable { openHomeItem(heroItem) },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text("ⓘ", color = Color.White, fontSize = 19.sp)
                                    }
                                }
                            }
                        }
                        if (heroItems.size > 1) {
                            Row(
                                modifier = Modifier
                                    .align(Alignment.BottomCenter)
                                    .padding(bottom = 7.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                heroItems.forEachIndexed { index, _ ->
                                    Box(
                                        Modifier
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(
                                                if (index == heroIndex) Color.White else Color.White.copy(alpha = 0.38f)
                                            )
                                            .width(if (index == heroIndex) 24.dp else 6.dp)
                                            .height(6.dp)
                                            .clickable { heroIndex = index }
                                    )
                                }
                            }
                        }
                    } else {
                        Column(
                            Modifier.fillMaxSize(),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            Text("▧", color = Color(0xFF555555), fontSize = 34.sp)
                            Spacer(Modifier.height(6.dp))
                            Text(
                                if (feedError == null) "Discover something to watch" else "Featured content unavailable",
                                color = MutedText,
                                fontSize = 12.sp
                            )
                        }
                    }
                }
                }
            }
            if (!hasValidatedInternet) {
                item {
                    HomeOfflineBanner(
                        onSettings = { OfflineConnectivity.openWifiSettings(appContext) },
                        onRetry = onRetryConnectivity
                    )
                }
            }
            if (visibleSections.isEmpty()) {
                item {
                    Column {
                        if (feedError != null) {
                            Text(
                                if (feedError == "offline") "Connect to the internet to load your content."
                                else "Content is temporarily unavailable. Please try again.",
                                color = MutedText,
                                fontSize = 12.sp,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                            )
                        }
                        Spacer(Modifier.height(18.dp))
                        SectionHeading(categories.getOrNull(selectedCategory) ?: "Content")
                        EmptyContentRow()
                    }
                }
            } else {
                itemsIndexed(visibleSections, key = { _, section -> section.title }) { _, section ->
                    Column {
                        Spacer(Modifier.height(18.dp))
                        SectionHeading(section.title)
                        ContentRow(section.items, onComingSoonBell = { item ->
                            scope.launch {
                                runCatching { ComingSoonRequestRepository.submit(appContext, item.id) }
                                selectedItem = item
                                selectedComingSoon = true
                                showPlayer = false
                            }
                        }) { openHomeItem(it) }
                        if (section.title.equals("Trending Now", ignoreCase = true)) {
                            BrowseCategoryStrip(sections = homeSections) {
                                selectedNavigation = 0
                                selectedBrowseCategory = it
                            }
                        }
                    }
                }
            }
        }

    }
        BottomNavigationBar(
            selectedNavigation = selectedNavigation,
            pulse = navPulse,
            onNavigate = navigateToSector,
            modifier = Modifier.align(Alignment.BottomCenter)
        )
    }
    MiniPlayerLayer(
        session = miniPlayerSession,
        isSystemPipMode = isSystemPipMode,
        onExpand = expandMiniPlayer,
        onClose = closeMiniPlayer
    )
}


@Composable
private fun OfflineSectionScreen(
    onRetry: () -> Unit,
    onSettings: () -> Unit,
    onBack: () -> Unit
) {
    Column(
        Modifier.fillMaxSize()
            .background(Background)
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 22.dp, vertical = 18.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("‹", color = Color.White, fontSize = 32.sp,
                modifier = Modifier.clickable(onClick = onBack).padding(end = 12.dp))
            Text("Connect to the internet", color = Color.White, fontSize = 18.sp,
                fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.weight(1f))
        Column(
            Modifier.fillMaxWidth()
                .clip(RoundedCornerShape(22.dp))
                .background(Color(0xFF0C0C0C))
                .border(1.4.dp, NavigationGold, RoundedCornerShape(22.dp))
                .padding(horizontal = 20.dp, vertical = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Canvas(Modifier.size(72.dp)) {
                val stroke = 4.dp.toPx()
                val arc = size.width * 0.72f
                val left = (size.width - arc) / 2f
                drawArc(NavigationGoldLight, 220f, 100f, false,
                    androidx.compose.ui.geometry.Offset(left, size.height * 0.12f),
                    androidx.compose.ui.geometry.Size(arc, arc),
                    style = Stroke(stroke, cap = StrokeCap.Round))
                drawArc(NavigationGoldLight, 220f, 100f, false,
                    androidx.compose.ui.geometry.Offset(size.width * 0.30f, size.height * 0.39f),
                    androidx.compose.ui.geometry.Size(size.width * 0.40f, size.height * 0.40f),
                    style = Stroke(stroke, cap = StrokeCap.Round))
                drawCircle(NavigationGoldLight, stroke * 0.8f,
                    androidx.compose.ui.geometry.Offset(size.width / 2f, size.height * 0.88f))
                drawLine(NavigationGoldLight,
                    androidx.compose.ui.geometry.Offset(size.width * 0.16f, size.height * 0.16f),
                    androidx.compose.ui.geometry.Offset(size.width * 0.84f, size.height * 0.86f),
                    strokeWidth = stroke, cap = StrokeCap.Round)
            }
            Spacer(Modifier.height(18.dp))
            Text("When your internet connection is restored:",
                color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(20.dp))
            OfflineFeatureRow("FREE", "Explore various movies, TV series and more")
            OfflineFeatureRow("HD", "All free download with less data but good quality")
            OfflineFeatureRow("(AD)", "Watch offline without ads")
        }
        Spacer(Modifier.weight(1f))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            OfflineActionButton("Retry", false, onRetry, Modifier.weight(1f))
            OfflineActionButton("Go to Settings", true, onSettings, Modifier.weight(1f))
        }
    }
}

@Composable
private fun OfflineFeatureRow(badge: String, description: String) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier.width(62.dp).height(34.dp)
                .border(1.dp, NavigationGold, RoundedCornerShape(8.dp)),
            contentAlignment = Alignment.Center
        ) {
            Text(badge, color = NavigationGoldLight, fontSize = 12.sp, fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.width(12.dp))
        Text(description, color = Color.White.copy(alpha = 0.88f), fontSize = 12.sp,
            modifier = Modifier.weight(1f))
    }
}

@Composable
private fun HomeOfflineBanner(onSettings: () -> Unit, onRetry: () -> Unit) {
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(Color(0xFF15120B))
            .border(1.dp, NavigationGold.copy(alpha = 0.9f), RoundedCornerShape(14.dp))
            .padding(13.dp)
    ) {
        Text("Connect to the internet", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(9.dp), verticalAlignment = Alignment.CenterVertically) {
            OfflineActionButton("Go to Settings", true, onSettings, Modifier.weight(1f))
            OfflineActionButton("Retry", false, onRetry, Modifier.weight(0.72f))
        }
    }
}

@Composable
private fun OfflineInfoDialog(onDismiss: () -> Unit, onRetry: () -> Unit, onSettings: () -> Unit) {
    androidx.compose.ui.window.Dialog(onDismissRequest = onDismiss) {
        Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp))
                .background(Color(0xFF0C0C0C))
                .border(1.4.dp, NavigationGold, RoundedCornerShape(22.dp))
                .padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Canvas(Modifier.size(66.dp)) {
                val stroke = 4.dp.toPx()
                val arcSize = size.width * 0.72f
                val left = (size.width - arcSize) / 2f
                drawArc(Color(0xFFFFD76A), 220f, 100f, false,
                    androidx.compose.ui.geometry.Offset(left, size.height * 0.13f).let { androidx.compose.ui.geometry.Offset(it.x, it.y) },
                    androidx.compose.ui.geometry.Size(arcSize, arcSize), style = Stroke(stroke, cap = StrokeCap.Round))
                drawArc(Color(0xFFFFD76A), 220f, 100f, false,
                    androidx.compose.ui.geometry.Offset(size.width * 0.30f, size.height * 0.39f),
                    androidx.compose.ui.geometry.Size(size.width * 0.40f, size.height * 0.40f), style = Stroke(stroke, cap = StrokeCap.Round))
                drawCircle(Color(0xFFFFD76A), radius = stroke * 0.8f,
                    center = androidx.compose.ui.geometry.Offset(size.width / 2f, size.height * 0.88f))
                drawLine(Color(0xFFFFD76A), androidx.compose.ui.geometry.Offset(size.width * 0.17f, size.height * 0.16f),
                    androidx.compose.ui.geometry.Offset(size.width * 0.84f, size.height * 0.86f), strokeWidth = stroke, cap = StrokeCap.Round)
            }
            Spacer(Modifier.height(10.dp))
            Text("When your internet", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
            Text("connection is restored:", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(18.dp))
            OfflineFeatureRow("FREE", "Explore various movies, TV series and more")
            Spacer(Modifier.height(11.dp))
            OfflineFeatureRow("HD", "All free download with less data but good quality")
            Spacer(Modifier.height(11.dp))
            OfflineFeatureRow("(AD)", "Watch offline without ads")
            Spacer(Modifier.height(20.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OfflineActionButton("Retry", false, onRetry, Modifier.weight(1f))
                OfflineActionButton("Go to Settings", true, onSettings, Modifier.weight(1.2f))
            }
        }
    }
}

@Composable
private fun OfflineActionButton(label: String, gold: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Box(
        modifier.clip(RoundedCornerShape(10.dp))
            .background(if (gold) Brush.linearGradient(listOf(Color(0xFFFFE7A0), NavigationGold, Color(0xFF9B6A16))) else androidx.compose.ui.graphics.SolidColor(Color.White))
            .clickable(onClick = onClick).padding(horizontal = 10.dp, vertical = 11.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(label, color = Color(0xFF080808), fontSize = 11.sp, fontWeight = FontWeight.Bold, maxLines = 1)
    }
}

@Composable
private fun CategoryScreen(
    category: String,
    sections: List<FlixoraHomeSection>,
    onBack: () -> Unit,
    onItemClick: (FlixoraMediaItem) -> Unit
) {
    val context = LocalContext.current.applicationContext
    val gridState = rememberLazyGridState()
    val categoryItems = remember(category, sections) {
        sections.asSequence()
            .filter { !it.isBanner && it.items.isNotEmpty() }
            .flatMap { section ->
                val sectionTitle = section.title.lowercase()
                val sectionIsAnime = sectionTitle.contains("anime")
                val sectionIsDrama = sectionTitle.contains("drama")
                section.items.asSequence().filter { item ->
                    val genre = item.genre.lowercase()
                    val isAnime = sectionIsAnime ||
                        genre.contains("anime") || genre.contains("animation")
                    val isDrama = sectionIsDrama || genre.contains("drama")
                    val isMovie = item.subjectType == 1 ||
                        (item.subjectType == 0 && !item.isSeries)
                    val isWebSeries = item.subjectType == 2 ||
                        (item.subjectType == 0 && item.isSeries)
                    when (category) {
                        "Movies" -> isMovie
                        "Anime" -> isAnime
                        "Web Series" -> isWebSeries && !isAnime && !isDrama
                        "Drama" -> isDrama
                        "TV Shows" -> item.subjectType == 6
                        else -> false
                    }
                }
            }
            .distinctBy { it.id }
            .toList()
    }

    Column(
        modifier = Modifier.fillMaxSize().background(Background).statusBarsPadding()
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier.size(40.dp).clip(CircleShape).background(Panel)
                    .clickable(onClick = onBack),
                contentAlignment = Alignment.Center
            ) { Text("‹", color = MainText, fontSize = 30.sp) }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(category, color = MainText, fontSize = 21.sp, fontWeight = FontWeight.Bold, fontFamily = OpenSansFont)
                Text("Browse all $category", color = MutedText, fontSize = 12.sp)
            }
        }
        LazyVerticalGrid(
            columns = GridCells.Fixed(3),
            state = gridState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(
                start = 14.dp, end = 14.dp, top = 8.dp, bottom = 112.dp
            ),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            gridItems(categoryItems, key = { it.id }) { item ->
                Column(Modifier.fillMaxWidth().clickable { onItemClick(item) }) {
                    Box(
                        modifier = Modifier.fillMaxWidth().aspectRatio(2f / 3f)
                            .clip(RoundedCornerShape(12.dp)).background(Panel),
                        contentAlignment = Alignment.Center
                    ) {
                        if (item.cover.isNotBlank()) {
                            AsyncImage(
                                model = ImageRequest.Builder(context).data(item.cover)
                                    .size(360, 540).crossfade(false)
                                    .diskCachePolicy(CachePolicy.ENABLED)
                                    .memoryCachePolicy(CachePolicy.ENABLED).build(),
                                contentDescription = item.title,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        } else Text("▧", color = MutedText, fontSize = 24.sp)
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(item.title, color = MainText, fontSize = 11.sp, maxLines = 2,
                        fontWeight = FontWeight.Medium, fontFamily = OpenSansFont)
                }
            }
            if (categoryItems.isEmpty()) {
                item(span = { androidx.compose.foundation.lazy.grid.GridItemSpan(maxLineSpan) }) {
                    Text("No titles found in this category.",
                        color = MutedText, fontSize = 13.sp,
                        modifier = Modifier.fillMaxWidth().padding(24.dp),
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                }
            }
        }
    }
}


private fun browseKind(item: FlixoraMediaItem): String {
    val section = item.sourceSection.lowercase()
    val genre = item.genre.lowercase()
    val anime = section.contains("anime") || genre.contains("anime") || genre.contains("animation")
    val drama = section.contains("drama") || genre.contains("drama")
    return when {
        anime -> "Anime"
        drama -> "Drama"
        item.subjectType == 1 || (item.subjectType == 0 && !item.isSeries) -> "Movies"
        item.subjectType == 2 || (item.subjectType == 0 && item.isSeries) -> "Web Series"
        item.subjectType == 6 -> "TV Shows"
        else -> "Other"
    }
}

private fun buildHomeDisplaySections(source: List<FlixoraHomeSection>): List<FlixoraHomeSection> {
    val merged = linkedMapOf<String, FlixoraHomeSection>()
    source.filter { !it.isBanner && it.items.isNotEmpty() }.forEach { section ->
        val normalized = section.title.trim().replace(Regex("\\s+"), " ").lowercase()
        val key = section.isBanner.toString() + ":" + normalized
        val previous = merged[key]
        merged[key] = if (previous == null) section.copy(title = section.title.trim(),
            items = section.items.distinctBy { it.id })
        else previous.copy(items = (previous.items + section.items).distinctBy { it.id },
            ranked = previous.ranked || section.ranked)
    }
    val originalSections = merged.values.toList()
    val releaseSections = originalSections.filter { section ->
        listOf("new release", "new releases", "latest release", "latest releases")
            .any { section.title.contains(it, ignoreCase = true) } ||
            (section.title.contains("latest", true) && section.title.contains("movie", true)) ||
            (section.title.contains("latest", true) && section.title.contains("series", true))
    }
    val releaseItems = releaseSections.flatMap { it.items }.distinctBy { it.id }
        .sortedWith(compareByDescending<FlixoraMediaItem> {
            releaseDateSortKey(it.releaseDate, it.year)
        }.thenByDescending { it.rating.toDoubleOrNull() ?: 0.0 })
    val result = originalSections.filterNot { it in releaseSections }.toMutableList()
    if (releaseItems.isNotEmpty()) {
        result.add(0, FlixoraHomeSection("New Releases", releaseItems, false, false))
    }
    val allItems = originalSections.flatMap { it.items }.distinctBy { it.id }
    val animeItems = allItems.filter { browseKind(it) == "Anime" }
    fun addIfMissing(title: String, items: List<FlixoraMediaItem>, ranked: Boolean = false) {
        if (items.isEmpty() || result.any { it.title.equals(title, ignoreCase = true) }) return
        result.add(FlixoraHomeSection(title, items.distinctBy { it.id }, ranked, false))
    }
    addIfMissing("New Anime Releases", animeItems.sortedByDescending {
        releaseDateSortKey(it.releaseDate, it.year)
    })
    val ratedAnime = animeItems.mapNotNull { item -> item.rating.toDoubleOrNull()?.let { item to it } }
        .sortedByDescending { it.second }.map { it.first }
    addIfMissing("Top Rated Anime", ratedAnime, ranked = true)
    val theaters = originalSections.filter { it.title.contains("theater", true) ||
        it.title.contains("theatre", true) || it.title.contains("cinema", true) }
        .flatMap { it.items }.distinctBy { it.id }
    addIfMissing("Now In Theaters", theaters)
    val latest = originalSections.filter { it.title.contains("latest", true) ||
        it.title.contains("release", true) || it.title.contains("new", true) }
        .flatMap { it.items }.distinctBy { it.id }
    addIfMissing("Latest Releases", latest)
    // Keep newly released titles ahead of evergreen/trending rows. Preserve
    // the provider's ordering within all other sections.
    val ordered = result.withIndex().sortedWith(
        compareBy<IndexedValue<FlixoraHomeSection>> {
            val title = it.value.title.lowercase()
            when {
                title == "new releases" -> 0
                title.contains("new release") || title.contains("latest release") -> 1
                title.contains("trending") || title.contains("popular") -> 2
                else -> 3
            }
        }.thenBy { it.index }
    ).map { it.value }
    return ordered
}

private fun buildAdditionalRecommendationSections(
    sourceSections: List<FlixoraHomeSection>
): List<FlixoraHomeSection> {
    val allItems = sourceSections.filter { !it.isBanner }.flatMap { section ->
        section.items.map { item ->
            if (item.sourceSection.isBlank()) item.copy(sourceSection = section.title) else item
        }
    }.distinctBy { it.id }.filter { !isComingSoonItem(it) }

    fun genres(item: FlixoraMediaItem): List<String> =
        item.genre.split(",", "/", "|", ";").map { it.trim().lowercase() }.filter { it.isNotBlank() }

    fun row(title: String, predicate: (FlixoraMediaItem) -> Boolean): FlixoraHomeSection? {
        val matches = allItems.filter(predicate).distinctBy { it.id }.take(24)
        return if (matches.size >= 4) FlixoraHomeSection(title, matches, false, false) else null
    }

    val rows = listOfNotNull(
        row("Recommended for You") { item ->
            (item.rating.toDoubleOrNull() ?: 0.0) >= 7.0
        },
        row("Top Rated") { item ->
            (item.rating.toDoubleOrNull() ?: 0.0) >= 8.0
        },
        row("Action & Adventure") { item ->
            genres(item).any { it.contains("action") || it.contains("adventure") }
        },
        row("Comedy Picks") { item ->
            genres(item).any { it.contains("comedy") }
        },
        row("Drama Collection") { item ->
            genres(item).any { it.contains("drama") }
        },
        row("Sci-Fi & Fantasy") { item ->
            genres(item).any { it.contains("sci-fi") || it.contains("science fiction") || it.contains("fantasy") }
        },
        row("Anime Picks") { item ->
            item.subjectType == 4 || item.genre.contains("anime", ignoreCase = true) ||
                item.sourceSection.contains("anime", ignoreCase = true)
        },
        row("Horror & Thriller") { item ->
            genres(item).any { it.contains("horror") || it.contains("thriller") || it.contains("mystery") }
        },
        row("Recently Added") { item ->
            item.releaseDate.isNotBlank() || item.year.isNotBlank()
        }?.let { section ->
            section.copy(items = section.items.sortedByDescending { releaseDateSortKey(it.releaseDate, it.year) })
        }
    )
    return rows
}

private fun releaseDateSortKey(releaseDate: String, year: String): Long {
    val digits = releaseDate.filter(Char::isDigit)
    val dateKey = when {
        digits.length >= 8 -> digits.take(8).toLongOrNull() ?: 0L
        digits.length >= 4 -> digits.take(4).toLongOrNull()?.times(10_000L) ?: 0L
        else -> 0L
    }
    if (dateKey > 0L) return dateKey
    return (year.toIntOrNull() ?: 0).toLong() * 10_000L
}

private fun searchTitleMatchScore(query: String, title: String): Int {
    fun normalize(value: String) = value.lowercase()
        .replace(Regex("[^a-z0-9]+"), "")
    val q = normalize(query)
    val t = normalize(title)
    if (q.isBlank() || t.isBlank()) return 0
    if (t == q) return 10_000
    if (t.startsWith(q)) return 8_000 - (t.length - q.length).coerceAtMost(500)
    if (t.contains(q)) return 6_000 - (t.length - q.length).coerceAtMost(500)
    val distance = levenshteinDistance(q, t.take(48))
    val maxLength = maxOf(q.length, minOf(t.length, 48))
    val similarity = if (maxLength == 0) 0 else ((maxLength - distance).coerceAtLeast(0) * 1000) / maxLength
    return similarity
}

private fun levenshteinDistance(left: String, right: String): Int {
    var previous = IntArray(right.length + 1) { it }
    for (i in left.indices) {
        val current = IntArray(right.length + 1)
        current[0] = i + 1
        for (j in right.indices) {
            val cost = if (left[i] == right[j]) 0 else 1
            current[j + 1] = minOf(
                current[j] + 1,
                previous[j + 1] + 1,
                previous[j] + cost
            )
        }
        previous = current
    }
    return previous[right.length]
}

@Composable
private fun BrowseCategoryStrip(
    sections: List<FlixoraHomeSection>,
    onSelect: (String) -> Unit
) {
    val items = remember(sections) {
        sections.filter { !it.isBanner }.flatMap { section ->
            section.items.map { if (it.sourceSection.isBlank()) it.copy(sourceSection = section.title) else it }
        }.distinctBy { it.id }
    }
    val choices = listOf(
        "All" to "All",
        "All Movies" to "Movies",
        "All Drama" to "Drama",
        "All Anime" to "Anime",
        "All Web Series" to "Web Series"
    )
    Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())
            .padding(horizontal = 14.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(9.dp)
    ) {
        choices.forEach { (label, type) ->
            val poster = when (type) {
                "All" -> items.firstOrNull()
                else -> items.firstOrNull { browseKind(it) == type }
            } ?: items.firstOrNull()
            Box(
                modifier = Modifier.width(112.dp).height(58.dp)
                    .clip(RoundedCornerShape(13.dp))
                    .background(Panel)
                    .border(BorderStroke(1.dp, Color.White.copy(alpha = 0.12f)), RoundedCornerShape(13.dp))
                    .clickable { onSelect(type) },
                contentAlignment = Alignment.Center
            ) {
                if (poster != null && poster.cover.isNotBlank()) {
                    AsyncImage(
                        model = poster.cover,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize().blur(16.dp).graphicsLayer { alpha = 0.82f }
                    )
                }
                Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.52f)))
                Text(label, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun BrowseFilterDropdown(
    label: String,
    selected: String,
    options: List<String>,
    onSelect: (String) -> Unit
) {
    var expanded by remember(label) { mutableStateOf(false) }
    Box {
        Box(
            modifier = Modifier.clip(RoundedCornerShape(18.dp)).background(Panel)
                .clickable { expanded = true }.padding(horizontal = 12.dp, vertical = 9.dp)
        ) {
            Text(if (selected == "All") label else "$label: $selected",
                color = MainText, fontSize = 11.sp, maxLines = 1)
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            (listOf("All") + options.filter { it.isNotBlank() && it != "All" }.distinct().sorted()).forEach { option ->
                DropdownMenuItem(
                    text = { Text(option) },
                    onClick = { onSelect(option); expanded = false }
                )
            }
        }
    }
}

@Composable
private fun BrowseSectorScreen(
    sections: List<FlixoraHomeSection>,
    initialCategory: String,
    onBack: () -> Unit,
    onItemClick: (FlixoraMediaItem) -> Unit,
    navigationBar: @Composable () -> Unit
) {
    var activeType by remember(initialCategory) { mutableStateOf(initialCategory) }
    var query by remember { mutableStateOf("") }
    var remoteResults by remember { mutableStateOf<List<FlixoraMediaItem>>(emptyList()) }
    var genre by remember { mutableStateOf("All") }
    var country by remember { mutableStateOf("All") }
    var year by remember { mutableStateOf("All") }
    var language by remember { mutableStateOf("All") }
    var sortBy by remember { mutableStateOf("Popular") }
    var minimumRating by remember { mutableStateOf("All") }
    val context = LocalContext.current
    val gridState = rememberLazyGridState()
    val homeItems = remember(sections) {
        sections.filter { !it.isBanner }.flatMap { section ->
            section.items.map { if (it.sourceSection.isBlank()) it.copy(sourceSection = section.title) else it }
        }.distinctBy { it.id }
    }

    LaunchedEffect(query) {
        if (query.isBlank()) {
            remoteResults = emptyList()
        } else {
            delay(450)
            runCatching { SparkBoxCoreRepository.searchItems(query.trim(), 1, 60) }
                .onSuccess { remoteResults = it }
                .onFailure { remoteResults = emptyList() }
        }
    }

    val allItems = remember(homeItems, remoteResults, activeType, query) {
        // Search results do not carry a source-section label. Keep them in the
        // unfiltered All view only so unknown anime/drama items cannot leak
        // into a specific media-type sector.
        val queryItems = if (activeType == "All" && query.isNotBlank()) remoteResults else emptyList()
        (homeItems + queryItems).distinctBy { it.id }
    }
    val genres = remember(allItems) {
        allItems.flatMap { it.genre.split(",", "/", "|", ";") }.map { it.trim() }
            .filter { it.isNotBlank() }.distinct().sorted()
    }
    val countries = remember(allItems) {
        allItems.map { it.country.trim() }.filter { it.isNotBlank() }.distinct().sorted()
    }
    val years = remember(allItems) {
        val currentYear = Calendar.getInstance().get(Calendar.YEAR)
        val availableYears = allItems.mapNotNull { it.year.trim().toIntOrNull() }.toSet()
        ((currentYear downTo 1900).toList() + availableYears)
            .distinct().sortedDescending().map(Int::toString)
    }
    val languages = remember(allItems) {
        allItems.flatMap { it.language.split(",", "/", "|", ";") }.map { it.trim() }
            .filter { it.isNotBlank() }.distinct().sorted()
    }
    val filtered = remember(allItems, activeType, query, genre, country, year, language, minimumRating, sortBy) {
        val matches = allItems.filter { item ->
            val kind = browseKind(item)
            val genreParts = item.genre.split(",", "/", "|", ";").map { it.trim() }
            val languageParts = item.language.split(",", "/", "|", ";").map { it.trim() }
            (activeType == "All" || kind == activeType) &&
                (query.isBlank() || item.title.contains(query, ignoreCase = true)) &&
                (genre == "All" || genreParts.any { it.equals(genre, ignoreCase = true) }) &&
                (country == "All" || item.country.equals(country, ignoreCase = true)) &&
                (year == "All" || item.year == year) &&
                (language == "All" || languageParts.any { it.equals(language, ignoreCase = true) }) &&
                (minimumRating == "All" || (item.rating.toDoubleOrNull() ?: 0.0) >= (minimumRating.toDoubleOrNull() ?: 0.0))
        }
        when (sortBy) {
            "Rating" -> matches.sortedByDescending { it.rating.toDoubleOrNull() ?: 0.0 }
            "Newest" -> matches.sortedByDescending { it.year.toIntOrNull() ?: 0 }
            "Oldest" -> matches.sortedBy { it.year.toIntOrNull() ?: Int.MAX_VALUE }
            "A-Z" -> matches.sortedBy { it.title.lowercase() }
            else -> matches
        }
    }

    Box(Modifier.fillMaxSize().background(Background)) {
      Column(Modifier.fillMaxSize().statusBarsPadding()) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                Modifier.size(40.dp).clip(CircleShape).background(Panel).clickable(onClick = onBack),
                contentAlignment = Alignment.Center
            ) { Text("‹", color = MainText, fontSize = 30.sp) }
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text("Browse", color = MainText, fontSize = 20.sp, fontWeight = FontWeight.Bold, fontFamily = OpenSansFont)
                Text("Discover movies, anime and series", color = MutedText, fontSize = 11.sp)
            }
        }

        Row(
            Modifier.fillMaxWidth().padding(horizontal = 14.dp).height(44.dp)
                .clip(RoundedCornerShape(22.dp)).background(Panel).padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("⌕", color = MutedText, fontSize = 20.sp)
            Spacer(Modifier.width(8.dp))
            Box(Modifier.weight(1f)) {
                if (query.isBlank()) Text("Search movies, anime, series...", color = MutedText, fontSize = 13.sp)
                BasicTextField(
                    value = query, onValueChange = { query = it },
                    singleLine = true,
                    textStyle = androidx.compose.ui.text.TextStyle(color = MainText, fontSize = 13.sp, fontFamily = RobotoFont),
                    modifier = Modifier.fillMaxWidth()
                )
            }
            if (query.isNotBlank()) {
                Text("×", color = MainText, modifier = Modifier.clickable { query = "" }, fontSize = 18.sp)
            }
        }

        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 14.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            listOf("All", "Movies", "Drama", "Anime", "Web Series").forEach { type ->
                val selected = activeType == type
                Box(Modifier.clip(RoundedCornerShape(18.dp))
                    .background(if (selected) Accent else Panel)
                    .clickable { activeType = type }
                    .padding(horizontal = 14.dp, vertical = 9.dp)) {
                    Text(type, color = if (selected) Background else MainText, fontSize = 12.sp,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal)
                }
            }
        }

        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            BrowseFilterDropdown("Genre", genre, genres) { genre = it }
            BrowseFilterDropdown("Country", country, countries) { country = it }
            BrowseFilterDropdown("Year", year, years) { year = it }
            if (languages.isNotEmpty()) {
                BrowseFilterDropdown("Language", language, languages) { language = it }
            }
            BrowseFilterDropdown("Sort", sortBy, listOf("Popular", "Rating", "Newest", "Oldest", "A-Z")) { sortBy = it }
            BrowseFilterDropdown("Rating", minimumRating, listOf("5", "6", "7", "8", "9")) { minimumRating = it }
        }

        LazyVerticalGrid(
            columns = GridCells.Fixed(3),
            state = gridState,
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(
                start = 14.dp, end = 14.dp, top = 8.dp, bottom = 24.dp
            ),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            gridItems(filtered, key = { it.id }) { item ->
                Column(Modifier.fillMaxWidth().clickable { onItemClick(item) }) {
                    Box(
                        Modifier.fillMaxWidth().aspectRatio(2f / 3f)
                            .clip(RoundedCornerShape(12.dp)).background(Panel),
                        contentAlignment = Alignment.Center
                    ) {
                        if (item.cover.isNotBlank()) {
                            AsyncImage(
                                model = ImageRequest.Builder(context).data(item.cover).size(600, 900)
                                    .crossfade(true).diskCachePolicy(CachePolicy.ENABLED)
                                    .memoryCachePolicy(CachePolicy.ENABLED).build(),
                                contentDescription = item.title,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        } else Text("▧", color = MutedText, fontSize = 24.sp)
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(item.title, color = MainText, fontSize = 11.sp, maxLines = 2,
                        fontWeight = FontWeight.Medium, fontFamily = OpenSansFont)
                }
            }
            if (filtered.isEmpty()) {
                item(span = { androidx.compose.foundation.lazy.grid.GridItemSpan(maxLineSpan) }) {
                    Text("No matching titles found.",
                        color = MutedText, fontSize = 13.sp,
                        modifier = Modifier.fillMaxWidth().padding(24.dp),
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                }
            }
        }
      }
      Box(
          modifier = Modifier.fillMaxWidth().align(Alignment.BottomCenter),
          contentAlignment = Alignment.Center
      ) {
          navigationBar()
      }
    }
}


@Composable
private fun BottomNavigationBar(
    selectedNavigation: Int,
    pulse: Float,
    onNavigate: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val glassShape = RoundedCornerShape(32.dp)
    Row(
        modifier = modifier
            .fillMaxWidth(0.92f)
            .padding(bottom = 22.dp)
            .navigationBarsPadding()
            .height(62.dp)
            .shadow(10.dp, glassShape, ambientColor = Color.White.copy(alpha = 0.10f), spotColor = Color.Black.copy(alpha = 0.18f))
            .clip(glassShape)
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        Color.White.copy(alpha = 0.16f),
                        Color.White.copy(alpha = 0.075f),
                        Color.White.copy(alpha = 0.11f)
                    )
                )
            )
            .border(1.dp, Brush.verticalGradient(
                listOf(Color.White.copy(alpha = 0.34f), Color.White.copy(alpha = 0.10f))
            ), glassShape)
            .padding(horizontal = 5.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceEvenly
    ) {
        OriginalBottomNavItem(Modifier.weight(1f), selectedNavigation == 0, "Home", "Home") { onNavigate(0) }
        OriginalBottomNavItem(Modifier.weight(1f), selectedNavigation == 1, "Sports", "Sports") { onNavigate(1) }
        OriginalBottomNavItem(Modifier.weight(1f), selectedNavigation == 2, "Saved", "Library") { onNavigate(2) }
        OriginalBottomNavItem(Modifier.weight(1f), selectedNavigation == 3, "Downloads", "Downloads") { onNavigate(3) }
        OriginalBottomNavItem(Modifier.weight(1f), selectedNavigation == 4, "Me", "Profile") { onNavigate(4) }
    }
}

@Composable
private fun OriginalBottomNavItem(
    modifier: Modifier = Modifier,
    selected: Boolean,
    label: String,
    iconLabel: String,
    onClick: () -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val bubbleScale by animateFloatAsState(
        targetValue = if (pressed) 0.76f else if (selected) 1.06f else 1f,
        animationSpec = spring(dampingRatio = 0.28f, stiffness = 320f),
        label = "navigationBubbleScale"
    )
    Column(
        modifier = modifier
            .height(56.dp)
            .graphicsLayer {
                scaleX = bubbleScale
                scaleY = bubbleScale
            }
            .clickable(
                interactionSource = interactionSource,
                indication = androidx.compose.material3.ripple(
                    bounded = true,
                    color = NavigationGold
                ),
                onClick = onClick
            ),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Box(
            modifier = Modifier.size(22.dp),
            contentAlignment = Alignment.Center
        ) {
            OriginalNavigationGlyph(label = iconLabel, selected = selected)
        }
        Spacer(Modifier.height(2.dp))
        Text(
            label,
            color = if (selected) NavigationGold else NavigationInactive,
            fontSize = 11.sp,
            lineHeight = 11.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
        )
    }
}

@Composable
private fun OriginalNavigationGlyph(label: String, selected: Boolean) {
    val iconColor = if (selected) NavigationGold else NavigationInactive
    val backgroundColor = NavigationPanel
    Canvas(Modifier.size(22.dp)) {
        val sx = size.width / 24f
        val sy = size.height / 24f
        fun point(x: Float, y: Float) =
            androidx.compose.ui.geometry.Offset(x * sx, y * sy)
        val line = Stroke(width = 1.9.dp.toPx(), cap = StrokeCap.Round, join = androidx.compose.ui.graphics.StrokeJoin.Round)

        when (label) {
            "Home" -> {
                val house = Path().apply {
                    moveTo(2f * sx, 11f * sy)
                    lineTo(12f * sx, 3f * sy)
                    lineTo(22f * sx, 11f * sy)
                    moveTo(5f * sx, 10f * sy)
                    lineTo(5f * sx, 21f * sy)
                    lineTo(19f * sx, 21f * sy)
                    lineTo(19f * sx, 10f * sy)
                }
                if (selected) {
                    val filledHouse = Path().apply {
                        moveTo(12f * sx, 3f * sy)
                        lineTo(1f * sx, 12f * sy)
                        lineTo(4f * sx, 12f * sy)
                        lineTo(4f * sx, 22f * sy)
                        lineTo(20f * sx, 22f * sy)
                        lineTo(20f * sx, 12f * sy)
                        lineTo(23f * sx, 12f * sy)
                        close()
                    }
                    drawPath(filledHouse, iconColor)
                    drawRect(backgroundColor, topLeft = point(10f, 15f), size = androidx.compose.ui.geometry.Size(4f * sx, 7f * sy))
                } else {
                    drawPath(house, iconColor, style = line)
                }
            }
            "Sports" -> {
                drawCircle(iconColor, 9f * sx, point(12f, 12f), style = if (selected) androidx.compose.ui.graphics.drawscope.Fill else line)
                drawCircle(if (selected) backgroundColor else iconColor, 2.2f * sx, point(12f, 12f), style = if (selected) androidx.compose.ui.graphics.drawscope.Fill else line)
                drawArc(if (selected) backgroundColor else iconColor, 45f, 90f, false, androidx.compose.ui.geometry.Offset(3f * sx, 3f * sy), androidx.compose.ui.geometry.Size(18f * sx, 18f * sy), style = line)
                drawArc(if (selected) backgroundColor else iconColor, 225f, 90f, false, androidx.compose.ui.geometry.Offset(3f * sx, 3f * sy), androidx.compose.ui.geometry.Size(18f * sx, 18f * sy), style = line)
            }
            "OTT" -> {
                val outerTv = Path().apply {
                    moveTo(21f * sx, 6f * sy)
                    lineTo(13.41f * sx, 6f * sy)
                    lineTo(16.7f * sx, 2.71f * sy)
                    lineTo(16f * sx, 2f * sy)
                    lineTo(12f * sx, 6f * sy)
                    lineTo(8f * sx, 2f * sy)
                    lineTo(7.29f * sx, 2.71f * sy)
                    lineTo(10.59f * sx, 6f * sy)
                    lineTo(3f * sx, 6f * sy)
                    cubicTo(1.9f * sx, 6f * sy, 1f * sx, 6.9f * sy, 1f * sx, 8f * sy)
                    lineTo(1f * sx, 19f * sy)
                    cubicTo(1f * sx, 20.1f * sy, 1.9f * sx, 21f * sy, 3f * sx, 21f * sy)
                    lineTo(21f * sx, 21f * sy)
                    cubicTo(22.1f * sx, 21f * sy, 23f * sx, 20.1f * sy, 23f * sx, 19f * sy)
                    lineTo(23f * sx, 8f * sy)
                    cubicTo(23f * sx, 6.9f * sy, 22.1f * sx, 6f * sy, 21f * sx, 6f * sy)
                    close()
                }
                val screen = Path().apply {
                    moveTo(21f * sx, 19f * sy)
                    lineTo(3f * sx, 19f * sy)
                    lineTo(3f * sx, 8f * sy)
                    lineTo(21f * sx, 8f * sy)
                    close()
                }
                if (selected) {
                    drawPath(outerTv, iconColor)
                    drawPath(screen, backgroundColor)
                } else {
                    drawPath(outerTv, iconColor, style = line)
                    drawPath(screen, iconColor, style = line)
                }
            }
            "Downloads" -> {
                drawLine(iconColor, point(12f, 2f), point(12f, 15f), line.width)
                drawLine(iconColor, point(7f, 10f), point(12f, 15f), line.width)
                drawLine(iconColor, point(17f, 10f), point(12f, 15f), line.width)
                drawLine(iconColor, point(4f, 21f), point(20f, 21f), line.width)
            }
            "Library" -> {
                val backSheet = Path().apply {
                    moveTo(4f * sx, 6f * sy)
                    lineTo(2f * sx, 6f * sy)
                    lineTo(2f * sx, 20f * sy)
                    cubicTo(2f * sx, 21.1f * sy, 2.9f * sx, 22f * sy, 4f * sx, 22f * sy)
                    lineTo(18f * sx, 22f * sy)
                    lineTo(18f * sx, 20f * sy)
                    lineTo(4f * sx, 20f * sy)
                    close()
                }
                val frontSheet = Path().apply {
                    moveTo(8f * sx, 2f * sy)
                    lineTo(20f * sx, 2f * sy)
                    cubicTo(21.1f * sx, 2f * sy, 22f * sx, 2.9f * sy, 22f * sx, 4f * sy)
                    lineTo(22f * sx, 16f * sy)
                    cubicTo(22f * sx, 17.1f * sy, 21.1f * sx, 18f * sy, 20f * sx, 18f * sy)
                    lineTo(8f * sx, 18f * sy)
                    cubicTo(6.9f * sx, 18f * sy, 6f * sx, 17.1f * sy, 6f * sx, 16f * sy)
                    lineTo(6f * sx, 4f * sy)
                    cubicTo(6f * sx, 2.9f * sy, 6.9f * sx, 2f * sy, 8f * sx, 2f * sy)
                    close()
                }
                val play = Path().apply {
                    moveTo(11f * sx, 6f * sy)
                    lineTo(17f * sx, 10f * sy)
                    lineTo(11f * sx, 14f * sy)
                    close()
                }
                if (selected) {
                    drawPath(backSheet, iconColor)
                    drawPath(frontSheet, iconColor)
                    drawPath(play, backgroundColor)
                } else {
                    drawPath(backSheet, iconColor, style = line)
                    drawPath(frontSheet, iconColor, style = line)
                    drawPath(play, iconColor)
                }
            }
            else -> {
                if (selected) {
                    drawCircle(iconColor, 4f * sx, point(12f, 8f))
                    val person = Path().apply {
                        moveTo(4f * sx, 21f * sy)
                        lineTo(4f * sx, 19f * sy)
                        cubicTo(4f * sx, 16.2f * sy, 7.6f * sx, 14f * sy, 12f * sx, 14f * sy)
                        cubicTo(16.4f * sx, 14f * sy, 20f * sx, 16.2f * sy, 20f * sx, 19f * sy)
                        lineTo(20f * sx, 21f * sy)
                        close()
                    }
                    drawPath(person, iconColor)
                } else {
                    drawCircle(iconColor, 4f * sx, point(12f, 8f), style = line)
                    val person = Path().apply {
                        moveTo(4f * sx, 21f * sy)
                        lineTo(4f * sx, 19f * sy)
                        cubicTo(4f * sx, 16.2f * sy, 7.6f * sx, 14f * sy, 12f * sx, 14f * sy)
                        cubicTo(16.4f * sx, 14f * sy, 20f * sx, 16.2f * sy, 20f * sx, 19f * sy)
                        lineTo(20f * sx, 21f * sy)
                    }
                    drawPath(person, iconColor, style = line)
                }
            }
        }
    }
}

@Composable
private fun NavigationSectorScreen(
    title: String,
    selectedNavigation: Int,
    pulse: Float,
    savedItems: List<FlixoraMediaItem>,
    onItemClick: (FlixoraMediaItem) -> Unit,
    onUnsave: (FlixoraMediaItem) -> Unit,
    onNavigate: (Int) -> Unit
) {
    Box(Modifier.fillMaxSize().background(Background)) {
        Column(
            modifier = Modifier.fillMaxSize().statusBarsPadding()
        ) {
            if (title == "Saved") {
                Text(
                    "Saved",
                    color = MainText,
                    fontSize = 23.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = OpenSansFont,
                    modifier = Modifier.padding(start = 18.dp, end = 18.dp, top = 18.dp, bottom = 12.dp)
                )
                if (savedItems.isEmpty()) {
                    Box(
                        Modifier.weight(1f).fillMaxWidth(),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Canvas(Modifier.size(34.dp)) {
                                val w = size.width
                                val h = size.height
                                val bookmark = Path().apply {
                                    moveTo(w * 0.2f, h * 0.08f)
                                    lineTo(w * 0.8f, h * 0.08f)
                                    lineTo(w * 0.8f, h * 0.92f)
                                    lineTo(w * 0.5f, h * 0.70f)
                                    lineTo(w * 0.2f, h * 0.92f)
                                    close()
                                }
                                drawPath(
                                    bookmark,
                                    color = NavigationGold,
                                    style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round)
                                )
                            }
                            Spacer(Modifier.height(10.dp))
                            Text("No saved titles yet", color = MainText, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(
                            start = 14.dp, end = 14.dp, top = 4.dp, bottom = 112.dp
                        ),
                        verticalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        itemsIndexed(savedItems, key = { _, item -> item.id }) { _, item ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.Top
                            ) {
                                Box(
                                    modifier = Modifier
                                        .width(104.dp)
                                        .aspectRatio(2f / 3f)
                                        .clip(RoundedCornerShape(11.dp))
                                        .background(Panel)
                                        .clickable { onItemClick(item) },
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (item.cover.isNotBlank()) {
                                        AsyncImage(
                                            model = ImageRequest.Builder(LocalContext.current)
                                                .data(item.cover)
                                                .size(360, 540)
                                                .crossfade(false)
                                                .diskCachePolicy(CachePolicy.ENABLED)
                                                .memoryCachePolicy(CachePolicy.ENABLED)
                                                .build(),
                                            contentDescription = item.title,
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.fillMaxSize()
                                        )
                                    } else {
                                        Text("▧", color = MutedText, fontSize = 26.sp)
                                    }
                                }
                                Spacer(Modifier.width(13.dp))
                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.Top) {
                                    Text(
                                        item.title,
                                        color = MainText,
                                        fontSize = 15.sp,
                                        lineHeight = 19.sp,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 2,
                                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                                        modifier = Modifier.clickable { onItemClick(item) }
                                    )
                                    Spacer(Modifier.height(6.dp))
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        if (item.rating.isNotBlank()) {
                                            FlixoraGoldenRating(item.rating, 11.sp)
                                            Spacer(Modifier.width(8.dp))
                                        }
                                        Text(
                                            item.releaseDate.ifBlank { item.year }.ifBlank { "Year unavailable" },
                                            color = MutedText,
                                            fontSize = 11.sp
                                        )
                                    }
                                    Spacer(Modifier.height(5.dp))
                                    val mediaType = when (item.subjectType) {
                                        1 -> "Movie"
                                        2 -> "Web Series"
                                        3 -> "Drama"
                                        4 -> "Anime"
                                        6 -> "TV Show"
                                        else -> if (item.isSeries) "Series" else "Movie"
                                    }
                                    Text(mediaType, color = MutedText, fontSize = 11.sp)
                                    Spacer(Modifier.height(7.dp))
                                    Text(
                                        item.description.ifBlank { "No description available." },
                                        color = MutedText,
                                        fontSize = 11.sp,
                                        lineHeight = 15.sp,
                                        maxLines = 4,
                                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                                    )
                                    Spacer(Modifier.height(10.dp))
                                    Box(
                                        Modifier
                                            .clip(RoundedCornerShape(18.dp))
                                            .background(NavigationGold)
                                            .clickable { onUnsave(item) }
                                            .padding(horizontal = 16.dp, vertical = 8.dp)
                                    ) {
                                        Text("Unsaved", color = Color(0xFF090909), fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                        }
                    }
                }
            } else {
                Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    Text(title, color = MainText, fontSize = 22.sp, fontWeight = FontWeight.Bold, fontFamily = OpenSansFont)
                }
            }
        }
        BottomNavigationBar(
            selectedNavigation = selectedNavigation,
            pulse = pulse,
            onNavigate = onNavigate,
            modifier = Modifier.align(Alignment.BottomCenter)
        )
    }
}

@Composable
private fun SearchScreen(
    sections: List<FlixoraHomeSection>,
    showResultsPage: Boolean,
    onShowResultsPageChange: (Boolean) -> Unit,
    searchText: String,
    onSearchTextChange: (String) -> Unit,
    searchResults: List<FlixoraMediaItem>?,
    searchLoading: Boolean,
    searchError: String?,
    onSearch: (String) -> Unit,
    onItemClick: (FlixoraMediaItem) -> Unit,
    onBack: () -> Unit,
    navigationBar: @Composable () -> Unit
) {
    val context = LocalContext.current.applicationContext
    val keyboard = LocalSoftwareKeyboardController.current
    var history by remember { mutableStateOf<List<String>>(emptyList()) }
    val allItems = remember(sections) {
        sections.filter { !it.isBanner }.flatMap { section ->
            section.items.map { if (it.sourceSection.isBlank()) it.copy(sourceSection = section.title) else it }
        }.distinctBy { it.id }
    }
    val recommendedSearches = remember(allItems) {
        val trending = allItems.filter { it.sourceSection.contains("trending", true) ||
            it.sourceSection.contains("popular", true) }
        (trending + allItems).map { it.title.trim() }.filter { it.isNotBlank() }.distinct().take(12)
    }
    LaunchedEffect(Unit) {
        history = context.getSharedPreferences("flixora_search_history", Context.MODE_PRIVATE)
            .getString("queries", "").orEmpty().split("\n")
            .map { it.trim() }.filter { it.isNotBlank() }.distinct().take(20)
    }
    LaunchedEffect(searchText) {
        val query = searchText.trim()
        if (query.length >= 2) {
            delay(450)
            onSearch(query)
        }
    }
    fun submitSearch(value: String) {
        val query = value.trim()
        if (query.isBlank()) return
        onSearchTextChange(query)
        history = (listOf(query) + history.filterNot { it.equals(query, ignoreCase = true) }).take(20)
        context.getSharedPreferences("flixora_search_history", Context.MODE_PRIVATE)
            .edit().putString("queries", history.joinToString("\n")).apply()
        keyboard?.hide()
        onShowResultsPageChange(true)
        if (searchResults == null) onSearch(query)
    }

    fun leaveSearchResults() {
        onShowResultsPageChange(false)
        onSearchTextChange("")
        keyboard?.hide()
    }

    BackHandler(enabled = showResultsPage) {
        leaveSearchResults()
    }
    Column(Modifier.fillMaxSize().background(Background).statusBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(40.dp).clip(CircleShape).background(Panel)
                .clickable { if (showResultsPage) leaveSearchResults() else onBack() },
                contentAlignment = Alignment.Center) { Text("‹", color = MainText, fontSize = 30.sp) }
            Spacer(Modifier.width(10.dp))
            Text(if (showResultsPage) "Search Results" else "Search", color = MainText,
                fontSize = 20.sp, fontWeight = FontWeight.Bold, fontFamily = OpenSansFont)
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp).height(48.dp)
            .clip(RoundedCornerShape(24.dp)).background(Panel).padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Text("⌕", color = MutedText, fontSize = 21.sp)
            Spacer(Modifier.width(9.dp))
            Box(Modifier.weight(1f)) {
                if (searchText.isBlank()) Text("Search movies, web series, drama, anime...", color = MutedText, fontSize = 12.sp)
                BasicTextField(value = searchText, onValueChange = { value ->
                    onShowResultsPageChange(false)
                    onSearchTextChange(value)
                }, singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { submitSearch(searchText) }),
                    textStyle = androidx.compose.ui.text.TextStyle(color = MainText, fontSize = 14.sp, fontFamily = RobotoFont),
                    modifier = Modifier.fillMaxWidth())
            }
            if (searchText.isNotBlank()) Text("×", color = MainText, fontSize = 20.sp,
                modifier = Modifier.clickable {
                    onShowResultsPageChange(false)
                    onSearchTextChange("")
                }.padding(horizontal = 4.dp))
            Text("Go", color = Color(0xFFD6AD55), fontWeight = FontWeight.Bold,
                modifier = Modifier.clickable { submitSearch(searchText) }.padding(start = 8.dp))
        }
        LazyColumn(Modifier.weight(1f).fillMaxWidth(),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(top = 14.dp, bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (searchText.isNotBlank()) {
                item {
                    SectionHeading("Results for \"$searchText\"")
                }
            } else if (searchText.isBlank()) {
                if (history.isNotEmpty()) item {
                    SectionHeading("Search History")
                    LazyRow(contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        itemsIndexed(history, key = { index, query -> "history-$index-$query" }) { _, query ->
                            Box(Modifier.clip(RoundedCornerShape(20.dp)).background(Panel)
                                .clickable { submitSearch(query) }.padding(horizontal = 13.dp, vertical = 9.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text("◷", color = MutedText, fontSize = 12.sp)
                                    Spacer(Modifier.width(6.dp))
                                    Text(query, color = MainText, fontSize = 12.sp, maxLines = 1)
                                    Spacer(Modifier.width(8.dp))
                                    Text("×", color = MutedText, fontSize = 16.sp,
                                        modifier = Modifier.clickable {
                                            history = history.filterNot { it.equals(query, ignoreCase = true) }
                                            context.getSharedPreferences("flixora_search_history", Context.MODE_PRIVATE)
                                                .edit().putString("queries", history.joinToString("\n")).apply()
                                        })
                                }
                            }
                        }
                    }
                }
                item {
                    SectionHeading("Recommended Searches")
                    LazyRow(contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        itemsIndexed(recommendedSearches, key = { index, query -> "recommended-$index-$query" }) { _, query ->
                            Box(Modifier.clip(RoundedCornerShape(20.dp)).background(Panel)
                                .clickable { submitSearch(query) }.padding(horizontal = 13.dp, vertical = 9.dp)) {
                                Text(query, color = MainText, fontSize = 12.sp, maxLines = 1)
                            }
                        }
                    }
                }
            }
            if (searchText.trim().length >= 2 && searchLoading) item {
                Text("Searching Flixora…", color = MutedText, fontSize = 12.sp,
                    modifier = Modifier.padding(horizontal = 16.dp))
            }
            if (searchText.trim().length >= 2 && searchError != null) item {
                Text(searchError, color = Color(0xFFFFC857), fontSize = 12.sp,
                    modifier = Modifier.padding(horizontal = 16.dp))
            }
            if (searchText.trim().length >= 2 && searchResults != null) {
                if (searchResults.isEmpty()) item {
                    Text("No results found", color = MutedText, fontSize = 12.sp,
                        modifier = Modifier.padding(horizontal = 16.dp))
                } else {
                    itemsIndexed(searchResults, key = { index, item -> "search-result-$index-" + item.id }) { _, item ->
                        SearchResultListRow(item = item, onClick = { onItemClick(item) })
                    }
                }
            }
            if (searchText.isBlank() && !showResultsPage) {
                item { SectionHeading("For You") }
                item { ForYouSections(items = allItems, onItemClick = onItemClick) }
            }
        }
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            navigationBar()
        }
    }
}

@Composable
private fun SearchResultListRow(
    item: FlixoraMediaItem,
    onClick: () -> Unit
) {
    val context = LocalContext.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 5.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(Panel)
            .clickable(onClick = onClick)
            .padding(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .width(82.dp)
                .aspectRatio(2f / 3f)
                .clip(RoundedCornerShape(8.dp))
                .background(Color(0xFF252525)),
            contentAlignment = Alignment.Center
        ) {
            if (item.cover.isNotBlank()) {
                AsyncImage(
                    model = ImageRequest.Builder(context)
                        .data(item.cover)
                        .size(600, 900)
                        .crossfade(true)
                        .diskCachePolicy(CachePolicy.ENABLED)
                        .memoryCachePolicy(CachePolicy.ENABLED)
                        .build(),
                    contentDescription = item.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Text("▧", color = MutedText, fontSize = 24.sp)
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.Center
        ) {
            Text(
                item.title,
                color = MainText,
                fontSize = 14.sp,
                lineHeight = 18.sp,
                fontWeight = FontWeight.SemiBold,
                fontFamily = RobotoFont,
                maxLines = 2,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
            )
            val resultDate = item.releaseDate.ifBlank { item.year }
            Text(
                buildString {
                    append(browseKind(item))
                    if (resultDate.isNotBlank()) append("  •  ").append(resultDate)
                },
                color = Accent,
                fontSize = 10.sp,
                fontFamily = RobotoFont,
                maxLines = 1
            )
            if (item.rating.isNotBlank()) {
                Spacer(Modifier.height(5.dp))
                FlixoraGoldenRating(item.rating, 11.sp)
            }
            if (item.description.isNotBlank()) {
                Spacer(Modifier.height(6.dp))
                Text(
                    item.description,
                    color = MutedText,
                    fontSize = 11.sp,
                    lineHeight = 15.sp,
                    fontFamily = RobotoFont,
                    maxLines = 3,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun ForYouSections(
    items: List<FlixoraMediaItem>,
    onItemClick: (FlixoraMediaItem) -> Unit,
    onComingSoonBell: ((FlixoraMediaItem) -> Unit)? = null
) {
    val groups = remember(items) {
        listOf("Movies", "Web Series", "Drama", "Anime", "TV Shows").mapNotNull { type ->
            val matching = items.filter { browseKind(it) == type }.distinctBy { it.id }
            if (matching.isEmpty()) null else type to matching
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        groups.forEach { (title, groupItems) ->
            Column {
                SectionHeading(title)
                TwoRowPosterRail(title, groupItems, onItemClick, onComingSoonBell)
            }
        }
    }
}

@Composable
private fun TwoRowPosterRail(
    title: String,
    items: List<FlixoraMediaItem>,
    onItemClick: (FlixoraMediaItem) -> Unit,
    onComingSoonBell: ((FlixoraMediaItem) -> Unit)? = null
) {
    val context = LocalContext.current
    val columns = remember(items) { items.chunked(2) }
    LazyRow(Modifier.fillMaxWidth(),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        itemsIndexed(columns, key = { _, pair -> pair.first().id }) { _, pair ->
            Column(Modifier.width(116.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                pair.forEach { item ->
                    Column(Modifier.fillMaxWidth().clickable { onItemClick(item) }) {
                        Box(Modifier.fillMaxWidth().aspectRatio(2f / 3f).clip(RoundedCornerShape(10.dp)).background(Panel),
                            contentAlignment = Alignment.Center) {
                            if (item.cover.isNotBlank()) AsyncImage(
                                model = ImageRequest.Builder(context).data(item.cover).size(360, 540)
                                    .crossfade(false).diskCachePolicy(CachePolicy.ENABLED)
                                    .memoryCachePolicy(CachePolicy.ENABLED).build(),
                                contentDescription = item.title, contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize())
                            else Text("▧", color = MutedText, fontSize = 22.sp)
                            if (isComingSoonItem(item) && onComingSoonBell != null) {
                                Box(Modifier.align(Alignment.TopEnd).padding(4.dp).clip(CircleShape)
                                    .background(Color(0xCC111111)).clickable { onComingSoonBell(item) }.padding(5.dp)) {
                                    Text("🔔", fontSize = 10.sp)
                                }
                            }
                        }
                        Spacer(Modifier.height(4.dp))
                        Text(item.title, color = MainText, fontSize = 10.sp, maxLines = 1,
                            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                            fontWeight = FontWeight.Medium, fontFamily = OpenSansFont)
                    }
                }
            }
        }
    }
}

@Composable
private fun NavigationGlyph(label: String, selected: Boolean) {
    val iconColor = if (selected) Accent else MutedText
    val cutoutColor = Background
    Canvas(Modifier.size(24.dp)) {
        val sx = size.width / 24f
        val sy = size.height / 24f
        fun p(x: Float, y: Float) = androidx.compose.ui.geometry.Offset(x * sx, y * sy)
        val stroke = Stroke(width = 1.9.dp.toPx(), cap = StrokeCap.Round)
        when (label) {
            "Browser" -> {
                drawRoundRect(
                    iconColor,
                    topLeft = p(2.5f, 5f),
                    size = androidx.compose.ui.geometry.Size(19f * sx, 13.5f * sy),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(2.5f * sx, 2.5f * sy),
                    style = if (selected) androidx.compose.ui.graphics.drawscope.Fill else stroke
                )
                if (selected) {
                    drawLine(cutoutColor, p(8f, 12f), p(16f, 12f), strokeWidth = 1.5.dp.toPx())
                }
                drawLine(iconColor, p(8f, 18.5f), p(16f, 18.5f), strokeWidth = 1.7.dp.toPx(), cap = StrokeCap.Round)
                drawLine(iconColor, p(10f, 18.5f), p(9f, 21f), strokeWidth = 1.6.dp.toPx(), cap = StrokeCap.Round)
                drawLine(iconColor, p(14f, 18.5f), p(15f, 21f), strokeWidth = 1.6.dp.toPx(), cap = StrokeCap.Round)
                drawLine(iconColor, p(8f, 5f), p(5f, 2.5f), strokeWidth = 1.6.dp.toPx(), cap = StrokeCap.Round)
                drawLine(iconColor, p(16f, 5f), p(19f, 2.5f), strokeWidth = 1.6.dp.toPx(), cap = StrokeCap.Round)
            }
            "Saved" -> {
                drawRoundRect(
                    iconColor,
                    topLeft = p(4f, 4f),
                    size = androidx.compose.ui.geometry.Size(16f * sx, 16f * sy),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(2f * sx, 2f * sy),
                    style = if (selected) androidx.compose.ui.graphics.drawscope.Fill else stroke
                )
                drawRoundRect(
                    if (selected) cutoutColor else iconColor,
                    topLeft = p(1.5f, 7f),
                    size = androidx.compose.ui.geometry.Size(3f * sx, 11f * sy),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(1f * sx, 1f * sy),
                    style = if (selected) androidx.compose.ui.graphics.drawscope.Fill else stroke
                )
                val play = Path().apply {
                    moveTo(10f * sx, 8f * sy)
                    lineTo(16f * sx, 12f * sy)
                    lineTo(10f * sx, 16f * sy)
                    close()
                }
                drawPath(play, if (selected) cutoutColor else iconColor)
            }
            else -> {
                if (selected) {
                    drawCircle(iconColor, 4f * sx, p(12f, 7.5f))
                    val shoulders = Path().apply {
                        moveTo(4f * sx, 20f * sy)
                        cubicTo(4.5f * sx, 15.5f * sy, 8f * sx, 13.5f * sy, 12f * sx, 13.5f * sy)
                        cubicTo(16f * sx, 13.5f * sy, 19.5f * sx, 15.5f * sy, 20f * sx, 20f * sy)
                        close()
                    }
                    drawPath(shoulders, iconColor)
                } else {
                    drawCircle(iconColor, 4f * sx, p(12f, 7.5f), style = stroke)
                    val shoulders = Path().apply {
                        moveTo(4f * sx, 20f * sy)
                        cubicTo(4.5f * sx, 15.5f * sy, 8f * sx, 13.5f * sy, 12f * sx, 13.5f * sy)
                        cubicTo(16f * sx, 13.5f * sy, 19.5f * sx, 15.5f * sy, 20f * sx, 20f * sy)
                    }
                    drawPath(shoulders, iconColor, style = stroke)
                }
            }
        }
    }
}

@Composable
private fun HeroAction(label: String, enabled: Boolean, onClick: () -> Unit = {}) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(20.dp))
            .background(if (enabled) Accent else Color(0xFF303030))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 13.dp, vertical = 9.dp)
    ) {
        Text(label, color = if (enabled) Background else MutedText, fontSize = 12.sp)
    }
}

@Composable
private fun SectionHeading(title: String) {
    Text(
        title,
        color = MainText,
        fontSize = 17.sp,
        fontWeight = FontWeight.SemiBold,
        fontFamily = OpenSansFont,
        modifier = Modifier.padding(horizontal = 16.dp)
    )
}

@Composable
private fun ContentRow(
    items: List<FlixoraMediaItem>,
    onComingSoonBell: ((FlixoraMediaItem) -> Unit)? = null,
    onItemClick: (FlixoraMediaItem) -> Unit
) {
    val listState = rememberLazyListState()
    LazyRow(
        state = listState,
        modifier = Modifier.fillMaxWidth(),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(
            horizontal = 16.dp,
            vertical = 10.dp
        ),
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        itemsIndexed(items, key = { _, item -> item.id }) { index, item ->
            Column(
                modifier = Modifier
                    .width(104.dp)
                    .clickable { onItemClick(item) }
                    .graphicsLayer {
                        val visibleItem = listState.layoutInfo.visibleItemsInfo
                            .firstOrNull { it.index == index }
                        if (visibleItem != null) {
                            val itemCenter = visibleItem.offset + visibleItem.size / 2f
                            val viewportCenter =
                                (listState.layoutInfo.viewportStartOffset +
                                    listState.layoutInfo.viewportEndOffset) / 2f
                            val halfViewport = (
                                listState.layoutInfo.viewportEndOffset -
                                    listState.layoutInfo.viewportStartOffset
                                ).coerceAtLeast(1) / 2f
                            val distance = ((itemCenter - viewportCenter) / halfViewport)
                                .coerceIn(-1f, 1f)
                            rotationY = -distance * 10f
                            val scale = 1f - abs(distance) * 0.055f
                            scaleX = scale
                            scaleY = scale
                            cameraDistance = 10f * density
                        }
                    }
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(2f / 3f)
                        .clip(RoundedCornerShape(topStart = 12.dp, topEnd = 12.dp))
                        .background(Panel)
                        .border(
                            BorderStroke(1.dp, Color.White.copy(alpha = 0.07f)),
                            RoundedCornerShape(topStart = 12.dp, topEnd = 12.dp)
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    if (item.cover.isNotBlank()) {
                        AsyncImage(
                            model = ImageRequest.Builder(LocalContext.current)
                                .data(item.cover)
                                .size(360, 540)
                                .crossfade(false)
                                .diskCachePolicy(CachePolicy.ENABLED)
                                .memoryCachePolicy(CachePolicy.ENABLED)
                                .build(),
                            contentDescription = item.title,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        Text("▧", color = Color(0xFF555555), fontSize = 25.sp)
                    }
                    if (isComingSoonItem(item)) {
                        Column(modifier = Modifier.align(Alignment.TopEnd).padding(5.dp),
                            horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Box(Modifier.clip(RoundedCornerShape(20.dp)).background(Color(0xCC171717))
                                .clickable { onComingSoonBell?.invoke(item) }
                                .padding(horizontal = 5.dp, vertical = 3.dp)) { Text("🔔", fontSize = 11.sp) }
                            if (item.releaseDate.isNotBlank()) {
                                Box(Modifier.clip(RoundedCornerShape(4.dp)).background(Color(0xCC171717))
                                    .padding(horizontal = 5.dp, vertical = 3.dp)) {
                                    Text(item.releaseDate, color = Color.White, fontSize = 8.sp, maxLines = 1)
                                }
                            }
                        }
                    }
                }
                Box(
                    modifier = Modifier.fillMaxWidth()
                        .clip(RoundedCornerShape(bottomStart = 12.dp, bottomEnd = 12.dp))
                        .background(Color(0xFF292929))
                        .padding(horizontal = 5.dp, vertical = 4.dp),
                    contentAlignment = Alignment.CenterStart
                ) {
                    Text(item.title, color = MainText, fontSize = 10.sp, maxLines = 1,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                        fontWeight = FontWeight.Medium, fontFamily = OpenSansFont)
                }
            }
        }
    }

}

private fun isComingSoonItem(item: FlixoraMediaItem): Boolean =
    item.sourceSection.contains("coming soon", ignoreCase = true) ||
        item.sourceSection.contains("upcoming", ignoreCase = true)

@Composable
private fun ComingSoonScreen(
    item: FlixoraMediaItem,
    recommendations: List<FlixoraMediaItem>,
    onBack: () -> Unit,
    onItemClick: (FlixoraMediaItem) -> Unit
) {
    val context = LocalContext.current.applicationContext
    val scope = rememberCoroutineScope()
    var requestCount by remember(item.id) { mutableIntStateOf(0) }
    var requested by remember(item.id) { mutableStateOf(false) }
    var loading by remember(item.id) { mutableStateOf(true) }
    var sending by remember(item.id) { mutableStateOf(false) }
    var requestError by remember(item.id) { mutableStateOf<String?>(null) }

    LaunchedEffect(item.id) {
        loading = true
        runCatching { ComingSoonRequestRepository.getStatus(context, item.id) }
            .onSuccess {
                requestCount = it.requestCount.toInt()
                requested = it.requested
            }
            .onFailure { requestError = it.message ?: "Could not load request status" }
        loading = false
    }

    Column(
        modifier = Modifier.fillMaxSize().background(Background)
            .statusBarsPadding().verticalScroll(rememberScrollState())
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("‹  Back", color = MainText,
                modifier = Modifier.clip(RoundedCornerShape(10.dp))
                    .clickable(onClick = onBack).padding(horizontal = 12.dp, vertical = 10.dp))
            Spacer(Modifier.weight(1f))
            Text("FLIXORA", color = Accent, fontWeight = FontWeight.Bold, fontFamily = OpenSansFont)
        }
        Box(
            modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f).background(Panel)
        ) {
            AsyncImage(
                model = item.backdrop.ifBlank { item.cover },
                contentDescription = item.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 18.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            AsyncImage(
                model = item.cover,
                contentDescription = item.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.width(88.dp).aspectRatio(2f / 3f)
                    .clip(RoundedCornerShape(10.dp))
            )
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(item.title, color = MainText, fontSize = 19.sp,
                    fontWeight = FontWeight.Bold, fontFamily = OpenSansFont)
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    item.rating.takeIf { it.isNotBlank() }?.let {
                        FlixoraGoldenRating(it, 12.sp)
                        Spacer(Modifier.width(7.dp))
                    }
                    Text(
                        when (item.subjectType) {
                            1 -> "Movie"
                            2 -> "Web Series"
                            3 -> "Drama"
                            4 -> "Anime"
                            6 -> "TV Show"
                            else -> if (item.isSeries) "Series" else "Movie"
                        },
                        color = MutedText,
                        fontSize = 12.sp
                    )
                }
            }
        }
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)
                .border(BorderStroke(1.dp, Color(0xFFD6AD55)), RoundedCornerShape(14.dp))
                .padding(16.dp)
        ) {
            Text("Coming soon", color = Color(0xFFD6AD55),
                fontSize = 18.sp, fontWeight = FontWeight.Bold, fontFamily = OpenSansFont)
            Spacer(Modifier.height(10.dp))
            Text("Tap Give Me it to tell us how much you want it.",
                color = MainText, fontSize = 13.sp)
            Spacer(Modifier.height(6.dp))
            Text("We will find it for you asap:)",
                color = MutedText, fontSize = 13.sp)
            Spacer(Modifier.height(16.dp))
            Box(
                modifier = Modifier.fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(if (requested) Color(0xFF38332A) else Color(0xFFD6AD55))
                    .clickable(enabled = !sending) {
                        scope.launch {
                            sending = true
                            requestError = null
                            runCatching { ComingSoonRequestRepository.submit(context, item.id) }
                                .onSuccess {
                                    requestCount = it.requestCount.toInt()
                                    requested = it.requested
                                }
                                .onFailure { requestError = it.message ?: "Request could not be sent" }
                            sending = false
                        }
                    }.padding(vertical = 13.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    when {
                        sending -> "Sending…"
                        requested -> "Requested ✓"
                        else -> "Give Me It"
                    },
                    color = if (requested) Color(0xFFD6AD55) else Color(0xFF080808),
                    fontWeight = FontWeight.Bold
                )
            }
            Spacer(Modifier.height(8.dp))
            Text(
                if (loading) "Loading requests…" else "$requestCount people requested this",
                color = MutedText, fontSize = 11.sp
            )
            requestError?.let {
                Text(it, color = Color(0xFFFF8A80), fontSize = 11.sp)
            }
        }
        Spacer(Modifier.height(24.dp))
        SectionHeading("For You")
        ForYouSections(
            items = recommendations,
            onItemClick = onItemClick,
            onComingSoonBell = { next ->
                scope.launch { runCatching { ComingSoonRequestRepository.submit(context, next.id) } }
            }
        )
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun EmptyContentRow() {
    // Do not render fake dark poster cards while real Home content is unavailable.
    Spacer(Modifier.height(8.dp))
}