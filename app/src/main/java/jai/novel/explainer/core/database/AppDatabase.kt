package jai.novel.explainer.core.database

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        BookEntity::class,
        ParagraphEntity::class,
        StoryBibleEntryEntity::class,
        SegmentEntity::class,
        BatchSummaryEntity::class,
        ReadingPositionEntity::class,
        UsageCounterEntity::class,
        QueueRequestEntity::class
    ],
    version = 2,
    exportSchema = true
)
@TypeConverters(Converters::class)
abstract class AppDatabase : RoomDatabase() {
    abstract fun bookDao(): BookDao
    abstract fun paragraphDao(): ParagraphDao
    abstract fun storyBibleDao(): StoryBibleDao
    abstract fun segmentDao(): SegmentDao
    abstract fun batchSummaryDao(): BatchSummaryDao
    abstract fun readingPositionDao(): ReadingPositionDao
    abstract fun usageCounterDao(): UsageCounterDao
    abstract fun queueRequestDao(): QueueRequestDao

    companion object {
        @Volatile
        private var INSTANCE: AppDatabase? = null

        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "ALTER TABLE `segments` ADD COLUMN `mode` TEXT NOT NULL DEFAULT 'EXPLAIN'"
                )
                db.execSQL("DROP INDEX IF EXISTS `index_segments_bookId_pageNumber`")
                db.execSQL("DROP INDEX IF EXISTS `index_segments_bookId_status`")
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_segments_bookId_mode_pageNumber` " +
                        "ON `segments` (`bookId`, `mode`, `pageNumber`)"
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_segments_bookId_mode_status` " +
                        "ON `segments` (`bookId`, `mode`, `status`)"
                )
            }
        }

        fun getInstance(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "novel_explainer.db"
                )
                    .addMigrations(MIGRATION_1_2)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
