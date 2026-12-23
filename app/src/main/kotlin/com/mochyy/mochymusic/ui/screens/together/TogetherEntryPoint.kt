package com.mochyy.mochymusic.ui.screens.together

import com.mochyy.mochymusic.eq.AudioFxService
import com.mochyy.mochymusic.eq.AudioLabStore
import com.mochyy.mochymusic.together.Together
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

@EntryPoint
@InstallIn(SingletonComponent::class)
interface TogetherEntryPoint {
    fun together(): Together
    fun audioLab(): AudioLabStore
    fun audioFx(): AudioFxService
}
