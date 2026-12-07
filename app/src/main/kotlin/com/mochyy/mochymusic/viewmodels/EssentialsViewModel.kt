// the essentials page's state: the signed list, and the one pack being installed or already in

package com.mochyy.mochymusic.viewmodels

import androidx.annotation.StringRes
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mochyy.mochymusic.modules.EssentialInstall
import com.mochyy.mochymusic.modules.EssentialList
import com.mochyy.mochymusic.modules.EssentialPack
import com.mochyy.mochymusic.modules.EssentialPacks
import com.mochyy.mochymusic.modules.ModuleRegistry
import com.mochyy.mochymusic.modules.pack.InstalledPackInfo
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class EssentialsViewModel @Inject constructor(
    private val essentials: EssentialPacks,
    registry: ModuleRegistry,
) : ViewModel() {

    /** the pack that came with mochy, once it's in; it may still be going in on a very first start */
    val preinstalled: StateFlow<InstalledPackInfo?> = registry.installedPacks
        .map { packs -> packs.firstOrNull { it.preinstalled } }
        .stateIn(viewModelScope, SharingStarted.Eagerly, registry.installedPacks.value.firstOrNull { it.preinstalled })

    /** null while the list is still on its way */
    var list by mutableStateOf<EssentialList?>(null)
        private set

    var installing by mutableStateOf<String?>(null)
        private set

    /** the pack picked this run; only one can be */
    var installed by mutableStateOf<String?>(null)
        private set

    @get:StringRes
    var problem by mutableStateOf<Int?>(null)
        private set

    fun load() {
        if (list is EssentialList.Found) return
        list = null
        viewModelScope.launch { list = essentials.load() }
    }

    fun retry() {
        list = null
        viewModelScope.launch { list = essentials.load() }
    }

    fun install(pack: EssentialPack) {
        if (installing != null || installed != null) return
        installing = pack.id
        problem = null
        viewModelScope.launch {
            when (val result = essentials.install(pack)) {
                EssentialInstall.Done -> installed = pack.id
                is EssentialInstall.Failed -> problem = result.message
            }
            installing = null
        }
    }

    /** true when an essential pack is already on this phone, so setup can skip straight past picking one */
    suspend fun hasOne(): Boolean = essentials.hasOne()
}
