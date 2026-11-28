// ProfileSheetHost.kt

package com.mochyy.mochymusic.ui.screens.profiles

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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
import androidx.compose.ui.graphics.lerp as lerpColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.toSize
import coil3.compose.AsyncImage
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.profiles.Profiles
import com.mochyy.mochymusic.ui.component.PopupSheetHandle
import com.mochyy.mochymusic.ui.component.PopupSheetState
import com.mochyy.mochymusic.ui.screens.recap.lerpF
import com.mochyy.mochymusic.ui.screens.setup.onboarding.IdCardAnchors
import com.mochyy.mochymusic.ui.screens.setup.onboarding.MarqueeStrip
import com.mochyy.mochymusic.ui.screens.setup.onboarding.Onb
import com.mochyy.mochymusic.ui.screens.setup.onboarding.ProfileIdCard
import com.mochyy.mochymusic.ui.screens.setup.onboarding.idCardName
import kotlin.math.roundToInt

/** the id card as the Mochy page draws it, for the morph copy that flies into the profile sheet */
@Immutable
data class CardLook(val username: String, val photo: Any?, val cardNumber: String, val joinedText: String)

/**
 * Opens the profile sheet inside [PopupSheetState] out of the Mochy page's ID card.
 * Holding the card morphs it straight into the active profile's row inside the rising sheet, and
 * dismissing the sheet morphs it right back. Pushing Edit / Create / Delete onto the same
 * [PopupSheetState] makes the profile sheet recede cleanly behind them.
 */
@Stable
class ProfileSheetController {
    var isOpen by mutableStateOf(false)
        private set

    internal var handle by mutableStateOf<PopupSheetHandle?>(null)
    internal var from by mutableStateOf(Rect.Zero)
    internal var startTiltX by mutableFloatStateOf(0f)
    internal var startTiltY by mutableFloatStateOf(0f)
    internal var startScale by mutableFloatStateOf(1f)
    internal var cardPhotoLocal by mutableStateOf<Rect?>(null)
    internal var cardNameLocal by mutableStateOf<Offset?>(null)
    internal var look by mutableStateOf<CardLook?>(null)

    /** Layout coordinates of the active profile's row inside the sheet body (untransformed). */
    internal var rowCoords by mutableStateOf<LayoutCoordinates?>(null)

    val presence: Float get() = handle?.presence ?: 0f
    val isCovered: Boolean get() = (handle?.depthAbove ?: 0f) > 0.001f
    val landed: Boolean get() = presence >= 0.998f

    /** Exact resting target rect of the active profile row in root coordinates, immune to sheet translation/scale. */
    internal fun targetRectInRoot(): Rect? {
        val h = handle ?: return null
        val body = h.bodyCoords?.takeIf { it.isAttached } ?: return null
        val row = rowCoords?.takeIf { it.isAttached } ?: return null
        val local = body.localPositionOf(row, Offset.Zero)
        if (local.y < -row.size.height * 0.5f || local.y > body.size.height) return null
        val origin = h.restingOriginInRoot
        return Rect(
            offset = Offset(origin.x + local.x, origin.y + local.y),
            size = row.size.toSize(),
        )
    }

    /** True when the real row inside the sheet should draw instead of the flying morph copy. */
    internal val showRealRow: Boolean
        get() = landed || isCovered || targetRectInRoot() == null

    /** Updates the live card look while open (e.g. right after Edit Profile saves a new name or photo). */
    fun updateLook(updated: CardLook) {
        if (isOpen) look = updated
    }

    /** Opens the profile sheet on [popup], morphing out of the card at [from] (in root coordinates). */
    internal fun open(
        popup: PopupSheetState,
        from: Rect,
        look: CardLook,
        tiltX: Float = 0f,
        tiltY: Float = 0f,
        pressScale: Float = 1f,
        anchors: IdCardAnchors? = null,
    ) {
        if (isOpen) return
        this.from = from
        this.look = look
        this.startTiltX = tiltX
        this.startTiltY = tiltY
        this.startScale = pressScale
        this.rowCoords = null

        val root = anchors?.root?.takeIf { it.isAttached }
        this.cardPhotoLocal = root?.let { r ->
            anchors.photo?.takeIf { it.isAttached }?.let { p -> Rect(r.localPositionOf(p, Offset.Zero), p.size.toSize()) }
        }
        this.cardNameLocal = root?.let { r ->
            anchors.name?.takeIf { it.isAttached }?.let { n -> r.localPositionOf(n, Offset.Zero) }
        }

        isOpen = true
        handle = popup.showWithHandle(
            fullBleed = true,
            surface = Onb.Page,
            onClosed = { closed() },
        ) {
            ProfilesSheetContent(controller = this@ProfileSheetController, popup = popup)
        }
    }

    internal fun closed() {
        isOpen = false
        handle = null
        rowCoords = null
    }
}

val LocalProfileSheet = staticCompositionLocalOf { ProfileSheetController() }

// the id card's own grey, which the sheet's rows share so the flying card never changes colour
internal val ProfileRowSurface = Color(0xFF2F2F2F)
private val CardStripColor = Color(0xFF1B1B1B)
private val RowStripColor = Color(0xFF4F4F4F)
private val CardCorner = 22.dp

/**
 * Overlay drawn above [PopupSheetHost] while the profile sheet opens or closes: morphs the Mochy
 * page's ID card (frame, circular photo, username, right strip, and 3D lean) straight into the
 * active profile's row inside the sheet, and plays the reverse when the sheet dismisses.
 */
@Composable
fun ProfileSheetHost(controller: ProfileSheetController) {
    if (!controller.isOpen) return
    val origin = remember { OriginHolder() }
    Box(Modifier.fillMaxSize().onPlaced { origin.offset = it.positionInRoot() }) {
        FlyingCard(controller, origin)
    }
}

private class OriginHolder {
    var offset by mutableStateOf(Offset.Zero)
}

@Composable
private fun FlyingCard(controller: ProfileSheetController, origin: OriginHolder) {
    val look = controller.look ?: return
    val profiles by Profiles.profiles.collectAsState()
    val activeId by Profiles.activeId.collectAsState()
    val active = profiles.firstOrNull { it.id == activeId } ?: Profiles.active()

    val density = LocalDensity.current
    val from = controller.from
    if (from.width <= 1f || from.height <= 1f) return

    val fromWidthDp = with(density) { from.width.toDp() }
    val fromHeightDp = with(density) { from.height.toDp() }
    val unitDp = fromWidthDp / 332f
    val cardStripWidthPx = with(density) { (unitDp * 40f).toPx() }
    val rowStripWidthPx = with(density) { 22.dp.toPx() }
    val rowPhotoSizePx = with(density) { 50.dp.toPx() }
    val rowPhotoLeftPx = with(density) { 16.dp.toPx() }
    val rowTextLeftPx = with(density) { 86.dp.toPx() }

    val cardPhotoFallback = remember(from, density) {
        with(density) {
            val s = (unitDp * 96f).toPx()
            Rect(
                offset = Offset((unitDp * 22f).toPx(), (from.height - s) / 2f + (unitDp * 6f).toPx()),
                size = Size(s, s),
            )
        }
    }
    val photoFrom = controller.cardPhotoLocal ?: cardPhotoFallback
    val nameFrom = controller.cardNameLocal ?: with(density) {
        Offset(photoFrom.right + (unitDp * 18f).toPx(), from.height * 0.48f)
    }
    val cardNameScale = (unitDp.value * 21f / 16f).coerceIn(0.85f, 2f)
    val displayName = active?.name?.ifBlank { look.username } ?: look.username
    val cardDisplayName = idCardName(displayName)
    val rowDisplayName = displayName.ifBlank { stringResource(R.string.profiles_unnamed) }
    val rowIdText = (active?.cardNumber?.ifBlank { active.id } ?: look.cardNumber).uppercase()

    fun currentTarget(): Rect? = controller.targetRectInRoot()
    fun progress(): Float = controller.presence.coerceIn(0f, 1f)
    fun currentRect(): Rect {
        val target = currentTarget() ?: return from
        return lerp(from, target, progress())
    }

    Box(
        Modifier
            .layout { measurable, constraints ->
                val r = currentRect()
                val w = r.width.roundToInt().coerceAtLeast(1)
                val h = r.height.roundToInt().coerceAtLeast(1)
                val placeable = measurable.measure(Constraints.fixed(w, h))
                layout(constraints.maxWidth, constraints.maxHeight) {
                    placeable.place(
                        (r.left - origin.offset.x).roundToInt(),
                        (r.top - origin.offset.y).roundToInt(),
                    )
                }
            }
            .graphicsLayer {
                val p = progress()
                val visible = !controller.landed && !controller.isCovered && (currentTarget() != null || p <= 0.001f)
                alpha = if (visible) 1f else 0f
                // straighten the card's 3D lean smoothly as it lifts off the Mochy page
                val lean = (1f - p * 1.4f).coerceIn(0f, 1f)
                rotationX = controller.startTiltX * lean
                rotationY = controller.startTiltY * lean
                cameraDistance = 14f * this.density
                // release the brief hold-press dip smoothly into the flight
                val liftScale = lerpF(controller.startScale, 1f, (p * 4f).coerceIn(0f, 1f))
                scaleX = liftScale
                scaleY = liftScale
                shape = RoundedCornerShape(CardCorner)
                clip = true
            }
            .background(ProfileRowSurface),
    ) {
        // 1) Fading ID-card chrome (card number header, "ID CARD OF", joined date) - photo & name fly separately below
        Box(
            Modifier
                .wrapContentSize(Alignment.TopStart, unbounded = true)
                .size(fromWidthDp, fromHeightDp)
                .graphicsLayer {
                    val p = progress()
                    transformOrigin = TransformOrigin(0f, 0f)
                    alpha = (1f - p * 2.4f).coerceIn(0f, 1f)
                },
        ) {
            ProfileIdCard(
                username = displayName,
                photo = look.photo,
                cardNumber = look.cardNumber,
                joinedText = look.joinedText,
                showIdCardOf = true,
                photoAlpha = { 0f },
                nameAlpha = { 0f },
                marqueeRunning = { false },
                showEditHint = true,
            )
        }

        // 2) Right-hand vertical strip: slims from the card's 40*unit dark marquee bar into the row's 22dp grey strip
        Box(
            Modifier
                .align(Alignment.CenterEnd)
                .fillMaxHeight()
                .layout { measurable, constraints ->
                    val stripW = lerpF(cardStripWidthPx, rowStripWidthPx, progress()).roundToInt().coerceAtLeast(1)
                    val p = measurable.measure(constraints.copy(minWidth = stripW, maxWidth = stripW))
                    layout(stripW, p.height) { p.place(0, 0) }
                },
        ) {
            Box(
                Modifier
                    .fillMaxSize()
                    .drawBehind {
                        drawRect(lerpColor(CardStripColor, RowStripColor, progress()))
                    },
            )
            Box(
                Modifier
                    .fillMaxSize()
                    .graphicsLayer { alpha = (1f - progress() * 2.3f).coerceIn(0f, 1f) },
            ) {
                MarqueeStrip(
                    text = stringResource(R.string.onb_card_of_name, cardDisplayName),
                    color = Color(0xFF8A8A8A),
                    background = Color.Transparent,
                    fontSizeSp = unitDp.value * 17f,
                    running = { false },
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }

        // 3) Morphing circular avatar: glides & shrinks smoothly from the card's circle to the row's 50dp circle
        val avatarPicture = look.photo ?: active?.avatarPath?.let { "file://$it" }
        val avatarLetter = displayName.trim().take(1).uppercase()
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .layout { measurable, constraints ->
                    val p = progress()
                    val rowH = currentTarget()?.height ?: from.height
                    val toRect = Rect(
                        offset = Offset(rowPhotoLeftPx, (rowH - rowPhotoSizePx) / 2f),
                        size = Size(rowPhotoSizePx, rowPhotoSizePx),
                    )
                    val r = lerp(photoFrom, toRect, p)
                    val s = r.width.roundToInt().coerceAtLeast(1)
                    val placeable = measurable.measure(Constraints.fixed(s, s))
                    layout(constraints.maxWidth, constraints.maxHeight) {
                        placeable.place(r.left.roundToInt(), r.top.roundToInt())
                    }
                }
                .clip(CircleShape)
                .drawBehind {
                    drawRect(lerpColor(RowStripColor, ProfileLook.Circle, progress()))
                },
        ) {
            if (avatarPicture != null) {
                AsyncImage(
                    model = avatarPicture,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            } else if (avatarLetter.isNotEmpty()) {
                Text(
                    text = avatarLetter,
                    color = ProfileLook.CircleInk,
                    fontSize = 19.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.graphicsLayer { alpha = progress() },
                )
            }
        }

        // 4) Morphing username: glides from the ID card's title spot into the Profile Row's title spot
        Box(
            Modifier
                .offset {
                    val p = progress()
                    val rowH = currentTarget()?.height ?: from.height
                    // matches vertically-centered 2-line column in ProfileRowFace (16sp name + 10sp id)
                    val nameToY = (rowH / 2f) - with(density) { 17.dp.toPx() }
                    IntOffset(
                        lerpF(nameFrom.x, rowTextLeftPx, p).roundToInt(),
                        lerpF(nameFrom.y, nameToY, p).roundToInt(),
                    )
                }
                .widthIn(max = (fromWidthDp - 130.dp).coerceAtLeast(120.dp))
                .graphicsLayer {
                    val p = progress()
                    val s = lerpF(cardNameScale, 1f, p)
                    transformOrigin = TransformOrigin(0f, 0f)
                    scaleX = s
                    scaleY = s
                },
        ) {
            Text(
                text = rowDisplayName,
                color = Color.White,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        // 5) Fading-in row subtitle (profile ID) and lock icon at their exact ProfileRowFace positions
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    alpha = ((progress() - 0.48f) / 0.52f).coerceIn(0f, 1f)
                },
        ) {
            Spacer(Modifier.width(86.dp))
            Column(Modifier.weight(1f)) {
                // reserves exact height of the morphing username line above so subtitle lines up 1:1
                Text(
                    rowDisplayName,
                    color = Color.Transparent,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                )
                Text(
                    rowIdText,
                    color = Onb.Muted,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 0.6.sp,
                    maxLines = 1,
                )
            }
            if (active?.hasPasscode == true) {
                Icon(
                    painterResource(R.drawable.lock),
                    contentDescription = null,
                    tint = Onb.Muted,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(Modifier.width(12.dp))
            }
            Spacer(Modifier.width(22.dp))
        }
    }
}
