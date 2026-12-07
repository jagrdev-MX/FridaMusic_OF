package com.mochyy.mochymusic.playback

// a dash stream's init and media segments don't carry the song's cache key since media3 keys each segment request by the segment's own resolved url, such a key is an already resolved address and not a song id and must never be looked up on youtube, and youtube song ids, module keys and linked phone keys never start with a url scheme
internal fun isResolvedUrlCacheKey(key: String): Boolean =
    key.startsWith("https://", ignoreCase = true) ||
        key.startsWith("http://", ignoreCase = true) ||
        key.startsWith("data:", ignoreCase = true)
