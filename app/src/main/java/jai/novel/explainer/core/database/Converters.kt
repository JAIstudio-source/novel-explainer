package jai.novel.explainer.core.database

import androidx.room.TypeConverter

class Converters {
    @TypeConverter
    fun fromBookFormat(value: BookFormat): String = value.name

    @TypeConverter
    fun toBookFormat(value: String): BookFormat = BookFormat.valueOf(value)

    @TypeConverter
    fun fromAnalysisStatus(value: AnalysisStatus): String = value.name

    @TypeConverter
    fun toAnalysisStatus(value: String): AnalysisStatus = AnalysisStatus.valueOf(value)

    @TypeConverter
    fun fromBibleCategory(value: BibleCategory): String = value.name

    @TypeConverter
    fun toBibleCategory(value: String): BibleCategory = BibleCategory.valueOf(value)

    @TypeConverter
    fun fromSegmentStatus(value: SegmentStatus): String = value.name

    @TypeConverter
    fun toSegmentStatus(value: String): SegmentStatus = SegmentStatus.valueOf(value)

    @TypeConverter
    fun fromSegmentMode(value: SegmentMode): String = value.name

    @TypeConverter
    fun toSegmentMode(value: String): SegmentMode = SegmentMode.valueOf(value)
}
