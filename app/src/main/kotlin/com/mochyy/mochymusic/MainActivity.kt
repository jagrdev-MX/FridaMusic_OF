// MainActivity.kt

package com.mochyy.mochymusic

import android.Manifest
import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.IBinder
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import com.mochyy.mochymusic.ui.component.LocalSharedTransitionScope
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.areNavigationBarsVisible
import androidx.compose.foundation.layout.areStatusBarsVisible
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.add
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.systemBarsIgnoringVisibility
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialogDefaults
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.contentColorFor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import com.mochyy.mochymusic.ui.component.lookScreen
import com.mochyy.mochymusic.ui.component.lookTransitionGlitch
import androidx.compose.ui.draw.drawWithCache
import com.mochyy.mochymusic.ui.utils.isWideLayout
import com.mochyy.mochymusic.link.isTelevision
import com.mochyy.mochymusic.ui.utils.stableSystemBars
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.createLifecycleAwareWindowRecomposer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.util.fastAny
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.app.ActivityCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import androidx.core.util.Consumer
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.coroutineScope
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import coil3.compose.AsyncImage
import coil3.imageLoader
import coil3.request.CachePolicy
import coil3.request.ImageRequest
import coil3.request.allowHardware
import coil3.request.crossfade
import coil3.toBitmap
import com.mochyy.mochymusic.backend.CatalogBackend
import com.mochyy.mochymusic.module.catalog.SongItem
import com.mochyy.mochymusic.module.catalog.WatchEndpoint
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.constants.AppBarHeight
import com.mochyy.mochymusic.constants.DarkModeKey
import com.mochyy.mochymusic.ui.utils.defaultMotionEnter
import com.mochyy.mochymusic.ui.utils.defaultMotionExit
import com.mochyy.mochymusic.ui.theme.ForceDarkTheme
import com.mochyy.mochymusic.constants.DefaultOpenTabKey
import com.mochyy.mochymusic.constants.CropAlbumArtKey
import com.mochyy.mochymusic.constants.GridItemsSizeKey
import com.mochyy.mochymusic.constants.GridItemSize
import com.mochyy.mochymusic.constants.SwipeToSongKey
import com.mochyy.mochymusic.constants.DynamicThemeKey
import com.mochyy.mochymusic.constants.EnableHighRefreshRateKey
import com.mochyy.mochymusic.constants.MiniPlayerBottomSpacing
import com.mochyy.mochymusic.constants.MiniPlayerHeight
import com.mochyy.mochymusic.constants.NavigationBarHeight
import com.mochyy.mochymusic.constants.SlimNavBarHeight
import com.mochyy.mochymusic.constants.SlimNavBarKey

import com.mochyy.mochymusic.core.updater.getAutoUpdateCheckSetting
import com.mochyy.mochymusic.core.updater.isNewerVersion
import com.mochyy.mochymusic.core.updater.saveUpdateAvailableState
import com.mochyy.mochymusic.core.updater.getUpdateNotificationsSetting
import android.util.Log
import androidx.compose.ui.platform.LocalContext
import com.mochyy.mochymusic.ui.component.GlassState
import com.mochyy.mochymusic.ui.component.glassRoot
import com.mochyy.mochymusic.constants.PauseListenHistoryKey
import com.mochyy.mochymusic.constants.PauseSearchHistoryKey
import com.mochyy.mochymusic.constants.PureBlackKey
import com.mochyy.mochymusic.constants.SelectedThemeColorKey
import com.mochyy.mochymusic.db.MusicDatabase
import com.mochyy.mochymusic.db.entities.SearchHistory
import com.mochyy.mochymusic.extensions.toEnum
import com.mochyy.mochymusic.models.toMediaMetadata
import com.mochyy.mochymusic.playback.DownloadUtil
import com.mochyy.mochymusic.playback.MusicService
import com.mochyy.mochymusic.playback.MusicService.MusicBinder
import com.mochyy.mochymusic.playback.PlayerConnection
import com.mochyy.mochymusic.playback.queues.YouTubeQueue
import com.mochyy.mochymusic.ui.component.AppNavigationBar
import com.mochyy.mochymusic.ui.component.navigateToTab
import com.mochyy.mochymusic.ui.component.onTabTapped
import com.mochyy.mochymusic.ui.component.LocalBottomSheetPageState
import com.mochyy.mochymusic.ui.component.LocalMenuState
import com.mochyy.mochymusic.ui.component.BottomSheetState
import com.mochyy.mochymusic.ui.component.rememberBottomSheetState
import com.mochyy.mochymusic.ui.component.shimmer.ShimmerTheme
import com.mochyy.mochymusic.ui.menu.YouTubeSongMenu
import com.mochyy.mochymusic.ui.player.BottomSheetPlayer
import com.mochyy.mochymusic.ui.screens.Screens
import com.mochyy.mochymusic.ui.screens.search.requestSearchFocus
import com.mochyy.mochymusic.ui.screens.search.searchRoute
import com.mochyy.mochymusic.ui.screens.navigationBuilder
import com.mochyy.mochymusic.ui.screens.DarkMode
import com.mochyy.mochymusic.ui.screens.NavigationTab
import com.mochyy.mochymusic.ui.theme.ColorSaver
import com.mochyy.mochymusic.ui.theme.DefaultThemeColor
import com.mochyy.mochymusic.ui.theme.MochyTheme
import com.mochyy.mochymusic.ui.theme.extractThemeColor
import com.mochyy.mochymusic.ui.utils.appBarScrollBehavior
import com.mochyy.mochymusic.ui.utils.resetHeightOffset
import com.mochyy.mochymusic.ui.utils.handOffToLaunchIntro
import com.mochyy.mochymusic.ui.launch.LaunchGate
import com.mochyy.mochymusic.ui.launch.LaunchIntroOverlay
import com.mochyy.mochymusic.ui.launch.LaunchIntroState
import com.mochyy.mochymusic.ui.launch.LocalLaunchIntro
import com.mochyy.mochymusic.ui.launch.launchRise
import com.mochyy.mochymusic.LocalDatabase
import com.mochyy.mochymusic.LocalDownloadUtil
import com.mochyy.mochymusic.utils.SyncUtils
import com.mochyy.mochymusic.utils.dataStore
import com.mochyy.mochymusic.utils.get
import com.mochyy.mochymusic.utils.rememberEnumPreference
import com.mochyy.mochymusic.utils.rememberPreference
import com.mochyy.mochymusic.utils.reportException
import com.valentinilk.shimmer.LocalShimmerTheme
import dagger.hilt.android.AndroidEntryPoint
import com.mochyy.mochymusic.ui.screens.setup.SetupWizardContainer
import kotlinx.coroutines.Dispatchers
import androidx.datastore.preferences.core.edit
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import timber.log.Timber
import javax.inject.Inject

private const val BackgroundZoomOnExpand = true

@Suppress("DEPRECATION", "ASSIGNED_BUT_NEVER_ACCESSED_VARIABLE")

private const val SETUP_MARKER_FILE = "setup_wizard_completed"

private fun hasOnboardedOnThisInstall(context: android.content.Context): Boolean {
    if (runCatching { java.io.File(context.noBackupFilesDir, SETUP_MARKER_FILE).exists() }.getOrDefault(false)) {
        return true
    }

    if (isUpgradedInstall(context)) {
        markOnboardedOnThisInstall(context)
        return true
    }
    return false
}

/** True when this package has been updated in place at least once, i.e. it is not a fresh install. */
private fun isUpgradedInstall(context: android.content.Context): Boolean =
    runCatching {
        val info = context.packageManager.getPackageInfo(context.packageName, 0)
        info.lastUpdateTime > info.firstInstallTime
    }.getOrDefault(false)

// also called by the import once it has swapped the old library in, so onboarding doesn't show again
internal fun markOnboardedOnThisInstall(context: android.content.Context) {
    runCatching { java.io.File(context.noBackupFilesDir, SETUP_MARKER_FILE).createNewFile() }
}

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(com.mochyy.mochymusic.i18n.AppLanguage.wrapActivityContext(newBase))
    }
    companion object {
        private const val ACTION_SEARCH = "com.mochyy.mochymusic.action.SEARCH"
        private const val ACTION_LIBRARY = "com.mochyy.mochymusic.action.LIBRARY"
    }

    @Inject
    lateinit var database: MusicDatabase

    @Inject
    lateinit var downloadUtil: DownloadUtil

    @Inject
    lateinit var syncUtils: SyncUtils

    @Inject
    lateinit var essentialPacks: com.mochyy.mochymusic.modules.EssentialPacks

    // made only when first used, so a phone with nothing paired never builds it on the way in
    @Inject
    lateinit var phoneLink: dagger.Lazy<com.mochyy.mochymusic.link.phone.PhoneLinkHost>

    private lateinit var navController: NavHostController
    private var pendingIntent: Intent? = null

    private var playerConnection by mutableStateOf<PlayerConnection?>(null)

    /** Bumped when launched from an update notification; the composition opens the version sheet. */
    private var openUpdateRequests by mutableStateOf(0)

    // the device link's notification asks for its sheet through this
    private var openDevicesRequests by mutableStateOf(0)

    /** A fresh launch from the launcher plays the launch intro (ui/launch/LaunchIntro.kt). */
    private var introRequested = false

    // keeps the app's animation speed following android's own animation scale while we're open
    private var systemScaleObserver: android.database.ContentObserver? = null
    private var introPlays = false
    private var rootGlassState: GlassState? = null

    private val serviceConnection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
            if (service is MusicBinder) {
                try {
                    connectTo(service)
                    Timber.tag("MainActivity").d("PlayerConnection created successfully")
                } catch (e: Exception) {
                    Timber.tag("MainActivity").e(e, "Failed to create PlayerConnection")

                    lifecycleScope.launch {
                        delay(500)
                        try {
                            connectTo(service)
                        } catch (e2: Exception) {
                            Timber.tag("MainActivity").e(e2, "Failed to create PlayerConnection on retry")
                        }
                    }
                }
            }
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            com.mochyy.mochymusic.link.LinkPlayer.release(playerConnection)
            playerConnection?.dispose()
            playerConnection = null
        }
    }

    // each return to the app binds again, release the connection it replaces or its listener and poller keep running
    private fun connectTo(binder: MusicBinder) {
        val previous = playerConnection
        // A normal foreground bind can return the same service. Keep the live UI flows and
        // artwork painters instead of briefly replacing them with a fresh connection.
        if (previous?.service === binder.service) {
            previous.isUiVisible.value = true
            return
        }
        playerConnection = PlayerConnection(this, binder, database, lifecycleScope).also {
            // the retry above can land after onStop, so it starts resting if the app is already hidden
            it.isUiVisible.value = lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED)
            // another phone steering this one plays through it
            com.mochyy.mochymusic.link.LinkPlayer.connection = it
        }
        com.mochyy.mochymusic.link.LinkPlayer.release(previous)
        previous?.dispose()
    }

    override fun onStart() {
        super.onStart()
        playerConnection?.isUiVisible?.value = true
        // paired phones are checked on only when at least one device is paired, keeping PhoneLinkHost lazy otherwise
        if (!isTelevision() && com.mochyy.mochymusic.link.phone.PhoneLinkHost.hasPairedDevices(this)) {
            phoneLink.get().appShown()
        }

        bindService(
            Intent(this, MusicService::class.java),
            serviceConnection,
            BIND_AUTO_CREATE
        )
    }

    override fun onStop() {
        playerConnection?.isUiVisible?.value = false
        if (!isTelevision() && com.mochyy.mochymusic.link.phone.PhoneLinkHost.hasPairedDevices(this)) {
            phoneLink.get().appHidden()
        }
        // drop the recorded backdrop display list and idle video players while the window is hidden
        rootGlassState?.discard()
        com.mochyy.mochymusic.ui.player.video.YouTubeVideoSessions.releaseIdle()
        if (!isChangingConfigurations) (application as? App)?.let { com.mochyy.mochymusic.utils.AppMemory.onWindowHidden(it, it.applicationScope) }
        unbindService(serviceConnection)
        super.onStop()
    }

    override fun onDestroy() {
        super.onDestroy()
        systemScaleObserver?.let { contentResolver.unregisterContentObserver(it) }
        systemScaleObserver = null
        rootGlassState?.discard()
        rootGlassState = null
        // the service outlives us, so take our listener off its player or a recreate leaves the old one firing
        com.mochyy.mochymusic.link.LinkPlayer.release(playerConnection)
        playerConnection?.dispose()
        playerConnection = null
        // closed for good while the music plays on: the covers decoded for this screen have nothing left to show on
        if (isFinishing) coil3.SingletonImageLoader.get(this).memoryCache?.clear()
    }

    override fun onResume() {
        super.onResume()
        lifecycleScope.launch {
            dataStore.edit { it[com.mochyy.mochymusic.constants.LastAppOpenAtKey] = System.currentTimeMillis() }
            com.jagr.fridamusic.notifications.RecommendationNotificationScheduler(this@MainActivity).reconcile()
        }
        com.mochyy.mochymusic.ui.screens.donate.SupportBillingSession.get(this).onResume()
    }

    // only a phone with something paired can be steering anything, so nothing of the link wakes up for everyone else
    private fun steeringRemote(): com.mochyy.mochymusic.link.remote.RemoteControl? {
        if (isTelevision() || !com.mochyy.mochymusic.link.phone.PhoneLinkHost.hasPairedDevices(this)) return null
        return dagger.hilt.android.EntryPointAccessors.fromApplication(
            applicationContext,
            com.mochyy.mochymusic.link.remote.RemoteControlEntryPoint::class.java,
        ).remoteControl()
    }

    // steering a device and playing nothing here, the volume keys turn that device up and down like its own remote
    override fun dispatchKeyEvent(event: android.view.KeyEvent): Boolean {
        val code = event.keyCode
        if (code == android.view.KeyEvent.KEYCODE_VOLUME_UP || code == android.view.KeyEvent.KEYCODE_VOLUME_DOWN) {
            val remote = steeringRemote()
            if (remote != null && remote.takesVolumeKeys()) {
                if (event.action == android.view.KeyEvent.ACTION_DOWN) remote.stepVolume(up = code == android.view.KeyEvent.KEYCODE_VOLUME_UP)
                return true
            }
        }
        return super.dispatchKeyEvent(event)
    }

    // home can show the same playlist in two rows, so the card under the finger claims the page's grow animation before the tap lands
    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        if (ev.actionMasked == MotionEvent.ACTION_DOWN) {
            com.mochyy.mochymusic.ui.component.claimContainerTransformAt(androidx.compose.ui.geometry.Offset(ev.x, ev.y))
        }
        return super.dispatchTouchEvent(ev)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.action == com.mochyy.mochymusic.ui.screens.update.ActionOpenUpdate) {
            openUpdateRequests++
            return
        }
        if (::navController.isInitialized) {
            handleDeepLinkIntent(intent, navController)
        } else {
            pendingIntent = intent
        }
    }

    @SuppressLint("UnusedMaterial3ScaffoldPaddingParameter")
    @OptIn(ExperimentalMaterial3Api::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen().handOffToLaunchIntro { introPlays }
        super.onCreate(savedInstanceState)
        // a tv that opens the phone app from an old shortcut gets the big-screen one instead
        if (savedInstanceState == null && intent?.action == Intent.ACTION_MAIN && isTelevision()) {
            startActivity(Intent(this, com.mochyy.mochymusic.ui.tv.TvActivity::class.java))
            finish()
            return
        }
        introRequested = savedInstanceState == null && intent?.action == Intent.ACTION_MAIN
        if (introRequested) LaunchGate.begin() else LaunchGate.skip()
        // kept in step with the icon in use, in case it was switched some way other than customisation
        com.mochyy.mochymusic.utils.AppIcons.syncSplash(this)
        // the first start after an import says so once the intro is out of the way
        com.mochyy.mochymusic.importer.transfer.TransferRestore.takeRestoredNote(this)?.let { note ->
            lifecycleScope.launch {
                LaunchGate.awaitIntro()
                com.mochyy.mochymusic.ui.component.TopToaster.show(note, iconRes = R.drawable.backup, durationMs = 5000L)
            }
        }
        if (savedInstanceState == null && intent?.action == com.mochyy.mochymusic.ui.screens.update.ActionOpenUpdate) {
            openUpdateRequests++
        }

        window.decorView.layoutDirection = View.LAYOUT_DIRECTION_LTR
        WindowCompat.setDecorFitsSystemWindows(window, false)
        // upright unless landscape is unlocked in Experimental; set before the first frame, so it never opens sideways and then turns
        if (!isTelevision()) {
            com.mochyy.mochymusic.ui.utils.WindowTurning.setUnlocked(this, dataStore[com.mochyy.mochymusic.constants.LandscapeUnlockedKey] == true)
        }
        systemScaleObserver = com.mochyy.mochymusic.ui.utils.AppMotion.followSystemScale(this)
        moveOffOldLyricsShaderSwitch()
        followLookSettings()

        com.mochyy.mochymusic.ui.utils.ScreenProtection.follow(this)

        // our own animation scale goes into the window's recomposer, so the customize speed and the off switch reach every animation
        val motionRecomposer = window.decorView.createLifecycleAwareWindowRecomposer(
            com.mochyy.mochymusic.ui.utils.AppMotion.durationScale,
            lifecycle,
        )
        setContent(parent = motionRecomposer) {
            mochyApp(
                playerConnection = playerConnection,
                database = database,
                downloadUtil = downloadUtil,
                syncUtils = syncUtils,
            )
        }
    }

    @SuppressLint("UnusedMaterial3ScaffoldPaddingParameter")
    @OptIn(ExperimentalMaterial3Api::class, androidx.compose.animation.ExperimentalSharedTransitionApi::class)
    @Composable
    private fun mochyApp(
        playerConnection: PlayerConnection?,
        database: MusicDatabase,
        downloadUtil: DownloadUtil,
        syncUtils: SyncUtils,
    ) {
        val enableDynamicTheme by rememberPreference(DynamicThemeKey, defaultValue = true)
        val enableHighRefreshRate by rememberPreference(EnableHighRefreshRateKey, defaultValue = true)
        val context = LocalContext.current

        LaunchedEffect(Unit) {
            if (com.mochyy.mochymusic.core.FridaDistribution.externalUpdates && getAutoUpdateCheckSetting(context)) {

                delay(2000L)
                // same cached lookup the version sheet and home prompt use, this app's own releases, launch time only and nothing about updates runs in the background
                val channel = com.mochyy.mochymusic.core.updater.updateChannel(context)
                val release = com.mochyy.mochymusic.core.updater.getLatestRelease(channel).getOrNull()
                val isAvailable = release != null &&
                    com.mochyy.mochymusic.core.updater.isNewerThanInstalled(release.version)
                saveUpdateAvailableState(context, isAvailable)

                if (release != null && isAvailable && getUpdateNotificationsSetting(context)) {
                    // At most three reminders per release (now, +2 weeks, +3 months).
                    com.mochyy.mochymusic.ui.screens.update.maybeNotifyUpdate(context, release)
                }
            }
        }

        // The Activity is the only owner of this window flag; scoped player requests are combined here.
        val keepScreenOn by rememberPreference(com.mochyy.mochymusic.constants.KeepScreenOn, defaultValue = false)
        val keepMusic by rememberPreference(com.mochyy.mochymusic.constants.KeepScreenOnMusicKey, defaultValue = true)
        val keepVideo by rememberPreference(com.mochyy.mochymusic.constants.KeepScreenOnVideoKey, defaultValue = true)
        val keepLyrics by rememberPreference(com.mochyy.mochymusic.constants.KeepScreenOnLyricsKey, defaultValue = true)
        val keepAlways by rememberPreference(com.mochyy.mochymusic.constants.KeepScreenOnAlwaysKey, defaultValue = true)
        val playerAwakeState = remember { com.mochyy.mochymusic.ui.player.PlayerAwakeState() }
        val shouldKeepScreenOn = keepScreenOn && (
            keepAlways ||
                (keepMusic && playerAwakeState.musicExpanded) ||
                (keepVideo && playerAwakeState.videoExpanded) ||
                (keepLyrics && (playerAwakeState.lyricsVisible || playerAwakeState.videoLyricsVisible))
            ) || playerAwakeState.bedsideAwake
        val awakeWindow = this@MainActivity.window
        SideEffect {
            val flag = WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
            val applied = awakeWindow.attributes.flags and flag != 0
            if (shouldKeepScreenOn && !applied) awakeWindow.addFlags(flag)
            else if (!shouldKeepScreenOn && applied) awakeWindow.clearFlags(flag)
        }
        DisposableEffect(awakeWindow) {
            onDispose { awakeWindow.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }
        }

        LaunchedEffect(enableHighRefreshRate) {
            val window = this@MainActivity.window
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                val layoutParams = window.attributes
                if (enableHighRefreshRate) {
                    layoutParams.preferredDisplayModeId = highRefreshModeId()
                } else {
                    val modes = window.windowManager.defaultDisplay.supportedModes
                    val mode60 = modes.firstOrNull { kotlin.math.abs(it.refreshRate - 60f) < 1f }
                        ?: modes.minByOrNull { kotlin.math.abs(it.refreshRate - 60f) }

                    if (mode60 != null) {
                        layoutParams.preferredDisplayModeId = mode60.modeId
                    }
                }
                window.attributes = layoutParams
            } else {
                val params = window.attributes
                if (enableHighRefreshRate) {
                    params.preferredRefreshRate = 0f
                    params.preferredDisplayModeId = highRefreshModeId()
                } else {
                    params.preferredRefreshRate = 60f
                    params.preferredDisplayModeId = 0
                }
                window.attributes = params
            }
        }

        val useDarkTheme = ForceDarkTheme

        LaunchedEffect(useDarkTheme) {
            setSystemBarAppearance(useDarkTheme)
        }

        val pureBlackEnabled by rememberPreference(PureBlackKey, defaultValue = false)
        // pure black only makes sense on the dark scheme, in light mode it paints black under light colours and the app looks dark on a phone set to light
        val pureBlack = pureBlackEnabled && useDarkTheme

        val (selectedThemeColorInt) = rememberPreference(SelectedThemeColorKey, defaultValue = DefaultThemeColor.toArgb())
        val selectedThemeColor = Color(selectedThemeColorInt)

        var themeColor by rememberSaveable(stateSaver = ColorSaver) {
            mutableStateOf(selectedThemeColor)
        }

        LaunchedEffect(selectedThemeColor) {
            if (!enableDynamicTheme) {
                themeColor = selectedThemeColor
            }
        }

        // the launch intro waits for this so the whole app doesn't recompose for a new colour scheme halfway through it
        var themeSettled by remember { mutableStateOf(false) }

        LaunchedEffect(playerConnection, enableDynamicTheme, selectedThemeColor) {
            val playerConnection = playerConnection
            if (!enableDynamicTheme || playerConnection == null) {
                themeColor = selectedThemeColor
                if (!enableDynamicTheme) themeSettled = true
                return@LaunchedEffect
            }

            // pause dynamic theme extraction while the activity is stopped so background track changes don't decode covers or recompose hidden ui
            lifecycle.repeatOnLifecycle(androidx.lifecycle.Lifecycle.State.STARTED) {
                playerConnection.service.currentMediaMetadata.collectLatest { song ->
                    if (song?.thumbnailUrl != null) {
                        withContext(Dispatchers.IO) {
                            try {
                                val result = imageLoader.execute(
                                    ImageRequest.Builder(this@MainActivity)
                                        .data(song.thumbnailUrl)
                                        .size(112, 112)
                                        .allowHardware(false)
                                        .memoryCachePolicy(CachePolicy.DISABLED)
                                        .diskCachePolicy(CachePolicy.ENABLED)
                                        .networkCachePolicy(CachePolicy.ENABLED)
                                        .crossfade(false)
                                        .build()
                                )
                                themeColor = result.image?.toBitmap()?.extractThemeColor() ?: selectedThemeColor
                            } catch (e: Exception) {

                                themeColor = selectedThemeColor
                            }
                        }
                    } else {
                        themeColor = selectedThemeColor
                    }
                    themeSettled = true
                }
            }
        }

        MochyTheme(
            darkTheme = useDarkTheme,
            pureBlack = pureBlack,
        ) {
            // a look theme's paper goes behind everything, and its screen shader over everything
            val lookPaper = com.mochyy.mochymusic.modules.skin.ActiveSkin.theme?.color { background }
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxSize()
                    .lookScreen()
                    .background(lookPaper ?: if (pureBlack) Color.Black else MaterialTheme.colorScheme.surface)
            ) {
                val glassState = remember { GlassState().also { rootGlassState = it } }
                val hideAppChrome = remember { mutableStateOf(false) }
                val detailAccentState = remember { com.mochyy.mochymusic.ui.theme.DetailAccentState() }
                val focusManager = LocalFocusManager.current
                val density = LocalDensity.current
                val cutoutInsets = WindowInsets.displayCutout

                @OptIn(ExperimentalLayoutApi::class)
                val windowsInsets = WindowInsets.systemBarsIgnoringVisibility
                val bottomInset = with(density) { windowsInsets.getBottom(density).toDp() }

                val navController = rememberNavController()
                val navBackStackEntry by navController.currentBackStackEntryAsState()
                val (previousTab, setPreviousTab) = rememberSaveable { mutableStateOf("home") }

                val navigationItems = remember {
                        Screens.MainScreens
                }
                val (slimNav) = rememberPreference(SlimNavBarKey, defaultValue = false)
                // flipped in Experimental while the app is open: it starts (or stops) turning right away
                val (landscapeUnlocked) = rememberPreference(com.mochyy.mochymusic.constants.LandscapeUnlockedKey, defaultValue = false)
                LaunchedEffect(landscapeUnlocked) {
                    if (!isTelevision()) com.mochyy.mochymusic.ui.utils.WindowTurning.setUnlocked(this@MainActivity, landscapeUnlocked)
                }

                val defaultOpenTab = remember {
                    dataStore[DefaultOpenTabKey].toEnum<NavigationTab>(defaultValue = NavigationTab.HOME)
                }
                val tabOpenedFromShortcut = remember {
                    when (intent?.action) {
                        ACTION_SEARCH -> NavigationTab.SEARCH
                        ACTION_LIBRARY -> NavigationTab.SEARCH
                        else -> null
                    }
                }

                // a look theme holds the splash's black until it has loaded and plays its own startup if it has one, so mochy's intro steps aside
                val lookStartup = remember { introRequested && com.mochyy.mochymusic.ui.launch.LookStartup.armed(this@MainActivity) }

                // the intro flies the splash mark into Home's logo, so it plays only when Home is first
                val launchIntro = remember {
                    val plays = introRequested && !lookStartup && (tabOpenedFromShortcut ?: defaultOpenTab) == NavigationTab.HOME
                    introPlays = plays
                    if (introRequested && !plays) LaunchGate.skip()
                    // an anime icon's splash shows the icon itself, so the intro bounces out of it; every other launch starts from the bare mark
                    val icon = com.mochyy.mochymusic.utils.AppIcons.launchedFrom(intent)?.takeIf(com.mochyy.mochymusic.utils.AppIcons::splashShows)
                    LaunchIntroState(plays, icon)
                }

                val topLevelScreens = remember {
                    listOf(
                        Screens.Home.route,
                        "settings",
                    )
                }

                // the state itself, never read here: the sideways search pane writes it on every keystroke, and a read at this level recomposed the whole app per key
                val queryState = rememberSaveable(stateSaver = TextFieldValue.Saver) {
                    mutableStateOf(TextFieldValue())
                }
                val onQueryChange: (TextFieldValue) -> Unit = remember(queryState) { { queryState.value = it } }

                val onSearch: (String) -> Unit = remember {
                    { searchQuery ->
                        if (searchQuery.isNotEmpty()) {
                            navController.navigate(searchRoute(searchQuery))

                            if (dataStore[PauseSearchHistoryKey] != true) {
                                lifecycleScope.launch(Dispatchers.IO) {
                                    database.query {
                                        insert(SearchHistory(query = searchQuery))
                                    }
                                }
                            }
                        }
                    }
                }

                val currentRoute by remember {
                    derivedStateOf { navBackStackEntry?.destination?.route }
                }

                // the tab lit in the bar is read off the back stack every time and never remembered, since a page belongs to the tab page under it however it was reached
                val backStack by navController.currentBackStack.collectAsState()
                val selectedTabRoute by remember(navigationItems) {
                    derivedStateOf { com.mochyy.mochymusic.ui.component.owningTab(backStack, navigationItems) }
                }
                val tabOwnership = remember(navigationItems) {
                    com.mochyy.mochymusic.ui.component.TabOwnership(navigationItems)
                }
                // every page's tab is noted while it's on the stack so the slide still knows it after a tab switch has saved the page away
                SideEffect { tabOwnership.update(backStack) }

                val inSearchScreen by remember {
                    derivedStateOf {
                        currentRoute?.startsWith("search/") == true
                    }
                }
                // "module/page" while one of a module's pages is open, so a look's own bar can keep it as a tab
                val currentModulePage by remember {
                    derivedStateOf {
                        navBackStackEntry?.takeIf { it.destination.route == com.mochyy.mochymusic.ui.screens.settings.modules.ModulePageRoutePattern }
                            ?.arguments?.let { "${it.getString("id")}/${it.getString("page")}" }
                    }
                }
                // a phone on its side or a tablet: the mini player and the tabs share one pill along the bottom
                val wideBar = if (isWideLayout()) {
                    com.mochyy.mochymusic.ui.component.rememberWideBar(maxWidth, maxHeight, navigationItems.size)
                } else null
                val miniPill = wideBar?.miniFrame ?: com.mochyy.mochymusic.ui.component.PhoneMiniPill

                // the row the tabs take along the bottom: the wide bar's shrinks with a short screen
                val navRowHeight = wideBar?.rowHeight ?: NavigationBarHeight
                val navPadding = if (slimNav && wideBar == null) SlimNavBarHeight else navRowHeight

                val playerBottomSheetState = rememberBottomSheetState(
                    dismissedBound = 0.dp,
                    collapsedBound = if (wideBar != null) {
                        // level with the tabs, in the same pill
                        bottomInset + navPadding - wideBar.pillGap
                    } else {
                        bottomInset + navPadding + MiniPlayerHeight
                    },
                    expandedBound = maxHeight,
                )

                PlayerSystemBarsSync(playerBottomSheetState)

                val sharedBarRow = wideBar != null
                val playerAwareWindowInsets = remember(
                    bottomInset,
                    navRowHeight,
                    playerBottomSheetState.isDismissed,
                    sharedBarRow,
                ) {
                    var bottom = bottomInset + navRowHeight
                    // in the wide bar the mini player shares the tabs' row, so it takes no room of its own
                    if (!playerBottomSheetState.isDismissed && !sharedBarRow) bottom += MiniPlayerHeight
                    windowsInsets
                        .only(WindowInsetsSides.Horizontal + WindowInsetsSides.Top)
                        .add(WindowInsets(top = AppBarHeight, bottom = bottom))
                }
                val topAppBarScrollBehavior = appBarScrollBehavior(
                    canScroll = {
                        !inSearchScreen &&
                            (playerBottomSheetState.isCollapsed || playerBottomSheetState.isDismissed)
                    },
                )

                LaunchedEffect(navBackStackEntry) {
                    if (inSearchScreen) {
                        // navigation already decoded it, see searchRoute
                        val searchQuery = navBackStackEntry?.arguments?.getString("query").orEmpty()
                        onQueryChange(
                            TextFieldValue(
                                searchQuery,
                                TextRange(searchQuery.length)
                            )
                        )
                    } else if (navigationItems.fastAny { it.route == navBackStackEntry?.destination?.route }) {
                        onQueryChange(TextFieldValue())
                    }

                    if (navigationItems.fastAny { it.route == navBackStackEntry?.destination?.route }) {
                        if (navigationItems.fastAny { it.route == previousTab }) {
                            topAppBarScrollBehavior.state.resetHeightOffset()
                        }
                    }

                    topAppBarScrollBehavior.state.resetHeightOffset()

                    navController.currentBackStackEntry?.destination?.route?.let {
                        setPreviousTab(it)
                    }
                }

                LaunchedEffect(playerConnection) {
                    val player = playerConnection?.player ?: return@LaunchedEffect
                    if (player.currentMediaItem == null) {
                        if (!playerBottomSheetState.isDismissed) {
                            playerBottomSheetState.dismiss()
                        }
                    } else {
                        if (playerBottomSheetState.isDismissed) {
                            playerBottomSheetState.collapseSoft()
                        }
                    }
                }

                // the steered device's song brings the mini player up even with nothing of this phone's own loaded, and it goes again once steering stops
                LaunchedEffect(playerConnection) {
                    val connection = playerConnection ?: return@LaunchedEffect
                    connection.steeredSongId.collect { song ->
                        when {
                            song != null -> if (playerBottomSheetState.isDismissed) playerBottomSheetState.collapseSoft()
                            connection.player.currentMediaItem == null -> if (!playerBottomSheetState.isDismissed) playerBottomSheetState.dismiss()
                        }
                    }
                }

                LaunchedEffect(playerConnection, playerBottomSheetState) {
                    val connection = playerConnection ?: return@LaunchedEffect
                    // PlayerConnection already follows service.playerFlow and publishes the
                    // active player's queue. A listener on one ExoPlayer misses a later swap.
                    connection.queueSnapshot.collect { queue ->
                        if (queue.items.isNotEmpty() && playerBottomSheetState.isDismissed) {
                            playerBottomSheetState.collapseSoft()
                        }
                    }
                }

                var shouldShowTopBar by rememberSaveable { mutableStateOf(false) }

                LaunchedEffect(navBackStackEntry) {
                    val currentRoute = navBackStackEntry?.destination?.route
                    shouldShowTopBar = currentRoute in topLevelScreens &&
                        currentRoute != "settings" &&

                        currentRoute != Screens.Search.route &&
                        currentRoute != Screens.Home.route
                }

                val coroutineScope = rememberCoroutineScope()
                var sharedSong: SongItem? by remember {
                    mutableStateOf(null)
                }
                val snackbarHostState = remember { SnackbarHostState() }

                LaunchedEffect(Unit) {
                    if (pendingIntent != null) {
                        handleDeepLinkIntent(pendingIntent!!, navController)
                        pendingIntent = null
                    } else {
                        handleDeepLinkIntent(intent, navController)
                    }
                }

                DisposableEffect(Unit) {
                    val listener = Consumer<Intent> { intent ->
                        handleDeepLinkIntent(intent, navController)
                    }

                    addOnNewIntentListener(listener)
                    onDispose { removeOnNewIntentListener(listener) }
                }

                val currentTitleRes = remember(navBackStackEntry) {
                    when (navBackStackEntry?.destination?.route) {
                        Screens.Home.route -> R.string.music
                        Screens.Search.route -> R.string.search
                        else -> null
                    }
                }

                val pauseListenHistory by rememberPreference(PauseListenHistoryKey, defaultValue = false)
                // only whether there's any history at all: the count itself grows with every song played, and collecting it here recomposed the whole app on each song change
                val hasEvents by remember(database) { database.eventCount().map { it > 0 }.distinctUntilChanged() }.collectAsState(initial = true)
                val showHistoryButton = remember(pauseListenHistory, hasEvents) {
                    !(pauseListenHistory && !hasEvents)
                }

                val baseBg = if (pureBlack) Color.Black else MaterialTheme.colorScheme.surfaceContainer

                val cropAlbumArt by rememberPreference(CropAlbumArtKey, false)
                val gridItemSize by rememberEnumPreference(GridItemsSizeKey, GridItemSize.BIG)
                val blurQuality by rememberEnumPreference(
                    com.mochyy.mochymusic.constants.BlurQualityKey,
                    com.mochyy.mochymusic.ui.component.DefaultBlurQuality,
                )
                val swipeToSong by rememberPreference(SwipeToSongKey, false)

                val setupCompleted by rememberPreference(com.mochyy.mochymusic.constants.SetupCompletedKey, false)
                val modulePackPrompted by rememberPreference(com.mochyy.mochymusic.constants.ModulePackPromptedKey, false)
                var forceShowSetup by remember { mutableStateOf(false) }
                // seeded once per process since a restored backup can say setup is done on an install that never showed the wizard, kept as state so finishing the wizard dismisses it right away
                var onboardedHere by remember { mutableStateOf(hasOnboardedOnThisInstall(context)) }
                // with more than one profile, who's listening is asked before the intro plays
                var choosingProfile by remember { mutableStateOf(com.mochyy.mochymusic.ui.screens.profiles.ProfileGate.needed(context)) }
                val profileSheet = remember { com.mochyy.mochymusic.ui.screens.profiles.ProfileSheetController() }
                val profileQuickPopup = remember { com.mochyy.mochymusic.ui.screens.profiles.ProfileQuickPopupController() }
                // a restore from setup restarts mochy with setup already marked done, so setup comes back once for the tutorial and the card
                var finishingSetup by remember { mutableStateOf(com.mochyy.mochymusic.viewmodels.OnboardingViewModel.isResumingAfterRestore(context)) }
                var showModulePackPrompt by remember { mutableStateOf(false) }

                // Existing users updating to BYOS without any modulepack installed are sent once to the modulepack picker
                LaunchedEffect(setupCompleted, onboardedHere, modulePackPrompted) {
                    if (!setupCompleted || !onboardedHere || modulePackPrompted) {
                        showModulePackPrompt = false
                        return@LaunchedEffect
                    }
                    if (essentialPacks.hasAnyPack()) {
                        dataStore.updateData { prefs ->
                            prefs.toMutablePreferences().apply {
                                set(com.mochyy.mochymusic.constants.ModulePackPromptedKey, true)
                            }
                        }
                        showModulePackPrompt = false
                    } else {
                        com.mochyy.mochymusic.ui.launch.LaunchGate.awaitIntro()
                        delay(120)
                        showModulePackPrompt = true
                    }
                }


                CompositionLocalProvider(
                    LocalDatabase provides database,
                    LocalContentColor provides (com.mochyy.mochymusic.modules.skin.ActiveSkin.theme?.color { ink }
                        ?: if (pureBlack) Color.White else contentColorFor(MaterialTheme.colorScheme.surface)),
                    com.mochyy.mochymusic.ui.component.LocalPlayerBottomSheetState provides playerBottomSheetState,
                    com.mochyy.mochymusic.ui.player.LocalPlayerAwakeState provides playerAwakeState,

                    LocalPlayerConnection provides playerConnection,
                    LocalGlassState provides glassState,
                    LocalHideAppChrome provides hideAppChrome,
                    com.mochyy.mochymusic.ui.theme.LocalDetailAccentState provides detailAccentState,
                    LocalArtworkColor provides themeColor,
                    LocalPlayerAwareWindowInsets provides playerAwareWindowInsets,
                    LocalDownloadUtil provides downloadUtil,
                    LocalShimmerTheme provides ShimmerTheme,
                    LocalSyncUtils provides syncUtils,
                    LocalCropAlbumArt provides cropAlbumArt,
                    LocalGridItemSize provides gridItemSize,
                    LocalSwipeToSong provides swipeToSong,
                    LocalLaunchIntro provides launchIntro,
                    com.mochyy.mochymusic.ui.component.LocalBlurQuality provides blurQuality,
                    com.mochyy.mochymusic.ui.screens.profiles.LocalProfileSheet provides profileSheet,
                    com.mochyy.mochymusic.ui.screens.profiles.LocalProfileQuickPopup provides profileQuickPopup,
                ) {
                    val menuStateLocal = com.mochyy.mochymusic.ui.component.LocalMenuState.current
                    val bottomSheetPageStateLocal = com.mochyy.mochymusic.ui.component.LocalBottomSheetPageState.current
                    val zoomOutOverlayStateLocal = com.mochyy.mochymusic.ui.component.LocalZoomOutOverlayState.current
                    val popupStates = remember(menuStateLocal, bottomSheetPageStateLocal, zoomOutOverlayStateLocal) {
                        listOf(menuStateLocal, bottomSheetPageStateLocal, zoomOutOverlayStateLocal)
                    }
                    com.mochyy.mochymusic.ui.component.PopupSheetHost(
                        states = popupStates,
                    ) {
                    com.mochyy.mochymusic.ui.screens.devices.DeviceIntegrationOpener(requests = openDevicesRequests)
                    // a phone paired before android 17 can't reach its devices until it's allowed on the wi-fi again
                    val linkPaired = remember { !isTelevision() && com.mochyy.mochymusic.link.phone.PhoneLinkHost.hasPairedDevices(this@MainActivity) }
                    com.mochyy.mochymusic.link.AskForLocalNetwork(wanted = linkPaired, onGranted = { phoneLink.get().advertiseAgain() })
                    com.mochyy.mochymusic.ui.screens.update.UpdateNotificationOpener(
                        requests = openUpdateRequests,
                        onOpenDevSpace = { personIndex ->
                            navController.navigate("developer_space?person=$personIndex")
                        },
                    )
                    com.mochyy.mochymusic.ui.screens.donate.DonatePromptScheduler(
                        enabled = setupCompleted && onboardedHere && !forceShowSetup && !finishingSetup && !showModulePackPrompt,
                    )
                        SetupWizardContainer(
                            isVisible = !setupCompleted || !onboardedHere || forceShowSetup || finishingSetup || showModulePackPrompt,
                            modulePackOnly = showModulePackPrompt && setupCompleted && onboardedHere && !forceShowSetup && !finishingSetup,
                            onModulePackDone = {
                                showModulePackPrompt = false
                                coroutineScope.launch(Dispatchers.IO) {
                                    dataStore.updateData { prefs ->
                                        prefs.toMutablePreferences().apply {
                                            set(com.mochyy.mochymusic.constants.ModulePackPromptedKey, true)
                                        }
                                    }
                                }
                            },
                            onSetupCompleted = { username, uri ->
                                markOnboardedOnThisInstall(context)
                                onboardedHere = true
                                finishingSetup = false
                                showModulePackPrompt = false
                                coroutineScope.launch(Dispatchers.IO) {
                                    val savedUriStr = uri?.let { com.mochyy.mochymusic.ui.screens.profile.ProfileStore.copyPhoto(context, it) }.orEmpty()

                                    dataStore.updateData { prefs ->
                                        prefs.toMutablePreferences().apply {
                                            set(com.mochyy.mochymusic.constants.SetupCompletedKey, true)
                                            set(com.mochyy.mochymusic.constants.ModulePackPromptedKey, true)
                                            // finishing after a restore hands back the restored name, which a blank one must not wipe
                                            if (username.isNotBlank()) {
                                                set(com.mochyy.mochymusic.constants.UsernameKey, username)
                                            }
                                            if (savedUriStr.isNotEmpty()) {
                                                set(com.mochyy.mochymusic.constants.ProfilePicUriKey, savedUriStr)
                                            }
                                        }
                                    }
                                }
                                forceShowSetup = false
                            }
                        ) {
                            Scaffold(
                            snackbarHost = { SnackbarHost(snackbarHostState) },
                            topBar = {
                                AnimatedVisibility(
                                    visible = shouldShowTopBar && !com.mochyy.mochymusic.ui.theme.LookTheme.hideTopBar,
                                    enter = fadeIn(animationSpec = tween(durationMillis = 300)),
                                    exit = fadeOut(animationSpec = tween(durationMillis = 200))
                                ) {
                                    Row {
                                        val profilePicStr by rememberPreference(com.mochyy.mochymusic.constants.ProfilePicUriKey, "")
                                        TopAppBar(
                                            navigationIcon = {},
                                            title = {
                                                Text(
                                                    text = currentTitleRes?.let { stringResource(it) } ?: "",
                                                    style = MaterialTheme.typography.titleLarge.copy(
                                                        fontWeight = FontWeight.Bold,
                                                        fontSize = 24.sp
                                                    ),
                                                )
                                            },
                                            actions = {
                                                if (showHistoryButton) {
                                                    IconButton(onClick = { navController.navigate("history") }) {
                                                        if (profilePicStr.isNotEmpty()) {
                                                            coil3.compose.AsyncImage(
                                                                model = if (profilePicStr.startsWith("file://")) profilePicStr else "file://$profilePicStr",
                                                                contentDescription = stringResource(R.string.profile_label),
                                                                modifier = Modifier
                                                                    .size(32.dp)
                                                                    .clip(CircleShape),
                                                                contentScale = ContentScale.Crop
                                                            )
                                                        } else {
                                                            Icon(
                                                                painter = painterResource(R.drawable.music_history),
                                                                contentDescription = stringResource(R.string.history)
                                                            )
                                                        }
                                                    }
                                                }
                                            },
                                            scrollBehavior = topAppBarScrollBehavior,
                                            colors = TopAppBarDefaults.topAppBarColors(
                                                containerColor = if (pureBlack) Color.Black else MaterialTheme.colorScheme.surfaceContainer,
                                                scrolledContainerColor = if (pureBlack) Color.Black else MaterialTheme.colorScheme.surfaceContainer,
                                                titleContentColor = MaterialTheme.colorScheme.onSurface,
                                                actionIconContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                                navigationIconContentColor = MaterialTheme.colorScheme.onSurfaceVariant
                                            ),
                                            modifier = Modifier.windowInsetsPadding(
                                                cutoutInsets.only(WindowInsetsSides.Start + WindowInsetsSides.End)
                                            )
                                        )
                                    }
                                }
                            },
                            bottomBar = {
                                val onNavItemClick: (Screens, Boolean) -> Unit = remember(navController, coroutineScope, topAppBarScrollBehavior, playerBottomSheetState) {
                                    { screen: Screens, isSelected: Boolean ->
                                        if (playerBottomSheetState.isExpanded) {
                                            playerBottomSheetState.collapseSoft()
                                        }
                                        navController.onTabTapped(screen, isSelected) {
                                            coroutineScope.launch {
                                                topAppBarScrollBehavior.state.resetHeightOffset()
                                            }
                                        }
                                    }
                                }

                                // two quick taps on search open its field ready to type, a hold used to open song recognition whose page is gone and it crashed the app
                                val onSearchDoubleTap: () -> Unit = remember(navController) {
                                    { navController.requestSearchFocus() }
                                }

                                val navBarTotalHeight = bottomInset + navRowHeight

                                if (currentRoute != "wrapped" && currentRoute != "update") {

                                    Box {

                                        if (!hideAppChrome.value) {
                                        // Read the active destination's colour during drawing so a transition does not recompose the chrome.
                                        com.mochyy.mochymusic.ui.utils.OwnScope {
                                            val detailAccent = com.mochyy.mochymusic.ui.theme.LocalDetailAccentState.current
                                            Box(
                                                modifier = Modifier
                                                    .align(Alignment.BottomCenter)
                                                    .launchRise(order = 3)
                                                    .fillMaxWidth()
                                                    .height(bottomInset + navPadding + 40.dp)
                                                    .drawWithCache {
                                                        detailAccent.scrimHeightPx = size.height
                                                        val mask = androidx.compose.ui.graphics.Brush.verticalGradient(
                                                            colors = listOf(
                                                                Color.Transparent,
                                                                Color.White.copy(alpha = 0.5f),
                                                                Color.White.copy(alpha = 0.9f),
                                                                Color.White
                                                            )
                                                        )
                                                        onDrawBehind {
                                                            val baseTint = com.mochyy.mochymusic.ui.theme.LookTheme.background ?: Color.Black
                                                            drawRect(
                                                                brush = mask,
                                                                colorFilter = androidx.compose.ui.graphics.ColorFilter.tint(
                                                                    detailAccent.scrimColor(baseTint),
                                                                    androidx.compose.ui.graphics.BlendMode.Modulate,
                                                                ),
                                                            )
                                                        }
                                                    }
                                                    .graphicsLayer {
                                                        val progress = playerBottomSheetState.progress.coerceIn(0f, 1f)
                                                        translationY = navBarTotalHeight.toPx() * progress
                                                    }
                                            )
                                        }

                                        }

                                        if (!hideAppChrome.value) {
                                        // the bar slides away as the player opens, and freezes translation past 0.6 once alpha reaches 0 so invisible chrome stops moving and firing layout callbacks
                                        val barMotion = Modifier
                                            .align(Alignment.BottomCenter)
                                            .launchRise(order = 3)
                                            .height(bottomInset + navPadding)
                                            .graphicsLayer {
                                                val progress = playerBottomSheetState.progress.coerceIn(0f, 1f)
                                                val a = (1f - progress / 0.6f).coerceIn(0f, 1f)
                                                alpha = a
                                                translationY = navBarTotalHeight.toPx() * progress.coerceAtMost(0.6f)
                                            }
                                        val chromeObscured = remember(playerBottomSheetState) { { playerBottomSheetState.progress >= 0.6f } }
                                        // the wide pill shrinks onto the tabs while nothing is playing, read while laying out
                                        val withPlayer = animateFloatAsState(
                                            targetValue = if (playerBottomSheetState.isDismissed) 0f else 1f,
                                            animationSpec = spring(dampingRatio = 0.86f, stiffness = 380f),
                                            label = "wideBarWithPlayer",
                                        )
                                        val withPlayerNow = remember(withPlayer) { { withPlayer.value } }

                                        if (wideBar != null) {
                                            com.mochyy.mochymusic.ui.component.WideBarBackground(
                                                bar = wideBar,
                                                withPlayer = withPlayerNow,
                                                pureBlack = pureBlack,
                                                modifier = barMotion.fillMaxWidth(),
                                                obscured = chromeObscured,
                                            )
                                        }

                                        CompositionLocalProvider(com.mochyy.mochymusic.ui.component.LocalMiniPillFrame provides miniPill) {
                                            BottomSheetPlayer(
                                                state = playerBottomSheetState,
                                                navController = navController,
                                                pureBlack = pureBlack,
                                                modifier = Modifier.launchRise(order = 3),
                                            )
                                        }

                                        if (wideBar != null) {
                                            com.mochyy.mochymusic.ui.component.WideBarTabs(
                                                bar = wideBar,
                                                withPlayer = withPlayerNow,
                                                navigationItems = navigationItems,
                                                selectedTabRoute = selectedTabRoute,
                                                onItemClick = onNavItemClick,
                                                onSearchDoubleTap = onSearchDoubleTap,
                                                modifier = barMotion.fillMaxWidth(),
                                            )
                                            com.mochyy.mochymusic.ui.component.WideBarExtras(
                                                bar = wideBar,
                                                withPlayer = withPlayerNow,
                                                shown = !playerBottomSheetState.isDismissed,
                                                modifier = barMotion.fillMaxWidth(),
                                            )
                                        } else {
                                            AppNavigationBar(
                                                navigationItems = navigationItems,
                                                currentRoute = currentRoute,
                                                selectedTabRoute = selectedTabRoute,
                                                onItemClick = onNavItemClick,
                                                pureBlack = pureBlack,
                                                slimNav = slimNav,
                                                onSearchDoubleTap = onSearchDoubleTap,
                                                currentPage = currentModulePage,
                                                onOpenRoute = { route ->
                                                    if (playerBottomSheetState.isExpanded) playerBottomSheetState.collapseSoft()
                                                    navController.navigateToTab(route)
                                                },
                                                obscured = chromeObscured,
                                                modifier = barMotion,
                                            )
                                        }
                                        }
                                    }
                                }
                            },
                            modifier = Modifier
                                .fillMaxSize()
                                .nestedScroll(topAppBarScrollBehavior.nestedScrollConnection)
                        ) {
                            Row(Modifier.fillMaxSize()) {
                                Box(
                                    Modifier
                                        .weight(1f)

                                        .graphicsLayer {
                                            val p = if (BackgroundZoomOnExpand) {
                                                playerBottomSheetState.progress.coerceIn(0f, 1f)
                                            } else 0f
                                            if (p > 0.001f) {
                                                val scale = 1f - 0.06f * p
                                                scaleX = scale
                                                scaleY = scale

                                                alpha = ((1f - p) / 0.25f).coerceIn(0f, 1f)
                                                // while the player slides over it the app behind doesn't change but the zoom redrew it in full every frame, kept in a layer it's drawn once and the zoom and fade move that, and at alpha 0 it isn't drawn at all
                                                if (p < 0.999f) {
                                                    compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen
                                                }
                                            }

                                        }
                                ) {

                                    // from the moment the player starts to open, not only once it's all the way up, anything still animating in the cached app layer made it render again on every frame of the open and close
                                    val appContentObscured = remember(playerBottomSheetState) {
                                        derivedStateOf { playerBottomSheetState.progress > 0.001f }
                                    }
                                    SharedTransitionLayout {
                                    CompositionLocalProvider(
                                        LocalSharedTransitionScope provides this,
                                        LocalAppContentObscured provides appContentObscured,
                                        // a module page standing in for one of mochy's opens things the way the page it replaces would
                                        com.mochyy.mochymusic.ui.screens.settings.modules.LocalModuleNavController provides navController,
                                    ) {
                                    // the settings list stays at the left of a wide screen while its pages open beside it
                                    val settingsPane = isWideLayout() &&
                                        com.mochyy.mochymusic.ui.screens.settings.showsSettingsPane(backStack, currentRoute)
                                    // one glass capture for both panes so the bar frosts what's under it (including any app-wide module background)
                                    LaunchedEffect(glassState, currentRoute) {
                                        androidx.compose.runtime.snapshotFlow {
                                            com.mochyy.mochymusic.ui.theme.LookTheme.noBlur || hideAppChrome.value ||
                                                currentRoute == "wrapped" || currentRoute == "update"
                                        }.distinctUntilChanged().collect { hidden ->
                                            if (hidden) glassState.discard()
                                        }
                                    }
                                    Box(
                                        Modifier
                                            .fillMaxSize()
                                            .windowInsetsPadding(WindowInsets.stableSystemBars.only(WindowInsetsSides.Horizontal))
                                            // stop capturing the app behind the sheet once the nav bar hits alpha 0 at 0.6
                                            .glassRoot(glassState, isActive = {
                                                !com.mochyy.mochymusic.ui.theme.LookTheme.noBlur &&
                                                    !hideAppChrome.value && playerBottomSheetState.progress < 0.6f
                                            })
                                    ) {
                                    com.mochyy.mochymusic.ui.screens.settings.modules.ModuleAppBackground(
                                        currentRoute = currentRoute,
                                        modifier = Modifier.fillMaxSize(),
                                    )
                                    Row(Modifier.fillMaxSize()) {
                                    if (settingsPane) {
                                        com.mochyy.mochymusic.ui.screens.settings.SettingsListPane(
                                            navController = navController,
                                            selectedRoute = com.mochyy.mochymusic.ui.screens.settings.settingsPaneSelection(backStack),
                                        )
                                    }
                                    // on its side the search field and its history stay at the left while the categories or results change beside it
                                    if (com.mochyy.mochymusic.ui.utils.isLandscapeLayout() &&
                                        com.mochyy.mochymusic.ui.screens.search.showsSearchPane(currentRoute)
                                    ) {
                                        com.mochyy.mochymusic.ui.screens.search.SearchSidePane(
                                            navController = navController,
                                            currentRoute = currentRoute,
                                            query = queryState,
                                            onQueryChange = onQueryChange,
                                            pureBlack = pureBlack,
                                        )
                                    }
                                    NavHost(
                                        navController = navController,
                                        startDestination = when (tabOpenedFromShortcut ?: defaultOpenTab) {
                                            NavigationTab.HOME -> Screens.Home
                                            NavigationTab.SEARCH -> Screens.Search
                                            else -> Screens.Home
                                        }.route,

                                        // each page slides by the tab it belongs to not its own route, so an album open in the library moves like the library when you switch tabs
                                        enterTransition = {
                                            defaultMotionEnter {
                                                val stack = navController.currentBackStack.value
                                                val currentRouteIndex = tabOwnership.indexOf(targetState, stack)
                                                val previousRouteIndex = tabOwnership.indexOf(initialState, stack)

                                                if (currentRouteIndex == -1 || currentRouteIndex >= previousRouteIndex)
                                                    slideInHorizontally { it / 8 } + fadeIn(tween(200))
                                                else
                                                    slideInHorizontally { -it / 8 } + fadeIn(tween(200))
                                            }
                                        },

                                        exitTransition = {
                                            defaultMotionExit {
                                                val stack = navController.currentBackStack.value
                                                val currentRouteIndex = tabOwnership.indexOf(initialState, stack)
                                                val targetRouteIndex = tabOwnership.indexOf(targetState, stack)

                                                if (targetRouteIndex == -1 || targetRouteIndex >= currentRouteIndex)
                                                    slideOutHorizontally { -it / 8 } + fadeOut(tween(200))
                                                else
                                                    slideOutHorizontally { it / 8 } + fadeOut(tween(200))
                                            }
                                        },

                                        popEnterTransition = {
                                            defaultMotionEnter {
                                                val stack = navController.currentBackStack.value
                                                val currentRouteIndex = tabOwnership.indexOf(targetState, stack)
                                                val previousRouteIndex = tabOwnership.indexOf(initialState, stack)

                                                if (previousRouteIndex != -1 && previousRouteIndex < currentRouteIndex)
                                                    slideInHorizontally { it / 8 } + fadeIn(tween(200))
                                                else
                                                    slideInHorizontally { -it / 8 } + fadeIn(tween(200))
                                            }
                                        },

                                        popExitTransition = {
                                            defaultMotionExit {
                                                val stack = navController.currentBackStack.value
                                                val currentRouteIndex = tabOwnership.indexOf(initialState, stack)
                                                val targetRouteIndex = tabOwnership.indexOf(targetState, stack)

                                                if (currentRouteIndex != -1 && currentRouteIndex < targetRouteIndex)
                                                    slideOutHorizontally { -it / 8 } + fadeOut(tween(200))
                                                else
                                                    slideOutHorizontally { it / 8 } + fadeOut(tween(200))
                                            }
                                        },
                                        modifier = Modifier.weight(1f).lookTransitionGlitch(currentRoute)
                                    ) {
                                        navigationBuilder(
                                            navController = navController,
                                            scrollBehavior = topAppBarScrollBehavior,
                                            activity = this@MainActivity,
                                            snackbarHostState = snackbarHostState
                                        )
                                    }
                                    }
                                    }
                                    }
                                    }
                                }
                            }
                        }
                    }
                    }

                    // kept in its own scope so crossing progress 0.2 mid-spring never recomposes the root scaffold
                    com.mochyy.mochymusic.ui.utils.OwnScope {
                        val playerOpen by remember { derivedStateOf { playerBottomSheetState.progress > 0.2f } }
                        val steerPillLift = androidx.compose.animation.core.animateDpAsState(
                            targetValue = 8.dp + when {
                                wideBar != null -> bottomInset + navRowHeight
                                playerBottomSheetState.isDismissed -> bottomInset + navPadding
                                else -> bottomInset + navPadding + MiniPlayerHeight
                            },
                            label = "steerPillLift",
                        )
                        if (!playerOpen) {
                            Box(Modifier.fillMaxSize()) {
                                com.mochyy.mochymusic.ui.screens.devices.ControllingPill(
                                    Modifier
                                        .align(Alignment.BottomStart)
                                        .padding(start = miniPill.start)
                                        .offset { androidx.compose.ui.unit.IntOffset(0, -steerPillLift.value.roundToPx()) },
                                )
                            }
                        }
                    }

                    // action feedback ("Added to Queue", "Undo"...) drops in over the sheets too
                    com.mochyy.mochymusic.ui.component.TopToastHost()

                    com.mochyy.mochymusic.ui.component.WebCheckCardHost()

                    // "share song" from any menu opens here, over the app and the player
                    com.mochyy.mochymusic.ui.player.share.song.SongShareHost()

                    HomeUpdatePrompt(currentRoute = currentRoute)

                    // holding the id card on the Mochy page opens this, the card flies into it
                    com.mochyy.mochymusic.ui.screens.profiles.ProfileSheetHost(profileSheet)
                    com.mochyy.mochymusic.ui.screens.profiles.ProfileQuickPopupHost(profileQuickPopup)

                    sharedSong?.let { song ->
                        playerConnection?.let {
                            Dialog(
                                onDismissRequest = { sharedSong = null },
                                properties = DialogProperties(usePlatformDefaultWidth = false),
                            ) {
                                Surface(
                                    modifier = Modifier.padding(24.dp),
                                    shape = RoundedCornerShape(16.dp),
                                    color = AlertDialogDefaults.containerColor,
                                    tonalElevation = AlertDialogDefaults.TonalElevation,
                                ) {
                                    Column(
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                    ) {
                                        YouTubeSongMenu(
                                            song = song,
                                            navController = navController,
                                            onDismiss = { sharedSong = null },
                                        )
                                    }
                                }
                            }
                        }
                    }

                    com.mochyy.mochymusic.ui.player.info.PreloadFloatieHost()

                    LaunchIntroOverlay(
                        state = launchIntro,
                        essentialsReady = playerConnection != null && themeSettled && !choosingProfile,
                        hold = choosingProfile,
                    )

                    com.mochyy.mochymusic.ui.launch.KeepLookStartupArmed()
                    com.mochyy.mochymusic.ui.launch.LookStartupOverlay(plays = lookStartup, hold = choosingProfile)

                    // over the intro's mark, which holds still until someone's picked and then flies as usual
                    if (choosingProfile) {
                        com.mochyy.mochymusic.ui.screens.profiles.WhosListening(onDone = { choosingProfile = false })
                    }

                }
            }
        }
    }

    // fastest mode at the current screen size; android 15+ needs it too, left alone it kept lyrics and the turntable at 60hz on 120hz phones
    @Suppress("DEPRECATION")
    private fun highRefreshModeId(): Int {
        return try {
            val display = window.windowManager.defaultDisplay
            val current = display.mode
            display.supportedModes
                .filter { it.physicalWidth == current.physicalWidth && it.physicalHeight == current.physicalHeight }
                .maxByOrNull { it.refreshRate }
                ?.modeId ?: 0
        } catch (e: Exception) {
            0
        }
    }

    // reads the sheet state here, so its flips don't recompose the whole app root
    @OptIn(ExperimentalLayoutApi::class)
    @Composable
    private fun PlayerSystemBarsSync(state: BottomSheetState) {
        // the open player hides the navigation bar once the sheet sits at the top and brings it back as soon as it heads down, not whenever it stops exactly at the top which brought the bar back over the open player
        val playerOpen = state.isExpanded
        val playerHeadingDown = !state.isExpandedOrExpanding
        // the status bar goes too when customize's top bar is off, on every player style
        val (statusBarShown) = rememberPreference(com.mochyy.mochymusic.constants.PlayerStatusBarKey, defaultValue = com.mochyy.mochymusic.constants.PlayerStatusBarDefault)
        // the full video mode fills the screen sideways, a status bar down one side of it would cut into the picture
        val (playerStyle) = com.mochyy.mochymusic.utils.rememberEnumPreference(
            com.mochyy.mochymusic.constants.PlayerStyleKey,
            com.mochyy.mochymusic.constants.PlayerStyle.FLAGSHIP,
        )
        // and the bedside is a clock on the nightstand, a row of notifications over it would only glow in the dark
        val portrait = LocalConfiguration.current.orientation == android.content.res.Configuration.ORIENTATION_PORTRAIT
        // on its side the phone has little height to spare, so every style gets the whole of it
        val styleHidesStatusBar = !statusBarShown || !portrait || playerStyle == com.mochyy.mochymusic.constants.PlayerStyle.VIDEO || playerStyle.isBedside
        // a module's live surface gone fullscreen takes both bars' room too, only while it's up
        val surfaceFullscreen = com.mochyy.mochymusic.ui.player.styles.SurfaceSession.fullscreen
        val hideStatusBar = styleHidesStatusBar || surfaceFullscreen
        // customize's bottom bar brings the navigation bar back, except where it would cut into the video or glow by the bed
        val (navBarShown) = rememberPreference(com.mochyy.mochymusic.constants.PlayerNavBarKey, defaultValue = com.mochyy.mochymusic.constants.PlayerNavBarDefault)
        val hideNavBar = !navBarShown || playerStyle == com.mochyy.mochymusic.constants.PlayerStyle.VIDEO || playerStyle.isBedside || surfaceFullscreen
        // back in the app from home, recents or a dialog it's hidden again, with gesture navigation a swipe from the bottom brings it back for good
        val windowFocused = LocalWindowInfo.current.isWindowFocused
        LaunchedEffect(playerOpen, playerHeadingDown, windowFocused, hideNavBar) {
            val controller = WindowCompat.getInsetsController(window, window.decorView.rootView)
            // one behaviour for both bars, set only here: the ipod used to set its own and broke the back swipe on gesture navigation
            if (playerOpen && hideNavBar) {
                controller.systemBarsBehavior = window.playerNavBarBehavior()
                controller.hide(WindowInsetsCompat.Type.navigationBars())
            } else if (playerHeadingDown || !hideNavBar) {
                controller.show(WindowInsetsCompat.Type.navigationBars())
            }
        }
        // the status bar leaves during the last stretch of the open, so its slide runs with the player's instead of after it lands
        val statusBarAway by remember(state) {
            derivedStateOf { state.isExpanded || (state.isExpandedOrExpanding && state.progress > StatusBarLeavesAt) }
        }
        LaunchedEffect(statusBarAway, hideStatusBar, windowFocused) {
            val controller = WindowCompat.getInsetsController(window, window.decorView.rootView)
            if (statusBarAway && hideStatusBar) {
                controller.systemBarsBehavior = window.playerNavBarBehavior()
                controller.hide(WindowInsetsCompat.Type.statusBars())
            } else {
                controller.show(WindowInsetsCompat.Type.statusBars())
            }
        }
        // set before the bar ever hides and left alone after so hiding it never moves the window off the camera strip, and a fullscreen surface coming and going doesn't count or the window would shift each time
        LaunchedEffect(styleHidesStatusBar, portrait) {
            window.drawUnderCutout(!portrait || styleHidesStatusBar)
        }
        // a bar a swipe brought back while the player stays open goes away again after a moment like the transient one does
        val navBarsShown = WindowInsets.areNavigationBarsVisible
        LaunchedEffect(playerOpen, navBarsShown, hideNavBar) {
            if (!playerOpen || !navBarsShown || !hideNavBar) return@LaunchedEffect
            delay(2_500)
            WindowCompat.getInsetsController(window, window.decorView.rootView)
                .hide(WindowInsetsCompat.Type.navigationBars())
        }
        // same for a status bar pulled down over a player that hides it
        val statusBarsShown = WindowInsets.areStatusBarsVisible
        LaunchedEffect(playerOpen, statusBarsShown, hideStatusBar) {
            if (!playerOpen || !statusBarsShown || !hideStatusBar) return@LaunchedEffect
            delay(2_500)
            WindowCompat.getInsetsController(window, window.decorView.rootView)
                .hide(WindowInsetsCompat.Type.statusBars())
        }
    }

    // copies the animation, element blur and cover rounding settings where draw code and the animation scale read them, the moment they're saved
    private fun followLookSettings() {
        lifecycleScope.launch {
            dataStore.data
                .map { prefs ->
                    LookSettings(
                        animations = prefs[com.mochyy.mochymusic.constants.EnableElementBlurAnimatorKey] ?: true,
                        speed = prefs[com.mochyy.mochymusic.constants.AnimationSpeedKey] ?: 1f,
                        elementBlur = prefs[com.mochyy.mochymusic.constants.ElementBlurKey] ?: true,
                        coverRadius = prefs[com.mochyy.mochymusic.constants.ThumbnailCornerRadiusKey] ?: 25f,
                    )
                }
                .distinctUntilChanged()
                .collect { look ->
                    com.mochyy.mochymusic.ui.utils.AppMotion.enabled = look.animations
                    com.mochyy.mochymusic.ui.utils.AppMotion.speed = look.speed
                    com.mochyy.mochymusic.ui.utils.AppMotion.elementBlur = look.elementBlur
                    val r = look.coverRadius.coerceIn(0f, 45f)
                    com.mochyy.mochymusic.ui.component.HomeCardCornerRadius = r.dp
                    com.mochyy.mochymusic.constants.GridThumbnailCornerRadius = (r * 0.6f).coerceIn(0f, 28f).dp
                    com.mochyy.mochymusic.constants.ThumbnailCornerRadius = (r * 0.35f).coerceIn(0f, 16f).dp
                }
        }
    }

    private data class LookSettings(val animations: Boolean, val speed: Float, val elementBlur: Boolean, val coverRadius: Float)

    // people who had the old lyrics shader switch off land on the matching shaderless lyric style, once
    private fun moveOffOldLyricsShaderSwitch() {
        if (dataStore[com.mochyy.mochymusic.constants.LyricsWaveAnimationKey] != false) return
        lifecycleScope.launch(Dispatchers.IO) {
            dataStore.edit { prefs ->
                if (prefs[com.mochyy.mochymusic.constants.LyricsWaveAnimationKey] != false) return@edit
                val stored = prefs[com.mochyy.mochymusic.constants.LyricsMotionStyleKey]
                val style = com.mochyy.mochymusic.constants.LyricsMotionStyle.entries.firstOrNull { it.name == stored }
                    ?: com.mochyy.mochymusic.constants.LyricsMotionStyle.MOTION
                prefs[com.mochyy.mochymusic.constants.LyricsMotionStyleKey] = style.withoutShader.name
                prefs.remove(com.mochyy.mochymusic.constants.LyricsWaveAnimationKey)
            }
        }
    }

    /** Audio files shared to Mochy from another app or a file manager are imported as local songs. */
    private fun importSharedAudio(intent: Intent): Boolean {
        if (intent.action != Intent.ACTION_SEND && intent.action != Intent.ACTION_SEND_MULTIPLE) return false
        val uris = if (intent.action == Intent.ACTION_SEND) {
            listOfNotNull(androidx.core.content.IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, android.net.Uri::class.java))
        } else {
            androidx.core.content.IntentCompat.getParcelableArrayListExtra(intent, Intent.EXTRA_STREAM, android.net.Uri::class.java).orEmpty()
        }
        if (uris.isEmpty()) return false
        // handled once: the activity being recreated would otherwise import them again
        intent.action = null
        intent.removeExtra(Intent.EXTRA_STREAM)
        lifecycle.coroutineScope.launch {
            var done = 0
            for (uri in uris) {
                try {
                    com.mochyy.mochymusic.importer.importSharedAudio(applicationContext, database, uri)
                    done++
                } catch (e: Exception) {
                    reportException(e)
                }
            }
            com.mochyy.mochymusic.ui.component.TopToaster.show(
                if (done == 0) getString(R.string.frida_import_failed) else resources.getQuantityString(R.plurals.frida_imported_songs, done, done),
            )
        }
        return true
    }

    private fun handleDeepLinkIntent(intent: Intent, navController: NavHostController) {
        // the device link's notification opens its sheet
        if (intent.action == com.mochyy.mochymusic.link.phone.PhoneLinkService.ActionOpenTvLink) {
            intent.action = null
            openDevicesRequests++
            return
        }
        if (importSharedAudio(intent)) return
        val uri = intent.data ?: intent.extras?.getString(Intent.EXTRA_TEXT)?.toUri() ?: return
        intent.data = null
        intent.removeExtra(Intent.EXTRA_TEXT)
        val coroutineScope = lifecycle.coroutineScope

        fun safeRouteId(raw: String?): String? =
            raw?.trim()?.takeIf { it.isNotEmpty() && it.length <= 256 && !it.contains('/') && !it.contains("..") && !it.contains('?') && !it.contains('#') && !it.any(Char::isWhitespace) }

        if (uri.scheme == "fridamusic") {
            val id = safeRouteId(uri.pathSegments.firstOrNull())
            when (uri.host) {
                "album" -> id?.let { navController.navigate("album/${android.net.Uri.encode(it)}") }
                "artist" -> id?.let { navController.navigate("artist/${android.net.Uri.encode(it)}") }
                "playlist" -> id?.let { navController.navigate("online_playlist/${android.net.Uri.encode(it)}") }
                "local-playlist" -> id?.let { navController.navigate("local_playlist/${android.net.Uri.encode(it)}") }
                "search" -> uri.pathSegments.firstOrNull()?.let { navController.navigate(searchRoute(it)) }
                "history" -> navController.navigate("history")
                "stats" -> navController.navigate("stats")
                "recap" -> {
                    val kind = uri.getQueryParameter("period")
                    val year = uri.getQueryParameter("year")?.toIntOrNull()
                    val month = uri.getQueryParameter("month")?.toIntOrNull()
                    if (kind in listOf("month", "year") && year != null && year in 2000..java.time.LocalDate.now().year && month != null && month in 1..12) {
                        navController.navigate("stats/recap/$kind/$year/$month")
                    } else navController.navigate("stats")
                }
                "notifications" -> navController.navigate("notification_history")
                "home" -> navController.navigate(Screens.Home.route)
            }
            return
        }
        when (val path = uri.pathSegments.firstOrNull()) {
            "playlist" -> safeRouteId(uri.getQueryParameter("list"))?.let { playlistId ->
                if (playlistId.startsWith("OLAK5uy_")) {
                    coroutineScope.launch(Dispatchers.IO) {
                        CatalogBackend.albumSongs(playlistId).onSuccess { songs ->
                            safeRouteId(songs.firstOrNull()?.album?.id)?.let { browseId ->
                                withContext(Dispatchers.Main) {
                                    navController.navigate("album/${android.net.Uri.encode(browseId)}")
                                }
                            }
                        }.onFailure { reportException(it) }
                    }
                } else {
                    navController.navigate("online_playlist/${android.net.Uri.encode(playlistId)}")
                }
            }

            "browse" -> safeRouteId(uri.lastPathSegment)?.let { browseId ->
                navController.navigate("album/${android.net.Uri.encode(browseId)}")
            }

            "channel", "c" -> safeRouteId(uri.lastPathSegment)?.let { artistId ->
                navController.navigate("artist/${android.net.Uri.encode(artistId)}")
            }

            "search" -> {
                uri.getQueryParameter("q")?.let {
                    navController.navigate(searchRoute(it))
                }
            }

            else -> {
                val videoId = when {
                    path == "watch" -> uri.getQueryParameter("v")
                    uri.host == "youtu.be" -> uri.pathSegments.firstOrNull()
                    else -> null
                }

                val playlistId = uri.getQueryParameter("list")

                if (videoId != null) {
                    coroutineScope.launch(Dispatchers.IO) {
                        CatalogBackend.queue(listOf(videoId), playlistId).onSuccess { queue ->
                            withContext(Dispatchers.Main) {
                                playerConnection?.playQueue(
                                    YouTubeQueue(
                                        WatchEndpoint(videoId = queue.firstOrNull()?.id, playlistId = playlistId),
                                        queue.firstOrNull()?.toMediaMetadata()
                                    )
                                )
                            }
                        }.onFailure {
                            reportException(it)
                        }
                    }
                } else if (playlistId != null) {
                    coroutineScope.launch(Dispatchers.IO) {
                        CatalogBackend.queue(null, playlistId).onSuccess { queue ->
                            val firstItem = queue.firstOrNull()
                            withContext(Dispatchers.Main) {
                                playerConnection?.playQueue(
                                    YouTubeQueue(
                                        WatchEndpoint(videoId = firstItem?.id, playlistId = playlistId),
                                        firstItem?.toMediaMetadata()
                                    )
                                )
                            }
                        }.onFailure {
                            reportException(it)
                        }
                    }
                }
            }
        }
    }

    @SuppressLint("ObsoleteSdkInt")
    private fun setSystemBarAppearance(isDark: Boolean) {
        WindowCompat.getInsetsController(window, window.decorView.rootView).apply {
            isAppearanceLightStatusBars = !isDark
            isAppearanceLightNavigationBars = !isDark
        }
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) {
            window.statusBarColor = (if (isDark) Color.Transparent else Color.Black.copy(alpha = 0.2f)).toArgb()
        }
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            window.navigationBarColor = (if (isDark) Color.Transparent else Color.Black.copy(alpha = 0.2f)).toArgb()
        }
    }
}

val LocalDatabase = staticCompositionLocalOf<MusicDatabase> { error("No database provided") }
val LocalPlayerConnection = staticCompositionLocalOf<PlayerConnection?> { error("No PlayerConnection provided") }
val LocalGlassState = staticCompositionLocalOf<GlassState?> { null }

// true while the app's screens are entirely covered by the fully open player, endless animations wait it out instead of drawing frames nobody can see, only provided around the app's screens
val LocalAppContentObscured = staticCompositionLocalOf<androidx.compose.runtime.State<Boolean>> { AppContentNeverObscured }

private object AppContentNeverObscured : androidx.compose.runtime.State<Boolean> {
    override val value: Boolean get() = false
}

val LocalHideAppChrome = staticCompositionLocalOf { mutableStateOf(false) }

private const val UpdateSnoozeWindowMillis = 24L * 60L * 60L * 1000L

@Composable
private fun HomeUpdatePrompt(currentRoute: String?) {
    if (!com.mochyy.mochymusic.core.FridaDistribution.externalUpdates) return
    if (currentRoute != Screens.Home.route) return
    val (noticeHidden) = rememberPreference(com.mochyy.mochymusic.constants.HideUpdateNoticeKey, defaultValue = false)
    if (noticeHidden) return

    val updateState by com.mochyy.mochymusic.ui.screens.update.rememberUpdateState()

    val (snoozedAt, setSnoozedAt) = rememberPreference(
        com.mochyy.mochymusic.constants.UpdatePromptSnoozedAtKey,
        defaultValue = 0L,
    )
    val (userName) = rememberPreference(com.mochyy.mochymusic.constants.UsernameKey, "")

    var dismissed by rememberSaveable { mutableStateOf(false) }

    val release = (updateState as? com.mochyy.mochymusic.core.updater.UpdateState.Available)?.release
    val snoozeExpired = System.currentTimeMillis() - snoozedAt > UpdateSnoozeWindowMillis

    if (release != null && snoozeExpired && !dismissed) {
        com.mochyy.mochymusic.ui.screens.update.UpdatePromptSheet(
            release = release,
            userName = userName,
            onSnooze = {
                setSnoozedAt(System.currentTimeMillis())
                dismissed = true
            },
            onDismiss = { dismissed = true },
        )
    }
}
val LocalPlayerAwareWindowInsets = staticCompositionLocalOf<WindowInsets> { error("No WindowInsets provided") }
val LocalDownloadUtil = staticCompositionLocalOf<DownloadUtil> { error("No DownloadUtil provided") }
val LocalSyncUtils = staticCompositionLocalOf<SyncUtils> { error("No SyncUtils provided") }
val LocalCropAlbumArt = compositionLocalOf { false }
val LocalGridItemSize = compositionLocalOf { GridItemSize.BIG }
val LocalSwipeToSong = compositionLocalOf { false }
val LocalIsPlayerExpanded = compositionLocalOf { false }

// colour taken from the current track's artwork so the player's material 3 surfaces can be seeded from the music rather than the wallpaper
val LocalArtworkColor = androidx.compose.runtime.compositionLocalOf { DefaultThemeColor }

val LocalDetailAccentColor = staticCompositionLocalOf<androidx.compose.runtime.MutableState<Color?>> {
    androidx.compose.runtime.mutableStateOf(null)
}

// how far open the player is when its status bar starts sliding away
private const val StatusBarLeavesAt = 0.82f

// with the status bar hidden android 9 to 14 paints a notched phone's camera strip black unless the window may draw there
private fun android.view.Window.drawUnderCutout(on: Boolean) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return
    val mode = if (on) {
        WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
    } else {
        WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_DEFAULT
    }
    if (attributes.layoutInDisplayCutoutMode == mode) return
    attributes = attributes.apply { layoutInDisplayCutoutMode = mode }
}

// how the navigation bar hidden under the open player comes back, gesture navigation gets the default mode because the transient one turns the back gesture off and the player looked impossible to close, buttons keep the transient mode
private fun android.view.Window.playerNavBarBehavior(): Int {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        val tappable = androidx.core.view.ViewCompat.getRootWindowInsets(decorView)
            ?.getInsetsIgnoringVisibility(WindowInsetsCompat.Type.tappableElement())
        if (tappable != null && tappable.left == 0 && tappable.right == 0 && tappable.bottom == 0) {
            return WindowInsetsControllerCompat.BEHAVIOR_DEFAULT
        }
    }
    return WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
}
