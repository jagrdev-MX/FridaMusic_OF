// stream engine cache settings delegated to the active .mochypck backend pack; core holds no youtube cipher code

package com.mochyy.mochymusic.ui.screens.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.backend.CatalogBackend
import com.mochyy.mochymusic.ui.component.SettingsGroup
import com.mochyy.mochymusic.ui.component.SettingsGroupStyle
import com.mochyy.mochymusic.ui.component.SettingsItem
import com.mochyy.mochymusic.ui.component.SubSettingsScaffold
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun CipherSettingsScreen(navController: NavController) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val hasBackend by CatalogBackend.isAvailable.collectAsState()
    val backendName by CatalogBackend.activeProviderName.collectAsState()
    var isRefreshing by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }

    SubSettingsScaffold(
        title = stringResource(R.string.cipher_settings_title),
        onBack = { navController.navigateUp() },
    ) {
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(
                    text = if (hasBackend) {
                        backendName ?: stringResource(R.string.cipher_byos_status_pack)
                    } else {
                        stringResource(R.string.cipher_byos_status_none)
                    },
                    style = MaterialTheme.typography.titleMedium,
                    color = if (hasBackend) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = stringResource(R.string.cipher_byos_desc),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        message?.let {
            Text(
                text = it,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 4.dp),
            )
        }

        SettingsGroup(
            style = SettingsGroupStyle.Grouped,
            items = listOf(
                SettingsItem(
                    title = {
                        Text(
                            if (isRefreshing) stringResource(R.string.cipher_refreshing)
                            else stringResource(R.string.cipher_refresh_now),
                        )
                    },
                    descriptionText = stringResource(R.string.cipher_downloading_script),
                    icon = painterResource(R.drawable.refresh),
                    iconShape = CircleShape,
                    onClick = {
                        if (isRefreshing || !hasBackend) return@SettingsItem
                        isRefreshing = true
                        message = null
                        coroutineScope.launch {
                            withContext(Dispatchers.IO) {
                                CatalogBackend.trimMemory()
                                CatalogBackend.prewarm()
                            }
                            message = context.getString(R.string.cipher_byos_refresh_done)
                            isRefreshing = false
                        }
                    },
                ),
                SettingsItem(
                    title = { Text(stringResource(R.string.cipher_clear_cached_title)) },
                    descriptionText = stringResource(R.string.cipher_clear_cached_desc),
                    icon = painterResource(R.drawable.restore),
                    iconShape = CircleShape,
                    onClick = {
                        coroutineScope.launch {
                            withContext(Dispatchers.IO) { CatalogBackend.trimMemory() }
                            message = context.getString(R.string.cipher_byos_cleared)
                        }
                    },
                ),
            ),
        )
    }
}
