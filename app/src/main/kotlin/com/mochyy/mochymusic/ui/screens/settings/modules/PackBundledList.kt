// the modules a pack brings, on its add sheet: one switch each, and the reason when one can't come along

package com.mochyy.mochymusic.ui.screens.settings.modules

import android.content.Context
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.modules.pack.BundledModule
import com.mochyy.mochymusic.pack.PackModuleEntry
import com.mochyy.mochymusic.ui.component.AppSwitch
import com.mochyy.mochymusic.ui.screens.search.SearchColors

/** why a bundled module can't be picked right now, or null when it can */
internal fun bundledProblem(context: Context, module: BundledModule, storeReady: Boolean, isTaken: (String?) -> Boolean): String? = when {
    module.problem != null -> module.problem
    isTaken(module.entry.moduleId) -> context.getString(R.string.pack_module_have_it)
    module.entry.isStore && !storeReady -> context.getString(R.string.pack_module_store_signed_out)
    else -> null
}

@Composable
internal fun PackBundledList(
    bundled: List<BundledModule>,
    problems: Map<PackModuleEntry, String?>,
    chosen: Set<PackModuleEntry>,
    onToggle: (PackModuleEntry, Boolean) -> Unit,
) {
    if (bundled.isEmpty()) return
    Spacer(Modifier.height(10.dp))
    Text(
        pluralStringResource(R.plurals.modules_pack_brings, bundled.size, bundled.size),
        color = Color.White,
        fontSize = 13.sp,
        fontWeight = FontWeight.SemiBold,
    )
    bundled.forEach { module ->
        val problem = problems[module.entry]
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
        ) {
            Column(Modifier.weight(1f)) {
                Text(module.entry.name, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                Text(
                    problem ?: stringResource(if (module.entry.isStore) R.string.modules_pack_module_from_store else R.string.modules_pack_module_in_pack),
                    color = if (problem != null) Color(0xFFFFB340) else SearchColors.Secondary,
                    fontSize = 11.5.sp,
                    lineHeight = 15.sp,
                )
            }
            Spacer(Modifier.width(12.dp))
            AppSwitch(
                checked = problem == null && module.entry in chosen,
                onCheckedChange = { on -> onToggle(module.entry, on) },
                enabled = problem == null,
            )
        }
    }
}
