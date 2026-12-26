// Profile popup adapted from Mochy Music by realidkroo (GPL-3.0).

package com.mochyy.mochymusic.ui.screens.profiles

import androidx.activity.compose.BackHandler
import androidx.annotation.DrawableRes
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.navigation.NavController
import coil3.compose.AsyncImage
import com.mochyy.mochymusic.LocalPlayerConnection
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.constants.ProfilePicUriKey
import com.mochyy.mochymusic.constants.UsernameKey
import com.mochyy.mochymusic.profiles.MochyProfile
import com.mochyy.mochymusic.profiles.ProfileActions
import com.mochyy.mochymusic.profiles.Profiles
import com.mochyy.mochymusic.ui.component.PopupSheetHandle
import com.mochyy.mochymusic.ui.component.PopupSheetState
import com.mochyy.mochymusic.ui.component.navigateToTab
import com.mochyy.mochymusic.ui.screens.Screens
import com.mochyy.mochymusic.ui.screens.recap.lerpF
import com.mochyy.mochymusic.ui.screens.settings.SettingsListRoute
import com.mochyy.mochymusic.ui.screens.setup.onboarding.Onb
import com.mochyy.mochymusic.ui.screens.showEditHomeSheet
import com.mochyy.mochymusic.ui.screens.together.showListenTogetherSheet
import com.mochyy.mochymusic.ui.theme.CircleShape
import com.mochyy.mochymusic.ui.theme.InterFontFamily
import com.mochyy.mochymusic.ui.theme.RoundedCornerShape
import com.mochyy.mochymusic.ui.utils.stableStatusBars
import com.mochyy.mochymusic.utils.rememberPreference
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

private val PopupShellSurface = Color(0xFF121214)
private val PopupCardSurface = Color(0xFF1D1D20)
private val PopupOuterPadding = 10.dp
private val PopupCornerRadius = 26.dp
private val HeroTopPadding = 20.dp
private val HeroAvatarSize = 68.dp
private val PopupMaxWidth = 252.dp

/**
 * Coordinates the anchored top-right profile popup whose container expands out of the tapped profile
 * avatar while the avatar smoothly morphs and slides into the hero card's centered slot.
 */
@Stable
class ProfileQuickPopupController {
    private var afterClose: (() -> Unit)? = null
    var isOpen by mutableStateOf(false)
        private set

    internal var isClosing by mutableStateOf(false)
    internal var anchorRect by mutableStateOf(Rect.Zero)
    internal var anchorId by mutableStateOf<String?>(null)
    internal var navController by mutableStateOf<NavController?>(null)
    internal var popupSheets by mutableStateOf<PopupSheetState?>(null)
    internal var showEditHome by mutableStateOf(false)
    internal var openNonce by mutableIntStateOf(0)

    /** True while the avatar at [id] has lifted off into the morphing popup so the top bar hides its static copy. */
    fun isHidingAnchor(id: String): Boolean = isOpen && anchorId == id

    fun open(
        anchorRect: Rect,
        anchorId: String,
        navController: NavController,
        popupSheets: PopupSheetState,
        showEditHome: Boolean,
    ) {
        if (isOpen) return
        this.anchorRect = anchorRect
        this.anchorId = anchorId
        this.navController = navController
        this.popupSheets = popupSheets
        this.showEditHome = showEditHome
        this.isClosing = false
        this.isOpen = true
        this.openNonce++
    }

    fun dismiss() {
        if (!isOpen || isClosing) return
        isClosing = true
    }

    fun dismissThen(action: () -> Unit) {
        afterClose = action
        dismiss()
    }

    internal fun finishClose() {
        isOpen = false
        isClosing = false
        anchorId = null
        navController = null
        popupSheets = null
        afterClose?.also { afterClose = null; it() }
    }
}

val LocalProfileQuickPopup = staticCompositionLocalOf { ProfileQuickPopupController() }

/**
 * Overlay host placed at the root of MainActivity so the profile popup floats above top bars, content,
 * and navigation chrome, expanding smoothly out of the tapped avatar and morphing the avatar into place.
 */
@Composable
fun ProfileQuickPopupHost(controller: ProfileQuickPopupController) {
    if (!controller.isOpen) return

    val navController = controller.navController ?: return
    val popupSheets = controller.popupSheets ?: return
    val showEditHome = controller.showEditHome
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val haptic = LocalHapticFeedback.current
    val player = LocalPlayerConnection.current?.service

    val profiles by Profiles.profiles.collectAsState()
    val activeId by Profiles.activeId.collectAsState()
    val activeProfile = profiles.firstOrNull { it.id == activeId } ?: Profiles.active()
    val otherProfiles = remember(profiles, activeId) { profiles.filter { it.id != activeId } }

    val (localUsername) = rememberPreference(UsernameKey, "")
    val (profilePicUri) = rememberPreference(ProfilePicUriKey, "")
    val activePhoto: Any? = remember(profilePicUri, activeProfile?.avatarPath) {
        profilePicUri.takeIf { it.isNotBlank() }?.let { if (it.contains("://")) it else "file://$it" }
            ?: activeProfile?.avatarPath?.let { if (it.contains("://")) it else "file://$it" }
    }
    val displayName = localUsername.ifBlank { activeProfile?.name.orEmpty() }
        .ifBlank { stringResource(R.string.profiles_unnamed) }

    var switchingId by remember { mutableStateOf<String?>(null) }
    val progress = remember { Animatable(0f) }

    LaunchedEffect(controller.openNonce, controller.isClosing) {
        haptic.performHapticFeedback(HapticFeedbackType.Confirm)
        if (controller.isClosing) {
            progress.animateTo(
                targetValue = 0f,
                animationSpec = spring(dampingRatio = 0.90f, stiffness = 520f),
            )
            controller.finishClose()
        } else {
            progress.animateTo(
                targetValue = 1f,
                animationSpec = spring(dampingRatio = 0.84f, stiffness = 420f),
            )
        }
    }

    BackHandler(enabled = controller.isOpen && !controller.isClosing && switchingId == null) {
        controller.dismiss()
    }

    fun performSwitch(profile: MochyProfile) {
        switchingId = profile.id
        scope.launch {
            ProfileActions.switchTo(context, profile.id, player)
            controller.finishClose()
        }
    }

    fun requestSwitch(profile: MochyProfile) {
        if (switchingId != null) return
        if (profile.hasPasscode) {
            controller.dismissThen {
                var unlockHandle: PopupSheetHandle? = null
                unlockHandle = popupSheets.showWithHandle(fullBleed = true, surface = Onb.Page) {
                    UnlockSheetContent(
                        profileId = profile.id,
                        onUnlocked = { unlocked ->
                            unlockHandle?.dismiss()
                            performSwitch(unlocked)
                        },
                        onCancel = { unlockHandle?.dismiss() },
                    )
                }
            }
        } else {
            performSwitch(profile)
        }
    }

    var hostOrigin by remember { mutableStateOf(Offset.Zero) }
    var measuredContentHeightPx by remember { mutableIntStateOf(0) }

    val statusTop = WindowInsets.stableStatusBars.asPaddingValues().calculateTopPadding()
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .onPlaced { hostOrigin = it.positionInRoot() },
    ) {
        val screenW = constraints.maxWidth.toFloat()
        val screenH = constraints.maxHeight.toFloat()
        val marginPx = with(density) { 14.dp.toPx() }
        val statusTopPx = with(density) { statusTop.toPx() }
        val navBottomPx = with(density) { navBottom.toPx() }
        val popupWidthPx = with(density) { minOf(PopupMaxWidth, maxWidth - 28.dp).toPx() }
        val maxPopupHeightPx = (screenH - statusTopPx - navBottomPx - with(density) { 36.dp.toPx() }).coerceAtLeast(with(density) { 200.dp.toPx() })

        // Anchor rect translated into host-local coordinates (fallback to top-right if anchor was unset)
        val rawAnchor = controller.anchorRect
        val fallbackAnchorSize = with(density) { 36.dp.toPx() }
        val fromRect = if (rawAnchor.width > 1f && rawAnchor.height > 1f) {
            Rect(
                offset = Offset(rawAnchor.left - hostOrigin.x, rawAnchor.top - hostOrigin.y),
                size = rawAnchor.size,
            )
        } else {
            Rect(
                offset = Offset(screenW - with(density) { 30.dp.toPx() } - fallbackAnchorSize, statusTopPx + with(density) { 12.dp.toPx() }),
                size = Size(fallbackAnchorSize, fallbackAnchorSize),
            )
        }

        // Target rect anchored cleanly at the top-right around the profile icon (matching the concept)
        val estimatedHeightPx = if (measuredContentHeightPx > 0) {
            measuredContentHeightPx.toFloat().coerceAtMost(maxPopupHeightPx)
        } else {
            with(density) { 260.dp.toPx() }.coerceAtMost(maxPopupHeightPx)
        }
        val targetRight = (fromRect.right + with(density) { 6.dp.toPx() }).coerceAtMost(screenW - marginPx)
        val targetLeft = (targetRight - popupWidthPx).coerceAtLeast(marginPx)
        val targetTop = maxOf(statusTopPx + with(density) { 8.dp.toPx() }, fromRect.top - with(density) { 4.dp.toPx() })
            .coerceAtMost((screenH - navBottomPx - estimatedHeightPx - marginPx).coerceAtLeast(statusTopPx + marginPx))
        val targetRect = Rect(
            offset = Offset(targetLeft, targetTop),
            size = Size(popupWidthPx, estimatedHeightPx),
        )

        // Exact centered avatar target rect inside the dotted hero card (zero-lag deterministic math)
        val heroAvatarSizePx = with(density) { HeroAvatarSize.toPx() }
        val heroAvatarTopOffsetPx = with(density) { (PopupOuterPadding + HeroTopPadding).toPx() }
        val heroAvatarTargetRect = Rect(
            offset = Offset(
                x = targetRect.left + (targetRect.width - heroAvatarSizePx) / 2f,
                y = targetRect.top + heroAvatarTopOffsetPx,
            ),
            size = Size(heroAvatarSizePx, heroAvatarSizePx),
        )

        val p = progress.value.coerceIn(0f, 1f)
        val settled = p >= 0.996f && !controller.isClosing

        // Soft dimmed backdrop: tapping outside collapses the popup right back into the profile icon
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer { alpha = p }
                .background(Color.Black.copy(alpha = 0.54f))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    enabled = switchingId == null,
                    onClick = { controller.dismiss() },
                ),
        )

        // Hidden intrinsic-height measurer so the very first animation frame knows the exact target height
        val scrollState = rememberScrollState()
        val popupContent: @Composable (showRealAvatar: Boolean) -> Unit = { showRealAvatar ->
            Column(
                modifier = Modifier
                    .width(with(density) { popupWidthPx.toDp() })
                    .heightIn(max = with(density) { maxPopupHeightPx.toDp() })
                    .verticalScroll(scrollState)
                    .padding(PopupOuterPadding),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                // Top dotted hero card matching the concept
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .background(PopupCardSurface)
                        .drawBehind {
                            val spacing = 14.dp.toPx()
                            val radius = 1.dp.toPx()
                            val dotColor = Color.White.copy(alpha = 0.08f)
                            var y = spacing * 0.6f
                            while (y < size.height) {
                                var x = spacing * 0.6f
                                while (x < size.width) {
                                    drawCircle(color = dotColor, radius = radius, center = Offset(x, y))
                                    x += spacing
                                }
                                y += spacing
                            }
                        }
                        .padding(top = HeroTopPadding, bottom = 18.dp, start = 14.dp, end = 14.dp),
                ) {
                    // Avatar slot: stays invisible while the flying morph avatar is gliding in/out, then takes over once settled
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(HeroAvatarSize)
                            .graphicsLayer { alpha = if (showRealAvatar) 1f else 0f }
                            .clip(CircleShape)
                            .clickable(enabled = showRealAvatar && switchingId == null && !controller.isClosing) {
                                controller.dismissThen {
                                    navController.navigateToTab(Screens.Settings.route)
                                    navController.getBackStackEntry(Screens.Settings.route).savedStateHandle["openProfile"] = true
                                }
                            },
                    ) {
                        MorphAvatarCircle(
                            profile = activeProfile,
                            photo = activePhoto,
                            borderAlpha = 1f,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                    Spacer(Modifier.height(12.dp))
                    Text(
                        text = displayName,
                        color = Color.White,
                        fontFamily = InterFontFamily,
                        fontSize = 19.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = (-0.03).em,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        Box(contentAlignment = Alignment.Center, modifier = Modifier.weight(1f)
                            .clip(CircleShape).background(Color.White.copy(alpha = 0.14f))
                            .clickable(enabled = switchingId == null && !controller.isClosing) {
                                controller.dismissThen { navController.navigateToTab(Screens.Settings.route) }
                            }.padding(horizontal = 8.dp, vertical = 7.dp)) {
                            Text(stringResource(R.string.profiles_frida_page), color = Color.White.copy(alpha = 0.92f),
                                fontFamily = InterFontFamily, fontSize = 11.sp, fontWeight = FontWeight.SemiBold,
                                maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        Box(contentAlignment = Alignment.Center, modifier = Modifier.weight(1f)
                            .clip(CircleShape).background(Color.White.copy(alpha = 0.14f))
                            .clickable(enabled = switchingId == null && !controller.isClosing) {
                                controller.dismissThen {
                                    navController.navigate(com.jagr.fridamusic.presentation.screens.NotificationHistoryRoute) { launchSingleTop = true }
                                }
                            }.padding(horizontal = 8.dp, vertical = 7.dp)) {
                            Text(stringResource(R.string.notification_history_short), color = Color.White.copy(alpha = 0.92f),
                                fontFamily = InterFontFamily, fontSize = 11.sp, fontWeight = FontWeight.SemiBold,
                                maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }

                // Home-exclusive Edit home pill (or Settings pill on Library/Search)
                if (showEditHome) {
                    PopupActionRow(
                        iconRes = R.drawable.edit,
                        label = stringResource(R.string.profiles_edit_home),
                        enabled = switchingId == null && !controller.isClosing,
                        onClick = {
                            controller.dismissThen { popupSheets.showEditHomeSheet() }
                        },
                    )
                } else {
                    PopupActionRow(
                        iconRes = R.drawable.mic,
                        label = stringResource(R.string.recognize_music),
                        enabled = switchingId == null && !controller.isClosing,
                        onClick = {
                            controller.dismissThen {
                                navController.navigate("music_recognition") { launchSingleTop = true }
                            }
                        },
                    )
                    PopupActionRow(
                        iconRes = R.drawable.settings,
                        label = stringResource(R.string.settings),
                        enabled = switchingId == null && !controller.isClosing,
                        onClick = {
                            controller.dismissThen { navController.navigate(SettingsListRoute) }
                        },
                    )
                }

                if (showEditHome) {
                    PopupActionRow(
                        iconRes = R.drawable.music_note,
                        label = stringResource(R.string.listen_together),
                        enabled = switchingId == null && !controller.isClosing,
                        onClick = {
                            controller.dismissThen { popupSheets.showListenTogetherSheet(local = true, navController = navController) }
                        },
                    )
                    PopupActionRow(
                        iconRes = R.drawable.mic,
                        label = stringResource(R.string.recognize_music),
                        enabled = switchingId == null && !controller.isClosing,
                        onClick = {
                            controller.dismissThen {
                                navController.navigate("music_recognition") { launchSingleTop = true }
                            }
                        },
                    )
                }

                // Local profile switcher group card matching the concept
                if (otherProfiles.isNotEmpty()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(PopupCardSurface),
                    ) {
                        otherProfiles.forEachIndexed { index, profile ->
                            if (index > 0) {
                                HorizontalDivider(
                                    color = Color.White.copy(alpha = 0.08f),
                                    thickness = 0.75.dp,
                                    modifier = Modifier.padding(horizontal = 12.dp),
                                )
                            }
                            PopupSwitchProfileRow(
                                profile = profile,
                                busy = switchingId == profile.id,
                                enabled = switchingId == null && !controller.isClosing,
                                onClick = { requestSwitch(profile) },
                            )
                        }
                    }
                }
            }
        }

        // Expanding pill container: morphs smoothly from the circular profile icon rect into the full popup card
        val containerCornerPx = lerpF(fromRect.minDimension / 2f, with(density) { PopupCornerRadius.toPx() }, p)
        val containerShape = RoundedCornerShape(with(density) { containerCornerPx.toDp() })
        val contentReveal = ((p - 0.16f) / 0.56f).coerceIn(0f, 1f)

        Box(
            contentAlignment = Alignment.TopEnd,
            modifier = Modifier
                .layout { measurable, parentConstraints ->
                    val currentRect = lerp(fromRect, targetRect, progress.value.coerceIn(0f, 1f))
                    val w = currentRect.width.roundToInt().coerceAtLeast(1)
                    val h = currentRect.height.roundToInt().coerceAtLeast(1)
                    val placeable = measurable.measure(Constraints.fixed(w, h))
                    layout(parentConstraints.maxWidth, parentConstraints.maxHeight) {
                        placeable.place(currentRect.left.roundToInt(), currentRect.top.roundToInt())
                    }
                }
                .graphicsLayer {
                    shape = containerShape
                    clip = true
                    shadowElevation = 22.dp.toPx() * p
                    // Keep container invisible at very start so the circular avatar sits cleanly before the pill blooms
                    alpha = (p * 3.5f).coerceIn(0f, 1f)
                }
                .background(PopupShellSurface)
                .border(0.75.dp, Color.White.copy(alpha = 0.09f * p), containerShape)
                // Consume clicks inside the popup so they don't dismiss the backdrop
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {},
                ),
        ) {
            // Render inner popup at its full target width anchored top-end so text never re-wraps while the pill expands
            Box(
                modifier = Modifier
                    .layout { measurable, _ ->
                        val w = popupWidthPx.roundToInt().coerceAtLeast(1)
                        val placeable = measurable.measure(
                            Constraints(
                                minWidth = w,
                                maxWidth = w,
                                minHeight = 0,
                                maxHeight = maxPopupHeightPx.roundToInt().coerceAtLeast(1),
                            )
                        )
                        layout(placeable.width, placeable.height) {
                            placeable.place(0, 0)
                        }
                    }
                    .onSizeChanged { if (it.height > 0 && it.height != measuredContentHeightPx) measuredContentHeightPx = it.height }
                    .graphicsLayer {
                        alpha = contentReveal
                        val s = lerpF(0.92f, 1f, contentReveal)
                        scaleX = s
                        scaleY = s
                        transformOrigin = TransformOrigin(1f, 0f)
                    },
            ) {
                popupContent(settled)
            }
        }

        // Morphing / sliding circular profile avatar: glides directly from the top-bar icon into the centered hero card slot
        if (!settled) {
            Box(
                modifier = Modifier
                    .layout { measurable, parentConstraints ->
                        val avatarRect = lerp(fromRect, heroAvatarTargetRect, progress.value.coerceIn(0f, 1f))
                        val s = avatarRect.width.roundToInt().coerceAtLeast(1)
                        val placeable = measurable.measure(Constraints.fixed(s, s))
                        layout(parentConstraints.maxWidth, parentConstraints.maxHeight) {
                            placeable.place(avatarRect.left.roundToInt(), avatarRect.top.roundToInt())
                        }
                    },
            ) {
                MorphAvatarCircle(
                    profile = activeProfile,
                    photo = activePhoto,
                    borderAlpha = p,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
    }
}

@Composable
private fun MorphAvatarCircle(
    profile: MochyProfile?,
    photo: Any?,
    borderAlpha: Float,
    modifier: Modifier = Modifier,
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .clip(CircleShape)
            .background(Color(0xFF2B2B30))
            .then(
                if (borderAlpha > 0.01f) {
                    Modifier.border(1.5.dp, Color.White.copy(alpha = 0.85f * borderAlpha), CircleShape)
                } else Modifier
            ),
    ) {
        if (photo != null) {
            AsyncImage(
                model = photo,
                contentDescription = stringResource(R.string.profile_label),
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            val initial = profile?.name?.trim()?.take(1)?.uppercase().orEmpty()
            if (initial.isNotEmpty()) {
                Text(
                    text = initial,
                    color = Color.White,
                    fontFamily = InterFontFamily,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                )
            } else {
                Icon(
                    painter = painterResource(R.drawable.person),
                    contentDescription = stringResource(R.string.profile_label),
                    tint = Color.White.copy(alpha = 0.8f),
                    modifier = Modifier.fillMaxSize(0.54f),
                )
            }
        }
    }
}

@Composable
private fun PopupActionRow(
    @DrawableRes iconRes: Int,
    label: String,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val haptic = LocalHapticFeedback.current
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(PopupCardSurface)
            .clickable(enabled = enabled) {
                haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                onClick()
            }
            .padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(22.dp)
                .clip(CircleShape)
                .background(Color.White.copy(alpha = 0.88f)),
        ) {
            Icon(
                painter = painterResource(iconRes),
                contentDescription = null,
                tint = PopupShellSurface,
                modifier = Modifier.size(13.dp),
            )
        }
        Spacer(Modifier.width(10.dp))
        Text(
            text = label,
            color = Color.White,
            fontFamily = InterFontFamily,
            fontSize = 13.5.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = (-0.02).em,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun PopupSwitchProfileRow(
    profile: MochyProfile,
    busy: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val name = profile.name.ifBlank { stringResource(R.string.profiles_unnamed) }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
        ProfileCircle(profile = profile, size = 32.dp)
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = stringResource(R.string.profiles_switch_to),
                color = Color.White.copy(alpha = 0.55f),
                fontFamily = InterFontFamily,
                fontSize = 9.5.sp,
                lineHeight = 11.sp,
                fontWeight = FontWeight.Medium,
            )
            Text(
                text = name,
                color = Color.White,
                fontFamily = InterFontFamily,
                fontSize = 13.5.sp,
                lineHeight = 16.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = (-0.02).em,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (busy) {
            CircularProgressIndicator(
                color = Color.White,
                strokeWidth = 2.dp,
                modifier = Modifier.size(15.dp),
            )
        } else if (profile.hasPasscode) {
            Icon(
                painter = painterResource(R.drawable.lock),
                contentDescription = stringResource(R.string.profiles_locked_cd),
                tint = Color.White.copy(alpha = 0.45f),
                modifier = Modifier.size(14.dp),
            )
        }
    }
}

/**
 * Convenience helper for any screen's top-bar profile avatar: captures its live root bounds,
 * hides the static avatar while the morphing popup is active, and opens the anchored popup on click.
 */
@Composable
fun rememberProfilePopupAnchor(
    anchorId: String,
    navController: NavController,
    popupSheets: PopupSheetState,
    showEditHome: Boolean,
): Pair<Modifier, () -> Unit> {
    val quickPopup = LocalProfileQuickPopup.current
    var bounds by remember { mutableStateOf(Rect.Zero) }
    val hidden = quickPopup.isHidingAnchor(anchorId)
    val modifier = Modifier
        .onGloballyPositioned { coords -> bounds = coords.boundsInRoot() }
        .graphicsLayer { alpha = if (hidden) 0f else 1f }
    val onClick = {
        quickPopup.open(
            anchorRect = bounds,
            anchorId = anchorId,
            navController = navController,
            popupSheets = popupSheets,
            showEditHome = showEditHome,
        )
    }
    return modifier to onClick
}
