package com.devson.nvplayer.feature.vault.impl.data.database

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [VaultEntity::class],
    version = 1,
    exportSchema = false
)
@TypeConverters(VaultConverters::class)
abstract class VaultDatabase : RoomDatabase() {
    abstract fun vaultDao(): VaultDao

    companion object {
        @Volatile
        private var INSTANCE: VaultDatabase? = null

        fun getDatabase(context: Context): VaultDatabase {
            val appContext = context.applicationContext
            return INSTANCE ?: synchronized(this) {
                val instance = Room.databaseBuilder(
                    appContext,
                    VaultDatabase::class.java,
                    "vault_database"
                )
                    .addCallback(object : Callback() {
                        override fun onCreate(db: SupportSQLiteDatabase) {
                            super.onCreate(db)
                            migrateLegacyVaultMediaIfPresent(appContext, db)
                        }
                    })
                    .fallbackToDestructiveMigration()
                    .build()
                INSTANCE = instance
                instance
            }
        }

        private fun migrateLegacyVaultMediaIfPresent(
            context: Context,
            targetDb: SupportSQLiteDatabase
        ) {
            val legacyDbFile = context.getDatabasePath("app_database")
            if (!legacyDbFile.exists()) return
            var legacyDb: SQLiteDatabase? = null
            try {
                legacyDb = SQLiteDatabase.openDatabase(
                    legacyDbFile.absolutePath,
                    null,
                    SQLiteDatabase.OPEN_READONLY
                )
                val tableCursor = legacyDb.rawQuery(
                    "SELECT name FROM sqlite_master WHERE type='table' AND name='vault_media'",
                    null
                )
                val hasTable = tableCursor.use { it.moveToFirst() }
                if (!hasTable) return

                val cursor = legacyDb.rawQuery("SELECT * FROM `vault_media`", null)
                cursor.use { c ->
                    val titleIdx = c.getColumnIndex("title")
                    val origUriIdx = c.getColumnIndex("originalUri")
                    val vaultPathIdx = c.getColumnIndex("vaultPath")
                    val thumbIdx = c.getColumnIndex("thumbnailPath")
                    val sizeIdx = c.getColumnIndex("fileSize")
                    val durIdx = c.getColumnIndex("durationMs")
                    val dateIdx = c.getColumnIndex("dateAdded")
                    val posIdx = c.getColumnIndex("lastPlaybackPosition")
                    val modeIdx = c.getColumnIndex("storageMode")
                    val verIdx = c.getColumnIndex("formatVersion")
                    val extIdx = c.getColumnIndex("originalExtension")

                    while (c.moveToNext()) {
                        if (titleIdx < 0 || origUriIdx < 0 || vaultPathIdx < 0 || sizeIdx < 0) continue
                        val values = ContentValues().apply {
                            put("title", c.getString(titleIdx))
                            put("originalUri", c.getString(origUriIdx))
                            put("vaultPath", c.getString(vaultPathIdx))
                            if (thumbIdx >= 0 && !c.isNull(thumbIdx)) {
                                put("thumbnailPath", c.getString(thumbIdx))
                            }
                            put("fileSize", c.getLong(sizeIdx))
                            put("durationMs", if (durIdx >= 0) c.getLong(durIdx) else 0L)
                            put("dateAdded", if (dateIdx >= 0) c.getLong(dateIdx) else System.currentTimeMillis())
                            put("lastPlaybackPosition", if (posIdx >= 0) c.getLong(posIdx) else 0L)
                            put("storageMode", if (modeIdx >= 0 && !c.isNull(modeIdx)) c.getString(modeIdx) else "ENCRYPTED")
                            put("formatVersion", if (verIdx >= 0) c.getInt(verIdx) else 1)
                            put("originalExtension", if (extIdx >= 0 && !c.isNull(extIdx)) c.getString(extIdx) else "mp4")
                        }
                        targetDb.insert("vault_media", SQLiteDatabase.CONFLICT_IGNORE, values)
                    }
                }
            } catch (_: Exception) {
                // Best-effort one-time migration from legacy AppDatabase
            } finally {
                try {
                    legacyDb?.close()
                } catch (_: Exception) {
                }
            }
        }
    }
}
