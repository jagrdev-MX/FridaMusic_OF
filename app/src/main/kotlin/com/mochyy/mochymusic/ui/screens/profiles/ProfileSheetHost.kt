// ProfileSheetHost.kt

package com.mochyy.mochymusic.ui.screens.profiles

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import com.mochyy.mochymusic.profiles.Profiles
import com.mochyy.mochymusic.ui.player.menu.MenuSheetSurface
import com.mochyy.mochymusic.ui.screens.recap.Emphasized
import com.mochyy.mochymusic.ui.screens.setup.onboarding.ProfileIdCard
import kotlin.math.roundToInt

/** the id card as the Mochy page draws it, for the copy that flies into the sheet */
@Immutable
data class CardLook(val username: String, val photo: Any?, val cardNumber: String, val joinedText: String)

/** opens the profile sheet out of the id card; the Mochy page hides its card while this is open */
@Stable
class ProfileSheetController {
    var isOpen by mutableStateOf(false)
        private set

    internal var from = Rect.Zero
    internal var look: CardLook? = null

    // the open profile's row inside the sheet, written as the sheet moves, read only while drawing the flight
    internal var target = Rect.Zero

    /** how far the sheet is in, 0 closed and 1 open; the card's flight follows it both ways */
    internal val reveal = mutableFloatStateOf(0f)

    val landed: Boolean get() = reveal.floatValue >= 0.999f

    /** [from] is where the card sits on screen, in the window's own coordinates */
    fun open(from: Rect, look: CardLook) {
        if (isOpen) return
        this.from = from
        this.look = look
        target = Rect.Zero
        reveal.floatValue = 0f
        isOpen = true
    }

    internal fun closed() {
        isOpen = false
    }
}

val LocalProfileSheet = staticCompositionLocalOf { ProfileSheetController() }

// the id card's own grey, which the sheet's rows share so the flying card never changes colour
internal val ProfileRowSurface = Color(0xFF2F2F2F)
private val CardCorner = 22.dp

/** the profile sheet, with the id card flying from the Mochy page into its row and back */
@Composable
fun ProfileSheetHost(controller: ProfileSheetController) {
    if (!controller.isOpen) return
    val origin = remember { OriginHolder() }
    Box(Modifier.fillMaxSize().onPlaced { origin.offset = it.positionInRoot() }) {
        MenuSheetSurface(
            onDismiss = controller::closed,
            wrapHeight = true,
            fullDetent = 0.94f,
            revealProvider = { controller.reveal.floatValue = it },
        ) { _ -> ProfilesSheetContent(controller) }
        FlyingCard(controller, origin)
    }
}

private class OriginHolder {
    var offset = Offset.Zero
}

// the card shrinks from its spot on the page into the row, its face fading into the row's as it goes
@Composable
private fun FlyingCard(controller: ProfileSheetController, origin: OriginHolder) {
    val look = controller.look ?: return
    val density = LocalDensity.current
    val from = controller.from
    val fromWidth = with(density) { from.width.toDp() }
    val fromHeight = with(density) { from.height.toDp() }
    val active = Profiles.active()
    fun progress(): Float = if (controller.target == Rect.Zero) 0f else Emphasized.transform(controller.reveal.floatValue)
    fun rect(): Rect = lerp(from, controller.target, progress())

    Box(
        Modifier
            .layout { measurable, constraints ->
                val r = rect()
                val placeable = measurable.measure(Constraints.fixed(r.width.roundToInt().coerceAtLeast(1), r.height.roundToInt().coerceAtLeast(1)))
                layout(constraints.maxWidth, constraints.maxHeight) {
                    placeable.place((r.left - origin.offset.x).roundToInt(), (r.top - origin.offset.y).roundToInt())
                }
            }
            .graphicsLayer {
                // once it's landed the real row takes over, so the copy never draws on top of it
                alpha = if (controller.landed) 0f else 1f
                shape = RoundedCornerShape(CardCorner)
                clip = true
            }
            .background(ProfileRowSurface),
    ) {
        Box(
            Modifier
                .wrapContentSize(Alignment.TopStart, unbounded = true)
                .size(fromWidth, fromHeight)
                .graphicsLayer {
                    val t = progress()
                    transformOrigin = TransformOrigin(0f, 0f)
                    val scale = if (from.width > 0f) rect().width / from.width else 1f
                    scaleX = scale
                    scaleY = scale
                    alpha = (1f - t * 1.8f).coerceIn(0f, 1f)
                },
        ) {
            ProfileIdCard(
                username = look.username,
                photo = look.photo,
                cardNumber = look.cardNumber,
                joinedText = look.joinedText,
                showIdCardOf = true,
                // the copy is see-through once landed, its side strip stops scrolling with it
                marqueeRunning = { !controller.landed },
            )
        }
        val target = controller.target
        if (target != Rect.Zero && active != null) {
            Box(
                Modifier
                    .wrapContentSize(Alignment.TopStart, unbounded = true)
                    .size(with(density) { target.width.toDp() }, with(density) { target.height.toDp() })
                    .graphicsLayer {
                        val t = progress()
                        transformOrigin = TransformOrigin(0f, 0f)
                        val scale = rect().width / target.width
                        scaleX = scale
                        scaleY = scale
                        alpha = ((t - 0.35f) / 0.65f).coerceIn(0f, 1f)
                    },
            ) {
                ProfileRowFace(active, photo = look.photo)
            }
        }
    }
}
