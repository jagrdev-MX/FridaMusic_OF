// the year on one card to share: your top song's cover streaked across the top and fading into its own colour, your minutes, your top five songs and artists, your top four albums, and rewrap with the year

package com.mochyy.mochymusic.ui.screens.recap

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.core.graphics.ColorUtils
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.constants.UsernameKey
import com.mochyy.mochymusic.ui.component.PopupSheetState
import com.mochyy.mochymusic.ui.component.SheetPillButton
import com.mochyy.mochymusic.ui.theme.InterFontFamily
import com.mochyy.mochymusic.utils.rememberPreference
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

// the concept's card is 494 x 816; everything on it is placed on that frame and scaled to the card's real width
private const val CardW = 494f
private const val CardH = 816f

// the concept's slate, until the cover's own colour is read
private val CardSlate = Color(0xFF5B6B8F)

// how much of the card the streaked cover covers from the top, and how strongly
private const val GlowShare = 0.72f
private const val GlowAlpha = 0.9f

// the brightest a card colour may be with white text on it, about the concept slate's
private const val MaxCardLuminance = 0.16

// the room beside the cover for the minutes, and the size they take with four digits
private const val MinutesWidth = 215f
private const val MinutesSize = 78f

@Composable
internal fun RewrapShareCard(bundle: RewarpBundle, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val cover = bundle.heroSong?.thumbnailUrl
    // the card takes its colour from the top song's cover; a cover that can't be read keeps the slate, not the monthly recap's red
    val tone by produceState<Color?>(null, cover) {
        val palette = cover?.let { RecapPalettes.extract(context, it) }
        value = palette?.takeIf { it !== RecapPalette.Fallback }?.let { cardTone(it.c0) }
    }
    val base = animateColorAsState(tone ?: CardSlate, tween(500), label = "rewrapCardTone")
    val (username) = rememberPreference(UsernameKey, "")
    val minutes = remember(bundle.totalMinutes) { formatNumber(bundle.totalMinutes) }

    BoxWithConstraints(
        modifier
            .aspectRatio(CardW / CardH)
            .drawBehind {
                val top = base.value
                drawRect(Brush.verticalGradient(0f to top, 1f to lerp(top, Color.Black, 0.14f)))
            },
    ) {
        val density = LocalDensity.current
        val scale = constraints.maxWidth / CardW
        fun dp(v: Float): Dp = with(density) { (v * scale).toDp() }
        fun sp(v: Float): TextUnit = with(density) { (v * scale).toSp() }
        val heading = TextStyle(fontFamily = InterFontFamily, fontWeight = FontWeight.Bold, fontSize = sp(28f), letterSpacing = (-0.04).em, color = Color.White)
        val line = TextStyle(fontFamily = InterFontFamily, fontWeight = FontWeight.SemiBold, fontSize = sp(17f), letterSpacing = (-0.02).em, color = Color.White.copy(alpha = 0.9f))
        val songs = bundle.stats.topSongs.take(5)
        val artists = bundle.stats.topArtists.take(5)
        val albums = bundle.extras.topAlbums

        CardGlow(cover) { base.value }

        RecapArtwork(
            url = cover,
            decodePx = ArtTile,
            shape = RoundedCornerShape(dp(16f)),
            modifier = Modifier.offset(dp(38f), dp(47f)).size(dp(164f)),
        )

        val name = username.trim()
        Text(
            text = if (name.isEmpty()) stringResource(R.string.rw_card_yearly) else stringResource(R.string.rw_card_user_yearly, name),
            style = heading.copy(fontSize = sp(18f), letterSpacing = (-0.02).em),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.offset(dp(243f), dp(65f)).width(dp(MinutesWidth)),
        )
        // sat on the same baseline whatever its size, so a long number shrinks without drifting up
        val minutesSize = minutesSizeFor(minutes)
        Text(
            text = minutes,
            style = heading.copy(fontSize = sp(minutesSize), letterSpacing = (-0.05).em),
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.offset(dp(241f), dp(158f - 0.97f * minutesSize)).width(dp(MinutesWidth)),
        )
        Text(
            text = stringResource(R.string.rw_card_minutes_listened),
            style = line.copy(fontSize = sp(15f), color = Color.White.copy(alpha = 0.7f)),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.offset(dp(243f), dp(164f)).width(dp(MinutesWidth)),
        )

        Text(stringResource(R.string.rw_card_top_songs), style = heading.copy(fontSize = sp(25f)), maxLines = 1,
            overflow = TextOverflow.Ellipsis, modifier = Modifier.offset(dp(42f), dp(236f)).width(dp(210f)))
        songs.forEachIndexed { i, song ->
            CardRow(
                picture = song.thumbnailUrl, round = false, text = "${i + 1}. ${song.title}", style = line,
                modifier = Modifier.offset(dp(42f), dp(286f + i * 31.5f)).width(dp(210f)), dot = dp(22f), gap = dp(11f), corner = dp(5f),
            )
        }

        Text(stringResource(R.string.rw_card_top_artists), style = heading.copy(fontSize = sp(25f)), maxLines = 1,
            overflow = TextOverflow.Ellipsis, modifier = Modifier.offset(dp(280f), dp(240f)).width(dp(180f)))
        artists.forEachIndexed { i, artist ->
            CardRow(
                picture = artist.thumbnailUrl, round = true, text = "${i + 1}. ${artist.name}", style = line,
                modifier = Modifier.offset(dp(280f), dp(290f + i * 31.5f)).width(dp(190f)), dot = dp(22f), gap = dp(11f), corner = dp(11f),
            )
        }

        if (albums.isNotEmpty()) {
            Text(stringResource(R.string.rw_card_top_albums), style = heading.copy(fontSize = sp(25f)), maxLines = 1,
                overflow = TextOverflow.Ellipsis, modifier = Modifier.offset(dp(38f), dp(462f)).width(dp(420f)))
            albums.take(4).forEachIndexed { i, album ->
                Column(Modifier.offset(dp(38f + i * 107f), dp(509f)).width(dp(94f))) {
                    RecapArtwork(url = album.coverUrl, decodePx = ArtSmall, shape = RoundedCornerShape(dp(14f)), modifier = Modifier.size(dp(94f)))
                    Spacer(Modifier.height(dp(8f)))
                    Text(album.title, style = line.copy(fontSize = sp(15f), fontWeight = FontWeight.Bold), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    album.artist?.let {
                        Text(it, style = line.copy(fontSize = sp(11f), color = Color.White.copy(alpha = 0.6f)), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }

        Icon(
            painter = painterResource(R.drawable.frida_mark),
            contentDescription = null,
            tint = Color.White.copy(alpha = 0.85f),
            modifier = Modifier.offset(dp(40f), dp(732f)).size(dp(34f), dp(37f)),
        )
        Column(
            horizontalAlignment = Alignment.End,
            modifier = Modifier.align(Alignment.BottomEnd).padding(end = dp(36f), bottom = dp(22f)),
        ) {
            Text(stringResource(R.string.rw_card_brand), style = heading.copy(fontSize = sp(16f), color = Color.White.copy(alpha = 0.72f)))
            Text((bundle.year % 100).toString().padStart(2, '0'), style = heading.copy(fontSize = sp(66f), lineHeight = sp(66f), letterSpacing = (-0.05).em))
        }
    }
}

// the top song's cover streaked sideways across the top of the card, fading into the card's colour
@Composable
private fun CardGlow(picture: String?, base: () -> Color) {
    if (picture == null) return
    val context = LocalContext.current
    val streak by produceState<ImageBitmap?>(null, picture) {
        value = loadCardStreak(context, picture)?.asImageBitmap()
    }
    val shown = animateFloatAsState(if (streak != null) 1f else 0f, tween(500), label = "rewrapCardGlow")
    val image = streak ?: return
    Image(
        bitmap = image,
        contentDescription = null,
        contentScale = ContentScale.Crop,
        modifier = Modifier
            .fillMaxWidth()
            .fillMaxHeight(GlowShare)
            // the picture and its fade each drawn at the glow's alpha, no layer of their own
            .graphicsLayer {
                alpha = shown.value * GlowAlpha
                compositingStrategy = CompositingStrategy.ModulateAlpha
            }
            .drawWithContent {
                drawContent()
                val tone = base()
                drawRect(Brush.verticalGradient(0f to tone.copy(alpha = 0.1f), 0.5f to tone.copy(alpha = 0.45f), 1f to tone))
            },
    )
}

// the cover's colour at about the concept slate's lightness and a little calmer, darkened until white text stays readable on it
private fun cardTone(main: Color): Color {
    val hsl = FloatArray(3)
    ColorUtils.colorToHSL(main.toArgb(), hsl)
    // a grey cover stays grey instead of getting a made-up hue
    if (hsl[1] >= 0.08f) hsl[1] = (hsl[1] * 0.8f).coerceIn(0.16f, 0.5f)
    hsl[2] = 0.46f
    var argb = ColorUtils.HSLToColor(hsl)
    while (ColorUtils.calculateLuminance(argb) > MaxCardLuminance && hsl[2] > 0.2f) {
        hsl[2] -= 0.03f
        argb = ColorUtils.HSLToColor(hsl)
    }
    return Color(argb)
}

// the concept's size for four digits, smaller for a longer number so it never runs off the card
private fun minutesSizeFor(text: String): Float {
    val digits = text.count { it.isDigit() }
    // inter's digits are about 0.62 wide and a separator 0.3, each pulled in by the tight letter spacing
    val widthEm = digits * 0.62f + (text.length - digits) * 0.3f - text.length * 0.05f
    return minOf(MinutesSize, MinutesWidth / widthEm.coerceAtLeast(1f))
}

// a little cover or face and "1. name" beside it
@Composable
private fun CardRow(picture: String?, round: Boolean, text: String, style: TextStyle, modifier: Modifier, dot: Dp, gap: Dp, corner: Dp) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        RecapArtwork(url = picture, decodePx = ArtSmall, shape = if (round) CircleShape else RoundedCornerShape(corner), modifier = Modifier.size(dot))
        Spacer(Modifier.width(gap))
        Text(text, style = style, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** the year card in a sheet, with one button that shares exactly the card on screen as a picture */
internal fun PopupSheetState.showRewrapCard(bundle: RewarpBundle) {
    show { RewrapCardSheet(bundle) }
}

@Composable
private fun RewrapCardSheet(bundle: RewarpBundle) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val capture = rememberGraphicsLayer()
    var busy by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf<Int?>(null) }
    var exportJob by remember { mutableStateOf<Job?>(null) }
    fun export(share: Boolean) {
        if (busy) return
        busy = true
        status = null
        exportJob = scope.launch {
            try {
                val done = exportRecapPhoto(context, capture, "rewrap-${bundle.year}-card",
                    saveImage = !share, shareImage = share)
                status = if (!done) R.string.rc_new_export_failed else if (share) R.string.rw_card_ready_to_share else R.string.rc_new_export_saved
            } catch (_: CancellationException) {
                status = null
            } catch (_: Throwable) {
                status = R.string.rc_new_export_failed
            } finally {
                busy = false
                exportJob = null
            }
        }
    }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val cardWidth = minOf(maxWidth * 0.78f, 320.dp, maxHeight * 0.65f * (CardW / CardH))
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(bottom = 12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.width(cardWidth).aspectRatio(CardW / CardH).clip(RoundedCornerShape(26.dp))) {
            RewrapShareCard(
                bundle,
                Modifier
                    .fillMaxWidth()
                    // recorded inside the rounding, so the shared picture keeps its square corners
                    .drawWithContent {
                        capture.record { this@drawWithContent.drawContent() }
                        drawLayer(capture)
                    },
            )
        }
        Spacer(Modifier.height(18.dp))
        SheetPillButton(
            text = stringResource(if (busy) R.string.rw_card_sharing else R.string.rw_card_share),
            enabled = !busy,
            onClick = { export(share = true) },
        )
        Spacer(Modifier.height(10.dp))
        SheetPillButton(text = stringResource(R.string.rw_card_save), enabled = !busy,
            onClick = { export(share = false) })
        if (busy) {
            Spacer(Modifier.height(10.dp))
            SheetPillButton(text = stringResource(R.string.rc_new_export_cancel), onClick = { exportJob?.cancel() })
        }
        status?.let {
            Spacer(Modifier.height(10.dp))
            Text(stringResource(it), color = Color.White.copy(alpha = 0.6f), fontFamily = InterFontFamily, fontSize = 13.sp)
        }
        }
    }
}
