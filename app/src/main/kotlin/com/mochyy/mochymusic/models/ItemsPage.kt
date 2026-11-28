// ItemsPage.kt

package com.mochyy.mochymusic.models

import com.mochyy.mochymusic.module.catalog.CatalogItem

data class ItemsPage(
    val items: List<CatalogItem>,
    val continuation: String?,
)
