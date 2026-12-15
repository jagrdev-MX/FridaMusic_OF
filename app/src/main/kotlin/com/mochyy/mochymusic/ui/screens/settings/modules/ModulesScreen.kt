// settings → modules: a word on what modules are, mochy's bar, then the looks and the js and source modules, each list held to sort and swiped to delete

package com.mochyy.mochymusic.ui.screens.settings.modules

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.text.style.TextOverflow
import com.mochyy.mochymusic.modules.pack.InstalledPackInfo
import com.mochyy.mochymusic.modules.pack.isBundledEssentialPack
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.navigation.NavController
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.module.monochrome.MonochromeModule
import com.mochyy.mochymusic.modules.ModuleEntry
import com.mochyy.mochymusic.modules.ModuleOrigin
import com.mochyy.mochymusic.ui.component.ActionPromptDialog
import com.mochyy.mochymusic.ui.component.AppSwitch
import com.mochyy.mochymusic.ui.component.BetaBadge
import com.mochyy.mochymusic.ui.component.LocalZoomOutOverlayState
import com.mochyy.mochymusic.ui.component.SubSettingsScaffold
import com.mochyy.mochymusic.ui.screens.audiolab.LabColors
import com.mochyy.mochymusic.ui.screens.settings.devspace.openDevUrl
import com.mochyy.mochymusic.ui.theme.InterFontFamily
import com.mochyy.mochymusic.ui.theme.RoundedCornerShape
import com.mochyy.mochymusic.ui.theme.squarable
import com.mochyy.mochymusic.viewmodels.ModulesViewModel
import kotlinx.coroutines.launch

const val ModulesRoute = "modules"
const val ModuleRoutePattern = "module/{id}"
fun moduleRoute(id: String) = "module/${android.net.Uri.encode(id)}"

/** how to make a module, the guide on mochy's wiki */
const val ModuleDocsUrl = "https://realidkroo.github.io/Mochy-Music/wiki/#modules-types"

private val CardShape by squarable { RoundedCornerShape(26.dp) }

@Composable
fun ModulesScreen(navController: NavController, viewModel: ModulesViewModel = hiltViewModel()) {
    val entries by viewModel.entries.collectAsState()
    val installedPacks by viewModel.installedPacks.collectAsState()
    val overlay = LocalZoomOutOverlayState.current
    val context = LocalContext.current
    var removing by remember { mutableStateOf<ModuleEntry?>(null) }
    var removingPack by remember { mutableStateOf<InstalledPackInfo?>(null) }
    // each list sorts on its own: holding one of its cards brings out its lines and the done pill by its title
    var sortingLooks by remember { mutableStateOf(false) }
    var sortingSources by remember { mutableStateOf(false) }
    val looks = entries.filter { it.isLookOnly }
    val effects = entries.filter { it.isEffectsOnly }
    val sources = entries.filter { !it.isLookOnly && !it.isEffectsOnly }
    val open: (ModuleEntry) -> Unit = { navController.navigate(moduleRoute(it.id)) }
    val findMore = { overlay.showFindModulesSheet(viewModel) { id -> navController.navigate(moduleRoute(id)) } }
    val updating by viewModel.updating.collectAsState()
    val scope = rememberCoroutineScope()
    val update: (ModuleEntry) -> Unit = { entry -> scope.launch { context.updateModule(viewModel, entry) } }

    SubSettingsScaffold(
        title = stringResource(R.string.settings_modules_category),
        onBack = { navController.navigateUp() },
        titleBadge = { BetaBadge() },
    ) {
        // back puts the lines away first, a second back leaves the page
        BackHandler(enabled = sortingLooks || sortingSources) {
            sortingLooks = false
            sortingSources = false
        }
        Spacer(Modifier.height(12.dp))

        ModuleSectionTitle(stringResource(R.string.modules_packs_section))
        if (installedPacks.isEmpty()) {
            DashedSlot(stringResource(R.string.modules_packs_empty), onClick = findMore)
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                installedPacks.forEach { pack ->
                    // the pack is on while any provider in it is, so its switch agrees with the ones in the list below
                    val on = entries.any { (it.origin as? ModuleOrigin.Pack)?.packId == pack.packId && it.enabled }
                    InstalledPackCard(
                        pack = pack,
                        on = on,
                        onToggle = { viewModel.setPackEnabled(pack.packId, it) },
                        onRemove = { removingPack = pack },
                    )
                }
            }
            Spacer(Modifier.height(12.dp))
            DashedSlot(stringResource(R.string.byos_import_pack), onClick = findMore, compact = true)
        }
        Spacer(Modifier.height(34.dp))

        ModuleSectionTitle(stringResource(R.string.modules_looks), showDone = sortingLooks && looks.isNotEmpty(), onDone = { sortingLooks = false })
        if (looks.isEmpty()) {
            DashedSlot(stringResource(R.string.modules_looks_empty), onClick = findMore)
        } else {
            ModuleList(
                looks, onOpen = open, onRemove = { removing = it }, onReorder = { viewModel.reorder(it, looks = true) },
                updating = updating, onUpdate = update, sorting = sortingLooks, onStartSorting = { sortingLooks = true },
            )
            Spacer(Modifier.height(12.dp))
            DashedSlot(stringResource(R.string.modules_add_more), onClick = findMore, compact = true)
        }

        // modules that only bring mixer effects; the section only shows once one is added
        if (effects.isNotEmpty()) {
            Spacer(Modifier.height(34.dp))
            ModuleSectionTitle(stringResource(R.string.modules_effects), showDone = false, onDone = {})
            ModuleList(
                effects, onOpen = open, onRemove = { removing = it }, onReorder = {},
                updating = updating, onUpdate = update, sorting = false, onStartSorting = {},
            )
        }

        Spacer(Modifier.height(34.dp))
        ModuleSectionTitle(
            stringResource(R.string.modules_sources), stringResource(R.string.modules_swipe_to_delete),
            showDone = sortingSources && sources.isNotEmpty(), onDone = { sortingSources = false },
        )
        ModuleList(
            sources, onOpen = open, onRemove = { removing = it }, onReorder = { viewModel.reorder(it, looks = false) },
            updating = updating, onUpdate = update, sorting = sortingSources, onStartSorting = { sortingSources = true },
        )
        if (sources.any { it.id == MonochromeModule.Id && it.origin == ModuleOrigin.BuiltIn }) {
            Spacer(Modifier.height(12.dp))
            MonochromeSupportCard()
        }
        Spacer(Modifier.height(12.dp))
        DashedSlot(stringResource(R.string.modules_add_more), onClick = findMore, compact = true)
        Spacer(Modifier.height(120.dp))
    }

    removing?.let { entry ->
        ActionPromptDialog(
            title = stringResource(R.string.module_remove_title, entry.module.info.name),
            onDismiss = { removing = null },
            onCancel = { removing = null },
            onConfirm = {
                viewModel.remove(entry.id)
                removing = null
            },
        ) {
            Text(stringResource(R.string.module_remove_body), fontFamily = InterFontFamily, fontSize = 14.sp, lineHeight = 20.sp)
        }
    }

    removingPack?.let { pack ->
        val added = remember(pack.packId) { viewModel.packModuleCount(pack.packId) }
        var withModules by remember(pack.packId) { mutableStateOf(false) }
        ActionPromptDialog(
            title = stringResource(R.string.module_remove_title, if (pack.isBundledEssentialPack) stringResource(R.string.frida_essentials_name) else pack.name),
            onDismiss = { removingPack = null },
            onCancel = { removingPack = null },
            onConfirm = {
                viewModel.removePack(pack.packId, withModules)
                removingPack = null
            },
        ) {
            Text(stringResource(R.string.module_remove_body), fontFamily = InterFontFamily, fontSize = 14.sp, lineHeight = 20.sp)
            // the modules it brought are theirs to keep unless they say otherwise
            if (added > 0) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(top = 14.dp)) {
                    Text(
                        pluralStringResource(R.plurals.modules_pack_remove_modules, added, added),
                        fontFamily = InterFontFamily,
                        fontSize = 14.sp,
                        lineHeight = 20.sp,
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(Modifier.width(12.dp))
                    AppSwitch(checked = withModules, onCheckedChange = { withModules = it })
                }
            }
        }
    }
}

@Composable
private fun InstalledPackCard(pack: InstalledPackInfo, on: Boolean, onToggle: (Boolean) -> Unit, onRemove: () -> Unit) {
    val displayName = if (pack.isBundledEssentialPack) stringResource(R.string.frida_essentials_name) else pack.name
    val badgeBg = if (pack.official) Color(0xFF1F3B2C) else Color(0xFF3E2D15)
    val badgeFg = if (pack.official) Color(0xFF69F0AE) else Color(0xFFFFB340)
    val badge = when {
        pack.preinstalled -> R.string.modules_pack_preinstalled
        pack.official -> R.string.modules_pack_verified
        else -> R.string.modules_pack_community
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clip(CardShape)
            .background(ModuleRowColor)
            .padding(horizontal = 16.dp, vertical = 14.dp),
    ) {
        ModuleLogo(pack.packId, displayName, size = 50, art = pack.iconPath, corner = 0.24f, fridaEssential = pack.isBundledEssentialPack)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    displayName,
                    fontFamily = InterFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 17.sp,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                Box(
                    Modifier
                        .clip(RoundedCornerShape(50))
                        .background(badgeBg)
                        .padding(horizontal = 8.dp, vertical = 2.dp),
                ) {
                    Text(
                        stringResource(badge),
                        fontFamily = InterFontFamily,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 10.sp,
                        color = badgeFg,
                    )
                }
            }
            Spacer(Modifier.height(3.dp))
            Text(
                "${stringResource(R.string.modules_pack_providers_count, pack.providerIds.size)} · v${pack.version}",
                fontFamily = InterFontFamily,
                fontSize = 12.sp,
                color = Color.White.copy(alpha = 0.8f),
            )
            Text(
                stringResource(R.string.modules_pack_fingerprint, pack.packSha256.take(16) + "…"),
                fontFamily = InterFontFamily,
                fontSize = 11.sp,
                color = LabColors.Secondary,
            )
        }
        Spacer(Modifier.width(8.dp))
        // it comes with the app, so it's switched off rather than deleted
        if (pack.preinstalled) {
            AppSwitch(checked = on, onCheckedChange = onToggle)
        } else {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color(0x33FF453A))
                    .clickable(onClick = onRemove),
                contentAlignment = Alignment.Center,
            ) {
                Icon(painterResource(R.drawable.delete), null, tint = Color(0xFFFF8A80), modifier = Modifier.size(18.dp))
            }
        }
    }
}

/** the note that modules come from other people, with the way to the guide for making one */
@Composable
private fun ThirdPartyCard(onDocs: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(84.dp)
            .clip(CardShape)
            .background(LabColors.Card)
            .clickable(onClick = onDocs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TwoPhones(Modifier.padding(start = 26.dp, top = 12.dp).width(84.dp).fillMaxHeight())
        Spacer(Modifier.width(18.dp))
        val docs = stringResource(R.string.modules_third_party_docs)
        Text(
            buildAnnotatedString {
                append(stringResource(R.string.modules_third_party))
                append(' ')
                withStyle(SpanStyle(color = Color.White, fontWeight = FontWeight.Bold)) { append(docs) }
            },
            fontFamily = InterFontFamily, fontSize = 12.5.sp, lineHeight = 16.sp, letterSpacing = (-0.2).sp,
            color = LabColors.Secondary,
            modifier = Modifier.weight(1f).padding(end = 18.dp),
        )
    }
}

// the mock's two phones leaning on each other, cut off by the card's bottom edge
@Composable
private fun TwoPhones(modifier: Modifier) {
    Canvas(modifier) {
        val phone = Size(size.width * 0.58f, size.height * 1.25f)
        val corner = CornerRadius(phone.width * 0.16f)
        val outline = Stroke(1.dp.toPx())
        rotate(-7f, pivot = Offset(phone.width * 0.4f, size.height)) {
            drawRoundRect(
                brush = Brush.verticalGradient(listOf(Color(0xFF3A3A3D), Color(0xFF2A2A2C))),
                topLeft = Offset(0f, size.height * 0.16f),
                size = phone,
                cornerRadius = corner,
            )
        }
        rotate(5f, pivot = Offset(size.width * 0.7f, size.height)) {
            val left = size.width - phone.width
            drawRoundRect(color = Color(0xFF161618), topLeft = Offset(left, 0f), size = phone, cornerRadius = corner)
            drawRoundRect(color = Color.White.copy(alpha = 0.16f), topLeft = Offset(left, 0f), size = phone, cornerRadius = corner, style = outline)
        }
    }
}
