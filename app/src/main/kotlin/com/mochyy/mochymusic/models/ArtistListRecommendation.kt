// ArtistListRecommendation.kt

package com.mochyy.mochymusic.models

import com.mochyy.mochymusic.module.catalog.CatalogItem

data class ArtistGroup(
    val artistName: String,
    val artistId: String?,
    val artistThumbnailUrl: String?,
    val items: List<CatalogItem>,
)
