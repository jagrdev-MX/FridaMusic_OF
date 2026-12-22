// BottomSheetPlayer.kt

package com.mochyy.mochymusic.ui.player

import com.mochyy.mochymusic.ui.screens.devices.showDeviceIntegration

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.media3.common.Player
import com.mochyy.mochymusic.constants.PlayerHorizontalPadding
import com.mochyy.mochymusic.ui.component.BlurEffectCache
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import com.mochyy.mochymusic.ui.player.studio.playHoldRamp
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.zIndex
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import android.os.Build
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.offset
import androidx.compose.ui.unit.constrainHeight
import androidx.compose.ui.unit.constrainWidth
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.findRootCoordinates
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.joinAll
import androidx.navigation.NavController
import com.mochyy.mochymusic.LocalPlayerConnection
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.constants.PlayerBackgroundStyle
import com.mochyy.mochymusic.constants.PlayerBackgroundStyleKey
import com.mochyy.mochymusic.constants.PlayerCoverStyle
import com.mochyy.mochymusic.constants.DefaultPlayerCoverStyle
import com.mochyy.mochymusic.constants.PlayerCoverStyleKey
import com.mochyy.mochymusic.constants.PlayerStyle
import com.mochyy.mochymusic.constants.ShowPlayerBottomCardKey
import com.mochyy.mochymusic.constants.PlayerBottomBarStyle
import com.mochyy.mochymusic.constants.InfiniteQueueKey
import com.mochyy.mochymusic.constants.FlagshipBackgroundStyleKey
import com.mochyy.mochymusic.constants.FlagshipBottomBarStyleKey
import com.mochyy.mochymusic.constants.FlagshipTransportLayout
import com.mochyy.mochymusic.constants.FlagshipTransportLayoutKey
import com.mochyy.mochymusic.ui.player.flagship.FlagshipBarHeight
import com.mochyy.mochymusic.ui.player.flagship.FlagshipBottomBar
import com.mochyy.mochymusic.ui.player.flagship.FlagshipLandscape
import com.mochyy.mochymusic.ui.player.flagship.FlagshipPillLook
import com.mochyy.mochymusic.ui.player.flagship.FlagshipPillMorphSurface
import com.mochyy.mochymusic.ui.player.flagship.FlagshipTransportRow
import com.mochyy.mochymusic.ui.player.flagship.ControlsShade
import com.mochyy.mochymusic.ui.player.flagship.CoverFrost
import com.mochyy.mochymusic.ui.player.flagship.flagshipBarFootprint
import com.mochyy.mochymusic.ui.player.flagship.rememberAmbientColors
import androidx.activity.compose.BackHandler
import com.mochyy.mochymusic.ui.component.BottomSheet
import com.mochyy.mochymusic.ui.component.BottomSheetState
import com.mochyy.mochymusic.ui.component.ExpandedSwipe
import com.mochyy.mochymusic.ui.component.GlassState
import com.mochyy.mochymusic.ui.player.studio.EditTiles
import com.mochyy.mochymusic.ui.player.studio.PlayerSelectorOverlay
import com.mochyy.mochymusic.ui.player.studio.StudioEditOverlay
import com.mochyy.mochymusic.ui.player.studio.StudioSheets
import com.mochyy.mochymusic.ui.player.studio.StudioStage
import com.mochyy.mochymusic.ui.player.studio.studioAnchor
import com.mochyy.mochymusic.ui.player.studio.studioCaptureSource
import com.mochyy.mochymusic.ui.player.studio.studioBarLayer
import com.mochyy.mochymusic.ui.player.studio.LiftedPart
import com.mochyy.mochymusic.ui.player.studio.StudioCameraEffect
import com.mochyy.mochymusic.ui.player.studio.StudioPieces
import com.mochyy.mochymusic.ui.player.studio.studioCoverLayer
import com.mochyy.mochymusic.ui.player.studio.studioMiddleLayer
import com.mochyy.mochymusic.ui.player.studio.studioSheetLayer
import com.mochyy.mochymusic.ui.player.studio.studioTransportLayer
import com.mochyy.mochymusic.ui.player.studio.studioPiece
import com.mochyy.mochymusic.ui.player.studio.holdAnywhere
import com.mochyy.mochymusic.ui.player.menu.PlayerActionMenu
import com.mochyy.mochymusic.ui.theme.CircleShape
import com.mochyy.mochymusic.utils.rememberEnumPreference
import com.mochyy.mochymusic.utils.rememberPreference
import kotlin.math.abs
import kotlin.math.absoluteValue
import kotlin.math.roundToInt
import com.mochyy.mochymusic.ui.utils.stableStatusBars

// how far the controls are pulled up over the artwork, only for an edge to edge cover or the lift dragged the title back onto other covers
internal val ControlsDrawShift = 64.dp

/** Small upward nudge for the seek bar and its timestamps, so they sit off the controls below. */
internal val SeekBarLift = 6.dp

/** the Turntable's controls stand this far above the card, as in its frame */
internal val TurntableControlsLift = 44.dp

/** The queue page's third button (autoplay) and the gap above it, on top of the lyrics pair. */
private val QueueButtonExtraHeight = 41.dp

/** Chevron, shuffle and autoplay: three 34dp buttons, 7dp apart. */
private val QueueButtonColumnHeight = 75.dp + QueueButtonExtraHeight


/** A swipe on the strip below the seek bar commits past this travel, or past [PageSwipeFling]. */
private val PageSwipeCommit = 40.dp

/** Fling speed (per second) that commits a swipe on its own. */
private val PageSwipeFling = 600.dp

/** What the vertical swipe being handled is doing, see the handler in [BottomSheetPlayer]. */
private enum class PlayerSwipe {
    NONE,

    /** A page following the finger up out of the card. */
    PULL,

    /** Up on the strip below the seek bar with a page open: the page the card offers. */
    OPEN_OTHER,

    /** Down on that strip: the open page following the finger back down into the card. */
    PUSH,

    /** Down on that strip over a page opened from the other one: back to that one. */
    BACK,
}

/** A flick on the mini player faster than this skips however short it was. */
private val MiniSwipeFling = 500.dp

// the strip along the top of the open player where a swipe down closes it, plus the whole cover when it's edge to edge
private val PlayerCloseStrip = 64.dp

// the sheet's content is fully faded out up to here, see BottomSheet
private const val StyleHiddenBelow = 0.25f

/** The old gap from the seek bar down to the buttons (24dp plus the bar's lift). */
internal val TransportGapAboveRow = 24.dp + SeekBarLift

/** From the top of the page column's chevron to the top of the button under it (34dp + a 7dp gap). */
private val PageButtonStep = 41.dp

// a page's own buttons open out from behind the chevron once it has nearly arrived, they strat this far into the page's progress
private const val PageButtonsFrom = 0.3f

/** Eases out, so the buttons spring out from behind the chevron and settle softly. */
private fun pageButtonsOut(pageProgress: Float): Float {
    val t = ((pageProgress - PageButtonsFrom) / (1f - PageButtonsFrom)).coerceIn(0f, 1f)
    return 1f - (1f - t) * (1f - t) * (1f - t)
}

// a slot whose height and gap are read at measure time with its content pinned to the bottom, without recomposing every frame the height animates
private fun Modifier.bottomAnchoredSlot(
    height: () -> androidx.compose.ui.unit.Dp,
    bottomGap: () -> androidx.compose.ui.unit.Dp = { 0.dp },
): Modifier = layout { measurable, constraints ->
    val slot = height().roundToPx().coerceAtLeast(0)
    val gap = bottomGap().roundToPx().coerceAtLeast(0)
    val placeable = measurable.measure(
        constraints.copy(minHeight = 0, maxHeight = androidx.compose.ui.unit.Constraints.Infinity)
    )
    val total = (slot + gap).coerceIn(constraints.minHeight, constraints.maxHeight)
    layout(placeable.width, total) {
        placeable.place(0, slot - placeable.height)
    }
}

@Composable
fun BottomSheetPlayer(
    state: BottomSheetState,
    navController: NavController,
    modifier: Modifier = Modifier,
    pureBlack: Boolean,
) {
    val playerConnection = LocalPlayerConnection.current ?: return
    // one row of songs for every part of the player so they all slide together whichever style is showing
    val songCarousel = rememberSongCarousel(playerConnection)
    androidx.compose.runtime.CompositionLocalProvider(LocalSongCarousel provides songCarousel) {
        PlayerSheet(state = state, navController = navController, modifier = modifier, pureBlack = pureBlack)
    }
}

@Composable
private fun PlayerSheet(
    state: BottomSheetState,
    navController: NavController,
    modifier: Modifier,
    pureBlack: Boolean,
) {
    val playerConnection = LocalPlayerConnection.current ?: return
    val trackInfo by playerConnection.uiState.trackInfo.collectAsState()
    val transportState by playerConnection.uiState.transportState.collectAsState()
    val expandHaptic = com.mochyy.mochymusic.ui.component.rememberInteractionHaptic(com.mochyy.mochymusic.ui.player.ipod.IpodHaptics.Interaction.EXPAND)
    val collapseHaptic = com.mochyy.mochymusic.ui.component.rememberInteractionHaptic(com.mochyy.mochymusic.ui.player.ipod.IpodHaptics.Interaction.COLLAPSE)
    val dismissHaptic = com.mochyy.mochymusic.ui.component.rememberInteractionHaptic(com.mochyy.mochymusic.ui.player.ipod.IpodHaptics.Interaction.DISMISS)
    val pageHaptic = com.mochyy.mochymusic.ui.component.rememberInteractionHaptic()

    val morphingGlassState = remember { GlassState() }
    // The like animation: hearts fly home to the like button on whichever page is showing.
    val likeBurst = remember { LikeBurstState() }
    // the lyrics and queue pages share the header morph and the slot above the seek bar, only one is open and it grows out of the bottom card
    val transition = rememberPlayerPageTransition()
    val deck = remember { PlayerDeckState() }
    val morph = remember { CardMorphState() }
    val showLyrics by remember { derivedStateOf { transition.page == PlayerPage.LYRICS } }
    val (hidePlayerLyrics) = rememberPreference(com.mochyy.mochymusic.constants.HidePlayerLyricsKey, defaultValue = false)
    LaunchedEffect(hidePlayerLyrics) { if (hidePlayerLyrics && transition.page == PlayerPage.LYRICS) transition.close() }
    val showQueue by remember { derivedStateOf { transition.page == PlayerPage.QUEUE } }
    // a wide window on its side: the flagships lay the cover beside the controls (FlagshipLandscape)
    val landscapeWindow = com.mochyy.mochymusic.ui.utils.isLandscapeWindow()
    likeBurst.slotProvider = {
        when {
            // the landscape player has one like button, beside the cover, whatever page is open
            landscapeWindow -> LikeSlot.PLAYER
            showQueue -> LikeSlot.QUEUE
            showLyrics -> LikeSlot.LYRICS
            else -> LikeSlot.PLAYER
        }
    }
    val (infiniteQueue) = rememberPreference(InfiniteQueueKey, defaultValue = true)
    val (showPlayerBottomCard) = rememberPreference(ShowPlayerBottomCardKey, defaultValue = true)

    // the player studio, the selector the player shrinks into and the flagship's in place editor, with the looks that are on first in each column
    val onTv = com.mochyy.mochymusic.ui.utils.isTvLayout()
    val moduleStyles = if (onTv) emptyList() else com.mochyy.mochymusic.modules.skin.ActiveSkin.styles
    val hasModuleStyle = moduleStyles.isNotEmpty()
    // mochy's own styles keep their places and the module ones follow, one card each
    val ownStyles = remember { PlayerStyle.entries.filter { it != PlayerStyle.MODULE } }
    val firstModuleStyle = ownStyles.size
    // the selector's columns, as indexes into playerStyles: the flagship with its older layouts under it
    val selectorColumns = remember(moduleStyles, onTv) {
        val own = PlayerStyle.selectorColumns.map { column -> column.map { it.ordinal } }
        // a tv only offers the looks made for it
        val shown = if (onTv) PlayerStyle.selectorColumns.map { column -> column.filter { it.availableOnTv }.map { it.ordinal } }.filter { it.isNotEmpty() } else own
        val modules = moduleStyles.withIndex().groupBy({ it.value.group }, { firstModuleStyle + it.index }).values.toList()
        modules + shown
    }
    val studio = com.mochyy.mochymusic.ui.player.studio.rememberPlayerStudioState(selectorColumns)
    val studioAnchors = remember { com.mochyy.mochymusic.ui.player.studio.StudioAnchors() }
    val studioParts = com.mochyy.mochymusic.ui.player.studio.rememberStudioParts(studio, studioAnchors)
    val menuLayout = com.mochyy.mochymusic.ui.player.studio.rememberPlayerMenuLayout()
    val studioFrame = androidx.compose.ui.graphics.rememberGraphicsLayer()
    val studioCapture = remember(studioFrame) { com.mochyy.mochymusic.ui.player.studio.StudioCapture(studioFrame) }
    // the pieces the editor lifts off the player while a part is edited, so it moves the player's own drawing of each
    val studioPieces = com.mochyy.mochymusic.ui.player.studio.rememberStudioPieces()
    // where the editor's hold put the controls (and so how big the cover is) and how tall the card is
    val layoutTweaks = rememberPlayerLayoutTweaks()
    androidx.compose.runtime.SideEffect {
        studioParts.pieces = studioPieces
        studioParts.tweaks = layoutTweaks
    }
    var showPlaybackSpeed by remember { mutableStateOf(false) }
    var showDeviceOutput by remember { mutableStateOf(false) }
    var showLyricsSource by remember { mutableStateOf(false) }
    var showAddToPlaylist by remember { mutableStateOf(false) }
    var showLyricsOffset by remember { mutableStateOf(false) }
    var showLyricsTranslation by remember { mutableStateOf(false) }
    var showLyricsEditor by remember { mutableStateOf(false) }
    var showSongEdit by remember { mutableStateOf(false) }
    var showVideoQuality by remember { mutableStateOf(false) }
    var showCanvasQuality by remember { mutableStateOf(false) }
    var showVideoPicker by remember { mutableStateOf(false) }
    var showCreatePlaylist by remember { mutableStateOf(false) }

    var showExpandMenu by remember { mutableStateOf(false) }
    var seeVideo by remember { mutableStateOf(false) }
    val remoteControl = com.mochyy.mochymusic.ui.screens.devices.rememberDevicesLink().remote
    // if a controlling phone or computer toggles "see video", mirror it on this phone or tv too
    LaunchedEffect(Unit) {
        com.mochyy.mochymusic.link.LinkPlayer.remoteVideo.collect { on ->
            if (on != null) seeVideo = on
        }
    }
    // a youtube video is playing on the cover, so the chevron offers the full video mode
    var videoShowing by remember { mutableStateOf(false) }
    var showSleepTimer by remember { mutableStateOf(false) }
    // The title and artist's sheet: the artists, the album, about the song
    var showSongDetails by remember { mutableStateOf(false) }
    var showStreamInfo by remember { mutableStateOf(false) }

    var showActionMenu by remember { mutableStateOf(false) }
    // which surface opened the menu, the lyrics tools only show when it came from the lyrics page
    var menuFromLyrics by remember { mutableStateOf(false) }

    val menuReveal = remember { mutableFloatStateOf(0f) }
    val menuRevealShape = remember { AnimatedCornerShape() }

    var coverStyle by rememberEnumPreference(PlayerCoverStyleKey, DefaultPlayerCoverStyle)
    val (savedPlayerStyle, savePlayerStyle) = rememberEnumPreference(
        com.mochyy.mochymusic.constants.PlayerStyleKey,
        com.mochyy.mochymusic.constants.PlayerStyle.FLAGSHIP,
    )
    // a style picked in the studio shows at once, waiting for the saved one landed mid spring and made the player stutter as it grew back out
    var pickedPlayerStyle by remember { mutableStateOf<PlayerStyle?>(null) }
    // the module style draws the look that's on; with none on, the flagship stands in
    val playerStyle = (pickedPlayerStyle ?: savedPlayerStyle)
        .let { if (it == PlayerStyle.MODULE && !hasModuleStyle) PlayerStyle.FLAGSHIP else it }
        // a phone's ipod or turntable picked before the tv had its own list lands on the flagship there
        .let { if (onTv && !it.availableOnTv) PlayerStyle.FLAGSHIP else it }
    // on a tv the lyrics are the player: they open with it, and the remote opens and closes them
    if (onTv) {
        val currentStyle by androidx.compose.runtime.rememberUpdatedState(playerStyle)
        LaunchedEffect(transition, state) {
            snapshotFlow { state.isExpandedOrExpanding }
                .collect { open -> if (open && currentStyle != PlayerStyle.VIDEO && transition.page == PlayerPage.NONE) transition.open(PlayerPage.LYRICS) }
        }
        LaunchedEffect(transition) {
            TvPlayerRemote.commands.collect { command ->
                when (command) {
                    // full video keeps its own lyrics pane and song sheet, it answers those itself
                    TvPlayerCommand.Lyrics -> if (currentStyle != PlayerStyle.VIDEO) {
                        if (transition.page == PlayerPage.LYRICS) transition.close() else transition.open(PlayerPage.LYRICS)
                    }
                    TvPlayerCommand.ClosePage -> if (transition.page != PlayerPage.NONE) transition.close()
                }
            }
        }
    }
    LaunchedEffect(savedPlayerStyle) {
        if (savedPlayerStyle == pickedPlayerStyle) pickedPlayerStyle = null
    }
    val (videoModeReturn, saveVideoModeReturn) = rememberPreference(com.mochyy.mochymusic.constants.VideoModeReturnStyleKey, "")
    val onPlayerStyleChange: (PlayerStyle) -> Unit = { style ->
        // the style the full video mode goes back to when it's left
        if (style == PlayerStyle.VIDEO && playerStyle != PlayerStyle.VIDEO) saveVideoModeReturn(playerStyle.name)
        pickedPlayerStyle = style
        savePlayerStyle(style)
    }
    // the Turntable is the flagship around a record player, whatever cover the flagship is set to
    val isTurntable = playerStyle == com.mochyy.mochymusic.constants.PlayerStyle.TURNTABLE
    val shownCoverStyle = if (isTurntable) PlayerCoverStyle.TURNTABLE else coverStyle
    val controlsDrawShift = if (shownCoverStyle == PlayerCoverStyle.EDGE_TO_EDGE) ControlsDrawShift else 0.dp
    // the flagship: its own buttons and bottom bar, the cover frosting into moving colours
    val isFlagship = playerStyle == PlayerStyle.FLAGSHIP
    // the flagship family's landscape layout draws the whole open player itself, the way the other styles do
    val landscapeFlagship = playerStyle.flagshipFamily && landscapeWindow
    // the flagship keeps its moving-colour background while the turntable uses the shared player background
    var turntableBackground by rememberEnumPreference(PlayerBackgroundStyleKey, PlayerBackgroundStyle.COVER_GRADIENT)
    var flagshipBackground by rememberEnumPreference(FlagshipBackgroundStyleKey, PlayerBackgroundStyle.AMBIENT)
    val backgroundStyle = if (isFlagship) flagshipBackground else turntableBackground
    var transportLayout by rememberEnumPreference(FlagshipTransportLayoutKey, FlagshipTransportLayout.THREE)
    // the colours the flagship's backdrop and cover fade drift between
    val ambient = rememberAmbientColors()
    // what sits under the play buttons: the card deck or the volume bar
    val (barStyle, onBarStyle) = rememberEnumPreference(FlagshipBottomBarStyleKey, PlayerBottomBarStyle.STACK)
    val cardLook = FlagshipCardLook
    StudioCameraEffect(studio, studioCapture, studioPieces, barStyle)
    // while the bar is edited both its styles are built, each lifted off the player for the editor
    val barLifted by remember { derivedStateOf { studioPieces.liftedPart == LiftedPart.BAR } }
    val showDeck = showPlayerBottomCard && barStyle == PlayerBottomBarStyle.STACK
    val showVolumeBar = barStyle == PlayerBottomBarStyle.VOLUME
    // the flagship's volume bar has no card to grow a page from, so the page grows out of the pill's lyrics or queue half
    val pillMorph = showVolumeBar
    val pageLook = if (pillMorph) FlagshipPillLook else cardLook
    // a style stored by the ones these replaced lands on its successor
    val (storedPlayerStyle, onStoredPlayerStyle) = rememberPreference(com.mochyy.mochymusic.constants.PlayerStyleKey, "")
    LaunchedEffect(storedPlayerStyle) {
        com.mochyy.mochymusic.constants.PlayerStyle.fromStored(storedPlayerStyle)?.let { onStoredPlayerStyle(it.name) }
    }

    // plain fields, not state: they are written every frame of the slide but only read when a swipe starts
    val rects = remember { PlayerRects() }

    val studioEngaged by remember { derivedStateOf { studio.engaged } }
    LaunchedEffect(studioEngaged) {
        if (studioEngaged) transition.close()
    }
    // the module style is last among the entries, so leaving it out keeps every other style's index; each module style is one more card after them
    val playerStyles = remember(ownStyles, moduleStyles.size) { ownStyles + List(moduleStyles.size) { PlayerStyle.MODULE } }
    val currentPlayerStyleForStudio by androidx.compose.runtime.rememberUpdatedState(playerStyle)
    val currentModuleStyles by androidx.compose.runtime.rememberUpdatedState(moduleStyles)
    // where a style's card is: a module style's is the one picked among them
    val styleIndex: (PlayerStyle) -> Int = { style ->
        if (style == PlayerStyle.MODULE) {
            firstModuleStyle + currentModuleStyles.indexOf(com.mochyy.mochymusic.modules.skin.ActiveSkin.style).coerceAtLeast(0)
        } else {
            ownStyles.indexOf(style).coerceAtLeast(0)
        }
    }
    val openStudio: () -> Unit = remember(studio) {
        {
            showActionMenu = false
            showExpandMenu = false
            studio.open(styleIndex(currentPlayerStyleForStudio))
        }
    }
    // a module player without an editor page of its own edits through its customise sheet, over the player
    var moduleCustomiseOpen by remember { mutableStateOf(false) }
    // the flagship's editor on a module player: its parts as tiles, a panel for the open one
    val appContext = androidx.compose.ui.platform.LocalContext.current.applicationContext
    val moduleRegistry = remember(appContext) {
        dagger.hilt.android.EntryPointAccessors.fromApplication(appContext, com.mochyy.mochymusic.di.ModulesEntryPoint::class.java).moduleRegistry()
    }
    val moduleEditor = remember(studio, moduleRegistry) {
        com.mochyy.mochymusic.ui.player.styles.ModuleEditorState(
            progress = { studio.edit.value },
            active = { studio.editing && currentPlayerStyleForStudio == PlayerStyle.MODULE },
            rangeOf = { module, key -> moduleRegistry.entries.value.firstOrNull { it.id == module }?.ranges?.get(key) },
            commit = moduleRegistry::setField,
        )
    }
    // a hold opens it with a buzz rising from soft to strong, the selector arriving on the peak
    val studioContext = androidx.compose.ui.platform.LocalContext.current
    val studioScope = androidx.compose.runtime.rememberCoroutineScope()
    val holdToStudio: () -> Unit = remember(openStudio, studioContext, studioScope) {
        var pending: kotlinx.coroutines.Job? = null
        {
            if (!studio.engaged && pending?.isActive != true) {
                studioContext.playHoldRamp()
                pending = studioScope.launch {
                    kotlinx.coroutines.delay(com.mochyy.mochymusic.ui.player.studio.HoldRampMs)
                    openStudio()
                }
            }
        }
    }
    // "Customize player" in settings: the player opens, then shrinks into the selector
    val studioRequest by playerConnection.studioRequests.collectAsState()
    val handledStudioRequest = remember { androidx.compose.runtime.mutableLongStateOf(playerConnection.studioRequests.value) }
    LaunchedEffect(studioRequest) {
        if (studioRequest == handledStudioRequest.longValue) return@LaunchedEffect
        handledStudioRequest.longValue = studioRequest
        state.expandSoft()
        androidx.compose.runtime.snapshotFlow { state.isExpanded }.first { it }
        kotlinx.coroutines.delay(180)
        openStudio()
    }
    // the equalizer page, from the options sheet or a round button: the player steps down so it's in view
    val openEqualizer: () -> Unit = {
        showActionMenu = false
        showExpandMenu = false
        navController.navigate("equalizer")
        state.collapseSoft()
    }
    // the full video mode, from the options sheet or the chevron while a youtube video plays
    val enterVideoMode: () -> Unit = {
        showActionMenu = false
        showExpandMenu = false
        onPlayerStyleChange(PlayerStyle.VIDEO)
    }
    val exitVideoMode = androidx.compose.runtime.rememberUpdatedState {
        val back = PlayerStyle.entries.firstOrNull { it.name == videoModeReturn && it != PlayerStyle.VIDEO }
            ?: PlayerStyle.fromStored(videoModeReturn)
        onPlayerStyleChange(back ?: PlayerStyle.FLAGSHIP)
    }
    // the song's whole lyrics, opened over an alternate style from its ••• menu
    var styleLyricsOpen by remember { mutableStateOf(false) }
    val awakeState = LocalPlayerAwakeState.current
    val awakeOwner = remember { Any() }
    val currentMetadata by playerConnection.mediaMetadata.collectAsState()
    val isVideoSong = currentMetadata?.id == trackInfo.mediaId && currentMetadata?.isVideoSong == true
    LaunchedEffect(awakeState, state, playerStyle, seeVideo, videoShowing, isVideoSong, showLyrics, styleLyricsOpen, hidePlayerLyrics) {
        snapshotFlow {
            val expanded = state.isExpanded
            val video = expanded && (playerStyle == PlayerStyle.VIDEO || isVideoSong || (seeVideo && videoShowing))
            Triple(expanded && !video, video, expanded && !hidePlayerLyrics && (showLyrics || styleLyricsOpen))
        }.collect { (music, video, lyrics) ->
            awakeState?.setPlayer(awakeOwner, music, video, lyrics)
        }
    }
    androidx.compose.runtime.DisposableEffect(awakeState, awakeOwner) {
        onDispose { awakeState?.release(awakeOwner) }
    }
    // the queue, opened over the poster from its chevron menu
    var styleQueueOpen by remember { mutableStateOf(false) }
    // either page fully up: the style under it stops drawing, and its clocks stop with it
    var styleCovered by remember { mutableStateOf(false) }
    var styleQueueCovered by remember { mutableStateOf(false) }
    val styleCoveredNow = remember { { styleCovered || styleQueueCovered } }
    // the rotate button on the styles' menus, each style remembering its own; never on a tv, which doesn't turn
    val styleCanTurn = playerStyle.turnable && !onTv
    val (styleTurnedSaved, setStyleTurned) = rememberPreference(
        com.mochyy.mochymusic.constants.playerStyleRotatedKey(playerStyle),
        defaultValue = playerStyle.startsSideways,
    )
    val styleTurned = styleCanTurn && styleTurnedSaved
    val styleTurnedNow by androidx.compose.runtime.rememberUpdatedState(styleTurned)
    val setStyleTurnedNow by androidx.compose.runtime.rememberUpdatedState(setStyleTurned)
    val styleTurn = remember {
        com.mochyy.mochymusic.ui.player.styles.StyleTurn(isTurned = { styleTurnedNow }, toggle = { setStyleTurnedNow(!styleTurnedNow) })
    }
    // the window turns once the player is all the way open and stays turned until it's back down to the mini player, like the full video mode
    var playerFullyOpen by remember { mutableStateOf(false) }
    LaunchedEffect(state) {
        snapshotFlow { state.isExpanded to (state.isCollapsed || state.isDismissed) }.collect { (open, closed) ->
            if (open) playerFullyOpen = true else if (closed) playerFullyOpen = false
        }
    }
    // user landscape keeps to the phone's rotation lock; the sensor one ignored it and flipped the player whenever the phone tilted
    com.mochyy.mochymusic.ui.utils.HoldOrientation(
        orientation = android.content.pm.ActivityInfo.SCREEN_ORIENTATION_USER_LANDSCAPE,
        active = styleTurned && playerFullyOpen,
    )

    val styleDevicesLink = com.mochyy.mochymusic.ui.screens.devices.rememberDevicesLink()
    val styleOverlaySheets = com.mochyy.mochymusic.ui.component.LocalZoomOutOverlayState.current
    val styleActions = remember(openStudio) {
        com.mochyy.mochymusic.ui.player.styles.StyleActions(
            onOtherMenu = {
                // the styles that perform the lyrics get the lyrics tools too: provider, translation
                menuFromLyrics = currentPlayerStyleForStudio == PlayerStyle.POSTER ||
                    currentPlayerStyleForStudio == PlayerStyle.LYRICS
                showActionMenu = true
            },
            onEditPlayer = openStudio,
            onLyrics = { styleLyricsOpen = true },
            onExitVideoMode = { exitVideoMode.value() },
            onOpenArtist = { artistId ->
                navController.navigate("artist/$artistId")
                state.collapseSoft()
            },
            onOpenAlbum = { albumId ->
                navController.navigate("album/$albumId")
                state.collapseSoft()
            },
            onOpenRoute = { route ->
                navController.navigate(route)
                state.collapseSoft()
            },
            onClose = { state.collapseSoft() },
            onQueue = { styleQueueOpen = true },
            turn = if (onTv) null else styleTurn,
            onFullVideo = { enterVideoMode() },
            onEqualizer = { openEqualizer() },
            onOpenSheet = { kind ->
                when (kind) {
                    com.mochyy.mochymusic.modules.skin.SheetKind.PlayerMenu -> {
                        menuFromLyrics = false
                        showActionMenu = true
                    }
                    com.mochyy.mochymusic.modules.skin.SheetKind.SleepTimer -> showSleepTimer = true
                    com.mochyy.mochymusic.modules.skin.SheetKind.Output -> showDeviceOutput = true
                    com.mochyy.mochymusic.modules.skin.SheetKind.Speed -> showPlaybackSpeed = true
                    com.mochyy.mochymusic.modules.skin.SheetKind.SongDetails -> showSongDetails = true
                    com.mochyy.mochymusic.modules.skin.SheetKind.StreamInfo -> showStreamInfo = true
                    com.mochyy.mochymusic.modules.skin.SheetKind.Share ->
                        playerConnection?.mediaMetadata?.value?.let { com.mochyy.mochymusic.ui.player.share.song.SongShare.open(it) }
                    com.mochyy.mochymusic.modules.skin.SheetKind.AddToPlaylist -> showAddToPlaylist = true
                    com.mochyy.mochymusic.modules.skin.SheetKind.CreatePlaylist -> showCreatePlaylist = true
                    com.mochyy.mochymusic.modules.skin.SheetKind.LyricsProvider -> showLyricsSource = true
                    com.mochyy.mochymusic.modules.skin.SheetKind.LyricsOffset -> showLyricsOffset = true
                    com.mochyy.mochymusic.modules.skin.SheetKind.LyricsTranslation -> showLyricsTranslation = true
                    com.mochyy.mochymusic.modules.skin.SheetKind.LyricsEditor -> showLyricsEditor = true
                    com.mochyy.mochymusic.modules.skin.SheetKind.Customise -> moduleCustomiseOpen = true
                    com.mochyy.mochymusic.modules.skin.SheetKind.SongEdit -> showSongEdit = true
                    com.mochyy.mochymusic.modules.skin.SheetKind.VideoQuality -> showVideoQuality = true
                    com.mochyy.mochymusic.modules.skin.SheetKind.CanvasQuality -> showCanvasQuality = true
                    com.mochyy.mochymusic.modules.skin.SheetKind.VideoPicker -> showVideoPicker = true
                    com.mochyy.mochymusic.modules.skin.SheetKind.Devices -> styleOverlaySheets.showDeviceIntegration(styleDevicesLink)
                    com.mochyy.mochymusic.modules.skin.SheetKind.EditPlayer -> openStudio()
                    com.mochyy.mochymusic.modules.skin.SheetKind.SongMenu -> {
                        menuFromLyrics = false
                        showActionMenu = true
                    }
                    else -> Unit
                }
            },
        )
    }

    // keyed on where the sheet is headed, not on it sitting at the top, becuase a height change under the player shut the chevron's menu as it opened
    OnSheetHeadingDown(state) {
        studio.reset()

        showActionMenu = false
        menuReveal.floatValue = 0f
        showExpandMenu = false
        likeBurst.clear()
        showSleepTimer = false
        showSongDetails = false
        showStreamInfo = false
    }

    // a page open when the player closes stays open for next time, closing it as the sheet collapsed ran its shrink on top of the sheet's and made closing heavy
    LaunchedEffect(state.isDismissed) {
        if (state.isDismissed) transition.reset()
    }

    // any part of the expanded player on screen, the pages and seek bar clock only run while it is, collapsed they unmount and the seek bar holds still
    val sheetShowing by remember(state) { derivedStateOf { state.progress > 0f } }

    // the record and the lyrics move with no finger on them, which android 15+ otherwise draws at 60hz
    com.mochyy.mochymusic.ui.utils.HighRefreshWhile { sheetShowing && transportState.isPlaying }

    // Settings > Customise > Gesture: a swipe down anywhere on the open player closes it (#121)
    val (swipeDownAnywhere) = rememberPreference(
        com.mochyy.mochymusic.constants.PlayerSwipeDownAnywhereKey,
        defaultValue = false,
    )
    val currentSwipeDownAnywhere by androidx.compose.runtime.rememberUpdatedState(swipeDownAnywhere)

    val isSheetInTransition by remember(state) {
        derivedStateOf { !state.isExpanded && !state.isCollapsed && !state.isDismissed }
    }

    var songInfoSourceRect by remember {
        mutableStateOf<androidx.compose.ui.geometry.Rect?>(null)
    }
    // the side button by the chevron measured on the plain player, the lyrics like flies from here and anything else tucks in behind the chevron
    var sideButtonRect by remember {
        mutableStateOf<androidx.compose.ui.geometry.Rect?>(null)
    }
    var chevronButtonRect by remember {
        mutableStateOf<androidx.compose.ui.geometry.Rect?>(null)
    }
    // kept apart from chevronbuttonrect because both chevrons wrote that one and the expand menu jumped to the stale one
    var lyricsChevronRect by remember {
        mutableStateOf<androidx.compose.ui.geometry.Rect?>(null)
    }
    val statusBarTopInset = WindowInsets.stableStatusBars.asPaddingValues().calculateTopPadding()
    val density = LocalDensity.current

    // the bar at the top of the open player is bright while touched and faint when left alone, the sheet tells it about every touch
    val handleState = rememberPlayerHandleState()

    // distance from the top of the seek bar to the bottom of the screen, so the lyrics lsit ends at the bar and no line draws behind it
    var lyricsBottomInset by remember { mutableStateOf(120.dp) }

    // where the seek bar's top is on screen, held in a plain array because it's only read when a swipe begins
    val seekBarTop = remember { floatArrayOf(Float.NaN) }

    var lyricsImmersive by remember { mutableStateOf(false) }
    // the queue hides the controls the same way when scrolled, each page with its own flag so one never hides the other's controls
    var queueImmersive by remember { mutableStateOf(false) }
    // kept as State so toggling lyrics/queue immersion doesn't recompose the entire player every frame for 420ms
    val controlsHiddenState = animateFloatAsState(
        targetValue = if (
            (lyricsImmersive && showLyrics) || (queueImmersive && showQueue)
        ) 1f else 0f,
        animationSpec = tween(durationMillis = 420, easing = CubicBezierEasing(0.4f, 0f, 0.2f, 1f)),
        label = "lyricsControlsHide",
    )

    // the header morph moves cover and title up into the page header, shared by lyrics and queue and clamped so the open spring's bounce stays with the page
    val lyricsProgress by remember { derivedStateOf { transition.headerProgress.coerceIn(0f, 1f) } }


    // where the chevron is on its flight from the row to the page's column, or null before both ends are measured
    fun flyingChevronCenter(): Offset? {
        val from = chevronButtonRect ?: return null
        val to = lyricsChevronRect ?: return null
        val k = 1f - lyricsProgress
        return Offset(to.center.x + (from.center.x - to.center.x) * k, to.center.y + (from.center.y - to.center.y) * k)
    }

    // a page's own button opens out from behind the chevron as the page's progress goes 0 to 1, below is how far under the chevron's top its place is
    fun androidx.compose.ui.graphics.GraphicsLayerScope.openOutFromChevron(pageProgress: Float, below: Float) {
        val out = pageButtonsOut(pageProgress)
        val from = chevronButtonRect
        val to = lyricsChevronRect
        val k = 1f - lyricsProgress
        val flightX = if (from != null && to != null) (from.center.x - to.center.x) * k else 0f
        val flightY = if (from != null && to != null) (from.center.y - to.center.y) * k else 0f
        translationX = flightX * (1f - out)
        translationY = (flightY - below) * (1f - out)
        val scale = 0.7f + 0.3f * out
        scaleX = scale
        scaleY = scale
        alpha = (out * 4f).coerceIn(0f, 1f)
    }

    // the lyrics page's like is the player's side button flown over when that button is the like, from the queue it opens out from behind the chevron
    fun likeMovesToLyrics(): Boolean =
        menuLayout.side == com.mochyy.mochymusic.ui.player.studio.PlayerMenuAction.LIKE &&
            transition.isCardMorph(PlayerPage.LYRICS)

    // each page's own content, opened from the player it follows the header's progress and switching pages crossfades unnder a header that stays put
    val lyricsPageProgress by remember { derivedStateOf { transition.lyricsProgress.coerceIn(0f, 1f) } }
    val queuePageProgress by remember { derivedStateOf { transition.queueProgress.coerceIn(0f, 1f) } }
    // the Turntable's pages: lyrics or queue, whichever is opening
    val turntablePageProgress by remember { derivedStateOf { maxOf(lyricsPageProgress, queuePageProgress) } }
    // Also while the page is being built, just before it grows (PlayerPageTransition.preparing)
    val lyricsPageMounted by remember {
        derivedStateOf { lyricsPageProgress > 0.001f || transition.preparing == PlayerPage.LYRICS }
    }
    val queuePageMounted by remember {
        derivedStateOf { queuePageProgress > 0.001f || transition.preparing == PlayerPage.QUEUE }
    }

    val lyricsMounted by remember { derivedStateOf { lyricsProgress > 0.001f } }

    // counted from when the page is being built for its open, so it mounts already morphing instead of evry row recomposing on the first frame
    val lyricsMorphing by remember {
        derivedStateOf {
            (lyricsProgress > 0.001f && lyricsProgress < 0.999f) || transition.preparing == PlayerPage.LYRICS
        }
    }
    // also built just before a page closes while the deck is still hidden, and kept affter because with no page open the controls are showing
    val deckMounted by remember {
        derivedStateOf { controlsHiddenState.value < 0.99f || transition.preparingClose || transition.page == PlayerPage.NONE }
    }
    androidx.compose.runtime.SideEffect {
        transition.closeNeedsPreparing = { (showDeck || showVolumeBar) && controlsHiddenState.value >= 0.99f }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val screenWidth = maxWidth
        val screenHeight = maxHeight
        val studioStatusTop = WindowInsets.stableStatusBars.asPaddingValues().calculateTopPadding()
        androidx.compose.runtime.SideEffect {
            studioParts.width = with(density) { screenWidth.toPx() }
            studioParts.height = with(density) { screenHeight.toPx() }
            studioParts.statusTop = with(density) { studioStatusTop.toPx() }
            studioParts.density = density
            studioParts.fullCover = shownCoverStyle == PlayerCoverStyle.EDGE_TO_EDGE
            studioParts.barStyle = barStyle
        }
        val progressProvider = remember(state) { { state.progress.coerceIn(0f, 1f) } }
        val horizontalOffsetProvider = remember(state) { { state.horizontalOffset } }

        // vertical swipes on the expanded player come here before the sheet, up around the controls pulls the card's page, down from the seek bar pushes it back, and only the top strip or flat cover closes the player
        val screenHeightPx = with(density) { screenHeight.toPx() }
        val currentPlayerStyle by androidx.compose.runtime.rememberUpdatedState(playerStyle)
        val currentLandscapeFlagship by androidx.compose.runtime.rememberUpdatedState(landscapeFlagship)
        val currentCardShown by androidx.compose.runtime.rememberUpdatedState(showDeck)
        val currentCoverStyle by androidx.compose.runtime.rememberUpdatedState(shownCoverStyle)
        val closeStripBottom = with(density) { (statusBarTopInset + PlayerCloseStrip).toPx() }
        val currentCloseStripBottom by androidx.compose.runtime.rememberUpdatedState(closeStripBottom)
        val swipe = remember(transition, deck, morph, screenHeightPx, density, hidePlayerLyrics) {
            val commitPx = with(density) { PageSwipeCommit.toPx() }
            val flingPx = with(density) { PageSwipeFling.toPx() }
            object : ExpandedSwipe {
                // summed per gesture because one move is too small to tell a vertical swipe from a horizontal one
                private var sumStart = Offset.Unspecified
                private var sum = Offset.Zero
                private var mode = PlayerSwipe.NONE
                private var travelled = 0f

                private fun distance() = (morph.cardRect?.top ?: (screenHeightPx * 0.85f)).coerceAtLeast(1f)

                /** The alternate styles and the editor draw and handle their own screen. */
                private fun owned() = currentPlayerStyle.flagshipFamily && !currentLandscapeFlagship && !studio.engaged

                /** [start] (root) is on or below the seek bar, with the controls actually showing. */
                private fun inControlStrip(start: Offset): Boolean {
                    val top = seekBarTop[0]
                    return !top.isNaN() && controlsHiddenState.value < 0.5f && start.y >= top
                }

                // true when the start is around the controls, from the title row down to the card, never on the cover itself
                private fun aroundControls(start: Offset): Boolean {
                    if (controlsHiddenState.value >= 0.5f) return false
                    val controlsTop = rects.controls?.top ?: return false
                    val coverBottom = if (currentCoverStyle == PlayerCoverStyle.EDGE_TO_EDGE) null else rects.cover?.bottom
                    return start.y >= minOf(controlsTop, coverBottom ?: controlsTop)
                }

                override fun onStart(start: Offset, drag: Offset): Boolean {
                    if (!owned()) return false
                    if (start != sumStart) {
                        sumStart = start
                        sum = Offset.Zero
                    }
                    sum += drag
                    if (abs(sum.y) <= abs(sum.x)) return false

                    val up = sum.y < 0f
                    mode = when {
                        transition.page == PlayerPage.NONE ->
                            if (
                                up && aroundControls(start) &&
                                transition.beginDrag(if (currentCardShown && !(hidePlayerLyrics && deck.focusedPage == PlayerPage.LYRICS)) deck.focusedPage else if (hidePlayerLyrics) PlayerPage.QUEUE else PlayerPage.LYRICS)
                            ) {
                                PlayerSwipe.PULL
                            } else {
                                PlayerSwipe.NONE
                            }
                        inControlStrip(start) -> when {
                            up -> PlayerSwipe.OPEN_OTHER
                            transition.beginCloseDrag() -> PlayerSwipe.PUSH
                            else -> PlayerSwipe.BACK
                        }
                        else -> PlayerSwipe.NONE
                    }
                    if (mode == PlayerSwipe.NONE) return false
                    // What was summed before this move; the move itself arrives through onDrag.
                    travelled = sum.y - drag.y
                    return true
                }

                override fun onDrag(dy: Float) {
                    when (mode) {
                        PlayerSwipe.PULL, PlayerSwipe.PUSH -> transition.dragBy(-dy / distance())
                        else -> travelled += dy
                    }
                }

                override fun onEnd(velocityY: Float) {
                    val finished = mode
                    mode = PlayerSwipe.NONE
                    sumStart = Offset.Unspecified
                    sum = Offset.Zero
                    when (finished) {
                        PlayerSwipe.PULL, PlayerSwipe.PUSH -> {
                            if (velocityY != 0f) pageHaptic()
                            transition.release(-velocityY / distance())
                        }
                        // 0 is a cancelled gesture: nothing to commit.
                        PlayerSwipe.OPEN_OTHER ->
                            if (velocityY != 0f && (travelled < -commitPx || velocityY < -flingPx)) {
                                pageHaptic()
                                transition.open(
                                    if (transition.page == PlayerPage.LYRICS || hidePlayerLyrics) PlayerPage.QUEUE else PlayerPage.LYRICS
                                )
                            }
                        PlayerSwipe.BACK ->
                            if (velocityY != 0f && (travelled > commitPx || velocityY > flingPx)) { pageHaptic(); transition.back() }
                        PlayerSwipe.NONE -> Unit
                    }
                }

                override fun canCollapseFrom(start: Offset): Boolean {
                    if (!owned()) return true
                    val pageOpen = transition.page != PlayerPage.NONE
                    // down to the cover's top when there's room above it, with a page open the cover is the header thumbnail inside the strip anyway
                    val coverTop = if (pageOpen) null else rects.cover?.top
                    val stripBottom = maxOf(currentCloseStripBottom, coverTop ?: 0f)
                    if (start.y < stripBottom) return true
                    if (pageOpen) return false
                    // chosen in settings gesture, the whole player closes like before the top only close, swipes up still open the card's page
                    if (currentSwipeDownAnywhere) return true
                    // the squared cover is a card you can pull down too, sideways on it still swipes songs
                    if (currentCoverStyle == PlayerCoverStyle.SQUARED) return rects.cover?.contains(start) == true
                    if (currentCoverStyle != PlayerCoverStyle.EDGE_TO_EDGE) return false
                    // the edge-to-edge cover is the player's top: all of it, down to the title
                    val controlsTop = rects.controls?.top ?: return false
                    return start.y < controlsTop
                }
            }
        }

        // a sideways swipe on the mini player slides the row of songs with it, the same as a swipe on the open player's cover
        val songCarousel = LocalSongCarousel.current
        val miniSwipe = remember(songCarousel, density) {
            val flingPx = with(density) { MiniSwipeFling.toPx() }
            songCarousel?.let { row ->
                object : com.mochyy.mochymusic.ui.component.CollapsedSwipe {
                    private var hasPrevious = false
                    private var hasNext = false

                    override fun onStart() {
                        hasPrevious = playerConnection.player.hasPreviousMediaItem()
                        hasNext = playerConnection.player.hasNextMediaItem()
                        row.startDrag()
                    }

                    override fun onDrag(travelledPx: Float, widthPx: Float) =
                        row.dragTo(travelledPx, widthPx, hasPrevious, hasNext)

                    override fun onEnd(travelledPx: Float, velocityPx: Float, widthPx: Float, cancelled: Boolean) {
                        if (cancelled) row.cancelDrag()
                        else row.release(travelledPx, velocityPx, widthPx, flingPx, playerConnection.player)
                    }
                }
            }
        }

        // what the round buttons do, the side button by the chevron and the chevron's menu, each set to one of these in the editor
        val menuExtras = com.mochyy.mochymusic.ui.player.studio.rememberPlayerMenuExtras(
            playerConnection = playerConnection,
            openLyrics = { if (!hidePlayerLyrics && transition.page != PlayerPage.LYRICS) { pageHaptic(); transition.open(PlayerPage.LYRICS) } },
        )
        fun menuActionActive(action: com.mochyy.mochymusic.ui.player.studio.PlayerMenuAction): Boolean = when (action) {
            com.mochyy.mochymusic.ui.player.studio.PlayerMenuAction.LIKE -> trackInfo.liked
            com.mochyy.mochymusic.ui.player.studio.PlayerMenuAction.SLEEP_TIMER -> playerConnection.service.sleepTimer.isActive
            com.mochyy.mochymusic.ui.player.studio.PlayerMenuAction.SEE_VIDEO -> seeVideo
            com.mochyy.mochymusic.ui.player.studio.PlayerMenuAction.REPEAT -> transportState.repeatMode != Player.REPEAT_MODE_OFF
            com.mochyy.mochymusic.ui.player.studio.PlayerMenuAction.SHUFFLE -> transportState.shuffleModeEnabled
            com.mochyy.mochymusic.ui.player.studio.PlayerMenuAction.ROTATE -> styleTurned
            else -> menuExtras.isActive(action)
        }
        val onMenuAction: (com.mochyy.mochymusic.ui.player.studio.PlayerMenuAction) -> Unit = { action ->
            when (action) {
                com.mochyy.mochymusic.ui.player.studio.PlayerMenuAction.LIKE ->
                    likeBurst.likeFromButton(LikeSlot.PLAYER, trackInfo.liked, playerConnection::toggleLike)
                com.mochyy.mochymusic.ui.player.studio.PlayerMenuAction.OTHER_MENU -> {
                    // The lyrics tools are in this menu now (no button in the lyrics header).
                    menuFromLyrics = showLyrics
                    showActionMenu = true
                }
                com.mochyy.mochymusic.ui.player.studio.PlayerMenuAction.SLEEP_TIMER -> showSleepTimer = true
                com.mochyy.mochymusic.ui.player.studio.PlayerMenuAction.SEE_VIDEO -> {
                    val next = !seeVideo
                    seeVideo = next
                    if (remoteControl.target.value != null) remoteControl.setVideo(next)
                }
                com.mochyy.mochymusic.ui.player.studio.PlayerMenuAction.REPEAT -> playerConnection.toggleRepeat()
                com.mochyy.mochymusic.ui.player.studio.PlayerMenuAction.SHUFFLE -> playerConnection.toggleShuffle()
                com.mochyy.mochymusic.ui.player.studio.PlayerMenuAction.LYRICS -> if (!hidePlayerLyrics) { pageHaptic(); transition.open(PlayerPage.LYRICS) }
                com.mochyy.mochymusic.ui.player.studio.PlayerMenuAction.QUEUE -> { pageHaptic(); transition.open(PlayerPage.QUEUE) }
                com.mochyy.mochymusic.ui.player.studio.PlayerMenuAction.SPEED -> showPlaybackSpeed = true
                com.mochyy.mochymusic.ui.player.studio.PlayerMenuAction.EQUALIZER -> openEqualizer()
                com.mochyy.mochymusic.ui.player.studio.PlayerMenuAction.OUTPUT -> showDeviceOutput = true
                com.mochyy.mochymusic.ui.player.studio.PlayerMenuAction.FULL_VIDEO -> enterVideoMode()
                com.mochyy.mochymusic.ui.player.studio.PlayerMenuAction.ROTATE -> styleTurn.toggle()
                else -> menuExtras.run(action)
            }
        }

        Spacer(
            modifier = Modifier
                .fillMaxSize()
                // behind the player while it's shrunk into a card or a box, skipping draw when idle
                .drawBehind {
                    val alpha = if (studio.engaged) 1f else menuReveal.floatValue
                    if (alpha > 0.001f) drawRect(Color.Black, alpha = alpha)
                }
        )

        BottomSheet(
            state = state,

            modifier = modifier
                .graphicsLayer {

                    val r = menuReveal.floatValue
                    if (r > 0.001f) {
                        val scale = 1f - 0.08f * r
                        scaleX = scale
                        scaleY = scale
                        menuRevealShape.radius = 28.dp * r
                        shape = menuRevealShape
                        clip = true
                    }
                }
                .then(Modifier.studioSheetLayer(studio))
                .then(Modifier.studioCaptureSource(studioCapture)),
            // holding anywhere on the open flagship opens the studio, only attached while open or its full screen handler took every touch meant for the app under the mini player
            expandedModifier = Modifier.holdAnywhere(
                enabled = {
                    state.isExpanded && currentPlayerStyle.flagshipFamily && !studio.engaged &&
                        transition.page == PlayerPage.NONE && !showExpandMenu && !showActionMenu
                },
                onHold = holdToStudio,
            ),

            isExpandable = !studioEngaged,
            onUserExpand = expandHaptic,
            onUserCollapse = collapseHaptic,
            isPillTransition = true,
            expandedSwipe = swipe,
            collapsedSwipe = miniSwipe,
            // the full video mode closes, opens its pane and scrolls by itself; the sheet read its swipes upright and fought its lists for them
            dragsWhenOpen = { currentPlayerStyle != PlayerStyle.VIDEO },
            onTouchActivity = handleState::onTouchActivity,
            pureBlack = pureBlack,
            sharedContent = {
                MorphingCover(
                    progressProvider = progressProvider,
                    horizontalOffsetProvider = horizontalOffsetProvider,
                    trackInfo = trackInfo,
                    isPlaying = transportState.isPlaying,
                    playbackState = transportState.playbackState,
                    maxWidth = screenWidth,
                    maxHeight = screenHeight,
                    collapsedBound = state.collapsedBound,
                    pureBlack = pureBlack,
                    glassState = morphingGlassState,
                    lyricsProgressProvider = { lyricsProgress },
                    forceVideoBackground = seeVideo,
                    modifier = Modifier.fillMaxSize(),
                    coverStyle = shownCoverStyle,
                    backgroundStyle = backgroundStyle,
                    editMode = studioEngaged,
                    // the editor's top bar frosts what's under it, so the glass keeps capturing there
                    glassActiveInEdit = { studio.stage >= StudioStage.EDIT && studio.selector.value < 0.01f },
                    // another style draws the open player itself: none of the flagship runs behind it
                    alternateStyle = !playerStyle.flagshipFamily || landscapeFlagship,
                    miniVideo = playerStyle == PlayerStyle.VIDEO,
                    coverOffsetProvider = layoutTweaks::controlsOffset,
                    onLongPressCover = holdToStudio,
                    studioArtModifier = if (playerStyle.flagshipFamily) {
                        Modifier
                            .then(Modifier.studioAnchor(studioAnchors) { it.cover })
                            .then(Modifier.studioCoverLayer(studioParts))
                    } else Modifier,
                    onDoubleTapCover = { position ->
                        if (!studioEngaged) {
                            likeBurst.likeFromDoubleTap(position, trackInfo.liked, playerConnection::toggleLike)
                        }
                    },
                    // tapping the art opens the song details like the title does, not on the turntable since its record has its own taps
                    onTapCover = if (playerStyle.flagshipFamily && !isTurntable && !landscapeFlagship) {
                        { if (!studioEngaged) showSongDetails = true }
                    } else null,
                    onArtBoundsChanged = { rects.cover = it },
                    onVideoShowingChange = { videoShowing = it },
                    ambient = if (isFlagship || backgroundStyle == PlayerBackgroundStyle.AMBIENT) ambient else null,
                    frostedCover = isFlagship,
                )
            },
            onDismiss = {
                dismissHaptic()
                playerConnection.service.dismissPlayerQueue()
            },
            collapsedContent = {},
        ) {

            // alternate styles replace the player outright, so none of the default blur, morphing cover or controls runs while one is active
            if (!playerStyle.flagshipFamily) {
                // alternate styles draw full screen and swallowed the player's gestures, so every style gets them here, but only on the open player and through the open spring's last stretch
                val styleOpen by remember(state) {
                    derivedStateOf { state.isExpanded || (state.isExpandedOrExpanding && state.progress > 0.9f) }
                }
                // what the style's own gestures ask when a touch lands, so a close beginning recomposes none of it
                val styleInteractive = remember(state) { { styleOpen } }
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        // not placed while the sheet is a pill, it's invisible there and sat over the mini player taking taps meant for play and skip
                        .layout { measurable, constraints ->
                            val placeable = measurable.measure(constraints)
                            layout(placeable.width, placeable.height) {
                                if (state.progress > StyleHiddenBelow) placeable.place(0, 0)
                            }
                        }
                        // the full video mode is turned sideways with its own pull to close, so a sideways swipe on it mustn't close the player and the bedside closes itself
                        .pointerInput(styleOpen, playerStyle) {
                            if (!styleOpen || playerStyle == PlayerStyle.VIDEO || playerStyle.isBedside) return@pointerInput
                            val closePx = 8.dp.toPx()
                            var pulled = 0f
                            var closing = false
                            detectVerticalDragGestures(
                                onDragStart = {
                                    pulled = 0f
                                    closing = false
                                },
                                onVerticalDrag = { _, amount ->
                                    // a swipe down anywhere on a style closes the player like the flagship, summed because a fast screen splits a steady swipe into moves too small to pass the bar
                                    pulled += amount
                                    if (!closing && (amount > 6f || pulled > closePx)) {
                                        closing = true
                                        state.collapseSoft()
                                    }
                                },
                            )
                        }
                        .pointerInput(styleOpen) {
                            if (!styleOpen) return@pointerInput
                            detectTapGestures(
                                onLongPress = { holdToStudio() },
                            )
                        },
                ) {
                    androidx.compose.runtime.CompositionLocalProvider(
                        com.mochyy.mochymusic.ui.player.styles.LocalStyleInteractive provides styleInteractive,
                        com.mochyy.mochymusic.ui.player.styles.LocalStyleCovered provides styleCoveredNow,
                        com.mochyy.mochymusic.ui.player.styles.LocalModuleEditor provides moduleEditor,
                    ) {
                        com.mochyy.mochymusic.ui.player.styles.AlternatePlayerStyle(
                            style = playerStyle,
                            actions = styleActions,
                            // under a lyrics page that fills the screen it needn't be drawn
                            modifier = Modifier
                                .fillMaxSize()
                                .graphicsLayer { alpha = if (styleCovered || styleQueueCovered) 0f else 1f },
                        )
                    }
                }
                // closed with the player, so it isn't still up the next time it opens
                LaunchedEffect(styleOpen) {
                    if (!styleOpen) {
                        styleLyricsOpen = false
                        styleQueueOpen = false
                    }
                }
                // a module player can bring its own lyrics and queue pages; every other style gets mochy's
                com.mochyy.mochymusic.ui.player.styles.StyleOrModuleLyricsPage(
                    open = styleLyricsOpen && styleOpen,
                    onClose = { styleLyricsOpen = false },
                    screenHeight = screenHeight,
                    playerStyle = playerStyle,
                    actions = styleActions,
                    onCoveredChange = { styleCovered = it },
                    onSwitchSource = { showLyricsSource = true },
                )
                com.mochyy.mochymusic.ui.player.styles.StyleOrModuleQueuePage(
                    open = styleQueueOpen && styleOpen,
                    onClose = { styleQueueOpen = false },
                    playerStyle = playerStyle,
                    actions = styleActions,
                    onCoveredChange = { styleQueueCovered = it },
                )
                com.mochyy.mochymusic.ui.player.styles.ModuleSheetHost(styleActions, playerOpen = styleInteractive)
                // the ipod, the full video mode and the bedside each have their own close, a bar over them would just be in the way; a module player can take it away too
                if (!onTv && playerStyle != PlayerStyle.IPOD && playerStyle != PlayerStyle.VIDEO && !playerStyle.isBedside &&
                    !com.mochyy.mochymusic.ui.player.styles.moduleHidesHandle(playerStyle)
                ) PlayerHandle(
                    state = handleState,
                    sheet = state,
                    statusBarTop = statusBarTopInset,
                    enabled = { !studio.engaged },
                    modifier = Modifier.align(Alignment.TopCenter),
                )
                return@BottomSheet
            }

            if (landscapeFlagship) {
                val landscapeOpen by remember(state) {
                    derivedStateOf { state.isExpanded || (state.isExpandedOrExpanding && state.progress > 0.9f) }
                }
                val landscapeInteractive = remember(state) { { landscapeOpen } }
                // root reference for the player studio so edit tiles and camera moves work in landscape too
                Spacer(
                    modifier = Modifier
                        .matchParentSize()
                        .onGloballyPositioned { studioAnchors.root = it },
                )
                FlagshipLandscape(
                    pages = transition,
                    turntable = isTurntable,
                    coverStyle = shownCoverStyle,
                    backgroundStyle = backgroundStyle,
                    ambient = if (isFlagship || backgroundStyle == PlayerBackgroundStyle.AMBIENT) ambient else null,
                    pureBlack = pureBlack,
                    editMode = studioEngaged,
                    sheetShowing = sheetShowing,
                    interactive = remember(state) { { landscapeOpen && !studio.engaged } },
                    expanded = remember(state) { { state.isExpanded } },
                    likeBurst = likeBurst,
                    onChevron = { showExpandMenu = !showExpandMenu },
                    onChevronPlaced = { chevronButtonRect = it },
                    onSongInfo = { if (!studioEngaged) showSongDetails = true },
                    onSwitchLyricsSource = { showLyricsSource = true },
                    onDoubleTapCover = { position ->
                        if (!studioEngaged) {
                            likeBurst.likeFromDoubleTap(position, trackInfo.liked, playerConnection::toggleLike)
                        }
                    },
                    studioParts = if (playerStyle.hasFullEditor) studioParts else null,
                    studioAnchors = if (playerStyle.hasFullEditor) studioAnchors else null,
                    studioPieces = if (playerStyle.hasFullEditor) studioPieces else null,
                    transport = { transportModifier ->
                        if (isFlagship) {
                            FlagshipTransportRow(
                                layout = transportLayout,
                                queueOpen = showQueue,
                                onQueue = { pageHaptic(); if (showQueue) transition.close() else transition.open(PlayerPage.QUEUE) },
                                modifier = transportModifier,
                            )
                        } else {
                            PlayerTransportRow(modifier = transportModifier, flagshipGlyph = isTurntable)
                        }
                    },
                    compactTransport = { transportModifier ->
                        if (isFlagship) {
                            FlagshipTransportRow(
                                layout = transportLayout,
                                queueOpen = showQueue,
                                onQueue = { pageHaptic(); if (showQueue) transition.close() else transition.open(PlayerPage.QUEUE) },
                                compact = true,
                                modifier = transportModifier,
                            )
                        } else {
                            PlayerTransportRow(modifier = transportModifier, flagshipGlyph = isTurntable)
                        }
                    },
                    bottomFlush = showDeck,
                    bottom = { barModifier ->
                        when {
                            showVolumeBar -> FlagshipBottomBar(
                                progressProvider = progressProvider,
                                isActive = ::menuActionActive,
                                onAction = onMenuAction,
                                pages = transition,
                                modifier = barModifier
                                    .studioAnchor(studioAnchors) { it.volumeBar }
                                    .studioBarLayer(studioParts) { it.volumeBar }
                                    .studioPiece(studioPieces, com.mochyy.mochymusic.ui.player.studio.StudioPieces.VOLUME_BAR),
                            )
                            showDeck -> PlayerBottomCardStack(
                                hideLyrics = hidePlayerLyrics,
                                glassState = morphingGlassState,
                                progressProvider = progressProvider,
                                deck = deck,
                                transition = transition,
                                morph = morph,
                                onOpen = { pageHaptic(); transition.open(it) },
                                onLongPress = holdToStudio,
                                look = cardLook,
                                modifier = barModifier
                                    .padding(horizontal = 18.dp)
                                    .studioAnchor(studioAnchors) { it.card }
                                    .studioBarLayer(studioParts) { it.card }
                                    .studioPiece(studioPieces, com.mochyy.mochymusic.ui.player.studio.StudioPieces.CARD_STACK),
                            )
                        }
                    },
                    modifier = Modifier
                        .fillMaxSize()
                        // not placed while the sheet is a pill, where it would take the mini player's taps
                        .layout { measurable, constraints ->
                            val placeable = measurable.measure(constraints)
                            layout(placeable.width, placeable.height) {
                                if (state.progress > StyleHiddenBelow) placeable.place(0, 0)
                            }
                        },
                )
                if (playerStyle.hasFullEditor) EditTiles(studioParts)
                com.mochyy.mochymusic.ui.player.styles.ModuleSheetHost(styleActions, playerOpen = landscapeInteractive)
                // a tv closes its player with the back button, it has no handle to drag
                if (!onTv) PlayerHandle(
                    state = handleState,
                    sheet = state,
                    statusBarTop = 0.dp,
                    enabled = { !studio.engaged },
                    modifier = Modifier.align(Alignment.TopCenter),
                )
                return@BottomSheet
            }

            // what the studio measures the flagship's parts against, the sheet itself, so it shrinking into a selector card doesn't move them
            Spacer(
                modifier = Modifier
                    .matchParentSize()
                    .onGloballyPositioned { studioAnchors.root = it },
            )

            // the flagship's cover fades into its own blurred copy, with only a light shade for the text; the Turntable's record isn't a cover to soften
            if (isFlagship && shownCoverStyle == PlayerCoverStyle.EDGE_TO_EDGE) {
                CoverFrost(
                    glassState = morphingGlassState,
                    progressProvider = progressProvider,
                    maxHeight = screenHeight,
                    fadeProvider = { 1f - lyricsProgress },
                    offsetProvider = layoutTweaks::controlsOffset,
                )
                ControlsShade(
                    progressProvider = progressProvider,
                    maxHeight = screenHeight,
                    fadeProvider = { 1f - lyricsProgress },
                    offsetProvider = layoutTweaks::controlsOffset,
                    glareProvider = ambient::glare,
                )
            }

            // the card growing into the page, under it, its glass widens to full screen while the player behind dims, only there while a page grows or shrinks
            if (pillMorph) FlagshipPillMorphSurface(transition = transition, morph = morph)
            else ExpandingCardSurface(transition = transition, morph = morph, look = cardLook)

            // unmounted while the player is collapsed because the lines keep per frame clocks that would tick behind home, and each page's flags are read in a scope of their own so a flip doesn't rebuild the player mid open
            com.mochyy.mochymusic.ui.utils.OwnScope {
            if (lyricsPageMounted && sheetShowing && !hidePlayerLyrics) {
                LyricsScreen(
                    onClose = { pageHaptic(); transition.close() },
                    screenHeight = screenHeight,

                    contentBottomInset = lyricsBottomInset,
                    onImmersiveChange = { lyricsImmersive = it },
                    isSheetDragging = isSheetInTransition,
                    isMorphing = lyricsMorphing,
                    enterProgressProvider = { transition.cardMorphProgress(PlayerPage.LYRICS) },
                    morph = morph,
                    onSwitchSource = { showLyricsSource = true },
                    onCoverBackdrop = backgroundStyle.takesSoftLight,
                    modifier = Modifier
                        .fillMaxSize()
                        .pageTransitionLayer(PlayerPage.LYRICS, transition, morph, pageLook, modulateAlpha = true) { lyricsPageProgress },
                )
            }
            }

            com.mochyy.mochymusic.ui.utils.OwnScope {
            if (queuePageMounted && sheetShowing) {
                QueueScreen(
                    onClose = { pageHaptic(); transition.close() },
                    // fades into the seek bar like the lyrics, rows run under the chevron, shuffle and autoplay column which reaches this far above the bar
                    contentBottomInset = lyricsBottomInset,
                    controlsClearance = QueueButtonColumnHeight + 12.dp - SeekBarLift,
                    likeBurst = likeBurst,
                    onImmersiveChange = { queueImmersive = it },
                    enterProgressProvider = { transition.cardMorphProgress(PlayerPage.QUEUE) },
                    morph = morph,
                    modifier = Modifier
                        .fillMaxSize()
                        .pageTransitionLayer(PlayerPage.QUEUE, transition, morph, pageLook) { queuePageProgress },
                )
            }
            }

            // the title flying between the player and the page header, drawn over the seam blur and the growing card so it never slides under them and pops back in
            MorphingSongInfo(
                trackInfo = trackInfo,
                lyricsProgressProvider = { lyricsProgress },
                sourceRectProvider = { songInfoSourceRect },
                sheetProgressProvider = progressProvider,

                targetY = statusBarTopInset + 38.dp,
                screenWidth = screenWidth,
                // the Turntable's title is set differently, so its header title fades in over it
                handOff = !isTurntable,
                // the queue page's heart sits at the header's end; the title fades out before it
                endRoom = { queuePageProgress },
            )
            // above the title after a like and moving with it into the header, the crossmix flag is read here so a flip recomposes the label, not the player
            com.mochyy.mochymusic.ui.utils.OwnScope {
            val upgrading by playerConnection.service.qualityUpgrade.collectAsState()
            LikedLabel(
                likeCount = likeBurst.likeCount,
                mixing = playerConnection.isCrossmixing.collectAsState().value,
                upgradeNote = upgrading?.takeIf { it.mediaId == trackInfo.mediaId }?.let {
                    stringResource(R.string.aq_upgrading, it.fromCodec, it.toCodec, it.providerName)
                },
                sourceRectProvider = { songInfoSourceRect },
                headerTitleX = LyricsHeaderArtX + LyricsHeaderArtSize + 18.dp,
                headerTitleY = statusBarTopInset + 38.dp,
                lyricsProgressProvider = { lyricsProgress },
                sheetProgressProvider = progressProvider,
            )
            }

            com.mochyy.mochymusic.ui.utils.OwnScope {
            if ((showDeck || (barLifted && showPlayerBottomCard)) && deckMounted) {
                PlayerBottomCardStack(
                    hideLyrics = hidePlayerLyrics,
                    glassState = morphingGlassState,
                    progressProvider = progressProvider,
                    deck = deck,
                    transition = transition,
                    morph = morph,
                    onOpen = { pageHaptic(); transition.open(it) },
                    onLongPress = holdToStudio,
                    // in the bar's editor the card comes up whole, its body closed off at the bottom
                    closedProvider = { if (studioPieces.liftedPart == LiftedPart.BAR) studio.bar.value else 0f },
                    growthProvider = layoutTweaks::cardGrowth,
                    look = cardLook,

                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .widthIn(max = 600.dp)
                        .padding(horizontal = 26.dp)
                        .then(Modifier.studioAnchor(studioAnchors) { it.card })
                        .then(Modifier.studioBarLayer(studioParts) { it.card })
                        .then(Modifier.studioPiece(studioPieces, StudioPieces.CARD_STACK))

                        .graphicsLayer {
                            val hidden = controlsHiddenState.value
                            alpha = 1f - hidden
                            translationY = hidden * size.height * 0.75f
                            letTouchesThroughWhenHidden()
                        }
                )
            }
            }

            com.mochyy.mochymusic.ui.utils.OwnScope {
            if ((showVolumeBar || barLifted) && deckMounted) {
                val volumeBarModifier = Modifier
                    .align(Alignment.BottomCenter)
                    .widthIn(max = 600.dp)
                    .padding(bottom = flagshipBarFootprint() - FlagshipBarHeight)
                    .padding(horizontal = 26.dp)
                    .studioAnchor(studioAnchors) { it.volumeBar }
                    .studioBarLayer(studioParts) { it.volumeBar }
                    .studioPiece(studioPieces, StudioPieces.VOLUME_BAR)
                    .graphicsLayer {
                        val hidden = controlsHiddenState.value
                        alpha = 1f - hidden
                        translationY = hidden * size.height * 0.75f
                        letTouchesThroughWhenHidden()
                    }
                FlagshipBottomBar(
                    progressProvider = progressProvider,
                    isActive = ::menuActionActive,
                    onAction = onMenuAction,
                    // the page grows out of the button that was tapped, not out of a card that isn't there
                    onPageFrom = { morph.cardRect = it },
                    pages = transition,
                    modifier = volumeBarModifier,
                )
            }
            }

            // the transport row sits centred betwen the seek bar and the card, measured against where the bar is drawn and reading the nav bar only when there's no card, or it recomposed the whole player through the bar's hide animation
            val belowControls = when {
                showVolumeBar -> flagshipBarFootprint()
                showPlayerBottomCard -> PlayerDeckHeight
                else -> WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + 8.dp
            }
            val transportGap = (screenHeight * 0.19f - 37.dp - belowControls + TransportGapAboveRow + controlsDrawShift) / 2f
            // What's left of the gap above once the bar's own lift and the draw shift are counted.
            val transportSpacer = (transportGap - SeekBarLift - controlsDrawShift).coerceAtLeast(0.dp)
            // the buttons sit halfway between the seek bar and the bottom part: once the spacer above runs out they'd sit low, so they're lifted by half the difference
            val gapAboveButtons = transportSpacer + SeekBarLift + controlsDrawShift
            val gapBelowButtons = transportGap.coerceAtLeast(0.dp)
            val buttonsLift = (gapAboveButtons - gapBelowButtons) / 2f
            // how far the editor's hold may move the controls, and pull the card taller
            androidx.compose.runtime.SideEffect {
                layoutTweaks.setLimits(
                    roomAboveBar = (gapAboveButtons + gapBelowButtons) / 2f,
                    screenHeightPx = with(density) { screenHeight.toPx() },
                    density = density,
                    controlsMovable = !isTurntable,
                    cardGrowable = showDeck && !isTurntable,
                )
            }
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .widthIn(max = 600.dp)
                    .fillMaxWidth()
                    .padding(bottom = belowControls + transportGap.coerceAtLeast(0.dp))
                    // where the editor's hold put them; only placed, so a drag never recomposes
                    .offset { androidx.compose.ui.unit.IntOffset(0, layoutTweaks.controlsOffset().roundToInt()) }
                    .graphicsLayer {
                        val hidden = controlsHiddenState.value
                        // the turntable shows its own controls, these and the seek bar only come up as the lyrics or queue open
                        alpha = (1f - hidden) * (if (isTurntable) turntablePageProgress else 1f)

                        translationY = hidden * size.height * 0.55f
                        // hidden over the lyrics or behind the turntable's controls they let touches through, a layer that ate every touch used to block the lyrics, record and swipes
                        letTouchesThroughWhenHidden()
                    }

                    .onGloballyPositioned { coords ->
                        if (coords.parentLayoutCoordinates == null) return@onGloballyPositioned

                        val bounds = coords.boundsInRoot()
                        rects.controls = androidx.compose.ui.geometry.Rect(
                            left = bounds.left,
                            top = bounds.top - with(density) { controlsDrawShift.toPx() },
                            right = bounds.right,
                            bottom = bounds.bottom,
                        )
                    }
            ) {
                Column(modifier = Modifier.offset(y = -controlsDrawShift)) {
                    Spacer(modifier = Modifier.height(20.dp))

                    Box(
                        modifier = Modifier
                            .studioAnchor(studioAnchors) { it.songInfo }
                            .studioMiddleLayer(studioParts) { it.songInfo }
                            .graphicsLayer {
                                // its parts leave on their own as a page opens, and once the page is up the row is hidden outright because its title and buttons there were opening sogn details and liking
                                alpha = if (lyricsProgress >= 0.999f) 0f else 1f
                                letTouchesThroughWhenHidden()
                            }
                    ) {
                        SongInfoRow(
                            // only while the sheet is up, during a slide the title's root position moves every frame and the header morph reading it recomposed with it
                            onTitlePositioned = { if (state.isExpanded && !isTurntable) songInfoSourceRect = it },
                            onChevronPositioned = { if (state.isExpanded && !isTurntable && chevronButtonRect != it) chevronButtonRect = it },
                            isExpandMenuOpen = { showExpandMenu },
                            hideChevron = { lyricsMounted },
                            onToggleExpandMenu = { showExpandMenu = !showExpandMenu },
                            likeBurst = likeBurst,
                            sideAction = menuLayout.side,
                            sideActive = menuActionActive(menuLayout.side),
                            onSideAction = onMenuAction,
                            // measured only on the plain player: in the editor they're moving with it
                            onSidePlaced = { if (!studio.editing) studioAnchors.capture(studioAnchors.sideButton, it) },
                            onChevronPlaced = { if (!studio.editing) studioAnchors.capture(studioAnchors.chevron, it) },
                            sideModifier = Modifier.studioPiece(studioPieces, com.mochyy.mochymusic.ui.player.studio.StudioPieces.SIDE),
                            chevronModifier = Modifier.studioPiece(studioPieces, com.mochyy.mochymusic.ui.player.studio.StudioPieces.CHEVRON),
                            onSongInfoClick = { if (!studioEngaged) showSongDetails = true },
                            onStreamInfoClick = { if (!studioEngaged) showStreamInfo = true },
                            // the header's title is this one moving, so it hides as that takes over, or fades with no measured spot to strat from
                            infoAlpha = {
                                when {
                                    lyricsProgress <= 0f -> 1f
                                    songInfoSourceRect != null -> 0f
                                    else -> 1f - lyricsProgress
                                }
                            },
                            // tucked away over the first half of the open, and slid back out over the last half of the close
                            badgeTuck = { smoothstepF(lyricsProgress / 0.5f) },
                            onSidePositioned = { if (state.isExpanded && lyricsProgress <= 0f) sideButtonRect = it },
                            sideLayer = {
                                val lp = lyricsProgress
                                if (lp <= 0f) return@SongInfoRow
                                // the lyrics column's like is this very button, moved
                                if (likeMovesToLyrics()) {
                                    alpha = 0f
                                    return@SongInfoRow
                                }
                                // anything else tucks in behind the chevron as it flies to the page
                                val t = smoothstepF(lp / 0.5f)
                                val side = sideButtonRect
                                val chevron = flyingChevronCenter()
                                if (side != null && chevron != null) {
                                    translationX = (chevron.x - side.center.x) * t
                                    translationY = (chevron.y - side.center.y) * t
                                }
                                val scale = 1f - 0.3f * t
                                scaleX = scale
                                scaleY = scale
                                alpha = 1f - t
                            },
                        )
                    }

                    Spacer(modifier = Modifier.height(16.dp))

                    // chevron and like live here while the lyrics are up and the queue swaps like for shuffle and autoplay, the height tracks the transitions and sits in its own scope because the flag flips as a page opens
                    com.mochyy.mochymusic.ui.utils.OwnScope {
                    if (lyricsMounted) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = PlayerHorizontalPadding)
                                // read while measuring, not composing, so the slot opens with the transition without recomposing the player every frame
                                .bottomAnchoredSlot(
                                    height = { (75.dp + QueueButtonExtraHeight * queuePageProgress) * lyricsProgress },
                                    bottomGap = { 12.dp * lyricsProgress },
                                ),
                            horizontalAlignment = Alignment.End,
                        ) {
                            // the same chevron as in the song info row gliding to this spot with the lyrics transition, not a second one fading in which read as a jump
                            PressScaleActionButton(
                                icon = R.drawable.expand_less,
                                tint = Color.White.copy(alpha = 0.90f),
                                containerColor = Color.White.copy(alpha = 0.15f),
                                onClick = { showExpandMenu = !showExpandMenu },
                                hasShadow = false,
                                modifier = Modifier
                                    // over the buttons that open out from behind it
                                    .zIndex(1f)
                                    .onGloballyPositioned { coords ->
                                        if (state.isExpanded) {
                                            val rect = coords.boundsInRoot()
                                            if (lyricsChevronRect != rect) lyricsChevronRect = rect
                                        }
                                    }
                                    .graphicsLayer {
                                        val from = chevronButtonRect
                                        val to = lyricsChevronRect
                                        if (from != null && to != null) {
                                            val k = 1f - lyricsProgress
                                            translationX = (from.center.x - to.center.x) * k
                                            translationY = (from.center.y - to.center.y) * k
                                        } else {
                                            alpha = lyricsProgress
                                        }
                                        // The overlay draws its own (rotated) chevron here while open.
                                        if (showExpandMenu) alpha = 0f
                                    }
                            )
                            Spacer(modifier = Modifier.height(7.dp))
                            // the configured side action and shuffle share a slot, each only composed while its page is so an invisible one never takes the other's taps
                            Box {
                                if (lyricsPageMounted) {
                                    val lyricsSideAction = menuLayout.side
                                    val lyricsSideActive = menuActionActive(lyricsSideAction)
                                    val lyricsSideIsLike = lyricsSideAction ==
                                        com.mochyy.mochymusic.ui.player.studio.PlayerMenuAction.LIKE
                                    PressScaleActionButton(
                                        icon = if (lyricsSideIsLike) {
                                            if (trackInfo.liked) R.drawable.ic_untitled_heart else R.drawable.ic_untitled_heart_unfill
                                        } else {
                                            lyricsSideAction.icon
                                        },
                                        tint = if (lyricsSideActive) Color.White else Color.White.copy(alpha = 0.85f),
                                        containerColor = if (lyricsSideActive) Color.White.copy(alpha = 0.30f) else Color.White.copy(alpha = 0.15f),
                                        onClick = {
                                            if (lyricsSideIsLike) {
                                                likeBurst.likeFromButton(LikeSlot.LYRICS, trackInfo.liked, playerConnection::toggleLike)
                                            } else {
                                                onMenuAction(lyricsSideAction)
                                            }
                                        },
                                        hasShadow = false,
                                        modifier = Modifier
                                            .then(
                                                if (lyricsSideIsLike) Modifier.likeButtonTarget(likeBurst, LikeSlot.LYRICS)
                                                else Modifier,
                                            )
                                            .graphicsLayer {
                                                if (lyricsSideIsLike && likeMovesToLyrics()) {
                                                    // the player's own like, moved here
                                                    val side = sideButtonRect
                                                    val chevron = lyricsChevronRect
                                                    if (side != null && chevron != null) {
                                                        val k = 1f - lyricsProgress
                                                        translationX = (side.center.x - chevron.center.x) * k
                                                        translationY = (side.center.y - (chevron.center.y + PageButtonStep.toPx())) * k
                                                    } else {
                                                        alpha = lyricsPageProgress
                                                    }
                                                } else {
                                                    openOutFromChevron(lyricsPageProgress, PageButtonStep.toPx())
                                                }
                                            },
                                    )
                                }
                                if (queuePageMounted) {
                                    val shuffleOn = transportState.shuffleModeEnabled
                                    PressScaleActionButton(
                                        icon = R.drawable.shuffle,
                                        tint = if (shuffleOn) Color.White else Color.White.copy(alpha = 0.85f),
                                        containerColor = if (shuffleOn) Color.White.copy(alpha = 0.32f) else Color.White.copy(alpha = 0.15f),
                                        onClick = playerConnection::toggleShuffle,
                                        hasShadow = false,
                                        modifier = Modifier.graphicsLayer {
                                            openOutFromChevron(queuePageProgress, PageButtonStep.toPx())
                                        },
                                    )
                                }
                            }
                            // autoplay grows in underneath, the slot opens from nothign so shuffle rises off it instead of everything jumping when it mounts
                            if (queuePageMounted) {
                                Box(
                                    contentAlignment = Alignment.BottomEnd,
                                    modifier = Modifier.bottomAnchoredSlot(
                                        height = { QueueButtonExtraHeight * queuePageProgress },
                                    ),
                                ) {
                                    PressScaleActionButton(
                                        icon = R.drawable.all_inclusive,
                                        tint = if (infiniteQueue) Color.White else Color.White.copy(alpha = 0.85f),
                                        containerColor = if (infiniteQueue) Color.White.copy(alpha = 0.32f) else Color.White.copy(alpha = 0.15f),
                                        onClick = { playerConnection.setInfiniteQueueEnabled(!infiniteQueue) },
                                        hasShadow = false,
                                        // its slot grows as it opens, so it starts further down
                                        modifier = Modifier.graphicsLayer {
                                            openOutFromChevron(
                                                queuePageProgress,
                                                (PageButtonStep + QueueButtonExtraHeight * queuePageProgress).toPx(),
                                            )
                                        },
                                    )
                                }
                            }
                        }
                    }
                    }

                    // column not box, the slider emits the track and the timestamp row as two siblings and a box would stack the timestamps on the bar
                    Column(
                        modifier = Modifier
                            .offset(y = -SeekBarLift)
                            .onGloballyPositioned { coords ->
                                // measured to the top of the seek bar so the lyrics list ends there, and only with the sheet up and the controls in place or it moved every frame of the slide and recomposed the pages
                                if (!state.isExpanded || controlsHiddenState.value > 0.001f) return@onGloballyPositioned
                                val rootHeight = coords.findRootCoordinates().size.height
                                val topY = coords.positionInRoot().y
                                seekBarTop[0] = topY
                                val insetPx = (rootHeight - topY).coerceAtLeast(0f)
                                val inset = with(density) { insetPx.toDp() }
                                if ((inset - lyricsBottomInset).value.absoluteValue > 0.5f) {
                                    lyricsBottomInset = inset
                                }
                            }
                            .studioAnchor(studioAnchors) { it.slider }
                            .studioMiddleLayer(studioParts) { it.slider }
                    ) {
                        // sheetShowing flips in the open's first frame; read here it recomposes the bar, not the whole player
                        com.mochyy.mochymusic.ui.utils.OwnScope {
                        PlayerProgressSlider(
                            active = sheetShowing,
                            onSeekBarPlaced = { if (!studio.editing) studioAnchors.capture(studioAnchors.seekBar, it) },
                            onEndTimePlaced = { if (!studio.editing) studioAnchors.capture(studioAnchors.endTime, it) },
                            seekBarModifier = Modifier.studioPiece(studioPieces, com.mochyy.mochymusic.ui.player.studio.StudioPieces.SEEK_BAR),
                            endTimeModifier = Modifier.studioPiece(studioPieces, com.mochyy.mochymusic.ui.player.studio.StudioPieces.END_TIME),
                            centerContent = {
                                if (sheetShowing && !studio.editing) {
                                    AnimatedAudioQualityBadge(
                                        service = playerConnection.service,
                                        glassState = morphingGlassState,
                                        mediaId = trackInfo.mediaId,
                                    )
                                }
                            },
                        )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(transportSpacer))

                val transportModifier = Modifier
                    // the editor moves the seek bar; the buttons follow it halfway, and meet a taller card halfway, so they stay in the middle
                    .offset {
                        val follow = (layoutTweaks.controlsOffset() + layoutTweaks.cardGrowth()) / 2f
                        androidx.compose.ui.unit.IntOffset(0, (-buttonsLift.toPx() - follow).roundToInt())
                    }
                    .studioAnchor(studioAnchors) { it.transport }
                    .studioTransportLayer(studioParts)
                    .studioPiece(studioPieces, StudioPieces.TRANSPORT)
                if (isFlagship) {
                    // the queue flag flips as its page opens; read here it recomposes the row alone
                    com.mochyy.mochymusic.ui.utils.OwnScope {
                    FlagshipTransportRow(
                        layout = transportLayout,
                        queueOpen = showQueue,
                        onQueue = { pageHaptic(); if (showQueue) transition.close() else transition.open(PlayerPage.QUEUE) },
                        modifier = transportModifier,
                    )
                    }
                } else {
                    PlayerTransportRow(modifier = transportModifier, flagshipGlyph = isTurntable)
                }
            }

            // the turntable's own controls as its frame lays them out above the card, they give way to the flagship's while a page is up
            if (isTurntable) {
                TurntableControls(
                    isExpandMenuOpen = { showExpandMenu },
                    onToggleExpandMenu = { showExpandMenu = !showExpandMenu },
                    hideChevron = { lyricsMounted },
                    onTitlePositioned = { if (state.isExpanded) songInfoSourceRect = it },
                    onChevronPositioned = { if (state.isExpanded && chevronButtonRect != it) chevronButtonRect = it },
                    likeBurst = likeBurst,
                    onSongInfoClick = { if (!studioEngaged) showSongDetails = true },
                    onStreamInfoClick = { if (!studioEngaged) showStreamInfo = true },
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .widthIn(max = 600.dp)
                        .padding(bottom = belowControls + TurntableControlsLift)
                        .graphicsLayer {
                            val hidden = controlsHiddenState.value
                            alpha = (1f - hidden) * (1f - turntablePageProgress)
                            translationY = hidden * size.height * 0.55f
                            // gone with a page up, so the flagship's controls under them answer
                            letTouchesThroughWhenHidden()
                        },
                )
            }

            // the editor's tiles: inside the sheet, so they shrink and grow with it
            EditTiles(studioParts)

            // a module's own sheet, asked for from the other menu, opens over the flagship too
            com.mochyy.mochymusic.ui.player.styles.ModuleSheetHost(styleActions, playerOpen = { state.isExpanded })

            // over everything on the player, pages included; a tv closes it with the back button instead
            if (!onTv) PlayerHandle(
                state = handleState,
                sheet = state,
                statusBarTop = statusBarTopInset,
                enabled = { !studio.engaged },
                modifier = Modifier.align(Alignment.TopCenter),
            )
        }

        // Above the player and its controls, so a heart can fly over everything on its way home.
        LikeBurstOverlay(state = likeBurst)

        ExpandMenuOverlay(
            // a lambda, so a tap on the chevron recomposes the menu and not the whole player
            visible = { showExpandMenu },
            onDismiss = { showExpandMenu = false },
            // the turntable's pills have no shuffle or repeat, so its menu adds them on top of the four set in the editor unless one is already there
            slots = run {
                val set = if (isTurntable) {
                    listOf(
                        com.mochyy.mochymusic.ui.player.studio.PlayerMenuAction.SHUFFLE,
                        com.mochyy.mochymusic.ui.player.studio.PlayerMenuAction.REPEAT,
                    ).filterNot { it in menuLayout.slots } + menuLayout.slots
                } else {
                    menuLayout.slots
                }
                // with a youtube video on the cover, the full video mode goes on top unless it's already one of the four
                val fullVideo = com.mochyy.mochymusic.ui.player.studio.PlayerMenuAction.FULL_VIDEO
                val withVideo = if (videoShowing && fullVideo !in set) listOf(fullVideo) + set else set
                // the turntable's rotate button sits last, the way the other styles keep theirs at the end
                if (isTurntable && styleCanTurn) withVideo + com.mochyy.mochymusic.ui.player.studio.PlayerMenuAction.ROTATE else withVideo
            },
            isActive = ::menuActionActive,
            onAction = onMenuAction,
            repeatMode = transportState.repeatMode,
            // a lambda, so the chevron moving with the sheet doesn't recompose the whole player
            getChevronRect = { if (!landscapeFlagship && (showLyrics || showQueue)) lyricsChevronRect ?: chevronButtonRect else chevronButtonRect },
            screenWidth = screenWidth,
            screenHeight = screenHeight,
            controlsDrawShift = controlsDrawShift,
        )

        // pulling past the top of the queue or lyrics only stretches the list, and the full video pane is a sideways side panel that only stretches too, so the player stays open
        androidx.compose.runtime.DisposableEffect(state, showQueue, showLyrics, playerStyle) {
            state.collapseOnNestedOverscroll = !showQueue && !showLyrics && playerStyle != PlayerStyle.VIDEO
            onDispose { state.collapseOnNestedOverscroll = true }
        }

        // composed only while a page is open on the expanded player so it wins over the sheet's back handler, back shrinks the page first then collapses the player
        PageBackHandler(state, pageOpen = { showQueue || showLyrics }) { pageHaptic(); transition.close() }

        // the sheets' flags read in a scope of their own, so opening one doesn't recompose the whole player under it
        com.mochyy.mochymusic.ui.utils.OwnScope {
        if (showSleepTimer) {
            com.mochyy.mochymusic.ui.player.menu.SleepTimerSheet(
                onDismiss = { showSleepTimer = false }
            )
        }

        if (showSongDetails) {
            // opening an artist or the album leaves the player, it closes on its way to the page like the song menus' view artist
            com.mochyy.mochymusic.ui.player.menu.SongDetailsSheet(
                onDismiss = { showSongDetails = false },
                onOpenArtist = { artistId ->
                    showSongDetails = false
                    navController.navigate("artist/$artistId")
                    state.collapseSoft()
                },
                onOpenAlbum = { albumId ->
                    showSongDetails = false
                    navController.navigate("album/$albumId")
                    state.collapseSoft()
                },
            )
        }

        if (showStreamInfo) {
            com.mochyy.mochymusic.ui.player.info.StreamInfoSheet(onDismiss = { showStreamInfo = false })
        }

        if (showActionMenu) {
            PlayerActionMenu(
                fromLyrics = menuFromLyrics,
                onFullVideo = enterVideoMode,
                onEqualizer = openEqualizer,
                onSongDetails = { showSongDetails = true },
                onOpenRoute = { route ->
                    navController.navigate(route)
                    state.collapseSoft()
                },
                onDismiss = {
                    showActionMenu = false
                    menuReveal.floatValue = 0f
                },
                onEditPlayer = {
                    // same destination as a long press, the selector, since jumping straight into the editor skipped the choice of style
                    openStudio()
                },
                onReveal = { menuReveal.floatValue = it },
                modifier = Modifier.fillMaxSize(),
            )
        }

        if (showPlaybackSpeed) {
            com.mochyy.mochymusic.ui.player.menu.PlaybackSpeedSheet(onDismiss = { showPlaybackSpeed = false })
        }
        if (showDeviceOutput) {
            com.mochyy.mochymusic.ui.player.menu.DeviceOutputSheet(onDismiss = { showDeviceOutput = false })
        }
        // opened by "Switch" at the end of the lyrics page
        if (showLyricsSource) {
            com.mochyy.mochymusic.ui.player.menu.LyricsProviderSheet(onDismiss = { showLyricsSource = false })
        }
        if (showLyricsOffset) {
            com.mochyy.mochymusic.ui.player.menu.LyricsOffsetSheet(onDismiss = { showLyricsOffset = false })
        }
        if (showLyricsTranslation) {
            com.mochyy.mochymusic.ui.player.menu.LyricsTranslationSheet(onDismiss = { showLyricsTranslation = false })
        }
        if (showLyricsEditor) {
            com.mochyy.mochymusic.ui.player.menu.LyricsEditorSheet(onDismiss = { showLyricsEditor = false })
        }
        if (showAddToPlaylist) {
            val metadata = playerConnection?.mediaMetadata?.value
            val database = com.mochyy.mochymusic.LocalDatabase.current
            if (metadata != null) {
                com.mochyy.mochymusic.ui.menu.AddToPlaylistDialog(
                    isVisible = true,
                    onGetSong = {
                        database.transaction { insert(metadata) }
                        listOf(metadata.id)
                    },
                    onDismiss = { showAddToPlaylist = false },
                    topSongId = metadata.id,
                    topSongArtworkUrl = metadata.thumbnailUrl,
                )
            } else {
                showAddToPlaylist = false
            }
        }
        if (showCreatePlaylist) {
            com.mochyy.mochymusic.ui.component.CreatePlaylistDialog(
                onDismiss = { showCreatePlaylist = false },
            )
        }
        if (showSongEdit) {
            val metadata = playerConnection?.mediaMetadata?.value
            if (metadata != null) {
                com.mochyy.mochymusic.ui.menu.songedit.SongEditSheet(metadata = metadata, onDismiss = { showSongEdit = false })
            } else {
                showSongEdit = false
            }
        }
        if (showVideoQuality) {
            com.mochyy.mochymusic.ui.player.video.VideoQualitySheet(
                session = com.mochyy.mochymusic.ui.player.video.YouTubeVideoSessions.showing,
                onDismiss = { showVideoQuality = false },
            )
        }
        if (showCanvasQuality) {
            com.mochyy.mochymusic.ui.player.menu.CanvasQualitySheet(onDismiss = { showCanvasQuality = false })
        }
        if (showVideoPicker) {
            val metadata = playerConnection?.mediaMetadata?.value
            if (metadata != null) {
                com.mochyy.mochymusic.ui.menu.songedit.VideoPickerSheet(
                    songId = metadata.id,
                    title = metadata.title,
                    artist = metadata.artists.joinToString { it.name },
                    onDismiss = { showVideoPicker = false },
                )
            } else {
                showVideoPicker = false
            }
        }
        }

        // the player studio, over the player: the selector, the editor's header and editors, its sheets
        PlayerSelectorOverlay(
            studio = studio,
            styles = playerStyles,
            onSet = { index, velocity ->
                val style = playerStyles[index]
                // a module style is also a pick among them, which changes the player even when the style itself stays module
                val moduleStyle = moduleStyles.getOrNull(index - firstModuleStyle)
                val repicked = moduleStyle != null && moduleStyle != com.mochyy.mochymusic.modules.skin.ActiveSkin.style
                moduleStyle?.let { com.mochyy.mochymusic.modules.skin.ActiveSkin.pick(it.key) }
                val restyled = style != playerStyle || repicked
                if (style != playerStyle) onPlayerStyleChange(style)
                studio.settleOn(index, restyled, velocity = velocity)
            },
            onEdit = { focused ->
                val moduleStyle = moduleStyles.getOrNull(focused - firstModuleStyle)
                if (moduleStyle != null) {
                    // the module's own editor page, or its customise sheet over the player
                    val repicked = moduleStyle != com.mochyy.mochymusic.modules.skin.ActiveSkin.style
                    com.mochyy.mochymusic.modules.skin.ActiveSkin.pick(moduleStyle.key)
                    if (playerStyle != PlayerStyle.MODULE) onPlayerStyleChange(PlayerStyle.MODULE)
                    val editor = moduleStyle.player.editor
                    if (moduleStyle.player.edit.isNotEmpty()) {
                        // its parts, edited on the player itself the way the flagship's are
                        studio.livePage = focused
                        studio.go(StudioStage.EDIT)
                    } else if (editor != null) {
                        styleActions.onOpenRoute(com.mochyy.mochymusic.ui.screens.settings.modules.modulePageRoute(moduleStyle.skin.moduleId, editor))
                    } else {
                        studio.settleOn(focused, repicked || playerStyle != PlayerStyle.MODULE) { moduleCustomiseOpen = true }
                    }
                } else if (playerStyles.getOrNull(focused) == PlayerStyle.POSTER) {
                    // its one edit is its visualizer: back to the player, with the poster's sheet
                    val restyled = playerStyle != PlayerStyle.POSTER
                    if (restyled) onPlayerStyleChange(PlayerStyle.POSTER)
                    studio.settleOn(focused, restyled) {
                        studio.openSheet(com.mochyy.mochymusic.ui.player.studio.StudioSheet.POSTER)
                    }
                } else if (playerStyles.getOrNull(focused) == PlayerStyle.IPOD) {
                    // the ipod's colours, wheel, screen and shadow, in a sheet over the ipod itself
                    val restyled = playerStyle != PlayerStyle.IPOD
                    if (restyled) onPlayerStyleChange(PlayerStyle.IPOD)
                    studio.settleOn(focused, restyled) {
                        studio.openSheet(com.mochyy.mochymusic.ui.player.studio.StudioSheet.IPOD)
                    }
                } else if (playerStyles.getOrNull(focused)?.isBedside == true) {
                    // either bedside: the night look and the screen options, in a sheet over the style itself
                    val bedside = playerStyles[focused]
                    val restyled = playerStyle != bedside
                    if (restyled) onPlayerStyleChange(bedside)
                    studio.settleOn(focused, restyled) {
                        studio.openSheet(com.mochyy.mochymusic.ui.player.studio.StudioSheet.BEDSIDE)
                    }
                } else if (playerStyles.getOrNull(focused) == PlayerStyle.TURNTABLE) {
                    // its one edit is the disc label: back to the player, with the label's sheet
                    val restyled = playerStyle != PlayerStyle.TURNTABLE
                    if (restyled) onPlayerStyleChange(PlayerStyle.TURNTABLE)
                    studio.settleOn(focused, restyled) {
                        studio.openSheet(com.mochyy.mochymusic.ui.player.studio.StudioSheet.DISC_LABEL)
                    }
                } else {
                    // the full editor, on whichever flagship is in view
                    val style = playerStyles.getOrNull(focused)?.takeIf { it.hasFullEditor } ?: PlayerStyle.FLAGSHIP
                    if (playerStyle != style) onPlayerStyleChange(style)
                    studio.livePage = styleIndex(style)
                    studio.go(StudioStage.EDIT)
                }
            },
        )
        // the Poster's, the iPod's and the bedside's sheets, each over its own style
        if (playerStyle == PlayerStyle.POSTER || playerStyle == PlayerStyle.IPOD || playerStyle.isBedside) {
            com.mochyy.mochymusic.ui.player.studio.StyleSheets(studio)
        }
        if (moduleCustomiseOpen) com.mochyy.mochymusic.ui.player.menu.SkinCustomiseSheet(onDismiss = { moduleCustomiseOpen = false })
        if (playerStyle.flagshipFamily) {
            val (showBigDiscStyles) = rememberPreference(com.mochyy.mochymusic.constants.ShowBigDiscStylesKey, defaultValue = false)
            val coverStyles = remember(showBigDiscStyles, coverStyle) {
                PlayerCoverStyle.entries.filter { style ->
                    style != PlayerCoverStyle.TURNTABLE
                }.filter { style ->
                    showBigDiscStyles || !(style == PlayerCoverStyle.DISC_BIG_FULL || style == PlayerCoverStyle.DISC_BIG_LABEL) || style == coverStyle
                }
            }
            val backgroundStyles = remember { PlayerBackgroundStyle.entries.toList() }
            var seekBarStyle by rememberEnumPreference(
                com.mochyy.mochymusic.constants.SeekBarStyleKey,
                com.mochyy.mochymusic.ui.component.SeekBarStyle.DEFAULT,
            )
            var buttonStyle by rememberEnumPreference(
                com.mochyy.mochymusic.constants.ButtonStyleKey,
                com.mochyy.mochymusic.ui.component.ButtonStyle.DEFAULT,
            )
            val endTimestamp by rememberEnumPreference(
                com.mochyy.mochymusic.constants.PlayerEndTimestampKey,
                com.mochyy.mochymusic.constants.PlayerEndTimestamp.END_TIME,
            )
            val artworkPalette = com.mochyy.mochymusic.ui.theme.ArtworkPalette.from(com.mochyy.mochymusic.LocalArtworkColor.current)
            if (playerStyle == PlayerStyle.MODULE) com.mochyy.mochymusic.ui.player.studio.ModuleEditOverlay(studio, moduleEditor, morphingGlassState)
            if (playerStyle.hasFullEditor) StudioEditOverlay(
                parts = studioParts,
                glassState = morphingGlassState,
                capture = studioCapture,
                coverStyles = coverStyles,
                coverStyle = coverStyle,
                onCoverStyle = { coverStyle = it },
                backgroundStyles = backgroundStyles,
                backgroundStyle = backgroundStyle,
                onBackgroundStyle = { if (isFlagship) flagshipBackground = it else turntableBackground = it },
                menuLayout = menuLayout,
                seekBarStyle = seekBarStyle,
                endTimestamp = endTimestamp,
                barStyles = PlayerBottomBarStyle.entries,
                barStyle = barStyle,
                onBarStyle = onBarStyle,
                isMenuActionActive = ::menuActionActive,
            )
            StudioSheets(
                studio = studio,
                coverStyle = shownCoverStyle,
                buttonStyle = buttonStyle,
                onButtonStyle = { buttonStyle = it },
                seekBarStyle = seekBarStyle,
                onSeekBarStyle = { seekBarStyle = it },
                menuLayout = menuLayout,
                // the new flagship picks its button layout there instead of a button style
                transportLayout = if (isFlagship) transportLayout else null,
                onTransportLayout = { transportLayout = it },
                transportColors = com.mochyy.mochymusic.ui.component.TransportColors(
                    accent = artworkPalette.accent,
                    onAccent = artworkPalette.onAccent,
                    container = artworkPalette.container,
                    onContainer = artworkPalette.onContainer,
                ),
            )
        }
    }
}

/** Transparent margin around each expand-menu item's blur layer - roughly the max blur radius. */
private val MenuItemBlurRoom = 20.dp

// grows the layer after it by room on every side without changing the layout, pair it with padding so a blur renders past the content's edges
private fun Modifier.blurBleedRoom(room: androidx.compose.ui.unit.Dp): Modifier =
    layout { measurable, constraints ->
        val pad = room.roundToPx()
        val placeable = measurable.measure(constraints.offset(horizontal = 2 * pad, vertical = 2 * pad))
        val width = constraints.constrainWidth(placeable.width - 2 * pad)
        val height = constraints.constrainHeight(placeable.height - 2 * pad)
        layout(width, height) { placeable.place(-pad, -pad) }
    }


// where the cover and the controls sit on screen (root px), for the swipe handler
private class PlayerRects {
    var cover: androidx.compose.ui.geometry.Rect? = null
    var controls: androidx.compose.ui.geometry.Rect? = null
}

// runs the block each time the sheet starts heading down, read here so the flip doesn't recompose the player
@Composable
private fun OnSheetHeadingDown(state: BottomSheetState, onHeadingDown: () -> Unit) {
    val currentOnHeadingDown by androidx.compose.runtime.rememberUpdatedState(onHeadingDown)
    LaunchedEffect(state.isExpandedOrExpanding) {
        if (!state.isExpandedOrExpanding) currentOnHeadingDown()
    }
}

// the back press belongs to the open page while it is up, read here so the flip doesn't recompose the player
@Composable
private fun PageBackHandler(state: BottomSheetState, pageOpen: () -> Boolean, onBack: () -> Unit) {
    if (pageOpen() && state.isExpandedOrExpanding) BackHandler(onBack = onBack)
}

@Composable
private fun ExpandMenuOverlay(
    visible: () -> Boolean,
    onDismiss: () -> Unit,
    /** the actions, top to bottom: the four set in the editor, and any the style adds */
    slots: List<com.mochyy.mochymusic.ui.player.studio.PlayerMenuAction>,
    isActive: (com.mochyy.mochymusic.ui.player.studio.PlayerMenuAction) -> Boolean,
    onAction: (com.mochyy.mochymusic.ui.player.studio.PlayerMenuAction) -> Unit,
    repeatMode: Int,
    getChevronRect: () -> androidx.compose.ui.geometry.Rect?,
    screenWidth: androidx.compose.ui.unit.Dp,
    screenHeight: androidx.compose.ui.unit.Dp,
    controlsDrawShift: androidx.compose.ui.unit.Dp,
    modifier: Modifier = Modifier
) {
    val menuLabels = slots.map { stringResource(it.labelRes) }
    val menuItems = slots.mapIndexed { i, action -> menuLabels[i] to action.icon }

    val density = LocalDensity.current
    // one per item, so a style that adds items gets its own set instead of reading past the end
    val itemProgress = remember(menuItems.size) { List(menuItems.size) { androidx.compose.animation.core.Animatable(0f) } }
    val bgAlpha = remember { androidx.compose.animation.core.Animatable(0f) }
    var isRendered by remember { mutableStateOf(false) }
    val isVisible = visible()

    LaunchedEffect(isVisible) {
        if (isVisible) {
            isRendered = true
            launch {
                bgAlpha.animateTo(
                    targetValue = com.mochyy.mochymusic.ui.player.styles.ChevronMenuDim,
                    animationSpec = tween(durationMillis = 350, easing = CubicBezierEasing(0.22f, 1f, 0.36f, 1f))
                )
            }
            itemProgress.forEachIndexed { index, anim ->
                launch {
                    kotlinx.coroutines.delay((menuItems.size - 1 - index) * 40L)
                    anim.animateTo(
                        targetValue = 1f,
                        animationSpec = androidx.compose.animation.core.spring(
                            dampingRatio = 0.54f,
                            stiffness = 320f
                        )
                    )
                }
            }
        } else if (isRendered) {
            val bgJob = launch {
                bgAlpha.animateTo(
                    targetValue = 0f,
                    animationSpec = tween(durationMillis = 260, easing = CubicBezierEasing(0.22f, 1f, 0.36f, 1f))
                )
            }
            val itemsJob = launch {
                val exitJobs = itemProgress.mapIndexed { index, anim ->
                    launch {
                        kotlinx.coroutines.delay(index * 25L)
                        anim.animateTo(
                            targetValue = 0f,
                            animationSpec = tween(durationMillis = 180, easing = androidx.compose.animation.core.FastOutSlowInEasing)
                        )
                    }
                }
                exitJobs.forEach { it.join() }
            }
            bgJob.join()
            itemsJob.join()
            isRendered = false
        }
    }

    if (isRendered) {
        val chevronRect = getChevronRect()
        val chevronBottomDp = if (chevronRect != null) {
            val screenHeightPx = with(density) { screenHeight.toPx() }
            val bottomPx = (screenHeightPx - chevronRect.bottom).coerceAtLeast(0f)
            with(density) { bottomPx.toDp() }
        } else {
            (screenHeight * 0.19f) + 93.dp - controlsDrawShift
        }

        val menuBottomDp = if (chevronRect != null) {
            val screenHeightPx = with(density) { screenHeight.toPx() }
            val topPx = (screenHeightPx - chevronRect.top).coerceAtLeast(0f)
            with(density) { (topPx + 14.dp.toPx()).toDp() }
        } else {
            chevronBottomDp + 48.dp
        }

        // a chevron on the screen's left opens the menu the other way round, buttons up from it on its own line with names to their right
        val fromLeft = chevronRect != null && chevronRect.center.x < with(density) { screenWidth.toPx() } / 2f
        val chevronStartDp = with(density) { (chevronRect?.left ?: 0f).toDp() }
        val chevronSizeDp = with(density) { (chevronRect?.width ?: 0f).toDp() }.coerceAtLeast(34.dp)

        // right edge of the chevron actually tapped, the lyrics page chevron and the song info one don't share an exact x
        val chevronEndDp = if (chevronRect != null) {
            val screenWidthPx = with(density) { screenWidth.toPx() }
            with(density) { (screenWidthPx - chevronRect.right).coerceAtLeast(0f).toDp() }
        } else {
            PlayerHorizontalPadding
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                // read while drawing, so the dim fading in doesn't recompose the menu every frame
                .drawBehind { drawRect(Color.Black, alpha = bgAlpha.value) }
                .pointerInput(Unit) {
                    detectTapGestures(onTap = { onDismiss() })
                }
        ) {
            // Menu items placed directly ON TOP of the chevron:
            Column(
                modifier = modifier
                    .then(
                        if (fromLeft) {
                            // the 34dp buttons centred over the chevron
                            Modifier
                                .align(Alignment.BottomStart)
                                .padding(start = chevronStartDp + (chevronSizeDp - 34.dp) / 2, bottom = menuBottomDp)
                        } else {
                            Modifier
                                .align(Alignment.BottomEnd)
                                .padding(end = chevronEndDp, bottom = menuBottomDp)
                        }
                    )
                    // only a list too tall for the room above the chevron scrolls, from its end; a scroll would clip the rows sliding in
                    .then(
                        if ((34.dp + MenuItemBlurRoom * 2 + 16.dp) * menuItems.size > screenHeight - menuBottomDp) {
                            Modifier.verticalScroll(rememberScrollState(), reverseScrolling = true)
                        } else {
                            Modifier
                        }
                    ),
                verticalArrangement = Arrangement.spacedBy(16.dp),
                horizontalAlignment = if (fromLeft) Alignment.Start else Alignment.End
            ) {
                menuItems.forEachIndexed { index, item ->
                    val itemAnim = itemProgress[index]
                    // each row in a scope of its own: its show flag flips once each way and only rebuilds that row
                    com.mochyy.mochymusic.ui.utils.OwnScope {
                    // the spring itself is read in the row's layer, never here
                    val itemShown by remember(itemAnim) { derivedStateOf { itemAnim.value > 0.005f } }
                    if (itemShown) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                            modifier = Modifier
                                // the blur's layer used to end at the row's edges and clamp tiling smeared those pixels into stray lines at the sides, so give it room to fade out
                                .blurBleedRoom(MenuItemBlurRoom)
                                .graphicsLayer {
                                    val progress = itemAnim.value.coerceIn(0f, 1.25f)
                                    alpha = progress.coerceIn(0f, 1f)
                                    translationY = (1f - progress) * 55f
                                    val scale = (0.7f + 0.3f * progress).coerceAtLeast(0.01f)
                                    scaleX = scale
                                    scaleY = scale
                                    val blurPx = (1f - progress.coerceIn(0f, 1f)) * 20f
                                    renderEffect = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                                        // decal only exists on api 31+, so the reference stays inside the check and older devices never resolve it
                                        BlurEffectCache.element(blurPx, android.graphics.Shader.TileMode.DECAL)
                                    } else {
                                        null
                                    }
                                }
                                .padding(MenuItemBlurRoom)
                        ) {
                            val action = slots[index]
                            val isToggled = isActive(action)
                            // a downloaded song's button deletes it, and a turned turntable's turns it back, so the words say that
                            val labelText = when {
                                action == com.mochyy.mochymusic.ui.player.studio.PlayerMenuAction.DOWNLOAD && isToggled ->
                                    stringResource(R.string.player_menu_delete_download)
                                action == com.mochyy.mochymusic.ui.player.studio.PlayerMenuAction.ROTATE && isToggled ->
                                    stringResource(R.string.player_turn_upright)
                                else -> item.first
                            }
                            val label: @Composable () -> Unit = {
                            androidx.compose.material3.Text(
                                text = labelText,
                                style = chevronMenuLabelStyle(Color.White, 14.sp),
                                modifier = Modifier.padding(start = if (fromLeft) 4.dp else 0.dp, end = if (fromLeft) 0.dp else 4.dp)
                            )
                            }

                            val iconTint = if (isToggled) Color.White else Color.White.copy(alpha = 0.85f)
                            val containerColor = if (isToggled) Color.White.copy(alpha = 0.32f) else Color.White.copy(alpha = 0.16f)

                            if (!fromLeft) label()
                            PressScaleActionButton(
                                icon = item.second,
                                tint = iconTint,
                                containerColor = containerColor,
                                hasShadow = false,
                                badgeText = if (action == com.mochyy.mochymusic.ui.player.studio.PlayerMenuAction.REPEAT &&
                                    repeatMode == Player.REPEAT_MODE_ONE
                                ) "1" else null,
                                onClick = {
                                    when (action) {
                                        // toggles that stay open, so the change shows on the button
                                        com.mochyy.mochymusic.ui.player.studio.PlayerMenuAction.REPEAT,
                                        com.mochyy.mochymusic.ui.player.studio.PlayerMenuAction.SHUFFLE,
                                        com.mochyy.mochymusic.ui.player.studio.PlayerMenuAction.LIKE -> onAction(action)
                                        else -> { onDismiss(); onAction(action) }
                                    }
                                }
                            )
                            if (fromLeft) label()
                        }
                    }
                    }
                }
            }

            // Chevron rendered ON TOP of the dim background, directly tappable, zoomed out & rotated 180°:
            Box(
                modifier = Modifier
                    .then(
                        if (fromLeft) {
                            Modifier
                                .align(Alignment.BottomStart)
                                .padding(start = chevronStartDp, bottom = chevronBottomDp)
                        } else {
                            Modifier
                                .align(Alignment.BottomEnd)
                                .padding(end = chevronEndDp, bottom = chevronBottomDp)
                        }
                    )
            ) {
                OverlayChevron(
                    open = isVisible,
                    onClick = onDismiss,
                    // over the Turntable's chevron exactly, its own size
                    size = if (fromLeft) chevronSizeDp else 34.dp,
                )
            }
        }
    }
}

// the menu's own chevron over the dim, apart so its colour fade recomposes only this button
@Composable
private fun OverlayChevron(open: Boolean, onClick: () -> Unit, size: androidx.compose.ui.unit.Dp) {
    val chevronRotation by animateFloatAsState(
        targetValue = if (open) 180f else 0f,
        label = "overlayChevronRot",
        animationSpec = androidx.compose.animation.core.spring(dampingRatio = 0.55f, stiffness = 380f)
    )
    val chevronScale by animateFloatAsState(
        targetValue = if (open) 0.86f else 1f,
        label = "overlayChevronScale",
        animationSpec = androidx.compose.animation.core.spring(dampingRatio = 0.55f, stiffness = 380f)
    )
    val overlayChevronBgColor by animateColorAsState(
        targetValue = if (open) Color.White.copy(alpha = 0.32f) else Color.White.copy(alpha = 0.15f),
        label = "overlayChevronBgColor",
        animationSpec = androidx.compose.animation.core.tween(durationMillis = 280, easing = androidx.compose.animation.core.FastOutSlowInEasing)
    )
    val overlayChevronTint by animateColorAsState(
        targetValue = if (open) Color.White else Color.White.copy(alpha = 0.90f),
        label = "overlayChevronTint",
        animationSpec = androidx.compose.animation.core.tween(durationMillis = 280, easing = androidx.compose.animation.core.FastOutSlowInEasing)
    )
    PressScaleActionButton(
        icon = R.drawable.expand_less,
        tint = overlayChevronTint,
        containerColor = overlayChevronBgColor,
        onClick = onClick,
        hasShadow = false,
        size = size,
        modifier = Modifier.graphicsLayer {
            rotationZ = chevronRotation
            scaleX = chevronScale
            scaleY = chevronScale
        }
    )
}
