// DuplicateSongsSheet.kt

package com.mochyy.mochymusic.ui.menu

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.mochyy.mochymusic.App
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.db.MusicDatabase
import com.mochyy.mochymusic.db.entities.Playlist
import com.mochyy.mochymusic.db.entities.PlaylistSong
import com.mochyy.mochymusic.ui.component.PopupSheetHandle
import com.mochyy.mochymusic.ui.component.PopupSheetState
import com.mochyy.mochymusic.ui.component.SheetIcon
import com.mochyy.mochymusic.ui.component.SheetLabel
import com.mochyy.mochymusic.ui.component.SheetOptionRow
import com.mochyy.mochymusic.ui.component.SheetPillButton
import com.mochyy.mochymusic.ui.component.TopToaster
import com.mochyy.mochymusic.ui.component.sheetHandleRoom
import com.mochyy.mochymusic.ui.player.menu.MenuRowSurface
import com.mochyy.mochymusic.ui.utils.resize
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import timber.log.Timber

// shared by the list and the pinned button, which compose apart
private class DuplicateReview {
    var groups by mutableStateOf<List<DuplicateGroup>?>(null)
    val picked = mutableStateMapOf<Int, Boolean>()
    var busy by mutableStateOf(false)

    // every song keeps at least one copy, so the last unticked row of a group can't be ticked
    fun toggle(group: DuplicateGroup, rowId: Int) {
        if (picked.remove(rowId) != null) return
        if (group.rows.count { it.song.map.id !in picked } > 1) picked[rowId] = true
    }
}

// opens over the playlist menu: each song that's in here more than once, its extra copies ticked, and remove takes the ticked ones out (on youtube too for a synced playlist)
fun PopupSheetState.showDuplicateSongsSheet(
    playlist: Playlist,
    songs: List<PlaylistSong>,
    database: MusicDatabase,
    context: Context,
) {
    val appContext = context.applicationContext
    val review = DuplicateReview()
    var sheet: PopupSheetHandle? = null
    sheet = showWithHandle(
        buttonBar = {
            val groups = review.groups
            val count = review.picked.size
            val nothingFound = groups?.isEmpty() == true
            SheetPillButton(
                text = when {
                    review.busy -> stringResource(R.string.duplicates_removing)
                    nothingFound -> stringResource(R.string.done)
                    count == 0 -> stringResource(R.string.duplicates_nothing_ticked)
                    else -> pluralStringResource(R.plurals.duplicates_remove, count, count)
                },
                enabled = !review.busy && groups != null && (nothingFound || count > 0),
                onClick = {
                    if (groups.isNullOrEmpty()) {
                        sheet?.dismiss()
                        return@SheetPillButton
                    }
                    val picked = groups.flatMap { it.rows }.map { it.song }.filter { it.map.id in review.picked }
                    review.busy = true
                    // nothing may close the sheet under the work below
                    sheet?.setLocked(true)
                    // the app's own scope, so youtube still hears about it after the sheet and the screen are gone
                    (appContext as App).applicationScope.launch(Dispatchers.IO) {
                        try {
                            removeDuplicateRows(database, playlist, picked)
                            withContext(Dispatchers.Main) {
                                sheet?.dismiss()
                                TopToaster.show(
                                    text = appContext.resources.getQuantityString(R.plurals.duplicates_removed, picked.size, picked.size, playlist.playlist.name),
                                    thumbnail = picked.first().song.song.thumbnailUrl,
                                    iconRes = R.drawable.playlist_add,
                                )
                            }
                            removeDuplicatesOnYouTube(appContext, database, playlist, picked)
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            Timber.tag("DuplicateSongs").e(e, "Removing duplicates from ${playlist.id} failed")
                            withContext(Dispatchers.Main) {
                                review.busy = false
                                sheet?.setLocked(false)
                            }
                        }
                    }
                },
            )
        },
    ) {
        DuplicateList(review, songs)
    }
}

@Composable
private fun ColumnScope.DuplicateList(review: DuplicateReview, songs: List<PlaylistSong>) {
    // a long playlist takes a moment to compare, so it's done off the main thread while the sheet slides in
    LaunchedEffect(review) {
        if (review.groups != null) return@LaunchedEffect
        val found = withContext(Dispatchers.Default) { findDuplicates(songs) }
        found.forEach { group -> group.preselected.forEach { review.picked[it] = true } }
        review.groups = found
    }
    val groups = review.groups
    LazyColumn(
        verticalArrangement = Arrangement.spacedBy(8.dp),
        contentPadding = PaddingValues(top = sheetHandleRoom(), bottom = 12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .weight(1f, fill = false),
    ) {
        item(key = "title", contentType = "title") {
            SheetLabel(stringResource(R.string.duplicates_title), Modifier.padding(start = 4.dp))
        }
        item(key = "hint", contentType = "hint") {
            Text(
                text = stringResource(
                    when {
                        groups == null -> R.string.duplicates_looking
                        groups.isEmpty() -> R.string.duplicates_none
                        else -> R.string.duplicates_hint
                    },
                ),
                color = Color.White.copy(alpha = 0.55f),
                fontSize = 13.sp,
                modifier = Modifier.padding(start = 4.dp, end = 4.dp, bottom = 4.dp),
            )
        }
        groups?.forEach { group ->
            val first = group.rows.first().song
            item(key = "group-${first.map.id}", contentType = "group") {
                Text(
                    text = stringResource(
                        R.string.duplicates_group,
                        first.song.song.title,
                        first.song.artists.joinToString { it.name },
                    ),
                    color = Color.White.copy(alpha = 0.7f),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(start = 4.dp, top = 10.dp),
                )
            }
            items(group.rows, key = { it.song.map.id }, contentType = { "row" }) { row ->
                DuplicateRowItem(
                    row = row,
                    isFirst = row === group.rows.first(),
                    ticked = row.song.map.id in review.picked,
                    onToggle = { review.toggle(group, row.song.map.id) },
                )
            }
        }
    }
}

@Composable
private fun DuplicateRowItem(row: DuplicateRow, isFirst: Boolean, ticked: Boolean, onToggle: () -> Unit) {
    val song = row.song.song.song
    val position = row.song.map.position + 1
    SheetOptionRow(
        title = song.title,
        subtitle = when {
            isFirst -> stringResource(R.string.duplicates_row_first, position)
            row.exact -> stringResource(R.string.duplicates_row_same, position)
            song.isVideo -> stringResource(R.string.duplicates_row_video, position)
            else -> stringResource(R.string.duplicates_row_version, position)
        },
        onClick = onToggle,
        leading = {
            AsyncImage(
                model = song.thumbnailUrl?.resize(120, 120),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(MenuRowSurface),
            )
        },
        trailing = {
            SheetIcon(
                icon = if (ticked) R.drawable.radio_button_checked else R.drawable.radio_button_unchecked,
                tint = if (ticked) Color.White else Color.White.copy(alpha = 0.4f),
            )
        },
    )
}
