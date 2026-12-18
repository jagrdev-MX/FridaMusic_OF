package com.mochyy.mochymusic.modules

import com.mochyy.mochymusic.constants.ProviderWaitDefaultSeconds

/** Shared timeout for the ordered source resolver. */
object ProviderWait {
    @Volatile var ms: Long = ProviderWaitDefaultSeconds * 1000L
}
