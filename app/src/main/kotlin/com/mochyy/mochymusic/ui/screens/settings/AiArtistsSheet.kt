// AiArtistsSheet.kt

package com.mochyy.mochymusic.ui.screens.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.ui.component.PopupSheetState
import com.mochyy.mochymusic.ui.component.SheetIcon
import com.mochyy.mochymusic.ui.component.SheetLabel
import com.mochyy.mochymusic.ui.component.SheetOptionRow
import com.mochyy.mochymusic.ui.component.sheetHandleRoom
import com.mochyy.mochymusic.ui.utils.stableSystemBars
import com.mochyy.mochymusic.utils.AiMusicFilter

// the artists you told us make ai music, a tap on one lets them back into your recommendations
fun PopupSheetState.showAiArtistsSheet() {
    show { AiArtistsList() }
}

@Composable
private fun ColumnScope.AiArtistsList() {
    val changes by AiMusicFilter.changes.collectAsState()
    val artists = remember(changes) { AiMusicFilter.artists.entries.sortedBy { it.value.lowercase() }.map { it.key to it.value } }
    // the list reaches the screen's bottom edge, so its last row clears the gesture bar
    val navBottom = WindowInsets.stableSystemBars.asPaddingValues().calculateBottomPadding()
    LazyColumn(
        verticalArrangement = Arrangement.spacedBy(8.dp),
        contentPadding = PaddingValues(top = sheetHandleRoom(), bottom = 12.dp + navBottom),
        modifier = Modifier
            .fillMaxWidth()
            .weight(1f, fill = false),
    ) {
        item(key = "title", contentType = "title") {
            SheetLabel(stringResource(R.string.ai_artists_title), Modifier.padding(start = 4.dp))
        }
        item(key = "hint", contentType = "hint") {
            Text(
                text = stringResource(if (artists.isEmpty()) R.string.ai_artists_empty else R.string.ai_artists_hint),
                color = Color.White.copy(alpha = 0.55f),
                fontSize = 13.sp,
                modifier = Modifier.padding(start = 4.dp, end = 4.dp, bottom = 8.dp),
            )
        }
        items(artists, key = { it.first }, contentType = { "artist" }) { (key, name) ->
            SheetOptionRow(
                title = name,
                onClick = { AiMusicFilter.unmark(listOf(key)) },
                leading = { SheetIcon(R.drawable.artist) },
                trailing = {
                    Text(
                        text = stringResource(R.string.ai_artists_show_again),
                        color = Color.White.copy(alpha = 0.7f),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                },
            )
        }
    }
}
