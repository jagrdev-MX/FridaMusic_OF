// fallback route wrapper for listen 2gather hub; main entry opens directly as a mochy sheet

package com.mochyy.mochymusic.ui.screens.together

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.navigation.NavController
import com.mochyy.mochymusic.ui.component.LocalMenuState
import com.mochyy.mochymusic.ui.utils.stableStatusBars
import dagger.hilt.android.EntryPointAccessors

@Composable
fun ListenTogetherScreen(navController: NavController, local: Boolean = true) {
    val context = LocalContext.current
    val menuState = LocalMenuState.current
    val together = remember { EntryPointAccessors.fromApplication(context.applicationContext, TogetherEntryPoint::class.java).together() }
    val room by together.room.collectAsState()

    LaunchedEffect(room != null) {
        if (room != null) navController.navigate(TogetherRoutes.Room)
    }

    val top = WindowInsets.stableStatusBars.asPaddingValues().calculateTopPadding()
    Box(Modifier.fillMaxSize().background(TogetherColors.Sheet).padding(top = top)) {
        ListenTogetherHubBody(
            local = local,
            inSheet = false,
            onBack = { navController.navigateUp() },
            onJoin = { navController.navigate(TogetherRoutes.Join) },
            onCreate = { navController.navigate(TogetherRoutes.Create) },
        )
    }
}
