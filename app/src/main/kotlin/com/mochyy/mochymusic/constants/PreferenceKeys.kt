// PreferenceKeys.kt

package com.mochyy.mochymusic.constants

import android.os.Build
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import java.time.LocalDateTime
import java.time.ZoneOffset

import com.mochyy.mochymusic.module.catalog.IpVersion

val IsFirstRunKey = booleanPreferencesKey("isFirstRun")
val EnableHighRefreshRateKey = booleanPreferencesKey("enableHighRefreshRate")
val DynamicThemeKey = booleanPreferencesKey("dynamicTheme")
val SelectedThemeColorKey = intPreferencesKey("selectedThemeColor")
val DarkModeKey = stringPreferencesKey("darkMode")
val PureBlackKey = booleanPreferencesKey("pureBlack")
val PureBlackMiniPlayerKey = booleanPreferencesKey("pureBlackMiniPlayer")
val Enable26RecapKey = booleanPreferencesKey("enable26Recap")
/** Opens the monthly recap even before the 3rd or with fewer than 10 songs played (Experimental). */
val ForceMonthlyRecapKey = booleanPreferencesKey("forceMonthlyRecap")
/** set once the recap's gesture guide has been closed, so it only shows the first time */
val RecapHintSeenKey = booleanPreferencesKey("newRecapHintSeen")
// Preserve V2 keys so existing preferences carry over when the settings store is migrated.
val MusicRecommendationNotificationsKey = booleanPreferencesKey("musicRecommendationNotifications")
val NewReleaseNotificationsKey = booleanPreferencesKey("newReleaseNotifications")
val FridaReminderNotificationsKey = booleanPreferencesKey("fridaReminderNotifications")
val LastAppOpenAtKey = longPreferencesKey("lastAppOpenAt")
val LastRecommendationNotificationAtKey = longPreferencesKey("lastRecommendationNotificationAt")
val LastRecommendationNotificationAlbumIdKey = stringPreferencesKey("lastRecommendationNotificationAlbumId")
val RecentNotificationContentHistoryKey = stringPreferencesKey("recentNotificationContentHistory")
val RecentNotificationTemplateIdsKey = stringPreferencesKey("recentNotificationTemplateIds")
val NotificationCategoryLastSentKey = stringPreferencesKey("notificationCategoryLastSent")
val NotificationSlotLastDeliveredKey = stringPreferencesKey("notificationSlotLastDelivered")
val InternalNotificationTestCursorKey = stringPreferencesKey("internalNotificationTestCursor")
val InternalNotificationTestContentHistoryKey = stringPreferencesKey("internalNotificationTestContentHistory")
val MutedArtistReleaseNotificationsKey = androidx.datastore.preferences.core.stringSetPreferencesKey("mutedArtistReleaseNotifications")
/** Shows Crossmix's live status and a "Test on this song" button (Experimental). */
val CrossmixTestToolsKey = booleanPreferencesKey("crossmixTestTools")
val MiniPlayerOutlineKey = booleanPreferencesKey("miniPlayerOutline")
val DensityScaleKey = floatPreferencesKey("density_scale_factor")
val CustomDensityScaleKey = floatPreferencesKey("custom_density_scale_value")

enum class DensityScale(val value: Float, val label: String) {
    NATIVE(1.0f, "Native (100%)"),
    SLIGHTLY_COMPACT(0.85f, "Slightly Compact (85%)"),
    COMPACT(0.75f, "Compact (75%)"),
    VERY_COMPACT(0.65f, "Very Compact (65%)"),
    ULTRA_COMPACT(0.55f, "Ultra Compact (55%)");

    companion object {
        fun fromValue(value: Float): DensityScale = entries.find { it.value == value } ?: NATIVE
    }
}

val DefaultOpenTabKey = stringPreferencesKey("defaultOpenTab")
val SlimNavBarKey = booleanPreferencesKey("slimNavBar")
val GridItemsSizeKey = stringPreferencesKey("gridItemSize")
val SliderStyleKey = stringPreferencesKey("sliderStyle")
val SquigglySliderKey = booleanPreferencesKey("squigglySlider")
val SwipeToSongKey = booleanPreferencesKey("SwipeToSong")
val SwipeToRemoveSongKey = booleanPreferencesKey("SwipeToRemoveSong")
// what sliding a song does, per side (Settings > Customisation); the names are SongSwipeAction values
val SwipeRightActionKey = stringPreferencesKey("swipeRightAction")
val SwipeLeftActionKey = stringPreferencesKey("swipeLeftAction")

// the top layout of the home tab, picked in customisation settings
enum class HomeStyle(val displayName: String) {
    MOCHYY("Fridaa"),
    LISTEN_NOW("Listen now"),
    HOP_IN("Hop in"),
}

val HomeStyleKey = stringPreferencesKey("homeStyle")
val HomeSectionOrderKey = stringPreferencesKey("homeSectionOrder")
val HomeProjectsFirstMigrationKey = booleanPreferencesKey("homeProjectsFirstMigration")
val HomeHiddenSectionsKey = stringPreferencesKey("homeHiddenSections")

// how playlist and album headers are laid out at the top of the page
enum class PlaylistStyle(val displayName: String) {
    FLOW("Flow"),
    CLASSIC("Classic"),
    MINIMAL("Minimal"),
}

val PlaylistStyleKey = stringPreferencesKey("playlistStyle")
val UseNewPlayerDesignKey= booleanPreferencesKey("useNewPlayerDesign")
val UseNewMiniPlayerDesignKey = booleanPreferencesKey("useNewMiniPlayerDesign")
val AppleMusicDarkChromeKey = booleanPreferencesKey("appleMusicDarkChrome")

val HidePlayerThumbnailKey = booleanPreferencesKey("hidePlayerThumbnail")
val ThumbnailCornerRadiusKey = floatPreferencesKey("thumbnailCornerRadius")
val CropAlbumArtKey = booleanPreferencesKey("cropAlbumArt")
val SeekExtraSeconds = booleanPreferencesKey("seekExtraSeconds")
val PauseOnMute = booleanPreferencesKey("pauseOnMute")
// keep playing when another app makes sound, and don't pause that app either
val MixWithOtherAppsKey = booleanPreferencesKey("mixWithOtherApps")
val ResumeOnBluetoothConnectKey = booleanPreferencesKey("resumeOnBluetoothConnect")
val StopPlaybackOnTaskRemovedKey = booleanPreferencesKey("stopPlaybackOnTaskRemoved")
val KeepScreenOn = booleanPreferencesKey("keepScreenOn")
val KeepScreenOnMusicKey = booleanPreferencesKey("keepScreenOnMusic")
val KeepScreenOnVideoKey = booleanPreferencesKey("keepScreenOnVideo")
val KeepScreenOnLyricsKey = booleanPreferencesKey("keepScreenOnLyrics")
val KeepScreenOnAlwaysKey = booleanPreferencesKey("keepScreenOnAlways")
// there's no limit to the larp
val LarpModeKey = booleanPreferencesKey("larpMode")
val LarpLevelKey = stringPreferencesKey("larpLevel")
// a swipe down anywhere on the open player closes it, not only from its top and cover (#121)
val PlayerSwipeDownAnywhereKey = booleanPreferencesKey("playerSwipeDownAnywhere")
// pulling the mini player up carries the player on the finger and lets it go at the finger's speed; off, any pull up opens it on its own spring
val PlayerSwipeUpFollowsKey = booleanPreferencesKey("playerSwipeUpFollows")
val DeveloperModeKey = booleanPreferencesKey("developerMode")

enum class SliderStyle {
    DEFAULT,
    WAVY,
    SLIM
}
// keep larping bud
const val SYSTEM_DEFAULT = "SYSTEM_DEFAULT"
val AppLanguageKey = stringPreferencesKey("appLanguage")
val ContentLanguageKey = stringPreferencesKey("contentLanguage")
val ContentCountryKey = stringPreferencesKey("contentCountry")
val SuggestionRegionKey = stringPreferencesKey("suggestionRegion")
val EnableKugouKey = booleanPreferencesKey("enableKugou")
val EnableLrcLibKey = booleanPreferencesKey("enableLrclib")
val EnableBetterLyricsKey = booleanPreferencesKey("enableBetterLyrics")
val EnableSimpMusicKey = booleanPreferencesKey("enableSimpMusic")
val EnableYouLyPlusKey = booleanPreferencesKey("enableYouLyPlus")
val EnableNetEaseKey = booleanPreferencesKey("enableNetEase")
val EnableQQMusicKey = booleanPreferencesKey("enableQQMusic")
val EnableDeezerKey = booleanPreferencesKey("enableDeezer")
val EnableLrcRedKey = booleanPreferencesKey("enableLrcRed")
val EnableUnisonKey = booleanPreferencesKey("enableUnison")
val HideExplicitKey = booleanPreferencesKey("hideExplicit")
val HideVideoSongsKey = booleanPreferencesKey("hideVideoSongs")
// no switch for it in settings, so every reader defaults it to on and shorts stay out
val HideYoutubeShortsKey = booleanPreferencesKey("hideYoutubeShorts")
val ShowArtistDescriptionKey = booleanPreferencesKey("showArtistDescription")
val ShowArtistSubscriberCountKey = booleanPreferencesKey("showArtistSubscriberCount")
val ShowMonthlyListenersKey = booleanPreferencesKey("showMonthlyListeners")
val ShowArtistVideoKey = booleanPreferencesKey("showArtistVideo")
val ShowArtistBackgroundVideoKey = booleanPreferencesKey("showArtistBackgroundVideo")
val ProxyEnabledKey = booleanPreferencesKey("proxyEnabled")
val ProxyUrlKey = stringPreferencesKey("proxyUrl")
val ProxyTypeKey = stringPreferencesKey("proxyType")
val ProxyUsernameKey = stringPreferencesKey("proxyUsername")
val ProxyPasswordKey = stringPreferencesKey("proxyPassword")
val YtmSyncKey = booleanPreferencesKey("ytmSync")
val SelectedYtmPlaylistsKey = stringPreferencesKey("selectedYtmPlaylists")

// Import & sync (Experimental)
/** New playlists start with "Sync with YouTube" switched on in the create dialog. */
val YtSyncNewPlaylistsKey = booleanPreferencesKey("ytSyncNewPlaylists")
/** Plays long enough to count go to the signed-in account's YouTube history. */
val YtReportPlaysKey = booleanPreferencesKey("ytReportPlays")
/** YouTube Music history is copied into Mochy's own listening history. */
val YtPullHistoryKey = booleanPreferencesKey("ytPullHistory")
/** Newest YouTube history entry already copied, so the next pull stops there. */
val YtHistoryLastSeenKey = stringPreferencesKey("ytHistoryLastSeen")
/** Whether YouTube sync keeps Liked music in step (onboarding's "What to sync" can leave it out). */
val YtSyncLikedSongsKey = booleanPreferencesKey("ytSyncLikedSongs")
/** Whether YouTube sync keeps Library songs & uploads in step. */
val YtSyncLibraryKey = booleanPreferencesKey("ytSyncLibrary")
/** Whether YouTube sync keeps saved/created playlists in step. */
val YtSyncPlaylistsKey = booleanPreferencesKey("ytSyncPlaylists")
/** Whether YouTube sync keeps saved/uploaded albums in step. */
val YtSyncAlbumsKey = booleanPreferencesKey("ytSyncAlbums")
/** Whether YouTube sync keeps subscribed artists in step. */
val YtSyncArtistsKey = booleanPreferencesKey("ytSyncArtists")
// set after the first full sync that marked what youtube brought in, earlier syncs never marked anything so that one marks everything youtube has and not just what's new
val YtSyncSourcesTaggedKey = booleanPreferencesKey("ytSyncSourcesTagged")
/** Songs and playlists that came from other services stay on this phone, nothing goes up to YouTube for them. */
val YtExcludeImportsKey = booleanPreferencesKey("ytExcludeImports")
/** Set by an undo: YouTube pulls wait until the user runs Sync now, so the undo isn't written back. */
val YtSyncHoldKey = booleanPreferencesKey("ytSyncHold")
/** Whether the signed-in YouTube account has YouTube Music Premium (unlocks 256 kbps AAC/Opus streams). */
val YtAccountIsPremiumKey = booleanPreferencesKey("ytAccountIsPremium")

// External service integrations (module-based: Spotify, Apple Music, or any installed ServiceIntegrationModule)
/** Active module id replacing Mochy's Home feed, algorithm & Search ("" = default catalog, e.g. "spotify", "applemusic"). */
val HomeSearchProviderKey = stringPreferencesKey("homeSearchProvider")
/** Legacy toggle kept synced with HomeSearchProviderKey == "spotify". */
val SpotifyClientModeKey = booleanPreferencesKey("spotifyClientMode")
/** Preferred link format when copying a song link: "auto", "youtube", "spotify", or "applemusic". */
val PreferredShareLinkSourceKey = stringPreferencesKey("preferredShareLinkSource")
val SpotifyAutoSyncKey = booleanPreferencesKey("spotifyAutoSync")
val SpotifySyncHistoryKey = booleanPreferencesKey("spotifySyncHistory")
val SpotifySyncLikesKey = booleanPreferencesKey("spotifySyncLikes")
val SpotifySyncPlaylistsKey = booleanPreferencesKey("spotifySyncPlaylists")
val LastSpotifySyncKey = longPreferencesKey("lastSpotifySync")
val AppleMusicAutoSyncKey = booleanPreferencesKey("appleMusicAutoSync")
val AppleMusicSyncHistoryKey = booleanPreferencesKey("appleMusicSyncHistory")
val AppleMusicSyncLikesKey = booleanPreferencesKey("appleMusicSyncLikes")
val AppleMusicSyncPlaylistsKey = booleanPreferencesKey("appleMusicSyncPlaylists")
val LastAppleMusicSyncKey = longPreferencesKey("lastAppleMusicSync")

/** The profile ID card's "USR#" number and join date (epoch day), fixed when onboarding finishes. */
val ProfileCardNumberKey = stringPreferencesKey("profileCardNumber")
val ProfileJoinedEpochDayKey = longPreferencesKey("profileJoinedEpochDay")

val AudioQualityKey = stringPreferencesKey("audioQuality")

// data saver: lighter streams and no canvas or video backgrounds, on mobile data only unless the second switch is off
val DataSaverKey = booleanPreferencesKey("dataSaver")
val DataSaverMobileOnlyKey = booleanPreferencesKey("dataSaverMobileOnly")
val IpVersionKey = stringPreferencesKey("ipVersion")

// who finds a youtube song's stream: innertubex first with mochy's own client walk behind it, or only the walk
val StreamBackendKey = stringPreferencesKey("streamBackend")

enum class StreamBackend {
    INNERTUBEX,
    CLASSIC,
}

enum class AudioQuality {
    /** Best available from whichever backend is active. */
    AUTO,

    // YouTube tiers
    LOW,
    MEDIUM,
    HIGH,

    // Monochrome (TIDAL-backed) tiers
    LOSSLESS,
    HI_RES_LOSSLESS,
    DOLBY_ATMOS;

    /** Tiers only the Monochrome backend can serve; YouTube has no equivalent. */
    val usesMonochrome: Boolean
        get() = this == LOSSLESS || this == HI_RES_LOSSLESS || this == DOLBY_ATMOS
}

// what a download from youtube is saved as; which provider a download comes from is the download order
val DownloadQualityKey = stringPreferencesKey("downloadQuality")

enum class DownloadQuality(val title: String, val description: String) {
    HIGH("High", "The best YouTube has: ~160 kbps Opus"),
    MEDIUM("Medium", "Around 128 kbps, half the space"),
    LOW("Low", "The smallest files, ~50–70 kbps"),
}

val AudioOffload = booleanPreferencesKey("enableOffload")

// where the sound goes: a plugged-in usb dac first, its own rate (or bit-perfect) on android 14+, 24-bit kept as float
val PreferUsbDacKey = booleanPreferencesKey("preferUsbDac")
val UsbPassthroughKey = booleanPreferencesKey("usbDacPassthrough")
val HiResOutputKey = booleanPreferencesKey("hiResFloatOutput")
val HiFiResamplerKey = booleanPreferencesKey("hiFiResampler")
val AudioPassModeKey = stringPreferencesKey("audioPassMode")
// lets the direct usb driver play a dac that has no volume of its own, at full scale
val AudioPassFixedVolumeKey = booleanPreferencesKey("audioPassFixedVolume")
// the direct usb driver's way to the dac: MOCHY (its own usbdevfs calls) or LIBUSB
val UsbDriverKey = stringPreferencesKey("usbDriver")
// what "turn these off" on dac's stuff switched off, as json, until "turn these back on" puts it back
val AudioPassRestoreKey = stringPreferencesKey("audioPassRestore")
// stream info shows a usb dac song's road as a chain with a bit-perfect check, instead of the plain stats cards
val SignalPathKey = booleanPreferencesKey("signalPath")

/** how the passthrough switch reaches the dac; minSdk is the android each one needs */
enum class AudioPassMode(val minSdk: Int) {
    // mochy's own chain: libflac decodes, the dac takes the song at its own rate the best way the phone has, mochy's filter only when it can't
    NATIVE(24),
    SONG_RATE(34),
    BIT_PERFECT(34),
    DIRECT_USB(24),
    EXCLUSIVE_USB(27),
    EXCLUSIVE_DAC(27),
    ;

    /** whether songs go to an output only mochy plays to, instead of through android's mixer */
    val exclusive: Boolean get() = this != SONG_RATE

    companion object {
        /** android 14 brought the dac's own mixer; before it only mochy's own driver reaches the dac */
        val Default: AudioPassMode
            get() = if (android.os.Build.VERSION.SDK_INT >= 34) SONG_RATE else DIRECT_USB
    }
}

// which service the about sheet's "about" text comes from: "musixmatch" or "youtube"
val AboutSongSourceKey = stringPreferencesKey("aboutSongSource")

val PersistentQueueKey = booleanPreferencesKey("persistentQueue")
val PersistentShuffleAcrossQueuesKey = booleanPreferencesKey("persistentShuffleAcrossQueues")

// playlists whose new songs download by themselves, as json: each id with where it started counting (see AutoDownloads)
val AutoDownloadPlaylistsKey = stringPreferencesKey("autoDownloadPlaylists")
val RememberShuffleAndRepeatKey = booleanPreferencesKey("rememberShuffleAndRepeat")
val ShuffleModeKey = booleanPreferencesKey("shuffleMode")
val SkipSilenceKey = booleanPreferencesKey("skipSilence")
val SkipSilenceInstantKey = booleanPreferencesKey("skipSilenceInstant")
val AudioNormalizationKey = booleanPreferencesKey("audioNormalization")
val AutoLoadMoreKey = booleanPreferencesKey("autoLoadMore")
val DisableLoadMoreWhenRepeatAllKey = booleanPreferencesKey("disableLoadMoreWhenRepeatAll")
val InfiniteQueueKey = booleanPreferencesKey("infiniteQueue")

val SetupCompletedKey = booleanPreferencesKey("setupCompleted")
/** the terms of use version agreed to on the first page after the welcome */
val AppTermsAcceptedKey = intPreferencesKey("appTermsAccepted")
/** the essential pack picked while setting up (a pack id, or a module id from a plain zip); it rides along in backups so a restore knows it has one */
val EssentialPackKey = stringPreferencesKey("essentialPack")
/** true once the user has seen the essential modulepack prompt (either in onboarding or after updating from pre-byos) */
val ModulePackPromptedKey = booleanPreferencesKey("modulePackPrompted")
val UsernameKey = stringPreferencesKey("username")
val ProfilePicUriKey = stringPreferencesKey("profilePicUri")
val AutoDownloadOnLikeKey = booleanPreferencesKey("autoDownloadOnLike")
val SimilarContent = booleanPreferencesKey("similarContent")
val DontSkipOnFailureKey = booleanPreferencesKey("dontSkipOnFailure")
/** Seconds a failed stream waits before skipping, 5..20 */
val StreamFailureTimeoutKey = intPreferencesKey("streamFailureTimeout")
val AutoSkipNextOnErrorKey = booleanPreferencesKey("autoSkipNextOnError")
val StopMusicOnTaskClearKey = booleanPreferencesKey("stopMusicOnTaskClear")
val ShufflePlaylistFirstKey = booleanPreferencesKey("shufflePlaylistFirst")
val CrossfadeEnabledKey = booleanPreferencesKey("crossfadeEnabled")
val CrossfadeDurationKey = floatPreferencesKey("crossfadeDuration")
val CrossfadeGaplessKey = booleanPreferencesKey("crossfadeGapless")
val CrossmixModeKey = stringPreferencesKey("crossmixMode")

/** The selected transition experience. Legacy crossfade keys remain the playback contract. */
enum class CrossmixMode {
    AUTO_CROSSFADE,
    OFF,
    MANUAL_CROSSFADE,
    CROSSMIX,
}

// crossmix unless someone picked otherwise: the old default was a plain 5 s crossfade that never mixed anything
val DefaultTransitionMode = CrossmixMode.CROSSMIX

// the transition that really plays: the saved pick, then the old crossfade switch for those who set it before modes existed, then crossmix
fun transitionModeOf(prefs: Preferences): CrossmixMode =
    prefs[CrossmixModeKey]?.let { saved -> runCatching { CrossmixMode.valueOf(saved) }.getOrNull() }
        ?: if (prefs[CrossfadeEnabledKey] == true) CrossmixMode.MANUAL_CROSSFADE else DefaultTransitionMode

// set once the old plain-crossfade default has been moved over to crossmix, so it never happens twice
val CrossmixDefaultMovedKey = booleanPreferencesKey("crossmixDefaultMoved")

// how crossmix mixes: how long the two songs overlap, how far tempos may be stretched to meet, one style or the planner's pick, and whether the stunts are in the pool
val CrossmixLengthKey = stringPreferencesKey("crossmixLength")
val CrossmixTempoMatchKey = stringPreferencesKey("crossmixTempoMatch")
/** a CrossmixStyle name, or CrossmixStyleAuto for the planner's own pick */
val CrossmixStyleKey = stringPreferencesKey("crossmixStyle")
const val CrossmixStyleAuto = "AUTO"
val CrossmixStuntsKey = booleanPreferencesKey("crossmixStunts")
// every hand-over a real blend of both songs, never a drop right at the end and never a plain fade
val CrossmixAlwaysMixKey = booleanPreferencesKey("crossmixAlwaysMix")
/** how long play() takes to be heard on this phone, learnt from each mix's first beat-lock reading */
val CrossmixStartLatencyKey = floatPreferencesKey("crossmixStartLatencyMs")

/** how long a crossmix overlap may run: scales the planner's overlap caps */
enum class CrossmixLength(val scale: Float) {
    SHORT(0.6f),
    MEDIUM(1f),
    LONG(1.5f),
}

/** how far the slower song may be sped up to meet the other; off still locks two songs already at one tempo */
enum class CrossmixTempoMatch(val maxSpeedUp: Float) {
    OFF(0.006f),
    GENTLE(0.04f),
    FULL(0.10f),
}

// pause, play and skip fades: on by default, 2 s long, no layered effect until one is picked
val TransportFadeEnabledKey = booleanPreferencesKey("transportFadeEnabled")
val TransportFadeSecondsKey = floatPreferencesKey("transportFadeSeconds")
val TransportEffectKey = stringPreferencesKey("transportEffect")

// skips and backs cross over on two players, the songs either side fetched ahead so they start at once
val SkipBlendKey = booleanPreferencesKey("skipBlend")

// how many songs coming up get their start fetched for blend skips, 1 to 4; data saver keeps it at 1
val SkipBlendAheadKey = intPreferencesKey("skipBlendAhead")
const val SkipBlendAheadMax = 4

// a music video plays its song's studio upload when there is one, without the video's skits and sound effects
val StudioForVideosKey = booleanPreferencesKey("studioForVideos")
val FastStartUpgradeKey = booleanPreferencesKey("fastStartUpgrade")
val ProviderWaitKey = intPreferencesKey("providerWaitSeconds")
const val ProviderWaitDefaultSeconds = 15
const val ProviderWaitMinSeconds = 5
const val ProviderWaitMaxSeconds = 60

const val TransportFadeDefaultSeconds = 2f
const val TransportFadeMinSeconds = 0.5f
const val TransportFadeMaxSeconds = 10f

// the crossmix effect layered over a pause, play or skip fade
enum class TransportEffect(val label: String) {
    OFF("None"),
    ECHO("Echo"),
    REWIND("Rewind"),
    TAPE_STOP("Tape stop"),
    FAR_AWAY("Fade to far"),
    REVERB("Reverb wash"),
    FILTER("Filter sweep"),
}

val MaxImageCacheSizeKey = intPreferencesKey("maxImageCacheSize")
val MaxSongCacheSizeKey = intPreferencesKey("maxSongCacheSize")

val PauseListenHistoryKey = booleanPreferencesKey("pauseListenHistory")
val PauseSearchHistoryKey = booleanPreferencesKey("pauseSearchHistory")
val DisableScreenshotKey = booleanPreferencesKey("disableScreenshot")
// security & privacy: other apps can't record what mochy plays, and modules may use plain http on this phone and the home network; both off by default
val BlockAudioCaptureKey = booleanPreferencesKey("blockAudioCapture")
val AllowHttpKey = booleanPreferencesKey("allowHttp")

// discord is signed in on its own page in the browser so mochy only ever holds a token discord gave it for this, never the password or login token
val DiscordAccessTokenKey = stringPreferencesKey("discordAccessToken")
val DiscordRefreshTokenKey = stringPreferencesKey("discordRefreshToken")
val DiscordTokenExpiresAtKey = longPreferencesKey("discordTokenExpiresAt")
/** the signed-in account's name, picture, banner and bio, as JSON, for the profile preview */
val DiscordProfileKey = stringPreferencesKey("discordProfile")
/** a login started in the browser, kept on disk in case Android closes Mochy meanwhile */
val DiscordLoginStateKey = stringPreferencesKey("discordLoginState")
val DiscordLoginVerifierKey = stringPreferencesKey("discordLoginVerifier")

val EnableDiscordRPCKey = booleanPreferencesKey("discordRPCEnable")
val DiscordActivityTypeKey = stringPreferencesKey("discordActivityType")
val DiscordRefreshSecondsKey = intPreferencesKey("discordPresenceRefreshSeconds")
val DiscordActivityNameKey = stringPreferencesKey("discordPresenceName")
val DiscordDetailsKey = stringPreferencesKey("discordPresenceDetails")
val DiscordStateKey = stringPreferencesKey("discordPresenceState")
val DiscordLargeTextKey = stringPreferencesKey("discordPresenceLargeText")
val DiscordSmallTextKey = stringPreferencesKey("discordPresenceSmallText")
val DiscordLargeImageKey = stringPreferencesKey("discordPresenceLargeImage")
val DiscordSmallImageKey = stringPreferencesKey("discordPresenceSmallImage")
// the pictures picked for "your own picture", kept as files in mochy's own folder
val DiscordLargeCustomImageKey = stringPreferencesKey("discordPresenceLargeCustomImage")
val DiscordSmallCustomImageKey = stringPreferencesKey("discordPresenceSmallCustomImage")
val DiscordSpinSecondsKey = intPreferencesKey("discordPresenceSpinSeconds")
val DiscordSpinFpsKey = intPreferencesKey("discordPresenceSpinFps")
val DiscordButton1TextKey = stringPreferencesKey("discordPresenceButton1Text")
val DiscordButton1TargetKey = stringPreferencesKey("discordPresenceButton1Target")
val DiscordButton2TextKey = stringPreferencesKey("discordPresenceButton2Text")
val DiscordButton2TargetKey = stringPreferencesKey("discordPresenceButton2Target")
// the status comes down the moment the music pauses, instead of staying up frozen for ten minutes
val DiscordClearOnPauseKey = booleanPreferencesKey("discordPresenceClearOnPause")

val EnableGoogleCastKey = booleanPreferencesKey("enableGoogleCast")

val LastFMSessionKey = stringPreferencesKey("lastfmSession")
val LastFMUsernameKey = stringPreferencesKey("lastfmUsername")
val EnableLastFMScrobblingKey = booleanPreferencesKey("lastfmScrobblingEnable")

val LibreFmSessionKey = stringPreferencesKey("librefmSession")
val LibreFmUsernameKey = stringPreferencesKey("librefmUsername")
val EnableLibreFmScrobblingKey = booleanPreferencesKey("librefmScrobblingEnable")

val ListenBrainzTokenKey = stringPreferencesKey("listenbrainzToken")
val ListenBrainzUsernameKey = stringPreferencesKey("listenbrainzUsername")
val EnableListenBrainzScrobblingKey = booleanPreferencesKey("listenbrainzScrobblingEnable")

/** Now Playing and loves go to every signed-in scrobbling service, not only Last.fm. */
val LastFMUseNowPlaying = booleanPreferencesKey("lastfmUseNowPlaying")
val LastFMUseSendLikes = booleanPreferencesKey("lastfmUseSendLikes")

val ScrobbleDelayPercentKey = floatPreferencesKey("scrobbleDelayPercent")
val ScrobbleMinSongDurationKey = intPreferencesKey("scrobbleMinSongDuration")
val ScrobbleDelaySecondsKey = intPreferencesKey("scrobbleDelaySeconds")

// cloud backup: only the schedule lives here, the account itself sits in no_backup so it never travels in a zip
val CloudBackupAutoKey = booleanPreferencesKey("cloudBackupAuto")
val CloudBackupEveryMinutesKey = intPreferencesKey("cloudBackupEveryMinutes")
val CloudBackupKeepKey = intPreferencesKey("cloudBackupKeep")

val ChipSortTypeKey = stringPreferencesKey("chipSortType")
val SongSortTypeKey = stringPreferencesKey("songSortType")
val SongSortDescendingKey = booleanPreferencesKey("songSortDescending")
val PlaylistSongSortTypeKey = stringPreferencesKey("playlistSongSortType")
val PlaylistSongSortDescendingKey = booleanPreferencesKey("playlistSongSortDescending")
val AutoPlaylistSongSortTypeKey = stringPreferencesKey("autoPlaylistSongSortType")
val AutoPlaylistSongSortDescendingKey = booleanPreferencesKey("autoPlaylistSongSortDescending")
val LikedSongSortTypeKey = stringPreferencesKey("likedSongSortType")
val LikedSongSortDescendingKey = booleanPreferencesKey("likedSongSortDescending")
val ArtistSortTypeKey = stringPreferencesKey("artistSortType")
val ArtistSortDescendingKey = booleanPreferencesKey("artistSortDescending")
val AlbumSortTypeKey = stringPreferencesKey("albumSortType")
val AlbumSortDescendingKey = booleanPreferencesKey("albumSortDescending")
val PlaylistSortTypeKey = stringPreferencesKey("playlistSortType")
val PlaylistSortDescendingKey = booleanPreferencesKey("playlistSortDescending")
val AddToPlaylistSortTypeKey = stringPreferencesKey("addToPlaylistSortType")
val AddToPlaylistSortDescendingKey = booleanPreferencesKey("addToPlaylistSortDescending")
val ArtistSongSortTypeKey = stringPreferencesKey("artistSongSortType")
val ArtistSongSortDescendingKey = booleanPreferencesKey("artistSongSortDescending")
val MixSortTypeKey = stringPreferencesKey("mixSortType")
val MixSortDescendingKey = booleanPreferencesKey("albumSortDescending")

val SongFilterKey = stringPreferencesKey("songFilter")
val ArtistFilterKey = stringPreferencesKey("artistFilter")
val AlbumFilterKey = stringPreferencesKey("albumFilter")
// the old way: a song in the library only because you liked it still brings its album into Albums
val AlbumsFromLikedSongsKey = booleanPreferencesKey("albumsFromLikedSongs")

val LastLikeSongSyncKey = longPreferencesKey("last_like_song_sync")
val LastLibSongSyncKey = longPreferencesKey("last_library_song_sync")
val LastAlbumSyncKey = longPreferencesKey("last_album_sync")
val LastArtistSyncKey = longPreferencesKey("last_artist_sync")
val LastPlaylistSyncKey = longPreferencesKey("last_playlist_sync")
val LastFullSyncKey = longPreferencesKey("last_full_sync")

const val SYNC_COOLDOWN = 5 * 60L

val ArtistViewTypeKey = stringPreferencesKey("artistViewType")
val AlbumViewTypeKey = stringPreferencesKey("albumViewType")
val PlaylistViewTypeKey = stringPreferencesKey("playlistViewType")

val PlaylistEditLockKey = booleanPreferencesKey("playlistEditLock")
val QuickPicksKey = stringPreferencesKey("discover")
val PreferredLyricsProviderKey = stringPreferencesKey("lyricsProvider")
val LyricsProviderOrderKey = stringPreferencesKey("lyricsProviderOrder")
// on: the provider order above decides, off: the lyrics with the most features win and the order only breaks ties
val LyricsOrderOverrideKey = booleanPreferencesKey("lyricsOrderOverride")
val QueueEditLockKey = booleanPreferencesKey("queueEditLock")
val ShowWrappedCardKey = booleanPreferencesKey("show_wrapped_card")
val WrappedSeenKey = booleanPreferencesKey("wrapped_seen")
val RandomizeHomeOrderKey = booleanPreferencesKey("randomizeHomeOrder")
val AlbumCanvasEnabledKey = booleanPreferencesKey("albumCanvasEnabled")

val UpdatePromptSnoozedAtKey = longPreferencesKey("update_prompt_snoozed_at")

val ShowStreamSourceToastKey = booleanPreferencesKey("show_stream_source_toast")
/** A song a source module or Monochrome can't play falls back to YouTube, and one nothing can play is skipped. */
val ForcePlaybackKey = booleanPreferencesKey("forcePlayback")

val ShowLikedPlaylistKey = booleanPreferencesKey("show_liked_playlist")
val ShowDownloadedPlaylistKey = booleanPreferencesKey("show_downloaded_playlist")
val ShowTopPlaylistKey = booleanPreferencesKey("show_top_playlist")
val ShowCachedPlaylistKey = booleanPreferencesKey("show_cached_playlist")
val LastPlayedLikedSongsTimeKey = longPreferencesKey("last_played_liked_songs_time")
val ShowUploadedPlaylistKey = booleanPreferencesKey("show_uploaded_playlist")
val ShowAudioQualityBadgeKey = booleanPreferencesKey("show_audio_quality_badge")
val PreloadNextSongEnabledKey = booleanPreferencesKey("preload_next_song_enabled")
val PreloadNextSongLimitKey = intPreferencesKey("preload_next_song_limit")
val PreloadLyricsEnabledKey = booleanPreferencesKey("preload_lyrics_enabled")
// Upstream #664: 1–4 tracks, 5–60 seconds in five-second steps.
val PreloadModulesKey = booleanPreferencesKey("preloadModules")
val PreloadWholeWifiKey = booleanPreferencesKey("preloadWholeWifi")
val PreloadWholeMobileKey = booleanPreferencesKey("preloadWholeMobile")
// Keep the existing blend-ahead selector and saved count in sync with the Wi-Fi setting.
val PreloadAheadWifiKey = SkipBlendAheadKey
val PreloadAheadMobileKey = intPreferencesKey("preloadAheadMobile")
val PreloadSecondsWifiKey = intPreferencesKey("preloadSecondsWifi")
val PreloadSecondsMobileKey = intPreferencesKey("preloadSecondsMobile")
val PreloadDebugKey = booleanPreferencesKey("preloadDebug")
const val PreloadAheadMax = 4
const val PreloadSecondsMin = 5
const val PreloadSecondsMax = 60
val PreloadWifiOnlyKey = booleanPreferencesKey("preload_wifi_only")
val DonateFirstPromptPendingKey = booleanPreferencesKey("donate_first_prompt_pending")
val ShowCommentButtonKey = booleanPreferencesKey("show_comment_button")
val ShowPlayerBottomCardKey = booleanPreferencesKey("showPlayerBottomCard")
val PlayVideoBackgroundKey = booleanPreferencesKey("playVideoBackground")
// a track that is a YouTube video (from a video row or the Videos search tab) shows that video in the player
val DisableVideoAutoplayKey = booleanPreferencesKey("disableVideoAutoplay")

// how sharp youtube videos play; auto drops to a lower picture when the connection slows down instead of freezing
enum class VideoQuality(val shortSide: Int) {
    AUTO(0),
    // past 1080p youtube only has vp9 or av1, played only where the phone decodes it in hardware
    Q2160(2160),
    Q1440(1440),
    Q1080(1080),
    Q720(720),
    Q480(480),
    Q360(360),
    Q240(240),
    Q144(144),
}

val VideoQualityKey = stringPreferencesKey("videoQuality")

// the style the player goes back to when the full video mode is left
val VideoModeReturnStyleKey = stringPreferencesKey("videoModeReturnStyle")

// the full video mode shows the whole picture with room round it, instead of zooming it to fill the screen
val VideoModeWholeVideoKey = booleanPreferencesKey("videoModeWholeVideo")

val LocalSongAutoMetadataKey = booleanPreferencesKey("local_song_auto_metadata")

enum class LibraryViewType {
    LIST,
    GRID,
    ;

    fun toggle() =
        when (this) {
            LIST -> GRID
            GRID -> LIST
        }
}

enum class SongFilter {
    LIBRARY,
    LIKED,
    DOWNLOADED,
    UPLOADED
}

enum class ArtistFilter {
    LIBRARY,
    LIKED
}

enum class AlbumFilter {
    LIBRARY,
    LIKED,
    UPLOADED
}

enum class SongSortType {
    CREATE_DATE,
    NAME,
    ARTIST,
    PLAY_TIME,
}

enum class PlaylistSongSortType {
    CUSTOM,
    CREATE_DATE,
    NAME,
    ARTIST,
    PLAY_TIME,
}

/** Liked songs' own sort: the song sorts plus the order things were imported in, by service. */
enum class LikedSongSortType {
    CREATE_DATE,
    IMPORT_ORDER,
    NAME,
    ARTIST,
    PLAY_TIME,
}

enum class AutoPlaylistSongSortType {
    CREATE_DATE,
    NAME,
    ARTIST,
    PLAY_TIME,
}

enum class ArtistSortType {
    CREATE_DATE,
    NAME,
    SONG_COUNT,
    PLAY_TIME,
}

enum class ArtistSongSortType {
    CREATE_DATE,
    NAME,
    PLAY_TIME,
}

enum class AlbumSortType {
    CREATE_DATE,
    NAME,
    ARTIST,
    YEAR,
    SONG_COUNT,
    LENGTH,
    PLAY_TIME,
}

enum class PlaylistSortType {
    CREATE_DATE,
    NAME,
    SONG_COUNT,
    LAST_UPDATED,
}

enum class MixSortType {
    CREATE_DATE,
    NAME,
    LAST_UPDATED,
}

enum class GridItemSize {
    BIG,
    SMALL,
}

enum class MyTopFilter {
    ALL_TIME,
    DAY,
    WEEK,
    MONTH,
    YEAR,
    ;

    fun toTimeMillis(): Long =
        when (this) {
            DAY ->
                LocalDateTime
                    .now()
                    .minusDays(1)
                    .toInstant(ZoneOffset.UTC)
                    .toEpochMilli()

            WEEK ->
                LocalDateTime
                    .now()
                    .minusWeeks(1)
                    .toInstant(ZoneOffset.UTC)
                    .toEpochMilli()

            MONTH ->
                LocalDateTime
                    .now()
                    .minusMonths(1)
                    .toInstant(ZoneOffset.UTC)
                    .toEpochMilli()

            YEAR ->
                LocalDateTime
                    .now()
                    .minusMonths(12)
                    .toInstant(ZoneOffset.UTC)
                    .toEpochMilli()

            ALL_TIME -> 0
        }
}

enum class QuickPicks {
    QUICK_PICKS,
    LAST_LISTEN,
}

enum class PreferredLyricsProvider {
    LRCLIB,
    KUGOU,
    BETTER_LYRICS,
    SIMPMUSIC,
    YOULYPLUS,
}

enum class PlayerButtonsStyle {
    DEFAULT,
    PRIMARY,
    TERTIARY
}

enum class PlayerBackgroundStyle {

    COVER_GRADIENT,

    SOLID,

    DARK_GRADIENT,

    APPLE_MUSIC,

    // the cover's colours drifting slowly, following a playing video or animated cover as it changes
    AMBIENT,
}

enum class PlayerCoverStyle {
    EDGE_TO_EDGE,
    SQUARED,
    DISC_SMALL_FULL,
    DISC_SMALL_LABEL,
    DISC_BIG_FULL,
    DISC_BIG_LABEL,
    DISC_ALBUM,
    /** the Turntable player's own: a big record and its arm. Not offered on the flagship. */
    TURNTABLE,
}

// whole player presets picked in the player selector, the flagship can be edited, the turntable has its disc label and the poster its visualizer, and the others are complete designs of their own that can each be turned sideways
enum class PlayerStyle(val displayName: String, val selectorName: String) {
    // the flagship as it is now: frosted cover fade, moving cover colours, the new buttons and bottom bar
    FLAGSHIP("Flagship", "Flagship"),
    /** the flagship with a record player for its cover, whose arm is the seek bar */
    TURNTABLE("Turntable", "Turntable"),
    // the song's youtube video across the whole screen, turned sideways, with its lyrics in a pane
    VIDEO("Full video", "Full video"),
    // the ipod classic, click wheel and all, browsing the library from inside the player
    IPOD("iPod", "iPod"),
    POSTER("Poster", "Poster"),
    TIMELINE("Timeline", "Timeline"),
    LYRICS("Lyrics", "Lyrics stage"),
    // a big quiet clock for the nightstand, with the song a swipe away, that can stay up over the lock screen
    BEDSIDE("Bedside clock", "Big clock"),
    // the nightstand as two tiles side by side, the music on one and the lyrics or a clock on the other, each scrolled on its own
    BEDSIDE_TILES("Bedside", "Bedside"),
    // a look module's own player, drawn from its layout; kept last so the others keep their places, and only offered while such a module is on
    MODULE("Module", "Module");

    val editable: Boolean get() = this == FLAGSHIP || this == TURNTABLE || this == POSTER || this == IPOD || isBedside

    // the two nightstand styles share their sheet, their night look and their lock screen rules
    val isBedside: Boolean get() = this == BEDSIDE || this == BEDSIDE_TILES

    /** drawn by the flagship's own player (cover, controls, card), not a design of its own */
    val flagshipFamily: Boolean get() = this == FLAGSHIP || this == TURNTABLE

    // the flagship the full editor works on: cover, middle part, controls and bottom bar
    val hasFullEditor: Boolean get() = this == FLAGSHIP

    // the styles whose menu has a rotate button, each with a landscape layout of its own to turn into
    val turnable: Boolean get() = this == TURNTABLE || this == POSTER || this == TIMELINE || this == LYRICS || this == MODULE || isBedside

    // laid out sideways until someone turns it upright, the way a phone stands on a nightstand
    val startsSideways: Boolean get() = this == BEDSIDE_TILES

    // the looks that read well across a room and stay smooth on a tv's gpu; the rest stay on phones
    val availableOnTv: Boolean get() = this == FLAGSHIP || this == POSTER || this == VIDEO || this == TIMELINE || isBedside

    companion object {
        /** the styles these replaced, so a stored choice lands on its nearest successor */
        fun fromStored(name: String?): PlayerStyle? = when (name) {
            "SIMPLE", "SIMPLE_COMPACT" -> TIMELINE
            "LYRICS_ABSTRACT" -> LYRICS
            // everyone on the old default or removed classic moves to flagship
            "DEFAULT", "CLASSIC" -> FLAGSHIP
            else -> null
        }

        // the selector's columns, each look with its variants stacked under it, a swipe down away
        val selectorColumns: List<List<PlayerStyle>> = listOf(
            listOf(FLAGSHIP),
            listOf(TURNTABLE),
            listOf(VIDEO),
            listOf(IPOD),
            // the tiles first, the single big clock a swipe down under them
            listOf(BEDSIDE_TILES, BEDSIDE),
            listOf(POSTER),
            // the lyrics stage sits under the timeline
            listOf(TIMELINE, LYRICS),
        )
    }
}

val PlayerStyleKey = stringPreferencesKey("playerStyle")

// the tv's "flagship square": the flagship with its whole cover as a rounded square
val TvFlagshipSquareKey = booleanPreferencesKey("tvFlagshipSquare")
// a phone on its side: the flagship's cover fills the left and melts into the controls, instead of a rounded square beside them
val LandscapeFullCoverKey = booleanPreferencesKey("landscapeFullCover")
// Experimental: the app may turn sideways into its wide layout; off (the default) it stays upright
val LandscapeUnlockedKey = booleanPreferencesKey("landscapeUnlocked")

// the ipod player's body colours, ipod.js's three plus a pitch black one with a dark screen
enum class IpodTheme { SILVER, BLACK, U2, TRUE_DARK }

val IpodThemeKey = stringPreferencesKey("ipodTheme")

// the click wheel's own colour, or whatever the body's theme comes with
enum class IpodWheelColor { THEME, WHITE, BLACK, RED }

val IpodWheelColorKey = stringPreferencesKey("ipodWheelColor")

// the screen grows down to the wheel on tall phones instead of keeping the classic's shape
val IpodTallScreenKey = booleanPreferencesKey("ipodTallScreen")

// the soft shading round the edges of the body
val IpodShadowKey = booleanPreferencesKey("ipodShadow")

/** the Poster's bars round its cover, moving with the music; off until turned on in its editor */
val PosterVisualizerKey = booleanPreferencesKey("posterVisualizer")

// the bedside's clock faces, swiped through sideways on the clock or picked in its sheet
enum class BedsideClockFace { BIG, STACKED, ANALOG, COVER }

val BedsideClockFaceKey = stringPreferencesKey("bedsideClockFace")

// the colour the bedside settles into once it's left alone: none, a warm orange, or the cover's own hue
enum class BedsideNightTint { OFF, ORANGE, COVER }

val BedsideNightTintKey = stringPreferencesKey("bedsideNightTint")

// left alone, the bedside dims and drifts a few pixels now and then so an oled screen doesn't burn in overnight
val BedsideScreenSaverKey = booleanPreferencesKey("bedsideScreenSaver")

// the phone doesn't sleep while the bedside is open, on out of the box
val BedsideKeepAwakeKey = booleanPreferencesKey("bedsideKeepAwake")

// lock the phone with the bedside open and it's still there over the lock screen when the screen wakes
val BedsideLockScreenKey = booleanPreferencesKey("bedsideLockScreen")

// "not now" on the bedside's lock screen prompt, so it asks once and then leaves it to the sheet
val BedsideLockPromptDismissedKey = booleanPreferencesKey("bedsideLockPromptDismissed")

// whether a style's rotate button turned it sideways; the same key as before, so a style someone had turned comes back turned
fun playerStyleRotatedKey(style: PlayerStyle) = booleanPreferencesKey("playerStyleRotated_${style.name}")

// the page each bedside tile was left on, so it opens where it was
val BedsideMusicTilePageKey = intPreferencesKey("bedsideMusicTilePage")
val BedsideInfoTilePageKey = intPreferencesKey("bedsideInfoTilePage")

/** what the timestamp at the right of the seek bar shows */
enum class PlayerEndTimestamp { END_TIME, TIME_LEFT }

val PlayerEndTimestampKey = stringPreferencesKey("playerEndTimestamp")

/** the four actions in the player's chevron menu, top to bottom, as action names joined by commas */
val PlayerMenuSlotsKey = stringPreferencesKey("playerMenuSlots")

/** the action of the round button beside the chevron (a like, out of the box) */
val PlayerSideButtonKey = stringPreferencesKey("playerSideButton")

/** what sits at the bottom of the player, under the play buttons */
enum class PlayerBottomBarStyle(val displayName: String) {
    /** the lyrics and queue cards, one behind the other */
    STACK("Stack"),
    /** the phone's volume, with the lyrics and queue buttons under it */
    VOLUME("Volume"),
}

val PlayerBottomBarStyleKey = stringPreferencesKey("playerBottomBarStyle")

// the new flagship keeps its own bottom bar, so it shows the volume bar it was designed with even where classic has the cards
val FlagshipBottomBarStyleKey = stringPreferencesKey("flagshipBottomBarStyle")

// the new flagship's own background, the moving cover colours out of the box
val FlagshipBackgroundStyleKey = stringPreferencesKey("flagshipBackgroundStyle")

// how the new flagship lays out its play buttons
enum class FlagshipTransportLayout {
    // back, play and next, wide apart with nothing round them
    THREE,
    // ten seconds back and forward on the outside, play in a white circle
    TEN_SECONDS,
    // queue and repeat on the outside, play in a white circle
    QUEUE_REPEAT,
}

val FlagshipTransportLayoutKey = stringPreferencesKey("flagshipTransportLayout")

/** how far the player's controls were held and dragged from their usual place in the editor, in dp (down is positive) */
val PlayerControlsShiftKey = floatPreferencesKey("playerControlsShift")

/** how much taller the player's card was pulled in the editor, in dp: room for readings and the next line */
val PlayerCardGrowthKey = floatPreferencesKey("playerCardGrowth")

/** what the disc's label shows */
enum class DiscLabelContent { CUSTOM, MUSIC_NAME, ARTIST_NAME, ALBUM_NAME, MUSIC_AND_ARTIST, NONE }

val DiscLabelContentKey = stringPreferencesKey("discLabelContent")

val SeekBarStyleKey = stringPreferencesKey("seekBarStyle")

val ButtonStyleKey = stringPreferencesKey("buttonStyle")
val PreviousHoldSpeedKey = floatPreferencesKey("previousHoldSpeed")
val NextHoldSpeedKey = floatPreferencesKey("nextHoldSpeed")

val PlayerCoverStyleKey = stringPreferencesKey("playerCoverStyle")

// cover style to use when the user hasn't picked one, edge to edge art leans on the backdrop blur which needs api 31, so below that squared reads far better, and an explicit choice still wins on every device
val DefaultPlayerCoverStyle: PlayerCoverStyle
    get() = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        PlayerCoverStyle.EDGE_TO_EDGE
    } else {
        PlayerCoverStyle.SQUARED
    }

val ShowBigDiscStylesKey = booleanPreferencesKey("showBigDiscStyles")

val DiscRotatingAnimationKey = booleanPreferencesKey("discRotatingAnimation")

val DiscRealisticModeKey = booleanPreferencesKey("discRealisticMode")

val DiscNameKey = stringPreferencesKey("discName")

/** how far the squared and edge to edge covers fill their box: 1 crops to fill it, 0 shows the whole picture */
val PlayerCoverZoomKey = floatPreferencesKey("playerCoverZoom")

enum class PlayerTextContent {
    MUSIC_NAME,
    ALBUM_NAME,
    ARTIST_NAME,
    COMBINED,
}

val PlayerTitleSlotKey = stringPreferencesKey("playerTitleSlot")
val PlayerSubtitleSlotKey = stringPreferencesKey("playerSubtitleSlot")

val TopSize = stringPreferencesKey("topSize")
val HistoryDuration = floatPreferencesKey("historyDuration")

val PlayerButtonsStyleKey = stringPreferencesKey("player_buttons_style")
val PlayerBackgroundStyleKey = stringPreferencesKey("playerBackgroundStyle")
val MiniPlayerBackgroundStyleKey = stringPreferencesKey("miniPlayerBackgroundStyle")
val ShowLyricsKey = booleanPreferencesKey("showLyrics")
val HidePlayerLyricsKey = booleanPreferencesKey("hidePlayerLyrics")
val FullHapticsKey = booleanPreferencesKey("fullHaptics")
val FullHapticsStrengthKey = intPreferencesKey("fullHapticsStrength")
val SwipeLyricsKey = booleanPreferencesKey("swipeLyrics")
// the line being sung shown as the title and cover on android auto's player while a car is connected, on unless turned off
val CarLyricsKey = booleanPreferencesKey("carLyrics")
// the line being sung as the song title in the media notification and on the lock screen; off by default since other apps reading what's playing see it too
val NotificationLyricsKey = booleanPreferencesKey("notificationLyrics")
// the line being sung on the phone's island: an android 16 live update, or the session's title on vivo's origin island; off by default
val IslandLyricsKey = booleanPreferencesKey("islandLyrics")
// the line being sung floating over other apps in a little pill, off until turned on and allowed to draw over them
val FloatingLyricsKey = booleanPreferencesKey("floatingLyrics")
// where the floating lyrics pill was left on screen, in px from the top left; missing until it's first moved
val FloatingLyricsXKey = intPreferencesKey("floatingLyricsX")
val FloatingLyricsYKey = intPreferencesKey("floatingLyricsY")
val EnableLyricsThumbnailPlayPauseKey = booleanPreferencesKey("enableLyricsThumbnailPlayPause")
val LyricsTextPositionKey = stringPreferencesKey("lyricsTextPosition")
val LyricsClickKey = booleanPreferencesKey("lyricsClick")

// the old lyrics shader switch, only read once to move people onto the shaderless lyric styles
val LyricsWaveAnimationKey = booleanPreferencesKey("lyricsWaveAnimation")

val LyricsHighBloomKey = booleanPreferencesKey("lyricsHighBloom")
// resting lyric lines soft-lit onto the cover background instead of plain grey, on until turned off
val LyricsSoftLightKey = booleanPreferencesKey("lyricsSoftLight")
val LyricsScrollKey = booleanPreferencesKey("lyricsScrollKey")
val LyricsRomanizeJapaneseKey = booleanPreferencesKey("lyricsRomanizeJapanese")
val LyricsRomanizeKoreanKey = booleanPreferencesKey("lyricsRomanizeKorean")
val LyricsRomanizeChineseKey = booleanPreferencesKey("lyricsRomanizeChinese")
val LyricsRomanizeRussianKey = booleanPreferencesKey("lyricsRomanizeRussian")
val LyricsRomanizeUkrainianKey = booleanPreferencesKey("lyricsRomanizeUkrainian")
val LyricsRomanizeSerbianKey = booleanPreferencesKey("lyricsRomanizeSerbian")
val LyricsRomanizeBulgarianKey = booleanPreferencesKey("lyricsRomanizeBulgarian")
val LyricsRomanizeBelarusianKey = booleanPreferencesKey("lyricsRomanizeBelarusian")
val LyricsRomanizeKyrgyzKey = booleanPreferencesKey("lyricsRomanizeKyrgyz")
val LyricsRomanizeMacedonianKey = booleanPreferencesKey("lyricsRomanizeMacedonian")
val LyricsRomanizeHindiKey = booleanPreferencesKey("lyricsRomanizeHindi")
val LyricsRomanizePunjabiKey = booleanPreferencesKey("lyricsRomanizePunjabi")
val LyricsRomanizeAsMainKey = booleanPreferencesKey("lyricsRomanizeAsMain")
val LyricsRomanizeCyrillicByLineKey = booleanPreferencesKey("lyricsRomanizeCyrillicByLine")
val TranslateLyricsKey = booleanPreferencesKey("translateLyrics")
val OpenRouterApiKey = stringPreferencesKey("openRouterApiKey")
val AiProviderKey = stringPreferencesKey("aiProvider")
val OpenRouterBaseUrlKey = stringPreferencesKey("openRouterBaseUrl")
val OpenRouterModelKey = stringPreferencesKey("openRouterModel")
val TranslateModeKey = stringPreferencesKey("translateMode")
val TranslateLanguageKey = stringPreferencesKey("translateLanguage")
/** Language the lyrics are translated FROM; "auto" lets the translator detect it. */
val TranslateSourceLanguageKey = stringPreferencesKey("translateSourceLanguage")
// a video's own uploaded translation is used as the lyrics translation when it has one (settings > general)
val YouTubeCaptionTranslationKey = booleanPreferencesKey("youtubeCaptionTranslation")
// a music video's lyrics are moved onto the video's own timing, found from its auto captions (settings > general)
val SyncLyricsToVideoKey = booleanPreferencesKey("syncLyricsToVideo")
val DeeplApiKey = stringPreferencesKey("deeplApiKey")
val DeeplFormalityKey = stringPreferencesKey("deeplFormality")
val LyricsGlowEffectKey = booleanPreferencesKey("lyricsGlowEffect")
val AppleMusicLyricsBlurKey = booleanPreferencesKey("appleMusicLyricsBlur")
val LyricsStandardBlurKey = booleanPreferencesKey("lyricsStandardBlur")

// how the active lyric line animates, a new key since the old one belonged to renderers that no longer exist and may still hold old values on upgrade
val LyricsMotionStyleKey = stringPreferencesKey("lyricsMotionStyle")

// risesWords: words rise and lines cascade (style 1's motion), shaded: the agsl glow and wave run on top
enum class LyricsMotionStyle(
    val displayName: String,
    val description: String,
    val risesWords: Boolean,
    val shaded: Boolean,
) {
    /** Style 1: words rise into place as they're sung, held notes swell and glow, lines cascade. */
    MOTION("Style 1", "Words rise as they're sung, long notes swell, lines cascade", risesWords = true, shaded = true),

    /** Style 2: the original - a wave across the sung letters, the list scrolls as one piece. */
    LEGACY("Style 2", "The original wave across the sung letters", risesWords = false, shaded = true),

    // style 1 without the shader, for phones that struggle with it
    BORING("Boring", "Style 1's rise, without the glow", risesWords = true, shaded = false),

    // style 2 without the shader, just the colour sweeping along
    PLAIN("Plain", "Style 2's sweep, without the glow or the wave", risesWords = false, shaded = false);

    // the same motion with the shader switched off, used when moving people off the old shader switch
    val withoutShader: LyricsMotionStyle get() = if (risesWords) BORING else PLAIN
}

val LyricsAnimationStyleKey = stringPreferencesKey("lyricsAnimationStyle")
enum class LyricsAnimationStyle {
    NONE,
    FADE,
    GLOW,
    SLIDE,
    KARAOKE,
    APPLE,
    APPLE_V2,
    MOCHY_1,
    LYRICS_V2,
    METRO_LYRICS,
}

val LyricsTextSizeKey = floatPreferencesKey("lyricsTextSize")
val LyricsLineSpacingKey = floatPreferencesKey("lyricsLineSpacing")

val PlayerVolumeKey = floatPreferencesKey("playerVolume")
val RepeatModeKey = intPreferencesKey("repeatMode")

val SearchSourceKey = stringPreferencesKey("searchSource")
val SwipeThumbnailKey = booleanPreferencesKey("swipeThumbnail")
val RotatingThumbnailKey = booleanPreferencesKey("rotatingThumbnail")
val CanvasThumbnailAnimationKey = booleanPreferencesKey("canvasThumbnailAnimation")
val CanvasWifiOnlyKey = booleanPreferencesKey("canvasWifiOnly")
// animated covers play the sharpest version there is (apple's go up to 4k); off, or with data saver on, they play a lighter one
val CanvasBestQualityKey = booleanPreferencesKey("canvasBestQuality")
// keeps which animated cover each song has and its video on the phone, so covers seen before start at once and skip the lookups; on by default
val KeepCanvasesKey = booleanPreferencesKey("keepCanvases")
// which canvas sources get asked first; spotify only joins once it's turned on and signed in on its own page
val CanvasOrderKey = stringPreferencesKey("canvasOrder")
val SpotifyCanvasKey = booleanPreferencesKey("spotifyCanvas")

enum class CanvasSource { APPLE_MUSIC, TIDAL, SPOTIFY }

enum class CanvasOrder(val sources: List<CanvasSource>) {
    APPLE_TIDAL_SPOTIFY(listOf(CanvasSource.APPLE_MUSIC, CanvasSource.TIDAL, CanvasSource.SPOTIFY)),
    APPLE_SPOTIFY_TIDAL(listOf(CanvasSource.APPLE_MUSIC, CanvasSource.SPOTIFY, CanvasSource.TIDAL)),
    TIDAL_APPLE_SPOTIFY(listOf(CanvasSource.TIDAL, CanvasSource.APPLE_MUSIC, CanvasSource.SPOTIFY)),
    TIDAL_SPOTIFY_APPLE(listOf(CanvasSource.TIDAL, CanvasSource.SPOTIFY, CanvasSource.APPLE_MUSIC)),
    SPOTIFY_APPLE_TIDAL(listOf(CanvasSource.SPOTIFY, CanvasSource.APPLE_MUSIC, CanvasSource.TIDAL)),
    SPOTIFY_TIDAL_APPLE(listOf(CanvasSource.SPOTIFY, CanvasSource.TIDAL, CanvasSource.APPLE_MUSIC)),
}
/** The player's format badge beside the title (OPUS, AAC, FLAC...) */
val ShowFormatBadgeKey = booleanPreferencesKey("showFormatBadge")
/** The badge also says the stream's sample rate */
val ShowFormatSampleRateKey = booleanPreferencesKey("showFormatSampleRate")
val ShowAnimatedQualityBadgeKey = booleanPreferencesKey("showAnimatedQualityBadge")
val AnimateQualityBadgeKey = booleanPreferencesKey("animateQualityBadge")
val ShowQualityBadgeDetailsKey = booleanPreferencesKey("showQualityBadgeDetails")
val SwipeSensitivityKey = floatPreferencesKey("swipeSensitivity")

enum class SearchSource {
    LOCAL,
    ONLINE,
    ;

    fun toggle() =
        when (this) {
            LOCAL -> ONLINE
            ONLINE -> LOCAL
        }
}

val VisitorDataKey = stringPreferencesKey("visitorData")
val DataSyncIdKey = stringPreferencesKey("dataSyncId")
val AuthUserKey = stringPreferencesKey("authUser")
val PageIdKey = stringPreferencesKey("pageId")
val InnerTubeCookieKey = stringPreferencesKey("innerTubeCookie")
val AccountNameKey = stringPreferencesKey("accountName")
val AccountEmailKey = stringPreferencesKey("accountEmail")
val AccountChannelHandleKey = stringPreferencesKey("accountChannelHandle")
val UseLoginForBrowse = booleanPreferencesKey("useLoginForBrowse")

val LanguageCodeToName =
    mapOf(
        "af" to "Afrikaans",
        "az" to "Azərbaycan",
        "id" to "Bahasa Indonesia",
        "ms" to "Bahasa Malaysia",
        "ca" to "Català",
        "cs" to "Čeština",
        "da" to "Dansk",
        "de" to "Deutsch",
        "et" to "Eesti",
        "en-GB" to "English (UK)",
        "en" to "English (US)",
        "es" to "Español (España)",
        "es-419" to "Español (Latinoamérica)",
        "eu" to "Euskara",
        "fil" to "Filipino",
        "fr" to "Français",
        "fr-CA" to "Français (Canada)",
        "gl" to "Galego",
        "hr" to "Hrvatski",
        "zu" to "IsiZulu",
        "is" to "Íslenska",
        "it" to "Italiano",
        "sw" to "Kiswahili",
        "lt" to "Lietuvių",
        "hu" to "Magyar",
        "nl" to "Nederlands",
        "no" to "Norsk",
        "or" to "Odia",
        "uz" to "O‘zbe",
        "pl" to "Polski",
        "pt-PT" to "Português",
        "pt" to "Português (Brasil)",
        "ro" to "Română",
        "sq" to "Shqip",
        "sk" to "Slovenčina",
        "sl" to "Slovenščina",
        "fi" to "Suomi",
        "sv" to "Svenska",
        "bo" to "Tibetan བོད་སྐད།",
        "vi" to "Tiếng Việt",
        "tr" to "Türkçe",
        "bg" to "Български",
        "ky" to "Кыргызча",
        "kk" to "Қазақ Тілі",
        "mk" to "Македонски",
        "mn" to "Монгол",
        "ru" to "Русский",
        "sr" to "Српски",
        "uk" to "Українська",
        "el" to "Ελληνικά",
        "hy" to "Հայերեն",
        "iw" to "עברית",
        "ur" to "اردو",
        "ar" to "العربية",
        "fa" to "فارسی",
        "ne" to "नेपाली",
        "mr" to "मराठी",
        "hi" to "हिन्दी",
        "bn" to "বাংলা",
        "pa" to "ਪੰਜਾਬੀ",
        "gu" to "ગુજરાતી",
        "ta" to "தமிழ்",
        "te" to "తెలుగు",
        "kn" to "ಕನ್ನಡ",
        "ml" to "മലയാളം",
        "si" to "සිංහල",
        "th" to "ภาษาไทย",
        "lo" to "ລາວ",
        "my" to "ဗမာ",
        "ka" to "ქართული",
        "am" to "አማርኛ",
        "km" to "ខ្មែរ",
        "zh-CN" to "中文 (简体)",
        "zh-TW" to "中文 (繁體)",
        "zh-HK" to "中文 (香港)",
        "ja" to "日本語",
        "ko" to "한국어",
    )

val CountryCodeToName =
    mapOf(
        "DZ" to "Algeria",
        "AR" to "Argentina",
        "AU" to "Australia",
        "AT" to "Austria",
        "AZ" to "Azerbaijan",
        "BH" to "Bahrain",
        "BD" to "Bangladesh",
        "BY" to "Belarus",
        "BE" to "Belgium",
        "BO" to "Bolivia",
        "BA" to "Bosnia and Herzegovina",
        "BR" to "Brazil",
        "BG" to "Bulgaria",
        "KH" to "Cambodia",
        "CA" to "Canada",
        "CL" to "Chile",
        "HK" to "Hong Kong",
        "CO" to "Colombia",
        "CR" to "Costa Rica",
        "HR" to "Croatia",
        "CY" to "Cyprus",
        "CZ" to "Czech Republic",
        "DK" to "Denmark",
        "DO" to "Dominican Republic",
        "EC" to "Ecuador",
        "EG" to "Egypt",
        "SV" to "El Salvador",
        "EE" to "Estonia",
        "FI" to "Finland",
        "FR" to "France",
        "GE" to "Georgia",
        "DE" to "Germany",
        "GH" to "Ghana",
        "GR" to "Greece",
        "GT" to "Guatemala",
        "HN" to "Honduras",
        "HU" to "Hungary",
        "IS" to "Iceland",
        "IN" to "India",
        "ID" to "Indonesia",
        "IQ" to "Iraq",
        "IE" to "Ireland",
        "IL" to "Israel",
        "IT" to "Italy",
        "JM" to "Jamaica",
        "JP" to "Japan",
        "JO" to "Jordan",
        "KZ" to "Kazakhstan",
        "KE" to "Kenya",
        "KR" to "South Korea",
        "KW" to "Kuwait",
        "LA" to "Lao",
        "LV" to "Latvia",
        "LB" to "Lebanon",
        "LY" to "Libya",
        "LI" to "Liechtenstein",
        "LT" to "Lithuania",
        "LU" to "Luxembourg",
        "MK" to "Macedonia",
        "MY" to "Malaysia",
        "MT" to "Malta",
        "MX" to "Mexico",
        "ME" to "Montenegro",
        "MA" to "Morocco",
        "NP" to "Nepal",
        "NL" to "Netherlands",
        "NZ" to "New Zealand",
        "NI" to "Nicaragua",
        "NG" to "Nigeria",
        "NO" to "Norway",
        "OM" to "Oman",
        "PK" to "Pakistan",
        "PA" to "Panama",
        "PG" to "Papua New Guinea",
        "PY" to "Paraguay",
        "PE" to "Peru",
        "PH" to "Philippines",
        "PL" to "Poland",
        "PT" to "Portugal",
        "PR" to "Puerto Rico",
        "QA" to "Qatar",
        "RO" to "Romania",
        "RU" to "Russian Federation",
        "SA" to "Saudi Arabia",
        "SN" to "Senegal",
        "RS" to "Serbia",
        "SG" to "Singapore",
        "SK" to "Slovakia",
        "SI" to "Slovenia",
        "ZA" to "South Africa",
        "ES" to "Spain",
        "LK" to "Sri Lanka",
        "SE" to "Sweden",
        "CH" to "Switzerland",
        "TW" to "Taiwan",
        "TZ" to "Tanzania",
        "TH" to "Thailand",
        "TN" to "Tunisia",
        "TR" to "Turkey",
        "UG" to "Uganda",
        "UA" to "Ukraine",
        "AE" to "United Arab Emirates",
        "GB" to "United Kingdom",
        "US" to "United States",
        "UY" to "Uruguay",
        "VE" to "Venezuela (Bolivarian Republic)",
        "VN" to "Vietnam",
        "YE" to "Yemen",
        "ZW" to "Zimbabwe",
    )

val SuggestionRegionSlugToName =
    mapOf(
        "system" to "System Default",
        "us" to "Global (USA)",
        "in" to "India",
        "gb" to "United Kingdom",
        "ca" to "Canada",
        "au" to "Australia",
        "jp" to "Japan",
        "kr" to "South Korea",
        "de" to "Germany",
        "fr" to "France",
        "br" to "Brazil",
        "mx" to "Mexico",
        "ru" to "Russia",
        "it" to "Italy",
        "es" to "Spain",
        "nl" to "Netherlands",
        "se" to "Sweden",
        "no" to "Norway",
        "dk" to "Denmark",
        "fi" to "Finland",
        "pl" to "Poland",
        "tr" to "Turkey",
        "za" to "South Africa",
        "ng" to "Nigeria",
        "id" to "Indonesia",
        "my" to "Malaysia",
        "ph" to "Philippines",
        "th" to "Thailand",
        "vn" to "Vietnam",
        "tw" to "Taiwan",
        "hk" to "Hong Kong",
        "sg" to "Singapore",
        "ar" to "Argentina",
        "co" to "Colombia",
        "cl" to "Chile",
        "pe" to "Peru",
        "eg" to "Egypt",
        "sa" to "Saudi Arabia",
        "ae" to "United Arab Emirates",
        "il" to "Israel"
    )

val EnableCustomApiKey = booleanPreferencesKey("enableCustomApi")
val EnableMonochromeBackendKey = booleanPreferencesKey("enableMonochromeBackend")
val EnableSpatialAudioKey = booleanPreferencesKey("enableSpatialAudio")

val EnableMonochromePlaybackBackendKey = booleanPreferencesKey("enableMonochromePlaybackBackend")
val MonochromePlaybackApiUrlKey = stringPreferencesKey("monochromePlaybackApiUrl")
val MonochromePlaybackApiTokenKey = stringPreferencesKey("monochromePlaybackApiToken")

// last turnstile session token and its expiry saved so a solved challenge survives a restart, without it every cold start paid a fresh webview challenge before monochrome could play
val MonochromeTurnstileJwtKey = stringPreferencesKey("monochromeTurnstileJwt")
val MonochromeTurnstileJwtExpiryKey = longPreferencesKey("monochromeTurnstileJwtExpiry")

/** When Monochrome cannot resolve a track, fall back to YouTube instead of failing. */
val MonochromeFallbackToYouTubeKey = booleanPreferencesKey("monochromeFallbackToYouTube")
val EnableStreamDebugToastsKey = booleanPreferencesKey("enableStreamDebugToasts")

val AmazonMusicApiUrlKey = stringPreferencesKey("amazonMusicApiUrl")
val TidalToAsinUrlKey = stringPreferencesKey("tidalToAsinUrl")
val TurnstileSiteKeyKey = stringPreferencesKey("turnstileSiteKey")
val TurnstileBypassTokenKey = stringPreferencesKey("turnstileBypassToken")

val DeezerFallbackEnabledKey = booleanPreferencesKey("deezerFallbackEnabled")
val DeezerFallbackUrlKey = stringPreferencesKey("deezerFallbackUrl")

val ApiInstancesKey = stringPreferencesKey("apiInstances")
val EnableAmazonMusicBackendKey = booleanPreferencesKey("enable_amazon_music_backend")
val AmazonMusicInstancesKey = stringPreferencesKey("amazon_music_instances_list")
val StreamingInstancesKey = stringPreferencesKey("streamingInstances")
val QobuzInstancesKey = stringPreferencesKey("qobuzInstances")
val MonochromeInstancesKey = stringPreferencesKey("monochromeInstances")

val MusicHapticsEnabledKey = booleanPreferencesKey("musicHapticsEnabled")
val MusicHapticsSensitivityKey = stringPreferencesKey("musicHapticsSensitivity")
val HapticFocusKey = stringPreferencesKey("hapticFocus")
val HideAudioQualityBadgeKey = booleanPreferencesKey("hideAudioQualityBadge")

val DisableBlurKey = booleanPreferencesKey("disableBlur")

// how much work the glass blur does, low is the lighter glass from before 8.1 that blurs only what's right under the bar with no grain and a lower resolution backdrop, high is the newer frosted glass
val BlurQualityKey = stringPreferencesKey("blurQuality")

enum class BlurQuality { LOW, HIGH }

// the glass of the nav bar and the mini player; a look module can swap mochy's frost for a glass shader it brings itself
val ChromeGlassStyleKey = stringPreferencesKey("chromeGlassStyle")

enum class ChromeGlassStyle {
    FROSTED,
    // the agsl glass the look that's on brings in its zip
    MODULE,
}
val EnableProgressiveBlurKey = booleanPreferencesKey("enableProgressiveBlur")
// the animation switch in customize: off, nothing in the app moves (the old key name stayed so nobody's choice is lost)
val EnableElementBlurAnimatorKey = booleanPreferencesKey("enableElementBlurAnimator")
val BlurStrengthPxKey = floatPreferencesKey("blurStrengthPx")
// blur on things themselves (lyric lines, title morphs, menus, page wipes), apart from the glass blur
val ElementBlurKey = booleanPreferencesKey("elementBlur")
// how fast animations run on top of android's own animation speed, 1 means just follow android
val AnimationSpeedKey = floatPreferencesKey("animationSpeed")
// the phone's status bar over the open player, off hides it on every player style, the ipod too
val PlayerStatusBarKey = booleanPreferencesKey("playerStatusBar")
// out of the box the open player runs to the top of the screen with the status bar hidden
const val PlayerStatusBarDefault = false
// the phone's navigation bar under the open player, off hides it like the player always has
val PlayerNavBarKey = booleanPreferencesKey("playerNavBar")
const val PlayerNavBarDefault = false
// no update popup on home and no update notification, the updater page still shows what's new when opened
val HideUpdateNoticeKey = booleanPreferencesKey("hideUpdateNotice")
val AudioQualityBadgeDevKey = booleanPreferencesKey("audioQualityBadgeDev")
val YtVideoBackgroundLyricsSyncKey = booleanPreferencesKey("ytVideoBackgroundLyricsSync")
val ForceYtBackdropBlur1500Key = booleanPreferencesKey("forceYtBackdropBlur1500")

val OfflineModeKey = booleanPreferencesKey("offlineMode")
val DisableAiFilterKey = booleanPreferencesKey("disableAiFilter")
val SetupImportCompletedKey = booleanPreferencesKey("setupImportCompleted")
val HideLibraryImportBannerKey = booleanPreferencesKey("hideLibraryImportBanner")

val LastKnownVersionNameKey = stringPreferencesKey("lastKnownVersionName")
val LastDonateShownTimeKey = longPreferencesKey("lastDonateShownTime")

// Donate auto-prompt (ui/screens/donate/DonatePrompt.kt)
val DonatePlaytimeMsKey = longPreferencesKey("donatePlaytimeMs")
val DonateFirstPromptShownKey = booleanPreferencesKey("donateFirstPromptShown")
val DonatePromptWindowStartKey = longPreferencesKey("donatePromptWindowStart")
val DonatePromptSlotsKey = stringPreferencesKey("donatePromptSlots")
val DonateOpenPromptAtKey = longPreferencesKey("donateOpenPromptAt")

// one-off lyrics cache clears (App.kt). raise LyricsCacheWipeGeneration to clear it again in a later release
val LyricsCacheWipeKey = intPreferencesKey("lyricsCacheWipe")
const val LyricsCacheWipeGeneration = 1
val DiscordCanvasFpsKey = intPreferencesKey("discordPresenceCanvasFps")
val DiscordCanvasSizeKey = intPreferencesKey("discordPresenceCanvasSize")

// which version of the module store's terms was agreed to; 0 means never, and a newer version asks again
val ModuleStoreTermsKey = intPreferencesKey("moduleStoreTerms")

// experimental: the module store answers as it would a fork, to see that page without building one
val SimulateForkKey = booleanPreferencesKey("simulateFork")

val AppFontModeKey = stringPreferencesKey("appFontMode")
val CustomFontIdKey = stringPreferencesKey("customFontId")
val CustomFontNameKey = stringPreferencesKey("customFontName")
val FontCustomizerConfigKey = stringPreferencesKey("fontCustomizerConfig")
