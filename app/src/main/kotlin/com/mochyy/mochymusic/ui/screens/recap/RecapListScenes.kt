// RecapListScenes.kt

package com.mochyy.mochymusic.ui.screens.recap

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mochyy.mochymusic.R

@Immutable
private class Ranked(val name: String, val picture: String?)

@Composable
internal fun TopArtistsListScene(bundle: RecapBundle, progress: () -> Float) {
    val story = bundle.story
    val rows = remember(story) { story.artists.take(8).map { Ranked(it.name, it.thumbnailUrl) } }
    val bottom = remember(story) {
        val fromArtists = story.artists.mapNotNull { it.topSong?.thumbnailUrl ?: it.thumbnailUrl }
        (fromArtists + story.songs.mapNotNull { it.thumbnailUrl }).distinct().take(3)
    }
    RankedScene(
        title = stringResource(R.string.rc_new_artist_label),
        rows = rows,
        withPictures = true,
        bottom = bottom,
        bottomShape = { m -> cachedRecapCornerShape(m.s(24f)) },
        progress = progress,
    )
}

@Composable
internal fun TopGenresListScene(bundle: RecapBundle, progress: () -> Float) {
    val rows = remember(bundle.genres) { bundle.genres.take(8).map { Ranked(it.name, null) } }
    val bottom = remember(bundle.story) { bundle.story.artists.take(3).map { it.thumbnailUrl } }
    RankedScene(
        title = stringResource(R.string.rc_new_genre_label),
        rows = rows,
        withPictures = false,
        bottom = bottom,
        bottomShape = { CircleShape },
        progress = progress,
    )
}

@Composable
private fun RankedScene(
    title: String,
    rows: List<Ranked>,
    withPictures: Boolean,
    bottom: List<String?>,
    bottomShape: (Mock) -> Shape,
    progress: () -> Float,
) {
    val density = LocalDensity.current
    val muted = Color.White.copy(alpha = 0.7f)
    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val m = Mock(constraints.maxWidth.toFloat(), constraints.maxHeight.toFloat())

        Column(
            modifier = Modifier
                .placeFree()
                .graphicsLayer {
                    val enter = smoothSeg(progress(), 0f, 0.22f)
                    translationX = m.x(44f)
                    translationY = m.y(102f) + (1f - enter) * 24.dp.toPx()
                    alpha = enter
                    motionBlur((1f - enter) * 10f)
                },
        ) {
            Text(stringResource(R.string.rc_new_top), style = editorialText(36f), maxLines = 1, softWrap = false)
            Text(title, style = editorialText(30f, color = muted), maxLines = 1, softWrap = false)
        }

        // the number's column is as wide as the gap to the picture (or the name) in the concept
        val numberWidth = with(density) { m.s(if (withPictures) 66f else 58f).toDp() }
        val avatar = with(density) { m.s(33f).toDp() }
        val nameGap = with(density) { m.s(15f).toDp() }
        val nameMax = with(density) { (m.w - m.x(if (withPictures) 158f else 102f) - m.x(36f)).toDp() }
        rows.forEachIndexed { i, row ->
            key(i) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .placeFree()
                        .graphicsLayer {
                            val start = 0.06f + i * 0.045f
                            val enter = smoothSeg(progress(), start, start + 0.26f)
                            translationX = m.x(44f) + (1f - enter) * m.w * 0.16f
                            translationY = m.y(238f + i * 55f) - size.height / 2f + (1f - enter) * 12.dp.toPx()
                            alpha = enter
                        },
                ) {
                    Box(modifier = Modifier.width(numberWidth)) {
                        Text(
                            text = "#${i + 1}",
                            style = editorialText(26f, color = muted).copy(fontFeatureSettings = "tnum"),
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                    if (withPictures) {
                        RecapArtwork(url = row.picture, decodePx = ArtSmall, shape = CircleShape, modifier = Modifier.size(avatar))
                        Spacer(Modifier.width(nameGap))
                    }
                    Text(
                        text = row.name,
                        style = editorialText(15f, trackingEm = -0.02f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.widthIn(max = nameMax),
                    )
                }
            }
        }

        val side = m.s(184f)
        val sideDp = with(density) { side.toDp() }
        val shape = bottomShape(m)
        bottom.forEachIndexed { i, url ->
            key("bottom$i") {
                RecapArtwork(
                    url = url,
                    decodePx = ArtTile,
                    shape = shape,
                    modifier = Modifier
                        .requiredSize(sideDp, sideDp)
                        .placeOrigin()
                        .graphicsLayer {
                            val enter = smoothSeg(progress(), 0.18f + i * 0.06f, 0.52f + i * 0.06f)
                            translationX = m.x(-102f + i * 200f)
                            translationY = m.y(728f) + (1f - enter) * m.h * 0.22f
                            val sc = 0.9f + 0.1f * enter
                            scaleX = sc
                            scaleY = sc
                            alpha = enter
                        },
                )
            }
        }
    }
}
