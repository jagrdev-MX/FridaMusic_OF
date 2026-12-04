// SimilarRecommendation.kt

package com.mochyy.mochymusic.models

import com.mochyy.mochymusic.module.catalog.CatalogItem
import com.mochyy.mochymusic.db.entities.LocalItem

data class SimilarRecommendation(
    val title: LocalItem,
    val items: List<CatalogItem>,
)
