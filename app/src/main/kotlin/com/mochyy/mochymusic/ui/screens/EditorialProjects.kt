package com.mochyy.mochymusic.ui.screens

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.core.MonochromeAccess
import com.mochyy.mochymusic.module.monochrome.MonochromeModule

/** Local, informational projects. Commercial campaigns have a separate policy and no entry here. */
internal data class EditorialProject(
    val id: String,
    @StringRes val title: Int,
    @StringRes val description: Int,
    @DrawableRes val logo: Int,
    @DrawableRes val banner: Int,
    val moduleId: String?,
    val active: Boolean,
)

internal object EditorialProjects {
    val active: List<EditorialProject>
        get() = listOf(
            EditorialProject(
                id = "frida_purchases",
                title = R.string.editorial_frida_support_title,
                description = R.string.frida_support_no_unlock,
                logo = R.drawable.frida_mark,
                banner = R.drawable.frida_box,
                moduleId = null,
                active = true,
            ),
            EditorialProject(
                id = "fridamusic_monochrome",
                title = R.string.editorial_monochrome_title,
                description = R.string.editorial_monochrome_description,
                logo = R.drawable.provider_monochrome,
                banner = R.drawable.frida_monochrome_banner,
                moduleId = MonochromeModule.Id,
                active = MonochromeAccess.available,
            ),
        ).filter { it.active }
}
