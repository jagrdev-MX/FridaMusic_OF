// audio lab's quality page: streaming tiers per provider, download quality, and the orders songs play and download in

package com.mochyy.mochymusic.ui.screens.audiolab

import androidx.annotation.StringRes
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.Slider
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import com.mochyy.mochymusic.ui.component.SubSettingsScaffold
import com.mochyy.mochymusic.ui.component.SubSettingsSearchBar
import com.mochyy.mochymusic.ui.component.DefaultPlayerSeekBarSlider
import com.mochyy.mochymusic.ui.component.rememberInteractionHaptic
import com.mochyy.mochymusic.ui.component.SettingsItem
import com.mochyy.mochymusic.ui.component.SheetOptionRow
import com.mochyy.mochymusic.ui.component.LocalZoomOutOverlayState
import com.mochyy.mochymusic.ui.component.PopupSheetHandle
import com.mochyy.mochymusic.ui.component.sheetHandleRoom
import com.mochyy.mochymusic.ui.screens.settings.SettingsSection
import com.mochyy.mochymusic.ui.screens.settings.ChoiceMark
import com.mochyy.mochymusic.ui.screens.settings.ValueTitle
import com.mochyy.mochymusic.ui.screens.settings.matching
import com.mochyy.mochymusic.ui.screens.settings.switchItem
import com.mochyy.mochymusic.ui.theme.CircleShape
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.style.TextOverflow
import androidx.navigation.NavController
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.compose.runtime.collectAsState
import com.mochyy.mochymusic.module.AccountState
import com.mochyy.mochymusic.module.ModuleFeature
import com.mochyy.mochymusic.module.ServiceIds
import com.mochyy.mochymusic.module.monochrome.MonochromeModule
import com.mochyy.mochymusic.modules.SourceModules
import com.mochyy.mochymusic.ui.theme.RoundedCornerShape
import com.mochyy.mochymusic.viewmodels.ModulesViewModel
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.constants.AudioQuality
import com.mochyy.mochymusic.constants.AudioQualityKey
import com.mochyy.mochymusic.constants.ProviderWaitKey
import com.mochyy.mochymusic.constants.ProviderWaitDefaultSeconds
import com.mochyy.mochymusic.constants.ProviderWaitMinSeconds
import com.mochyy.mochymusic.constants.ProviderWaitMaxSeconds
import com.mochyy.mochymusic.constants.StudioForVideosKey
import com.mochyy.mochymusic.constants.FastStartUpgradeKey
import com.mochyy.mochymusic.eq.audio.AudioTap
import com.mochyy.mochymusic.ui.theme.InterFontFamily
import com.mochyy.mochymusic.ui.utils.stableSystemBars
import com.mochyy.mochymusic.utils.rememberEnumPreference
import com.mochyy.mochymusic.utils.rememberPreference
import kotlin.math.exp
import kotlin.math.roundToInt
import kotlin.math.sin

private class QualityOption(
    val quality: AudioQuality,
    @StringRes val title: Int,
    @StringRes val description: Int,
    @StringRes val format: Int,
)

private val YouTubeOptions = listOf(
    QualityOption(AudioQuality.AUTO, R.string.aq_quality_auto, R.string.aq_desc_auto, R.string.aq_fmt_adaptive),
    QualityOption(AudioQuality.HIGH, R.string.aq_quality_high, R.string.aq_desc_high, R.string.aq_fmt_high),
    QualityOption(AudioQuality.MEDIUM, R.string.aq_quality_medium, R.string.aq_desc_medium, R.string.aq_fmt_medium),
    QualityOption(AudioQuality.LOW, R.string.aq_quality_low, R.string.aq_desc_low, R.string.aq_fmt_low),
)

/** what the picture shows: the quality of whichever provider plays first */

@Composable
fun AudioQualityScreen(navController: NavController, modules: ModulesViewModel = hiltViewModel()) {
    var query by remember { mutableStateOf("") }
    val (studioForVideos, setStudioForVideos) = rememberPreference(StudioForVideosKey, false)
    val (fastStartUpgrade, setFastStartUpgrade) = rememberPreference(FastStartUpgradeKey, true)
    val (providerWait, setProviderWait) = rememberPreference(ProviderWaitKey, ProviderWaitDefaultSeconds)
    val (stored, onQuality) = rememberEnumPreference(AudioQualityKey, defaultValue = AudioQuality.AUTO)
    val (downloadQuality, onDownloadQuality) = rememberEnumPreference(
        com.mochyy.mochymusic.constants.DownloadQualityKey,
        defaultValue = com.mochyy.mochymusic.constants.DownloadQuality.HIGH,
    )
    // the tiers Monochrome used to serve from here belong to its module now
    val quality = if (stored.usesMonochrome) AudioQuality.HIGH else stored
    val entries by modules.entries.collectAsState()
    val order by modules.order.collectAsState()
    val downloadOrder by modules.downloadOrder.collectAsState()
    val removedStream by modules.removedStream.collectAsState()
    val removedDownload by modules.removedDownload.collectAsState()
    var addToStream by remember { mutableStateOf(false) }
    var addToDownload by remember { mutableStateOf(false) }
    var streamQualityFor by remember { mutableStateOf<String?>(null) }
    var downloadQualityFor by remember { mutableStateOf<String?>(null) }
    val downloadPickRevision by modules.downloadPicksChanged.collectAsState()
    val haptic = rememberInteractionHaptic()
    val sheets = LocalZoomOutOverlayState.current
    val youTubeOn by modules.youTubeEnabled.collectAsState()
    val statusSignIn = stringResource(R.string.aq_status_sign_in)
    val statusSignInAgain = stringResource(R.string.aq_status_sign_in_again)
    val statusOn = stringResource(R.string.aq_status_on)
    val statusOffTap = stringResource(R.string.aq_status_off_tap)
    val statusNotInstalled = stringResource(R.string.aq_status_not_installed)
    val moduleStatus = { entry: com.mochyy.mochymusic.modules.ModuleEntry ->
        when {
            entry.account is AccountState.SignedOut -> statusSignIn
            entry.account is AccountState.Expired -> statusSignInAgain
            entry.enabled -> statusOn
            else -> statusOffTap
        }
    }

    val usable = { id: String ->
        if (id == SourceModules.YouTubeId) youTubeOn && id !in removedStream
        else id !in removedStream && entries.any { it.module.info.id == id && it.enabled && it.account is AccountState.SignedIn }
    }
    val availableStream = order.filter { id -> id == SourceModules.YouTubeId ||
        entries.any { it.id == id && it.adds(ModuleFeature.AudioSource) } }
    val shownOrder = availableStream.filterNot { it in removedStream }
    val availableDownload = downloadOrder.filter { id -> id == SourceModules.YouTubeId ||
        entries.any { it.id == id && it.adds(ModuleFeature.AudioSource) } }
    val shownDownloadOrder = availableDownload.filterNot { it in removedDownload }
    val search = query.trim()
    fun matches(vararg words: String) = search.isBlank() || words.any { it.contains(search, ignoreCase = true) }
    val showOptions = matches(stringResource(R.string.aq_stream_options),
        stringResource(R.string.settings_studio_for_videos), stringResource(R.string.aq_fast_start),
        stringResource(R.string.aq_provider_wait, providerWait))
    val showStreamBoard = matches(stringResource(R.string.aq_streaming_order_label),
        *availableStream.map(modules::nameOf).toTypedArray())
    val showDownloadBoard = matches(stringResource(R.string.aq_download_order_label),
        *availableDownload.map(modules::nameOf).toTypedArray())

    SubSettingsScaffold(
        title = "${stringResource(R.string.aq_title_first)} ${stringResource(R.string.aq_title_second)}",
        onBack = { navController.navigateUp() },
        searchBar = { SubSettingsSearchBar(query = query, onQueryChange = { query = it }) },
    ) {
        if (showOptions) {
            SettingsSection(stringResource(R.string.aq_stream_options), listOf(
                switchItem("Studio version", stringResource(R.string.aq_studio_only),
                    painterResource(R.drawable.music_note), studioForVideos,
                    { setStudioForVideos(it); haptic() }),
                switchItem("Fast start", stringResource(R.string.aq_fast_start),
                    painterResource(R.drawable.speed), fastStartUpgrade,
                    { setFastStartUpgrade(it); haptic() }),
                SettingsItem(
                    title = { ValueTitle(stringResource(R.string.aq_provider_wait, providerWait).substringBefore(':'),
                        stringResource(R.string.settings_seconds_short, providerWait)) },
                    highlightKey = "Provider wait",
                    searchText = stringResource(R.string.aq_provider_wait, providerWait),
                    icon = painterResource(R.drawable.timer),
                    iconShape = CircleShape,
                    description = {
                        DefaultPlayerSeekBarSlider(
                            value = providerWait.coerceIn(ProviderWaitMinSeconds, ProviderWaitMaxSeconds).toFloat(),
                            onValueChange = { setProviderWait(it.roundToInt().coerceIn(ProviderWaitMinSeconds, ProviderWaitMaxSeconds)) },
                            valueRange = ProviderWaitMinSeconds.toFloat()..ProviderWaitMaxSeconds.toFloat(),
                            steps = (ProviderWaitMaxSeconds - ProviderWaitMinSeconds) / 5 - 1,
                            modifier = Modifier.padding(top = 8.dp),
                        )
                    },
                ),
            ).matching(query))
        }

        if (showStreamBoard) {
        Spacer(Modifier.height(12.dp))
        QualityOrderHeader(stringResource(R.string.aq_streaming_order_label),
            stringResource(R.string.aq_order_hint)) {
            haptic(); addToStream = true
        }
        ProviderOrder(
            order = shownOrder,
            name = modules::nameOf,
            logo = ::providerLogo,
            usable = usable,
            status = { id ->
                if (id == SourceModules.YouTubeId) {
                    if (youTubeOn) statusOn else statusOffTap
                } else {
                    entries.firstOrNull { it.module.info.id == id }?.let(moduleStatus) ?: statusNotInstalled
                }
            },
            onTap = { id ->
                haptic()
                streamQualityFor = id
            },
            onSettings = { id ->
                if (id == SourceModules.YouTubeId) {
                    modules.setEnabled(id, !youTubeOn)
                } else {
                    navController.navigate(com.mochyy.mochymusic.ui.screens.settings.modules.moduleRoute(id))
                }
            },
            onReorder = modules::setVisibleOrder,
            onRemove = { modules.setStreamIncluded(it, false) },
            onEmpty = { haptic(); addToStream = true },
            qualityLabel = { id ->
                if (id == SourceModules.YouTubeId) quality.name
                else entries.firstOrNull { it.id == id }?.let { entry ->
                    val choice = entry.module.choices.firstOrNull { it.id == "quality" }
                    choice?.options?.firstOrNull { it.id == entry.picks["quality"] }?.label
                }
            },
        )
        }

        if (showDownloadBoard) {
        Spacer(Modifier.height(24.dp))
        QualityOrderHeader(stringResource(R.string.aq_download_order_label),
            stringResource(R.string.aq_download_hint)) {
            haptic(); addToDownload = true
        }
        val youTubeForDownloads = stringResource(R.string.quality_download_order_youtube)
        ProviderOrder(
            order = shownDownloadOrder,
            name = modules::nameOf,
            logo = ::providerLogo,
            usable = { id -> id == SourceModules.YouTubeId || entries.any { it.id == id && it.enabled && it.account is AccountState.SignedIn } },
            status = { id ->
                if (id == SourceModules.YouTubeId) {
                    youTubeForDownloads
                } else {
                    entries.firstOrNull { it.module.info.id == id }?.let(moduleStatus) ?: statusNotInstalled
                }
            },
            onTap = { id ->
                haptic()
                downloadQualityFor = id
            },
            onSettings = { id ->
                if (id != SourceModules.YouTubeId) navController.navigate(com.mochyy.mochymusic.ui.screens.settings.modules.moduleRoute(id))
            },
            onReorder = modules::setVisibleDownloadOrder,
            onRemove = { modules.setDownloadIncluded(it, false) },
            onEmpty = { haptic(); addToDownload = true },
            qualityLabel = { id ->
                downloadPickRevision
                if (id == SourceModules.YouTubeId) downloadQuality.name
                else entries.firstOrNull { it.id == id }?.let { entry ->
                    entry.module.choices.firstOrNull { it.id == "quality" }?.options
                        ?.firstOrNull { it.id == (modules.downloadQualityPick(id) ?: entry.picks["quality"]) }?.label
                }
            },
        )
        }

    }
    if (addToStream || addToDownload) {
        val downloading = addToDownload
        val candidates = if (downloading) availableDownload.filter { it !in shownDownloadOrder }
            else availableStream.filter { it !in shownOrder }
        LaunchedEffect(downloading) {
            var sheet: PopupSheetHandle? = null
            var picked = false
            sheet = sheets.showWithHandle(onClosed = {
                if (!picked) haptic()
                addToStream = false
                addToDownload = false
            }) {
                val navBottom = WindowInsets.stableSystemBars.asPaddingValues().calculateBottomPadding()
                Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())
                    .padding(start = 4.dp, end = 4.dp, top = sheetHandleRoom(), bottom = 12.dp + navBottom)) {
                Text(stringResource(R.string.aq_add_provider), color = Color.White, fontSize = 22.sp,
                    fontWeight = FontWeight.Bold, modifier = Modifier.padding(bottom = 16.dp))
                candidates.forEach { id ->
                    Row(Modifier.fillMaxWidth().clickable {
                        if (id == SourceModules.YouTubeId && !youTubeOn) modules.setEnabled(id, true)
                        else if (id != SourceModules.YouTubeId && entries.firstOrNull { it.id == id }?.enabled != true)
                            modules.setEnabled(id, true)
                        if (downloading) modules.setDownloadIncluded(id, true) else modules.setStreamIncluded(id, true)
                        picked = true
                        haptic()
                        sheet?.dismiss()
                    }.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                        ProviderLogo(providerLogo(id), 34, modules.nameOf(id))
                        Spacer(Modifier.width(12.dp))
                        Column {
                            Text(modules.nameOf(id), color = Color.White)
                            val entry = entries.firstOrNull { it.id == id }
                            val hint = when {
                                id == SourceModules.YouTubeId -> if (youTubeOn) statusOn else statusOffTap
                                entry != null -> moduleStatus(entry)
                                else -> statusNotInstalled
                            }
                            Text(hint, color = LabColors.Secondary, fontSize = 12.sp)
                        }
                    }
                }
                androidx.compose.material3.TextButton(onClick = { sheet?.dismiss() }) {
                    Text(stringResource(android.R.string.cancel))
                }
                }
            }
        }
    }
    val pickingId = streamQualityFor ?: downloadQualityFor
    if (pickingId != null) {
        val downloading = downloadQualityFor != null
        val entry = entries.firstOrNull { it.id == pickingId }
        val choice = entry?.module?.choices?.firstOrNull { it.id == "quality" }
        LaunchedEffect(pickingId, downloading) {
            var sheet: PopupSheetHandle? = null
            var picked = false
            sheet = sheets.showWithHandle(onClosed = {
                if (!picked) haptic()
                streamQualityFor = null
                downloadQualityFor = null
            }) {
            val navBottom = WindowInsets.stableSystemBars.asPaddingValues().calculateBottomPadding()
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())
                .padding(start = 4.dp, end = 4.dp, top = sheetHandleRoom(), bottom = 12.dp + navBottom),
                horizontalAlignment = Alignment.CenterHorizontally) {
                ProviderLogo(providerLogo(pickingId), 68, modules.nameOf(pickingId))
                Spacer(Modifier.height(12.dp))
                Text(modules.nameOf(pickingId), color = MaterialTheme.colorScheme.onSurface, fontSize = 23.sp,
                    fontWeight = FontWeight.Bold)
                Text(if (downloading) stringResource(R.string.aq_download_order_label)
                    else stringResource(R.string.aq_streaming_order_label), color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(30.dp))
                Column(Modifier.fillMaxWidth(), verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp)) {
                    if (pickingId == SourceModules.YouTubeId && !downloading) {
                        YouTubeOptions.forEach { option ->
                            QualityRow(stringResource(option.title), stringResource(option.description),
                                quality == option.quality, true) {
                                onQuality(option.quality)
                                picked = true
                                haptic()
                                sheet?.dismiss()
                            }
                        }
                    } else if (pickingId == SourceModules.YouTubeId) {
                        com.mochyy.mochymusic.constants.DownloadQuality.entries.forEach { option ->
                            QualityRow(option.name, "", downloadQuality == option, true) {
                                onDownloadQuality(option)
                                picked = true
                                haptic()
                                sheet?.dismiss()
                            }
                        }
                    } else if (choice != null) {
                        val selected = if (downloading) modules.downloadQualityPick(pickingId) ?: entry?.picks?.get("quality")
                            else entry?.picks?.get("quality")
                        choice.options.forEach { option ->
                            QualityRow(option.label,
                                if (pickingId == com.mochyy.mochymusic.module.jiosaavn.JioSaavnModule.Id)
                                    "" else option.description,
                                selected == option.id, true,
                                trailingFormat = if (pickingId == com.mochyy.mochymusic.module.jiosaavn.JioSaavnModule.Id)
                                    "AAC · ${option.id} KBPS" else null) {
                                if (downloading) modules.setDownloadQualityPick(pickingId, option.id)
                                else modules.setPick(pickingId, choice.id, option.id)
                                picked = true
                                haptic()
                                sheet?.dismiss()
                            }
                        }
                    } else {
                        QualityRow(if (pickingId == MonochromeModule.Id) "FLAC" else stringResource(R.string.aq_quality_auto),
                            "", true, true, trailingFormat = if (pickingId == MonochromeModule.Id) "LOSSLESS" else null) {
                            picked = true; haptic(); sheet?.dismiss()
                        }
                    }
                }
                androidx.compose.material3.TextButton(onClick = {
                    picked = true
                    haptic()
                    sheet?.dismiss()
                    if (pickingId != SourceModules.YouTubeId)
                        navController.navigate(com.mochyy.mochymusic.ui.screens.settings.modules.moduleRoute(pickingId))
                }) {
                    Text(if (pickingId == SourceModules.YouTubeId) stringResource(android.R.string.ok)
                        else stringResource(R.string.aq_module_settings, modules.nameOf(pickingId)))
                }
            }
            }
        }
    }
}

@Composable
private fun QualityOrderHeader(title: String, subtitle: String, onAdd: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(start = 4.dp, end = 2.dp, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, fontFamily = InterFontFamily, fontWeight = FontWeight.Bold,
                fontSize = 16.sp, color = Color.White)
            Spacer(Modifier.height(2.dp))
            Text(subtitle, fontFamily = InterFontFamily,
                fontSize = 12.sp, color = Color.White.copy(alpha = 0.54f))
        }
        Spacer(Modifier.width(12.dp))
        Box(Modifier.size(34.dp).clip(CircleShape).background(Color(0xFF232327)).clickable(onClick = onAdd),
            contentAlignment = Alignment.Center) {
            Icon(painterResource(R.drawable.add), contentDescription = stringResource(R.string.aq_add_provider),
                tint = Color.White, modifier = Modifier.size(18.dp))
        }
    }
}

@Composable
private fun QualityGroup(content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(30.dp))
        .background(MaterialTheme.colorScheme.surfaceVariant).padding(12.dp),
        verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp),
        content = content)
}

@Composable
private fun Footnote(text: String) {
    Text(
        text,
        fontFamily = InterFontFamily, fontSize = 12.sp, lineHeight = 16.sp, color = LabColors.Secondary,
        modifier = Modifier.padding(top = 10.dp, start = 6.dp, end = 6.dp),
    )
}

internal fun providerLogo(id: String): Int? = when (id) {
    ServiceIds.APPLE_MUSIC -> R.drawable.provider_apple_music
    ServiceIds.SPOTIFY -> R.drawable.provider_spotify
    MonochromeModule.Id -> R.drawable.provider_monochrome
    SourceModules.YouTubeId -> R.drawable.provider_youtube_music
    else -> null
}

/** a provider's name over its qualities in the streaming group, dimmed while it's off */
@Composable
private fun ProviderCaption(logo: Int?, name: String, status: String, on: Boolean) {
    Row(
        Modifier.fillMaxWidth().padding(start = 6.dp, end = 6.dp, top = 6.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.graphicsLayer { alpha = if (on) 1f else 0.45f }) { ProviderLogo(logo, size = 24, name = name) }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(name, fontFamily = InterFontFamily, fontWeight = FontWeight.Bold, fontSize = 14.sp, color = Color.White)
            Text(status, fontFamily = InterFontFamily, fontSize = 11.sp, lineHeight = 14.sp, color = LabColors.Secondary)
        }
    }
}

// a provider with no logo of its own (jiosaavn, a module from a link) shows its first letter instead of a blank tile
@Composable
internal fun ProviderLogo(logo: Int?, size: Int, name: String? = null) {
    Box(
        modifier = Modifier.size(size.dp).clip(RoundedCornerShape((size * 0.26f).dp))
            .background(if (name == "JioSaavn") Color(0xFF91D98D) else Color(0xFFD9D9D9)),
        contentAlignment = Alignment.Center,
    ) {
        if (logo != null) {
            androidx.compose.foundation.Image(
                painterResource(logo), null,
                contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                modifier = Modifier.size(size.dp),
            )
        } else if (name != null) {
            Text(name.take(1).uppercase(), fontFamily = InterFontFamily, fontWeight = FontWeight.Bold, fontSize = (size * 0.44f).sp, color = Color.Black.copy(alpha = 0.7f))
        }
    }
}

@Composable
internal fun QualityRow(title: String, description: String, selected: Boolean, enabled: Boolean,
                        trailingFormat: String? = null, onClick: () -> Unit) {
    SheetOptionRow(
        title = title,
        subtitle = description.takeIf { it.isNotBlank() },
        subtitleLines = 2,
        enabled = enabled,
        leading = { ChoiceMark(selected) },
        trailing = {
            if (!trailingFormat.isNullOrBlank()) Text(trailingFormat, fontFamily = InterFontFamily,
                fontSize = 11.sp, color = LabColors.Secondary, maxLines = 1,
                overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 120.dp))
        },
        onClick = onClick,
    )
}
