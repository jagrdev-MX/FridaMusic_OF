package com.mochyy.mochymusic.db

// one play from the event table without its song attached, the timestamp is the stored column as is, the local wall clock time of the play encoded as epoch millis in utc
data class RecapEventRow(
    val songId: String,
    val timestamp: Long,
    val playTime: Long,
)
