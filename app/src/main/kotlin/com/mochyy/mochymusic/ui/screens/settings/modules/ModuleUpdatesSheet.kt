// the module store's updates: which added modules have a newer copy waiting, and the sheet that lists them with a button each and one for all; it stays open while they go through

package com.mochyy.mochymusic.ui.screens.settings.modules

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.modules.ModuleEntry
import com.mochyy.mochymusic.modules.ModuleRegistry.LinkCheck
import com.mochyy.mochymusic.modules.browser.FeedInstall
import com.mochyy.mochymusic.modules.browser.FeedModule
import com.mochyy.mochymusic.modules.browser.FeedResult
import com.mochyy.mochymusic.ui.component.LocalZoomOutOverlayState
import com.mochyy.mochymusic.ui.component.PopupSheetRowSurface
import com.mochyy.mochymusic.ui.component.PopupSheetState
import com.mochyy.mochymusic.ui.component.SheetPillButton
import com.mochyy.mochymusic.ui.theme.InterFontFamily
import com.mochyy.mochymusic.viewmodels.ModuleBrowserViewModel
import com.mochyy.mochymusic.viewmodels.ModulesViewModel
import kotlinx.coroutines.launch

// the button on a row that's done
private val BrowserDone = Color(0xFF3A3A3A)

/** an added module with a newer copy waiting: at its own link it updates right here, a newer post in the store goes through the add sheet again */
internal class PendingUpdate(
    val key: String,
    val name: String,
    val logoId: String,
    val icon: String?,
    val fromStore: Boolean,
    val from: String?,
    val to: String?,
    val entry: ModuleEntry?,
    val post: FeedModule?,
) {
    val inPlace: Boolean get() = post == null && entry != null
}

internal fun pendingUpdates(store: List<FeedModule>, entries: List<ModuleEntry>, added: AddedModules): List<PendingUpdate> {
    val out = LinkedHashMap<String, PendingUpdate>()
    // newer copies the app's own check found first, since they need nothing but a tap
    for (entry in entries) {
        val update = entry.update ?: continue
        val info = entry.module.info
        out[entry.id] = PendingUpdate(entry.id, info.name, entry.id, entry.icon, false, info.version, update.version, entry, null)
    }
    val byId = entries.associateBy { it.id }
    for (module in store) {
        if (module.install != FeedInstall.Zip || actionFor(module, added) != BrowserAction.Update) continue
        val id = added.entryFor(module) ?: continue
        if (id in out) continue
        val entry = byId[id]
        out[id] = PendingUpdate(id, module.name, module.moduleId ?: module.id, module.icon, true, entry?.module?.info?.version, module.version, entry, module)
    }
    return out.values.toList()
}

/** every waiting update, a button on each and one that brings all the simple ones in; it stays open until it's swiped away */
internal fun PopupSheetState.showModuleUpdates(browser: ModuleBrowserViewModel, modules: ModulesViewModel) {
    show { ModuleUpdatesContent(browser, modules) }
}

@Composable
private fun ModuleUpdatesContent(browser: ModuleBrowserViewModel, modules: ModulesViewModel) {
    val context = LocalContext.current
    val overlay = LocalZoomOutOverlayState.current
    val scope = rememberCoroutineScope()
    val page by browser.page.collectAsState()
    val fetching by browser.fetching.collectAsState()
    val entries by modules.entries.collectAsState()
    val updating by modules.updating.collectAsState()
    val added = remember(entries) { addedModules(entries) }
    val pending = remember(page, entries, added) { pendingUpdates((page as? FeedResult.Modules)?.modules.orEmpty(), entries, added) }
    // rows stay put once shown, so a done one says so and a list that's empty mid-reload can't close the sheet
    val shown = remember { mutableStateListOf<PendingUpdate>() }
    LaunchedEffect(pending) {
        pending.forEach { update -> if (shown.none { it.key == update.key }) shown.add(update) }
    }
    val waitingKeys = remember(pending) { pending.mapTo(HashSet()) { it.key } }
    // only trust "it's gone from the list" once the modules have actually loaded
    fun done(update: PendingUpdate) = entries.isNotEmpty() && update.key !in waitingKeys
    var runningAll by remember { mutableStateOf(false) }

    // one after another, and one message at the end instead of one per module
    fun updateAll() {
        val waiting = shown.filter { it.inPlace && !done(it) }.mapNotNull { it.entry }
        if (runningAll || waiting.isEmpty()) return
        runningAll = true
        scope.launch {
            val failed = waiting.count { linkProblem(context, modules.update(it.id)) != null }
            runningAll = false
            val message = if (failed == 0) R.string.module_updates_done else R.string.module_updates_some_failed
            Toast.makeText(context, context.getString(message), Toast.LENGTH_LONG).show()
        }
    }

    // a newer post in the store comes down and goes through the add sheet again, on top of this one, which comes back after
    fun updateFromStore(post: FeedModule) {
        scope.launch {
            when (val result = browser.fetch(post)) {
                is LinkCheck.Ready -> overlay.showAddCheckedSheet(result, modules) {}
                LinkCheck.Unreachable -> Toast.makeText(context, context.getString(R.string.module_browser_fetch_failed, post.name), Toast.LENGTH_LONG).show()
                else -> linkProblem(context, result)?.let { Toast.makeText(context, it, Toast.LENGTH_LONG).show() }
            }
        }
    }

    val left = shown.count { !done(it) }
    Column(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 6.dp)) {
        Text(
            if (left > 0) pluralStringResource(R.plurals.module_updates_available, left, left) else stringResource(R.string.module_updates_done),
            color = Color.White, fontFamily = InterFontFamily, fontWeight = FontWeight.Bold, fontSize = 22.sp, letterSpacing = (-0.6).sp,
        )
        Spacer(Modifier.height(4.dp))
        Text(stringResource(R.string.module_updates_body), color = BrowserSoft, fontFamily = InterFontFamily, fontSize = 13.sp, lineHeight = 18.sp)
        Spacer(Modifier.height(16.dp))
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            shown.forEach { update ->
                val post = update.post
                UpdateSheetRow(
                    update = update,
                    done = done(update),
                    busy = (runningAll && update.inPlace) || updating == update.entry?.id || (post != null && fetching == post.id),
                    onUpdate = {
                        val entry = update.entry
                        when {
                            post != null -> updateFromStore(post)
                            entry != null -> scope.launch { context.updateModule(modules, entry) }
                        }
                    },
                )
            }
        }
        if (shown.count { it.inPlace && !done(it) } >= 2) {
            Spacer(Modifier.height(16.dp))
            SheetPillButton(text = stringResource(R.string.module_updates_all), enabled = !runningAll, onClick = ::updateAll)
        }
    }
}

// one waiting update: its icon, name and from which version to which, with its own button, or a quiet updated once it's in
@Composable
private fun UpdateSheetRow(update: PendingUpdate, done: Boolean, busy: Boolean, onUpdate: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(PopupSheetRowSurface).padding(start = 12.dp, end = 12.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        UpdateLogo(update, 42, Modifier)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(update.name, color = Color.White, fontFamily = InterFontFamily, fontWeight = FontWeight.Bold, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val from = update.from?.takeIf { it.isNotBlank() }
            val to = update.to?.takeIf { it.isNotBlank() }
            val detail = if (from != null && to != null && from != to) {
                stringResource(R.string.module_store_update_versions, from, to)
            } else {
                stringResource(R.string.module_updates_newer)
            }
            Text(detail, color = BrowserSoft, fontFamily = InterFontFamily, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Spacer(Modifier.width(10.dp))
        Box(
            Modifier
                .height(30.dp)
                .widthIn(min = 72.dp)
                .clip(RoundedCornerShape(15.dp))
                .background(if (done) BrowserDone else Color.White)
                .clickable(enabled = !busy && !done, onClick = onUpdate)
                .padding(horizontal = 14.dp),
            contentAlignment = Alignment.Center,
        ) {
            if (busy) {
                CircularProgressIndicator(color = Color.Black, strokeWidth = 1.5.dp, modifier = Modifier.size(13.dp))
            } else {
                Text(
                    stringResource(if (done) R.string.module_updates_row_done else R.string.module_update),
                    color = if (done) BrowserSoft else Color.Black, fontFamily = InterFontFamily, fontWeight = FontWeight.Bold, fontSize = 12.sp, maxLines = 1,
                )
            }
        }
    }
}
