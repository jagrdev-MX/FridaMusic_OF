// FridaMusic V3 began as a fork of Mochy Music by realidkroo.
// https://github.com/realidkroo/mochy-music

package com.mochyy.mochymusic

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.res.Configuration
import android.os.Build
import androidx.datastore.preferences.core.edit
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.disk.DiskCache
import coil3.disk.directory
import coil3.memory.MemoryCache
import coil3.svg.SvgDecoder
import coil3.request.CachePolicy
import coil3.request.allowHardware
import coil3.request.crossfade
import com.mochyy.mochymusic.backend.CatalogBackend
import com.jagr.fridamusic.notifications.RecommendationNotificationManager
import com.jagr.fridamusic.notifications.RecommendationNotificationScheduler
import com.jagr.fridamusic.notifications.LegacyNotificationHistoryImporter
import com.mochyy.mochymusic.module.catalog.CatalogLocale
import com.mochyy.mochymusic.module.catalog.IpVersion
import com.mochyy.mochymusic.module.catalog.extractBrandPageId
import com.mochyy.mochymusic.module.catalog.normalizeDataSyncId
import com.mochyy.mochymusic.constants.*
import com.mochyy.mochymusic.di.ApplicationScope
import com.mochyy.mochymusic.i18n.AppLanguage
import com.mochyy.mochymusic.extensions.toEnum
import com.mochyy.mochymusic.ui.theme.AppFonts
import com.mochyy.mochymusic.utils.CrashHandler
import com.mochyy.mochymusic.utils.PreferencesCache
import com.mochyy.mochymusic.utils.dataStore
import com.mochyy.mochymusic.utils.AppProxy
import com.mochyy.mochymusic.utils.isMainProcess
import com.mochyy.mochymusic.utils.reportException
import dagger.hilt.android.HiltAndroidApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.collectIndexed
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import timber.log.Timber
import javax.inject.Inject
import com.mochyy.mochymusic.link.isTelevision

// one character from each system fallback font titles commonly reach for: japanese, chinese, korean, emoji
private const val FallbackFontWarmup = "あ漢한😀"

@HiltAndroidApp
class App : Application(), SingletonImageLoader.Factory {

    @Inject
    @ApplicationScope
    lateinit var applicationScope: CoroutineScope

    @Inject
    lateinit var musicDatabase: com.mochyy.mochymusic.db.MusicDatabase

    // only built once a tv is paired, it pulls in the downloads
    @Inject
    lateinit var phoneLink: dagger.Lazy<com.mochyy.mochymusic.link.phone.PhoneLinkHost>

    override fun attachBaseContext(base: Context) {
        super.attachBaseContext(base)
        // a profile switch moves the data folders, so it happens before any content provider or preference opens a file
        com.mochyy.mochymusic.profiles.ProfileSwap.applyPending(this)
    }

    override fun onCreate() {
        // the pack sandbox is a locked process with no files, so none of mochy's start-up can run in it
        if (com.mochyy.mochymusic.modules.pack.sandbox.PackSandbox.isSandboxProcess()) return
        // init random-key vault first so transfer restore and settings can use it right away
        com.mochyy.mochymusic.utils.SecretVault.init(this)
        com.mochyy.mochymusic.importer.transfer.TransferRestore.applyPending(this)
        // the folders a move to another drive left behind, cleared once nothing has them open
        com.mochyy.mochymusic.playback.StoragePlaces.cleanUpLeftovers(this)
        super.onCreate()

        AppLanguage.initialize(this)
        CrashHandler.install(this)

        if (BuildConfig.DEBUG || BuildConfig.BUILD_TYPE == "fast") {
            Timber.plant(Timber.DebugTree())
        }

        PreferencesCache.start(this, applicationScope)
        if (isMainProcess(this)) {
            RecommendationNotificationManager.createChannel(this)
            applicationScope.launch(Dispatchers.IO) {
                runCatching { LegacyNotificationHistoryImporter.importIfPresent(this@App, musicDatabase) }
                    .onFailure { reportException(it) }
                RecommendationNotificationScheduler(this@App).observeAndSchedule()
            }
        }
        com.mochyy.mochymusic.profiles.ProfileIdentity.start(this, applicationScope)
        if (!isTelevision() && isMainProcess(this)) AppFonts.start(this, applicationScope)
        // tokens saved before the vault existed are sealed on the first start after the update
        applicationScope.launch(kotlinx.coroutines.Dispatchers.IO) { (dataStore as? com.mochyy.mochymusic.utils.SecretPreferences)?.sealLeftovers() }
        com.mochyy.mochymusic.utils.NotRecommended.init(this)
        com.mochyy.mochymusic.utils.AiMusicFilter.init(this)

        applicationScope.launch(Dispatchers.IO) {
            try {
                musicDatabase.query { purgeTimestampArtists() }
            } catch (e: Exception) {
                reportException(e)
            }
        }

        applicationScope.launch(Dispatchers.IO) {
            // the plain 5 s crossfade used to be the default and onboarding's pick, and it never mixed a thing: anyone left on it moves to crossmix once
            try {
                if (dataStore.data.first()[CrossmixDefaultMovedKey] != true) {
                    dataStore.edit { prefs ->
                        if (prefs[CrossmixModeKey] == CrossmixMode.AUTO_CROSSFADE.name) prefs[CrossmixModeKey] = CrossmixMode.CROSSMIX.name
                        prefs[CrossmixDefaultMovedKey] = true
                    }
                }
            } catch (e: Exception) {
                reportException(e)
            }
        }

        applicationScope.launch(Dispatchers.IO) {
            // lyrics saved by older versions are cleared once the first time 7.1.0 runs so every song fetches them fresh, only the lyrics table is touched and lyrics someone typed in or edited by hand are kept
            try {
                if ((dataStore.data.first()[LyricsCacheWipeKey] ?: 0) < LyricsCacheWipeGeneration) {
                    musicDatabase.clearFetchedLyrics(
                        keepProviders = listOf(
                            com.mochyy.mochymusic.viewmodels.LyricsMenuViewModel.USER_EDITED,
                            "Manual",
                        ),
                    )
                    dataStore.edit { it[LyricsCacheWipeKey] = LyricsCacheWipeGeneration }
                }
            } catch (e: Exception) {
                reportException(e)
            }
        }

        applicationScope.launch {
            initializeSettings()
            observeSettingsChanges()
        }

        // potoken webview and innertubex both boot on demand when a song actually needs them, keeping ~80 mb of chromium and quackjs out of startup and background ram

        applicationScope.launch(Dispatchers.IO) {
            // only boot the background link service at process start when the user opted in and a paired tv needs it, otherwise the main activity brings the link up while on screen and tears it down wehn closed
            if (isTelevision() || !com.mochyy.mochymusic.link.phone.PhoneLinkHost.shouldStartInBackground(this@App)) return@launch
            com.mochyy.mochymusic.ui.launch.LaunchGate.awaitIntro()
            phoneLink.get().refresh()
            com.mochyy.mochymusic.link.phone.PhoneLinkService.start(this@App)
        }

        applicationScope.launch(Dispatchers.IO) {
            // local songs whose cover file was cleared away get it back from the song's own file, after the intro so it doesn't share the disk with the first frames
            com.mochyy.mochymusic.ui.launch.LaunchGate.awaitIntro()
            runCatching { com.mochyy.mochymusic.importer.LocalArtwork.repair(this@App, musicDatabase) }
                .onFailure { Timber.w(it, "Repairing local covers failed") }
            // once: the cover every song of an album saved for itself becomes one shared file, and huge ones shrink
            runCatching { com.mochyy.mochymusic.importer.LocalArtwork.compact(this@App) }
                .onFailure { Timber.w(it, "Sharing out local covers failed") }
        }

        applicationScope.launch(Dispatchers.Default) {
            // the first japanese, korean or emoji title loaded its system font inside a scroll frame (6 ms on the avd); here it loads once, off the main thread
            com.mochyy.mochymusic.ui.launch.LaunchGate.awaitIntro()
            runCatching { android.graphics.Paint().measureText(FallbackFontWarmup) }
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        AppLanguage.refreshApplicationResources(this)
    }

    private suspend fun initializeSettings() {
        val settings = dataStore.data.first()
        com.mochyy.mochymusic.utils.OfflineMode.set(settings[OfflineModeKey] ?: false)
        com.mochyy.mochymusic.utils.DataSaver.attach(this)
        val locale = AppLanguage.systemLocale(this)
        val languageTag = locale.language

        CatalogBackend.locale = CatalogLocale(
            gl = settings[ContentCountryKey]?.takeIf { it != SYSTEM_DEFAULT }
                ?: locale.country.takeIf { it in CountryCodeToName }
                ?: "US",
            hl = settings[ContentLanguageKey]?.takeIf { it != SYSTEM_DEFAULT }
                ?: locale.language.takeIf { it in LanguageCodeToName }
                ?: languageTag.takeIf { it in LanguageCodeToName }
                ?: "en"
        )

        AppProxy.apply(AppProxy.configFrom(settings))
        // share mochy's pooled okhttp client so last.fm scrobbling doesn't spin a second connection pool and dispatcher
        com.music.lastfm.Audioscrobbler.httpClient = AppProxy.sharedClient

        CatalogBackend.useLoginForBrowse = settings[UseLoginForBrowse] ?: true
        CatalogBackend.ipVersion = settings[IpVersionKey]?.toEnum(defaultValue = IpVersion.AUTO) ?: IpVersion.AUTO
        val savedEngine = settings[StreamBackendKey]?.toEnum(defaultValue = StreamBackend.INNERTUBEX) ?: StreamBackend.INNERTUBEX
        CatalogBackend.streamEngine = if (savedEngine == StreamBackend.CLASSIC) "legacy" else "innertubex"
        CatalogBackend.accountIsPremium = settings[YtAccountIsPremiumKey]
        CatalogBackend.onPremiumDetected = { isPremium ->
            applicationScope.launch(Dispatchers.IO) {
                runCatching { dataStore.edit { it[YtAccountIsPremiumKey] = isPremium } }
            }
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                "updates",
                getString(R.string.update_channel_name),
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = getString(R.string.update_channel_desc)
            }
            val nm = getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(channel)
        }
    }

    // one shared datastore collector replaces nine separate background coroutines watching the same preferences flow
    private fun observeSettingsChanges() {
        applicationScope.launch(Dispatchers.IO) {
            var initialized = false
            var lastOffline: Boolean? = null
            var lastVisitor: String? = null
            var lastDataSyncId: String? = null
            var lastAuthUser: String? = null
            var lastPageId: String? = null
            var lastUseLoginForBrowse: Boolean? = null
            var lastCookie: String? = null
            var lastPremium: Boolean? = null
            var lastLocaleKey: Pair<String?, String?>? = null
            var lastProxy: Any? = null
            var lastIpVersion: String? = null
            var lastStreamBackend: StreamBackend? = null

            dataStore.data.collect { prefs ->
                val offline = prefs[OfflineModeKey] ?: false
                if (!initialized || offline != lastOffline) {
                    lastOffline = offline
                    com.mochyy.mochymusic.utils.OfflineMode.set(offline)
                }

                val visitorData = prefs[VisitorDataKey]
                if (!initialized || visitorData != lastVisitor) {
                    lastVisitor = visitorData
                    val cleaned = visitorData?.takeIf { it != "null" && it.isNotBlank() }
                    CatalogBackend.visitorData = cleaned
                        ?: CatalogBackend.refreshVisitorData().getOrNull()?.also { newVisitorData ->
                            dataStore.edit { settings -> settings[VisitorDataKey] = newVisitorData }
                        }
                }

                val dataSyncId = prefs[DataSyncIdKey]
                val explicitPageId = prefs[PageIdKey]
                if (!initialized || dataSyncId != lastDataSyncId || explicitPageId != lastPageId) {
                    lastDataSyncId = dataSyncId
                    lastPageId = explicitPageId
                    val pageId = extractBrandPageId(explicitPageId, dataSyncId)
                    CatalogBackend.pageId = pageId
                    CatalogBackend.dataSyncId = pageId ?: normalizeDataSyncId(dataSyncId)
                }

                val authUser = prefs[AuthUserKey]
                if (!initialized || authUser != lastAuthUser) {
                    lastAuthUser = authUser
                    CatalogBackend.authUser = authUser?.trim()?.takeIf { it.isNotEmpty() && it.all(Char::isDigit) }
                }

                val useLoginForBrowse = prefs[UseLoginForBrowse] ?: true
                if (!initialized || useLoginForBrowse != lastUseLoginForBrowse) {
                    lastUseLoginForBrowse = useLoginForBrowse
                    CatalogBackend.useLoginForBrowse = useLoginForBrowse
                }

                val cookie = prefs[InnerTubeCookieKey]
                if (!initialized || cookie != lastCookie) {
                    lastCookie = cookie
                    try {
                        CatalogBackend.cookie = cookie?.takeIf { it.isNotBlank() }
                    } catch (e: Exception) {
                        Timber.e(e, "Could not parse cookie. Clearing existing cookie.")
                        forgetAccount(this@App)
                    }
                }

                val isPremium = prefs[YtAccountIsPremiumKey]
                if (!initialized || isPremium != lastPremium) {
                    lastPremium = isPremium
                    CatalogBackend.accountIsPremium = isPremium
                }

                val localeKey = prefs[ContentCountryKey] to prefs[ContentLanguageKey]
                if (!initialized || localeKey != lastLocaleKey) {
                    lastLocaleKey = localeKey
                    val (contentCountry, contentLanguage) = localeKey
                    val systemLocale = AppLanguage.systemLocale(this@App)
                    CatalogBackend.locale = CatalogLocale(
                        gl = contentCountry?.takeIf { it != SYSTEM_DEFAULT }
                            ?: systemLocale.country.takeIf { it in CountryCodeToName }
                            ?: "US",
                        hl = contentLanguage?.takeIf { it != SYSTEM_DEFAULT }
                            ?: systemLocale.toLanguageTag().takeIf { it in LanguageCodeToName }
                            ?: systemLocale.language.takeIf { it in LanguageCodeToName }
                            ?: "en"
                    )
                }

                val proxyConfig = AppProxy.configFrom(prefs)
                if (!initialized || proxyConfig != lastProxy) {
                    lastProxy = proxyConfig
                    if (AppProxy.apply(proxyConfig) && CatalogBackend.cookie == null) CatalogBackend.clearGuestSession()
                }

                val ipVersion = prefs[IpVersionKey]
                if (!initialized || ipVersion != lastIpVersion) {
                    lastIpVersion = ipVersion
                    CatalogBackend.ipVersion = ipVersion?.toEnum(defaultValue = IpVersion.AUTO) ?: IpVersion.AUTO
                }

                val backend = prefs[StreamBackendKey]?.toEnum(defaultValue = StreamBackend.INNERTUBEX) ?: StreamBackend.INNERTUBEX
                if (!initialized || backend != lastStreamBackend) {
                    lastStreamBackend = backend
                    CatalogBackend.streamEngine = if (backend == StreamBackend.CLASSIC) "legacy" else "innertubex"
                }

                initialized = true
            }
        }
    }

    // frees ui-only caches, webviews, kuromoji and sqlite pages when hidden or short on ram while leaving playback and dac untouched
    @Suppress("DEPRECATION")
    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        com.mochyy.mochymusic.utils.AppMemory.onTrimMemory(this, level, applicationScope)
    }

    override fun newImageLoader(context: PlatformContext): ImageLoader {
        // read from the already-warmed preferences cache so the first image never blocks the main thread
        val cacheSize = com.mochyy.mochymusic.utils.PreferencesCache.current(dataStore)[MaxImageCacheSizeKey] ?: 512
        return ImageLoader.Builder(this).apply {
            components {
                add(coil3.network.okhttp.OkHttpNetworkFetcherFactory(callFactory = { AppProxy.sharedClient }))
                add(SvgDecoder.Factory())
                add(com.mochyy.mochymusic.utils.ImageRetry)
            }
            // covers ease in as they arrive; coil skips the fade for ones already in memory, so scrolling back never flickers
            crossfade(300)
            allowHardware(Build.VERSION.SDK_INT >= Build.VERSION_CODES.P)

            memoryCache {
                // scale coil's bitmap pool by device ram tier so low-ram and mid-tier phones stay well below ram caps
                val am = getSystemService(android.app.ActivityManager::class.java)
                val percent = when {
                    am?.isLowRamDevice == true -> 0.08
                    (am?.memoryClass ?: 256) <= 256 -> 0.10
                    else -> 0.12
                }
                MemoryCache.Builder()
                    .maxSizePercent(context, percent)
                    .build()
            }
            if (cacheSize == 0) {
                diskCachePolicy(CachePolicy.DISABLED)
            } else {
                diskCache(
                    DiskCache.Builder()
                        .directory(cacheDir.resolve("coil"))
                        .maxSizeBytes(cacheSize * 1024 * 1024L)
                        .build()
                )
            }
        }.build()
    }

    companion object {
        suspend fun forgetAccount(context: Context) {
            Timber.d("forgetAccount: Starting logout process")

            Timber.d("forgetAccount: Clearing DataStore preferences")
            context.dataStore.edit { settings ->
                settings.remove(InnerTubeCookieKey)
                settings.remove(VisitorDataKey)
                settings.remove(DataSyncIdKey)
                settings.remove(AuthUserKey)
                settings.remove(PageIdKey)
                settings.remove(AccountNameKey)
                settings.remove(AccountEmailKey)
                settings.remove(AccountChannelHandleKey)
                settings.remove(YtAccountIsPremiumKey)
                settings.remove(LastFullSyncKey)
                settings.remove(YtSyncHoldKey)
                settings.remove(SelectedYtmPlaylistsKey)
                settings.remove(YtSyncSourcesTaggedKey)
                settings.remove(YtHistoryLastSeenKey)
            }
            Timber.d("forgetAccount: DataStore preferences cleared")

            Timber.d("forgetAccount: Clearing YouTube object auth state")
            CatalogBackend.cookie = null
            CatalogBackend.visitorData = null
            CatalogBackend.dataSyncId = null
            CatalogBackend.authUser = null
            CatalogBackend.pageId = null
            CatalogBackend.accountIsPremium = null
            com.mochyy.mochymusic.importer.YouTubeLikesMemory.clear(context)
            com.mochyy.mochymusic.importer.PendingYouTubeLikes.clear(context)
            com.mochyy.mochymusic.importer.PendingYouTubePlaylists.clear(context)
            com.mochyy.mochymusic.importer.PlaylistAddedHere.clearAll(context)
            com.mochyy.mochymusic.importer.SyncUndo.clear(context)
            com.mochyy.mochymusic.playback.YouTubePlayReporter.clearSentPlays()

            Timber.d("forgetAccount: Clearing only YouTube/Google WebView session (preserving Spotify/Apple/Tidal)")
            withContext(Dispatchers.Main) {
                com.mochyy.mochymusic.ui.screens.settings.importsync.clearWebSession(
                    listOf(
                        "https://music.youtube.com",
                        "https://www.youtube.com",
                        "https://youtube.com",
                        "https://accounts.google.com",
                        "https://google.com",
                    ),
                )
            }
            Timber.d("forgetAccount: Logout process complete")
        }
    }
}
