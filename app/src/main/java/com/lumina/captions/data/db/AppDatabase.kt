package com.lumina.captions.data.db

import androidx.room.Database
import androidx.room.RoomDatabase

@Database(
    entities = [
        ProviderEntity::class,
        UsageEntity::class,
        VideoTaskEntity::class,
        SubtitleCueEntity::class,
    ],
    version = 1,
    exportSchema = true,
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun providerDao(): ProviderDao
    abstract fun usageDao(): UsageDao
    abstract fun videoTaskDao(): VideoTaskDao
    abstract fun subtitleCueDao(): SubtitleCueDao
}
