package com.music.innertube.models

// one slice of youtube's "most replayed" graph: where it starts, how long it runs, and how hot it is from 0 to 1
data class ReplayMarker(
    val startMs: Long,
    val durationMs: Long,
    val heat: Float,
)
