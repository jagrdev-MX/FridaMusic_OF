// "suggest to room" for a song's menu, while you're a guest in a listen 2gather room

package com.mochyy.mochymusic.ui.screens.together

import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.together.RoomTrack
import com.mochyy.mochymusic.ui.component.Material3MenuItemData
import com.mochyy.mochymusic.ui.component.TopToaster
import dagger.hilt.android.EntryPointAccessors

private val YouTubeId = Regex("^[A-Za-z0-9_-]{11}$")

/** Null unless you're a guest in a room and the song can travel to other phones (it has a youtube id); the host just plays it. */
@Composable
fun rememberRoomSuggest(id: String, title: String, artists: List<String>, durationSeconds: Int?, thumbnail: String?): (() -> Unit)? {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val together = remember { EntryPointAccessors.fromApplication(context.applicationContext, TogetherEntryPoint::class.java).together() }
    val room by together.room.collectAsState()
    val current = room ?: return null
    if (current.isHost || !YouTubeId.matches(id)) return null
    return {
        haptic.performHapticFeedback(HapticFeedbackType.Confirm)
        together.suggest(
            RoomTrack(
                yt = id,
                title = title,
                artists = artists,
                durationMs = durationSeconds?.takeIf { it > 0 }?.let { it * 1000L },
                thumb = thumbnail?.takeIf { it.startsWith("https://") },
            ),
        )
        TopToaster.show(context.getString(R.string.together_suggested), iconRes = R.drawable.connect_people)
    }
}

fun roomSuggestItem(suggest: () -> Unit, onDismiss: () -> Unit) = Material3MenuItemData(
    title = { Text(stringResource(R.string.together_suggest)) },
    icon = { Icon(painterResource(R.drawable.connect_people), contentDescription = null) },
    onClick = {
        onDismiss()
        suggest()
    },
)
