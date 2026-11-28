// VideoPickerSheet.kt

package com.mochyy.mochymusic.ui.menu.songedit

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.mochyy.mochymusic.backend.CatalogBackend
import com.mochyy.mochymusic.module.catalog.SongItem
import com.mochyy.mochymusic.LocalDatabase
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.songedit.SongEditSaver
import com.mochyy.mochymusic.songedit.SongEdits
import com.mochyy.mochymusic.ui.component.LocalMenuState
import com.mochyy.mochymusic.ui.component.PopupSheetHandle
import com.mochyy.mochymusic.ui.component.PopupSheetState
import com.mochyy.mochymusic.ui.component.RemoteFocus
import com.mochyy.mochymusic.ui.component.SheetPillButton
import com.mochyy.mochymusic.ui.component.SheetSearchField
import com.mochyy.mochymusic.ui.player.menu.MenuRowSurface
import com.mochyy.mochymusic.ui.theme.InterFontFamily
import com.mochyy.mochymusic.utils.makeTimeString
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.mochyy.mochymusic.ui.component.sheetHandleRoom

private const val SearchSettleMs = 400L

// what the song's video should be: whatever mochy finds, none at all, or one picked here
internal sealed interface VideoChoice {
    data object Auto : VideoChoice
    data object None : VideoChoice
    data class Picked(val videoId: String) : VideoChoice
}

@Stable
private class VideoPickState(
    query: String,
    val startChoice: VideoChoice,
    val showSongOptions: Boolean = true,
    val subtitle: String? = null,
    val earlierTitle: String? = null,
) {
    var query by mutableStateOf(query)
    var choice by mutableStateOf(startChoice)
    var pickedTitle by mutableStateOf(earlierTitle)
    val results = mutableStateListOf<SongItem>()
    var searching by mutableStateOf(false)
    var busy by mutableStateOf(false)
}

/**
 * Reuses the YouTube video search & selector sheet inside any [PopupSheetState] (such as Song Share's dialog)
 * without touching the song's saved video override. [onPick] runs while the sheet is locked; return true to close.
 */
internal fun PopupSheetState.showYouTubeVideoPicker(
    initialQuery: String,
    currentVideoId: String? = null,
    currentTitle: String? = null,
    subtitle: String? = null,
    onPick: suspend (videoId: String, title: String) -> Boolean,
): PopupSheetHandle {
    val start = currentVideoId?.let { VideoChoice.Picked(it) } ?: VideoChoice.None
    val state = VideoPickState(
        query = initialQuery,
        startChoice = start,
        showSongOptions = false,
        subtitle = subtitle,
        earlierTitle = currentTitle,
    )
    val handle = arrayOfNulls<PopupSheetHandle>(1)
    handle[0] = showWithHandle(
        buttonBar = {
            val scope = rememberCoroutineScope()
            val picked = state.choice as? VideoChoice.Picked
            SheetPillButton(
                text = stringResource(R.string.video_pick_next),
                enabled = !state.busy && picked != null,
                onClick = {
                    val chosen = state.choice as? VideoChoice.Picked ?: return@SheetPillButton
                    state.busy = true
                    handle[0]?.setLocked(true)
                    scope.launch {
                        val title = state.pickedTitle
                            ?: state.results.firstOrNull { it.id == chosen.videoId }?.title
                            ?: ""
                        val done = runCatching { onPick(chosen.videoId, title) }.getOrDefault(false)
                        handle[0]?.setLocked(false)
                        if (done) {
                            handle[0]?.dismiss()
                        } else {
                            state.busy = false
                        }
                    }
                },
            )
        },
    ) {
        VideoPickerContent(state)
    }
    return requireNotNull(handle[0])
}

// "select video" from the mock: pick the right youtube video for a song, or none, for its cover video and the video mode; opens over whatever asked for it
@Composable
fun VideoPickerSheet(songId: String, title: String, artist: String, onDismiss: () -> Unit) {
    val menuState = LocalMenuState.current
    val database = LocalDatabase.current
    val currentOnDismiss by rememberUpdatedState(onDismiss)

    DisposableEffect(menuState, songId) {
        val edit = SongEdits.of(songId)
        val start = when {
            edit?.noVideo == true -> VideoChoice.None
            edit?.videoId != null -> VideoChoice.Picked(edit.videoId)
            else -> VideoChoice.Auto
        }
        val state = VideoPickState("$title $artist".trim(), start)
        val handle = arrayOfNulls<PopupSheetHandle>(1)
        var closed = false
        handle[0] = menuState.showWithHandle(
            buttonBar = {
                val scope = rememberCoroutineScope()
                SheetPillButton(
                    text = stringResource(R.string.video_pick_next),
                    enabled = !state.busy,
                    onClick = {
                        val choice = state.choice
                        if (choice == state.startChoice) {
                            handle[0]?.dismiss()
                            return@SheetPillButton
                        }
                        state.busy = true
                        handle[0]?.setLocked(true)
                        scope.launch {
                            SongEditSaver.setVideo(
                                database = database,
                                songId = songId,
                                videoId = (choice as? VideoChoice.Picked)?.videoId,
                                noVideo = choice == VideoChoice.None,
                            )
                            handle[0]?.setLocked(false)
                            handle[0]?.dismiss()
                        }
                    },
                )
            },
            onClosed = {
                closed = true
                currentOnDismiss()
            },
        ) {
            VideoPickerContent(state)
        }
        onDispose { if (!closed) handle[0]?.dismiss() }
    }
}

@Composable
private fun VideoPickerContent(state: VideoPickState) {
    LaunchedEffect(state.query) {
        val text = state.query.trim()
        if (text.isEmpty()) {
            state.results.clear()
            return@LaunchedEffect
        }
        delay(SearchSettleMs)
        state.searching = true
        val found = withContext(Dispatchers.IO) {
            CatalogBackend.search(text, com.mochyy.mochymusic.module.catalog.SearchFilter.FILTER_VIDEO).getOrNull()?.items.orEmpty().filterIsInstance<SongItem>()
        }
        state.results.clear()
        state.results.addAll(found)
        state.searching = false
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(top = sheetHandleRoom() + 8.dp, bottom = 12.dp),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(46.dp)
                .clip(CircleShape)
                .background(Color.White.copy(alpha = 0.85f)),
        ) {
            Icon(
                painter = painterResource(R.drawable.slow_motion_video),
                contentDescription = null,
                tint = Color.Black,
                modifier = Modifier.size(24.dp),
            )
        }
        Spacer(Modifier.height(16.dp))
        Text(
            text = stringResource(R.string.video_pick_title),
            color = Color.White,
            fontFamily = InterFontFamily,
            fontSize = 30.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = (-0.04).em,
        )
        Text(
            text = state.subtitle ?: stringResource(R.string.video_pick_subtitle),
            color = Color.White.copy(alpha = 0.55f),
            fontFamily = InterFontFamily,
            fontSize = 19.sp,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = (-0.03).em,
        )
        Spacer(Modifier.height(22.dp))
        SheetSearchField(
            value = state.query,
            onValueChange = { state.query = it },
            placeholder = stringResource(R.string.video_pick_search),
        )
        Spacer(Modifier.height(12.dp))

        if (state.showSongOptions) {
            ChoiceRow(
                title = stringResource(R.string.video_pick_auto),
                detail = stringResource(R.string.video_pick_auto_desc),
                picked = state.choice == VideoChoice.Auto,
                onClick = { state.choice = VideoChoice.Auto },
            )
            Spacer(Modifier.height(8.dp))
            ChoiceRow(
                title = stringResource(R.string.video_pick_none),
                detail = stringResource(R.string.video_pick_none_desc),
                picked = state.choice == VideoChoice.None,
                onClick = { state.choice = VideoChoice.None },
            )
        }

        // the video picked before, even when this search doesn't bring it up
        val earlier = state.startChoice as? VideoChoice.Picked
        if (earlier != null && state.results.none { it.id == earlier.videoId }) {
            Spacer(Modifier.height(8.dp))
            VideoRow(
                thumbnail = "https://i.ytimg.com/vi/${earlier.videoId}/mqdefault.jpg",
                title = state.earlierTitle?.takeIf { it.isNotBlank() } ?: stringResource(R.string.song_edit_video_picked),
                detail = null,
                picked = state.choice == earlier,
                onClick = {
                    state.choice = earlier
                    state.pickedTitle = state.earlierTitle
                },
            )
        }
        if (state.searching && state.results.isEmpty()) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.fillMaxWidth().padding(vertical = 24.dp),
            ) {
                CircularProgressIndicator(
                    color = Color.White.copy(alpha = 0.7f),
                    strokeWidth = 2.dp,
                    modifier = Modifier.size(22.dp),
                )
            }
        }
        for (video in state.results) {
            Spacer(Modifier.height(8.dp))
            val choice = VideoChoice.Picked(video.id)
            VideoRow(
                thumbnail = video.thumbnail,
                title = video.title,
                detail = listOfNotNull(
                    video.artists.joinToString { it.name }.takeIf { it.isNotBlank() },
                    video.duration?.let { makeTimeString(it * 1000L) },
                ).joinToString(" · "),
                picked = state.choice == choice,
                onClick = {
                    state.choice = choice
                    state.pickedTitle = video.title
                },
            )
        }
        if (!state.searching && state.results.isEmpty() && state.query.isNotBlank()) {
            Text(
                text = stringResource(R.string.video_pick_nothing),
                color = Color.White.copy(alpha = 0.5f),
                fontSize = 13.sp,
                modifier = Modifier.padding(start = 4.dp, top = 14.dp),
            )
        }
    }
}

private val PickedRow = lerp(MenuRowSurface, Color.White, 0.12f)

@Composable
private fun ChoiceRow(title: String, detail: String, picked: Boolean, onClick: () -> Unit) {
    PickRow(picked = picked, onClick = onClick) {
        Column(modifier = Modifier.weight(1f).padding(horizontal = 6.dp, vertical = 4.dp)) {
            Text(text = title, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            Text(text = detail, color = Color.White.copy(alpha = 0.55f), fontSize = 12.sp)
        }
    }
}

// the mock's result row: the video's picture, then its title and channel
@Composable
private fun VideoRow(thumbnail: String?, title: String, detail: String?, picked: Boolean, onClick: () -> Unit) {
    PickRow(picked = picked, onClick = onClick) {
        AsyncImage(
            model = thumbnail,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .width(112.dp)
                .aspectRatio(16f / 9f)
                .clip(RoundedCornerShape(12.dp))
                .background(Color.White.copy(alpha = 0.08f)),
        )
        Spacer(Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                color = Color.White,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (!detail.isNullOrBlank()) {
                Text(
                    text = detail,
                    color = Color.White.copy(alpha = 0.55f),
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun PickRow(picked: Boolean, onClick: () -> Unit, content: @Composable RowScope.() -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(if (picked) PickedRow else MenuRowSurface)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = RemoteFocus,
                onClick = onClick,
            )
            .padding(10.dp),
    ) {
        content()
        if (picked) {
            Spacer(Modifier.width(10.dp))
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(22.dp)
                    .clip(CircleShape)
                    .background(Color.White),
            ) {
                Icon(
                    painter = painterResource(R.drawable.check),
                    contentDescription = null,
                    tint = Color.Black,
                    modifier = Modifier.size(14.dp),
                )
            }
        }
    }
}
