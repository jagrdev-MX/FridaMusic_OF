package com.mochyy.mochymusic.ui.utils

import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.statusBarsIgnoringVisibility
import androidx.compose.foundation.layout.systemBarsIgnoringVisibility
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.NonRestartableComposable
import androidx.compose.ui.Modifier

// the system bars' insets as they are when shown, what screens should lay out against, the player hides the navigation bar while expanded and every scren that read the live insets in composition recomposed through that bar's hide and show animation at the end of every open and start of every close when the screen is being revealed behind the player, and the bars' shown size never changes so nothing has to
@OptIn(ExperimentalLayoutApi::class)
val WindowInsets.Companion.stableSystemBars: WindowInsets
    @Composable
    @NonRestartableComposable
    get() = WindowInsets.systemBarsIgnoringVisibility

// the status bar's height as it is when shown: the player can hide it, and pages laid out against the live one jumped as it went and came back
@OptIn(ExperimentalLayoutApi::class)
val WindowInsets.Companion.stableStatusBars: WindowInsets
    @Composable
    @NonRestartableComposable
    get() = WindowInsets.statusBarsIgnoringVisibility

// statusBarsPadding that stays put while the player hides the status bar
@Composable
fun Modifier.stableStatusBarsPadding(): Modifier = windowInsetsPadding(WindowInsets.stableStatusBars)
