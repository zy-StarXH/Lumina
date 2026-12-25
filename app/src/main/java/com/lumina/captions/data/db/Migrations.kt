package com.lumina.captions.data.db

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

val MIGRATION_1_2 = object : Migration(1, 2) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE video_tasks ADD COLUMN subtitleOffsetMs INTEGER NOT NULL DEFAULT 0")
        db.execSQL("ALTER TABLE video_tasks ADD COLUMN lastPositionMs INTEGER NOT NULL DEFAULT 0")
    }
}
