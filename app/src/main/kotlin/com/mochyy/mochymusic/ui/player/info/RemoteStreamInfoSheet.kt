// RemoteStreamInfoSheet.kt

package com.mochyy.mochymusic.ui.player.info

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.link.remote.RemoteStream
import com.mochyy.mochymusic.models.MediaMetadata
import com.mochyy.mochymusic.ui.component.sheetHandleRoom
import com.mochyy.mochymusic.ui.player.menu.MenuSheetSurface
import com.mochyy.mochymusic.ui.player.menu.SongHeader

// stream info for a song playing on a device this phone steers: the cards that device worked out itself, shown as they came
@Composable
fun RemoteStreamInfoSheet(song: MediaMetadata, deviceName: String, stream: RemoteStream, onDismiss: () -> Unit) {
    MenuSheetSurface(onDismiss = onDismiss, halfDetent = 0.72f, fullDetent = 0.94f) { _ ->
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(top = sheetHandleRoom())
                .navigationBarsPadding(),
        ) {
            InfoColumn(modifier = Modifier.widthIn(max = 600.dp)) {
                InfoSheetTitle(stringResource(R.string.ps_details_stream_info))
                Spacer(Modifier.height(16.dp))
                SongHeader(song)
                InfoDivider()
                InfoSectionTitle(stringResource(R.string.pc_info_provider))
                Spacer(Modifier.height(8.dp))
                // a song the device itself streams from another phone names that phone instead of a provider
                Text(
                    text = stringResource(R.string.ps_remote_stream_from, deviceName, stream.from ?: stream.provider),
                    color = Color.White.copy(alpha = 0.7f),
                    fontSize = 14.sp,
                )
                NerdsDivider()
                Spacer(Modifier.height(14.dp))
                stream.cards.forEachIndexed { index, card ->
                    if (index > 0) CardConnector()
                    StatCardView(card)
                }
            }
        }
    }
}
