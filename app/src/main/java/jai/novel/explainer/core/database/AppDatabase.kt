package jai.novel.explainer.core.database

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters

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

        fun getInstance(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "novel_explainer.db"
                )
                    .fallbackToDestructiveMigration()
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
