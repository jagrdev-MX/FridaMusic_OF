// ComputerSongsSheet.kt

package com.mochyy.mochymusic.ui.screens.devices

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.net.toUri
import androidx.media3.exoplayer.offline.DownloadRequest
import androidx.media3.exoplayer.offline.DownloadService
import coil3.compose.AsyncImage
import com.mochyy.mochymusic.LocalDatabase
import com.mochyy.mochymusic.LocalPlayerConnection
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.db.MusicDatabase
import com.mochyy.mochymusic.extensions.toMediaItem
import com.mochyy.mochymusic.link.phone.ComputerFiles
import com.mochyy.mochymusic.models.MediaMetadata
import com.mochyy.mochymusic.playback.ExoDownloadService
import com.mochyy.mochymusic.playback.queues.ListQueue
import com.mochyy.mochymusic.ui.component.PopupSheetHandle
import com.mochyy.mochymusic.ui.component.PopupSheetState
import com.mochyy.mochymusic.ui.component.TopToaster
import com.mochyy.mochymusic.ui.component.sheetHandleRoom
import com.mochyy.mochymusic.ui.theme.InterFontFamily

// the songs a paired computer shares: a tap plays them from the computer, and the arrow beside one saves it onto this phone
fun PopupSheetState.showComputerSongs(deviceId: String, name: String) {
    var sheet: PopupSheetHandle? = null
    sheet = showWithHandle(
        buttonBar = { SheetButton(stringResource(R.string.devices_ok), Modifier.fillMaxWidth()) { sheet?.dismiss() } },
    ) {
        ComputerSongsContent(deviceId, name)
    }
}

@Composable
private fun ColumnScope.ComputerSongsContent(deviceId: String, name: String) {
    val all by ComputerFiles.songs.collectAsState()
    val songs = remember(all, deviceId) {
        all.values.filter { it.deviceId == deviceId }.map { it.song }.sortedBy { it.title.lowercase() }
    }
    val player = LocalPlayerConnection.current
    val database = LocalDatabase.current
    val context = LocalContext.current

    Column(Modifier.fillMaxWidth().padding(top = sheetHandleRoom())) {
        SheetTitle(stringResource(R.string.computer_songs_title, name))
        Text(
            if (songs.isEmpty()) stringResource(R.string.computer_songs_empty, name) else stringResource(R.string.computer_songs_count, songs.size),
            fontFamily = InterFontFamily,
            fontSize = 13.sp,
            color = Muted,
            modifier = Modifier.padding(horizontal = 4.dp),
        )
        Spacer(Modifier.height(12.dp))
        if (songs.isNotEmpty()) {
            LazyColumn(Modifier.fillMaxWidth().heightIn(max = 460.dp)) {
                itemsIndexed(songs, key = { _, song -> song.id }) { index, song ->
                    SongLine(
                        song = song,
                        onPlay = { player?.playQueue(ListQueue(title = name, items = songs.map { it.toMediaItem() }, startIndex = index)) },
                        onSave = { save(context, database, song) },
                    )
                }
            }
        }
    }
}

// one song: its cover from the computer, its name and artist, and the arrow that saves it here
@Composable
private fun SongLine(song: MediaMetadata, onPlay: () -> Unit, onSave: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable(onClick = onPlay).padding(horizontal = 4.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(Modifier.size(44.dp).clip(RoundedCornerShape(8.dp)).background(Color.White.copy(alpha = 0.08f)), contentAlignment = Alignment.Center) {
            Icon(Icons.Rounded.MusicNote, contentDescription = null, tint = Muted, modifier = Modifier.size(18.dp))
            song.thumbnailUrl?.let { AsyncImage(model = it, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.size(44.dp)) }
        }
        Column(Modifier.weight(1f)) {
            Text(song.title, fontFamily = InterFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
            song.artists.firstOrNull()?.let {
                Text(it.name, fontFamily = InterFontFamily, fontSize = 12.sp, color = Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        Spacer(Modifier.width(4.dp))
        IconButton(onClick = onSave) {
            Icon(Icons.Rounded.Download, contentDescription = stringResource(R.string.computer_save), tint = Color.White)
        }
    }
}

// saved like any download, so it plays with the computer away; the downloader takes the computer's own file
private fun save(context: Context, database: MusicDatabase, song: MediaMetadata) {
    database.query { insert(song) }
    val request = DownloadRequest.Builder(song.id, song.id.toUri())
        .setCustomCacheKey(song.id)
        .setData(song.title.toByteArray())
        .build()
    DownloadService.sendAddDownload(context, ExoDownloadService::class.java, request, false)
    TopToaster.show(text = "${context.getString(R.string.downloading)} ${song.title}", thumbnail = song.thumbnailUrl, iconRes = R.drawable.download)
}
