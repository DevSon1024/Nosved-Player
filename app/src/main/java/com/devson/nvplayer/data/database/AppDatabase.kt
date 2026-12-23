package com.devson.nvplayer.data.database

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        WatchHistoryEntity::class,
        CachedVideoMetadata::class,
        SeriesEntity::class,
        SeasonEntity::class,
        EpisodeEntity::class,
        MovieEntity::class,
        DailyWatchEntity::class,
        StreakStateEntity::class,
        PlaylistEntity::class,
        PlaylistVideoEntity::class
    ],
    version = 13,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun watchHistoryDao(): WatchHistoryDao
    abstract fun videoMetadataDao(): VideoMetadataDao
    abstract fun mediaLibraryDao(): MediaLibraryDao
    abstract fun dailyWatchDao(): DailyWatchDao
    abstract fun streakDao(): StreakDao
    abstract fun playlistDao(): PlaylistDao

    companion object {
        @Volatile
        private var INSTANCE: AppDatabase? = null

        val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                // Create series table
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `series` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `title` TEXT NOT NULL,
                        `tmdbId` INTEGER,
                        `synopsis` TEXT,
                        `posterUri` TEXT
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_series_title` ON `series` (`title`)")

                // Create seasons table
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `seasons` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `seriesId` INTEGER NOT NULL,
                        `seasonNumber` INTEGER NOT NULL,
                        FOREIGN KEY(`seriesId`) REFERENCES `series`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_seasons_seriesId` ON `seasons` (`seriesId`)")

                // Create episodes table
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `episodes` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `seasonId` INTEGER NOT NULL,
                        `episodeNumber` INTEGER NOT NULL,
                        `title` TEXT,
                        `fileUri` TEXT NOT NULL,
                        `durationMillis` INTEGER NOT NULL DEFAULT 0,
                        `lastPlaybackPosition` INTEGER NOT NULL,
                        `isWatched` INTEGER NOT NULL,
                        `introStart` INTEGER,
                        `introEnd` INTEGER,
                        FOREIGN KEY(`seasonId`) REFERENCES `seasons`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_episodes_seasonId` ON `episodes` (`seasonId`)")
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_episodes_fileUri` ON `episodes` (`fileUri`)")

                // Create movies table
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `movies` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `title` TEXT NOT NULL,
                        `year` INTEGER,
                        `fileUri` TEXT NOT NULL,
                        `durationMillis` INTEGER NOT NULL DEFAULT 0,
                        `lastPlaybackPosition` INTEGER NOT NULL,
                        `isWatched` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_movies_fileUri` ON `movies` (`fileUri`)")
            }
        }

        val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                // Create vault_media table
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `vault_media` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `title` TEXT NOT NULL,
                        `originalUri` TEXT NOT NULL,
                        `vaultPath` TEXT NOT NULL,
                        `thumbnailPath` TEXT,
                        `fileSize` INTEGER NOT NULL,
                        `durationMs` INTEGER NOT NULL,
                        `dateAdded` INTEGER NOT NULL,
                        `lastPlaybackPosition` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_vault_media_vaultPath` ON `vault_media` (`vaultPath`)")
            }
        }

        private fun addColumnIfNotExists(db: SupportSQLiteDatabase, tableName: String, columnName: String, columnDef: String) {
            try {
                val cursor = db.query("PRAGMA table_info(`$tableName`)")
                var exists = false
                while (cursor.moveToNext()) {
                    val nameIndex = cursor.getColumnIndex("name")
                    if (nameIndex != -1 && cursor.getString(nameIndex).equals(columnName, ignoreCase = true)) {
                        exists = true
                        break
                    }
                }
                cursor.close()
                if (!exists) {
                    db.execSQL("ALTER TABLE `$tableName` ADD COLUMN `$columnName` $columnDef")
                }
            } catch (_: Exception) {
                // Ignore if duplicate or unable to alter
            }
        }

        val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                addColumnIfNotExists(db, "episodes", "durationMillis", "INTEGER NOT NULL DEFAULT 0")
                addColumnIfNotExists(db, "movies", "durationMillis", "INTEGER NOT NULL DEFAULT 0")
            }
        }

        val MIGRATION_7_8 = object : Migration(7, 8) {
            override fun migrate(db: SupportSQLiteDatabase) {
                addColumnIfNotExists(db, "vault_media", "storageMode", "TEXT NOT NULL DEFAULT 'ENCRYPTED'")
                addColumnIfNotExists(db, "vault_media", "formatVersion", "INTEGER NOT NULL DEFAULT 1")
                addColumnIfNotExists(db, "vault_media", "originalExtension", "TEXT NOT NULL DEFAULT 'mp4'")
            }
        }

        val MIGRATION_8_9 = object : Migration(8, 9) {
            override fun migrate(db: SupportSQLiteDatabase) {
                addColumnIfNotExists(db, "cached_video_metadata", "frameRate", "REAL")
                addColumnIfNotExists(db, "cached_video_metadata", "embeddedSubtitles", "TEXT")
                addColumnIfNotExists(db, "cached_video_metadata", "externalSubtitles", "TEXT")
            }
        }

        val MIGRATION_9_10 = object : Migration(9, 10) {
            override fun migrate(db: SupportSQLiteDatabase) {
                // Add persistent history columns to watch_history
                addColumnIfNotExists(db, "watch_history", "historyId", "TEXT NOT NULL DEFAULT ''")
                addColumnIfNotExists(db, "watch_history", "originalPath", "TEXT")
                addColumnIfNotExists(db, "watch_history", "folderName", "TEXT")
                addColumnIfNotExists(db, "watch_history", "durationMs", "INTEGER NOT NULL DEFAULT 0")
                addColumnIfNotExists(db, "watch_history", "totalPlaybackTimeMs", "INTEGER NOT NULL DEFAULT 0")
                addColumnIfNotExists(db, "watch_history", "firstWatchedAt", "INTEGER NOT NULL DEFAULT 0")
                addColumnIfNotExists(db, "watch_history", "watchDate", "TEXT NOT NULL DEFAULT ''")
                addColumnIfNotExists(db, "watch_history", "isDeleted", "INTEGER NOT NULL DEFAULT 0")
                addColumnIfNotExists(db, "watch_history", "isCompleted", "INTEGER NOT NULL DEFAULT 0")
                addColumnIfNotExists(db, "watch_history", "playbackProgress", "REAL NOT NULL DEFAULT 0")

                // Backfill existing rows so historyId matches uri and firstWatchedAt matches lastPlayedAt
                db.execSQL("UPDATE `watch_history` SET `historyId` = `uri` WHERE `historyId` = ''")
                db.execSQL("UPDATE `watch_history` SET `firstWatchedAt` = `lastPlayedAt` WHERE `firstWatchedAt` = 0")

                // Create indices for watch_history
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_watch_history_watchDate` ON `watch_history` (`watchDate`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_watch_history_lastPlayedAt` ON `watch_history` (`lastPlayedAt`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_watch_history_isDeleted` ON `watch_history` (`isDeleted`)")

                // Create daily_watch_records table
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `daily_watch_records` (
                        `date` TEXT NOT NULL,
                        `qualifyingVideoCount` INTEGER NOT NULL DEFAULT 0,
                        `qualifyingVideoUris` TEXT NOT NULL DEFAULT '',
                        PRIMARY KEY(`date`)
                    )
                    """.trimIndent()
                )

                // Create streak_state table
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `streak_state` (
                        `id` INTEGER NOT NULL,
                        `currentStreak` INTEGER NOT NULL DEFAULT 0,
                        `longestStreak` INTEGER NOT NULL DEFAULT 0,
                        `lastQualifyingWatchDate` TEXT,
                        `lastUpdatedTimestamp` INTEGER NOT NULL DEFAULT 0,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )

                // Initialize singleton streak state row
                db.execSQL(
                    """
                    INSERT OR IGNORE INTO `streak_state` (`id`, `currentStreak`, `longestStreak`, `lastQualifyingWatchDate`, `lastUpdatedTimestamp`)
                    VALUES (1, 0, 0, NULL, 0)
                    """.trimIndent()
                )
            }
        }

        val MIGRATION_10_11 = object : Migration(10, 11) {
            override fun migrate(db: SupportSQLiteDatabase) {
                addColumnIfNotExists(db, "cached_video_metadata", "width", "INTEGER NOT NULL DEFAULT 0")
                addColumnIfNotExists(db, "cached_video_metadata", "height", "INTEGER NOT NULL DEFAULT 0")
            }
        }

        val MIGRATION_11_12 = object : Migration(11, 12) {
            override fun migrate(db: SupportSQLiteDatabase) {
                // VaultEntity moved to dedicated VaultDatabase in :feature:vault-impl;
                // leave legacy vault_media table intact for one-time migration on first VaultDatabase open.
            }
        }

        val MIGRATION_12_13 = object : Migration(12, 13) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `playlists` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `name` TEXT NOT NULL,
                        `description` TEXT NOT NULL,
                        `systemType` TEXT NOT NULL,
                        `coverUri` TEXT,
                        `createdAt` INTEGER NOT NULL,
                        `updatedAt` INTEGER NOT NULL,
                        `isPinned` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `playlist_videos` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `playlistId` INTEGER NOT NULL,
                        `videoUri` TEXT NOT NULL,
                        `videoId` INTEGER NOT NULL,
                        `videoPath` TEXT NOT NULL,
                        `displayName` TEXT NOT NULL,
                        `durationMs` INTEGER NOT NULL,
                        `position` INTEGER NOT NULL,
                        `addedAt` INTEGER NOT NULL,
                        FOREIGN KEY(`playlistId`) REFERENCES `playlists`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_playlist_videos_playlistId` ON `playlist_videos` (`playlistId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_playlist_videos_videoUri` ON `playlist_videos` (`videoUri`)")
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_playlist_videos_playlistId_videoUri` ON `playlist_videos` (`playlistId`, `videoUri`)")
            }
        }

        fun getDatabase(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                val instance = Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "app_database"
                )
                .addMigrations(MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7, MIGRATION_7_8, MIGRATION_8_9, MIGRATION_9_10, MIGRATION_10_11, MIGRATION_11_12, MIGRATION_12_13)
                .build()
                INSTANCE = instance
                instance
            }
        }
    }
}
