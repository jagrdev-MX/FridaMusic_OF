// fallback route wrappers for create and join room; main entry uses mochy sheets

package com.mochyy.mochymusic.ui.screens.together

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.navigation.NavController
import com.mochyy.mochymusic.ui.utils.stableStatusBars

@Composable
fun CreateRoomScreen(navController: NavController, local: Boolean = true) {
    val top = WindowInsets.stableStatusBars.asPaddingValues().calculateTopPadding()
    Box(Modifier.fillMaxSize().background(TogetherColors.Sheet).padding(top = top)) {
        CreateRoomBody(
            local = local,
            inSheet = false,
            onBack = { navController.navigateUp() },
            onEntered = { navController.navigate(TogetherRoutes.Room) { popUpTo(TogetherRoutes.Create) { inclusive = true } } },
        )
    }
}

@Composable
fun JoinRoomScreen(navController: NavController, local: Boolean = true) {
    val top = WindowInsets.stableStatusBars.asPaddingValues().calculateTopPadding()
    Box(Modifier.fillMaxSize().background(TogetherColors.Sheet).padding(top = top)) {
        JoinRoomBody(
            local = local,
            inSheet = false,
            onBack = { navController.navigateUp() },
            onEntered = { navController.navigate(TogetherRoutes.Room) { popUpTo(TogetherRoutes.Join) { inclusive = true } } },
        )
    }
}
