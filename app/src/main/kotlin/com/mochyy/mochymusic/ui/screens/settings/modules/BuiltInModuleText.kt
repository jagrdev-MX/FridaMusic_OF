package com.mochyy.mochymusic.ui.screens.settings.modules

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.module.ModuleChoice
import com.mochyy.mochymusic.module.ServiceIds
import com.mochyy.mochymusic.module.jiosaavn.JioSaavnModule
import com.mochyy.mochymusic.module.monochrome.MonochromeModule
import com.mochyy.mochymusic.modules.ModuleEntry
import com.mochyy.mochymusic.modules.ModuleOrigin
import java.util.Locale

// translated text for bundled and official service modules on screen only, their ids and saved picks stay the same
@Composable
internal fun builtInModuleDescription(entry: ModuleEntry): String {
    val isBuiltInOrOfficial = entry.origin == ModuleOrigin.BuiltIn || (entry.origin is ModuleOrigin.Pack && entry.origin.official)
    if (!isBuiltInOrOfficial) return entry.module.info.description
    val resource = when (entry.id) {
        ServiceIds.APPLE_MUSIC -> R.string.builtin_module_apple_description
        ServiceIds.SPOTIFY -> R.string.builtin_module_spotify_description
        MonochromeModule.Id -> R.string.builtin_module_monochrome_description
        JioSaavnModule.Id -> R.string.builtin_module_jiosaavn_description
        else -> return entry.module.info.description
    }
    return stringResource(resource)
}

// outside modules and choices we don't know keep their own text, new options included
@Composable
internal fun builtInModuleChoice(entry: ModuleEntry, choice: ModuleChoice): ModuleChoice {
    val isBuiltInOrOfficial = entry.origin == ModuleOrigin.BuiltIn || (entry.origin is ModuleOrigin.Pack && entry.origin.official)
    if (!isBuiltInOrOfficial) return choice
    val apple = entry.id == ServiceIds.APPLE_MUSIC
    val saavn = entry.id == JioSaavnModule.Id
    if (!apple && !saavn) return choice
    if (choice.id == "quality") {
        val options = choice.options.map { option ->
            val description = when {
                apple && option.id == "aac256" -> R.string.builtin_module_apple_aac_description
                apple && option.id == "he64" -> R.string.builtin_module_apple_he_description
                saavn && option.id == JioSaavnModule.Option320 -> R.string.builtin_module_saavn_320_description
                saavn && option.id == JioSaavnModule.Option160 -> R.string.builtin_module_saavn_160_description
                saavn && option.id == JioSaavnModule.Option96 -> R.string.builtin_module_saavn_96_description
                else -> null
            }
            if (description == null) option else option.copy(description = stringResource(description))
        }
        return choice.copy(label = stringResource(R.string.builtin_module_stream), options = options)
    }
    if (apple && choice.id == "region") {
        val displayLocale = LocalConfiguration.current.locales[0]
        val options = choice.options.map { option ->
            when {
                option.id == "auto" -> option.copy(
                    label = stringResource(R.string.builtin_module_account_region),
                    description = stringResource(R.string.builtin_module_account_region_description),
                )
                option.id in AppleCatalogRegions -> {
                    val country = Locale.Builder().setRegion(option.id.uppercase(Locale.ROOT)).build()
                        .getDisplayCountry(displayLocale)
                    option.copy(label = country, description = stringResource(R.string.builtin_module_region_description, country))
                }
                else -> option
            }
        }
        return choice.copy(label = stringResource(R.string.builtin_module_region), options = options)
    }
    return choice
}

private val AppleCatalogRegions = setOf("us", "gb", "jp", "kr", "id", "sg", "my", "ph", "th", "in", "au", "ca", "de", "fr", "br", "mx")
