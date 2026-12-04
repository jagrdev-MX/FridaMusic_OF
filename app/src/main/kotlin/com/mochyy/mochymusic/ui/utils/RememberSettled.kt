// RememberSettled.kt

package com.mochyy.mochymusic.ui.utils

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import kotlinx.coroutines.delay

// the value once it has stayed the same for the delay, the first value comes straight through and a new one reads as null until it has settled so whatever the old value started stops at once, for heavy things that follow the playing song like a video decoder since skipping through songs shouldn't start one for every song passed on the way
@Composable
fun <T : Any> rememberSettled(value: T, delayMs: Long): T? {
    var settled by remember { mutableStateOf<T?>(value) }
    LaunchedEffect(value) {
        if (settled == value) return@LaunchedEffect
        settled = null
        delay(delayMs)
        settled = value
    }
    return settled?.takeIf { it == value }
}
