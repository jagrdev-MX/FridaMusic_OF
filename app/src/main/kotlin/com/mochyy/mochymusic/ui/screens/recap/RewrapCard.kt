// the year on one card to share: your top song's cover over its own blur, your top five songs and artists, your top four albums, and rewrap with the year

package com.mochyy.mochymusic.ui.screens.recap

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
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
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.allowHardware
import coil3.request.transformations
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.ui.component.PopupSheetState
import com.mochyy.mochymusic.ui.component.SheetPillButton
import com.mochyy.mochymusic.ui.player.BackdropBlurTransformation
import com.mochyy.mochymusic.ui.theme.InterFontFamily
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

// the concept's card is 494 x 816; everything on it is placed on that frame and scaled to the card's real width
private const val CardW = 494f
private const val CardH = 816f
private val CardSlate = Color(0xFF5B6B8F)
private val CardFade = Brush.verticalGradient(0f to CardSlate.copy(alpha = 0.15f), 0.55f to CardSlate.copy(alpha = 0.55f), 1f to CardSlate)

@Composable
internal fun RewrapShareCard(bundle: RewarpBundle, modifier: Modifier = Modifier) {
    BoxWithConstraints(modifier.aspectRatio(CardW / CardH).background(CardSlate)) {
        val density = LocalDensity.current
        val scale = constraints.maxWidth / CardW
        fun dp(v: Float): Dp = with(density) { (v * scale).toDp() }
        fun sp(v: Float): TextUnit = with(density) { (v * scale).toSp() }
        val heading = TextStyle(fontFamily = InterFontFamily, fontWeight = FontWeight.Bold, fontSize = sp(28f), letterSpacing = (-0.04).em, color = Color.White)
        val line = TextStyle(fontFamily = InterFontFamily, fontWeight = FontWeight.SemiBold, fontSize = sp(17f), letterSpacing = (-0.02).em, color = Color.White.copy(alpha = 0.9f))
        val songs = bundle.stats.topSongs.take(5)
        val artists = bundle.stats.topArtists.take(5)
        val albums = bundle.extras.topAlbums

        CardGlow(bundle.heroSong?.thumbnailUrl)

        RecapArtwork(
            url = bundle.heroSong?.thumbnailUrl,
            decodePx = ArtTile,
            shape = RoundedCornerShape(dp(16f)),
            modifier = Modifier.offset(dp(38f), dp(47f)).size(dp(164f)),
        )

        Text(stringResource(R.string.rw_card_top_songs), style = heading, modifier = Modifier.offset(dp(42f), dp(236f)))
        songs.forEachIndexed { i, song ->
            CardRow(
                picture = song.thumbnailUrl, round = false, text = "${i + 1}. ${song.title}", style = line,
                modifier = Modifier.offset(dp(42f), dp(286f + i * 31.5f)).width(dp(210f)), dot = dp(22f), gap = dp(11f), corner = dp(5f),
            )
        }

        Text(stringResource(R.string.rw_card_top_artists), style = heading, modifier = Modifier.offset(dp(280f), dp(240f)))
        artists.forEachIndexed { i, artist ->
            CardRow(
                picture = artist.thumbnailUrl, round = true, text = "${i + 1}. ${artist.name}", style = line,
                modifier = Modifier.offset(dp(280f), dp(290f + i * 31.5f)).width(dp(190f)), dot = dp(22f), gap = dp(11f), corner = dp(11f),
            )
        }

        if (albums.isNotEmpty()) {
            Text(stringResource(R.string.rw_card_top_albums), style = heading, modifier = Modifier.offset(dp(38f), dp(462f)))
            albums.forEachIndexed { i, album ->
                Column(Modifier.offset(dp(38f + i * 122f), dp(509f)).width(dp(104f))) {
                    RecapArtwork(url = album.coverUrl, decodePx = ArtSmall, shape = RoundedCornerShape(dp(14f)), modifier = Modifier.size(dp(104f)))
                    Spacer(Modifier.height(dp(8f)))
                    Text(album.title, style = line.copy(fontSize = sp(15f), fontWeight = FontWeight.Bold), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    album.artist?.let {
                        Text(it, style = line.copy(fontSize = sp(11f), color = Color.White.copy(alpha = 0.6f)), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }

        Icon(
            painter = painterResource(R.drawable.ic_mochy_mark),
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

// the top song blurred far out behind the top of the card, fading into its slate
@Composable
private fun CardGlow(picture: String?) {
    if (picture == null) return
    val context = LocalContext.current
    val request = remember(picture) {
        ImageRequest.Builder(context)
            .data(recapArt(picture))
            .size(96)
            .allowHardware(false)
            .transformations(BackdropBlurTransformation(radiusPx = 6))
            .build()
    }
    AsyncImage(
        model = request,
        contentDescription = null,
        contentScale = ContentScale.Crop,
        modifier = Modifier
            .fillMaxWidth()
            .fillMaxHeight(0.62f)
            .graphicsLayer { alpha = 0.7f }
            .drawWithContent {
                drawContent()
                drawRect(CardFade)
            },
    )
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
    Column(Modifier.fillMaxWidth().padding(bottom = 12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.fillMaxWidth(0.78f).widthIn(max = 320.dp).clip(RoundedCornerShape(26.dp))) {
            RewrapShareCard(
                bundle,
                Modifier
                    .fillMaxSize()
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
            onClick = {
                busy = true
                status = null
                scope.launch {
                    val saved = try {
                        exportRecapPhoto(context, capture, "rewrap-${bundle.year}-card")
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Throwable) {
                        status = R.string.rc_new_export_failed
                        false
                    }
                    if (saved) status = R.string.rc_new_export_saved
                    busy = false
                }
            },
        )
        status?.let {
            Spacer(Modifier.height(10.dp))
            Text(stringResource(it), color = Color.White.copy(alpha = 0.6f), fontFamily = InterFontFamily, fontSize = 13.sp)
        }
    }
}
