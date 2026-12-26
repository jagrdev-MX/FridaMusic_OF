package com.jagr.fridamusic.notifications

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import com.jagr.fridamusic.db.entities.NotificationHistoryEntity
import com.mochyy.mochymusic.db.MusicDatabase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Copies only V2's notification history. The old song.db is never modified or deleted. */
object LegacyNotificationHistoryImporter {
    suspend fun importIfPresent(context: Context, database: MusicDatabase) = withContext(Dispatchers.IO) {
        val marker = context.getSharedPreferences("notification_history_import", Context.MODE_PRIVATE)
        if (marker.getBoolean("v2_done", false)) return@withContext
        val oldFile = context.getDatabasePath("song.db")
        if (!oldFile.isFile) {
            return@withContext
        }
        SQLiteDatabase.openDatabase(oldFile.path, null, SQLiteDatabase.OPEN_READONLY).use { old ->
            val exists = old.rawQuery("SELECT 1 FROM sqlite_master WHERE type='table' AND name='notification_history'", null)
                .use { it.moveToFirst() }
            if (exists) old.rawQuery("SELECT * FROM notification_history ORDER BY deliveredAt DESC LIMIT 200", null).use { cursor ->
                fun text(name: String): String? = cursor.getColumnIndex(name).takeIf { it >= 0 && !cursor.isNull(it) }?.let(cursor::getString)
                fun number(name: String): Long? = cursor.getColumnIndex(name).takeIf { it >= 0 && !cursor.isNull(it) }?.let(cursor::getLong)
                while (cursor.moveToNext()) {
                    val id = text("id") ?: continue
                    database.insertNotificationHistory(NotificationHistoryEntity(
                        id = id, candidateId = text("candidateId").orEmpty(), type = text("type").orEmpty(),
                        contentType = text("contentType").orEmpty(), contentId = text("contentId"),
                        title = text("title").orEmpty(), body = text("body").orEmpty(), artworkUrl = text("artworkUrl"),
                        deepLink = text("deepLink"), source = text("source"), reason = text("reason"),
                        deliveredAt = number("deliveredAt") ?: 0L, readAt = number("readAt"), dismissedAt = number("dismissedAt"),
                    ))
                }
            }
        }
        database.trimNotificationHistory(200)
        marker.edit().putBoolean("v2_done", true).apply()
    }
}
