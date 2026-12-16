// BrowseViewModel.kt

package com.mochyy.mochymusic.viewmodels

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mochyy.mochymusic.backend.CatalogBackend
import com.mochyy.mochymusic.module.catalog.CatalogItem
import com.mochyy.mochymusic.utils.reportException
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class BrowseViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle
) : ViewModel() {
    private val browseId: String? = savedStateHandle.get<String>("browseId")

    val items = MutableStateFlow<List<CatalogItem>?>(null)
    val title = MutableStateFlow<String?>("")
    val failed = MutableStateFlow(false)

    init { reload() }

    fun reload() {
        viewModelScope.launch {
            failed.value = false
            val id = browseId?.takeIf { it.isNotBlank() && it != "null" }
                ?: run { failed.value = true; return@launch }
                CatalogBackend.browse(id, null).onSuccess { result ->

                    title.value = result.title

                    val allItems = result.items.flatMap { it.items }
                    items.value = allItems
                }.onFailure {
                    failed.value = true
                    reportException(it)
                }
        }
    }
}
