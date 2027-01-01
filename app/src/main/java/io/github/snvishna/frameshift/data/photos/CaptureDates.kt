package io.github.snvishna.frameshift.data.photos

import android.content.Context
import androidx.exifinterface.media.ExifInterface
import java.io.File
import java.util.Calendar
import java.util.GregorianCalendar

/**
 * Capture dates are stored as a plain `yyyyMMdd` integer ("date key") rather than an instant.
 * EXIF records the camera's wall-clock date with no reliable time zone, and *On This Day* only
 * compares calendar days, so keeping the date the person saw avoids off-by-one-day errors when
 * they travel or change zones.
 */
object CaptureDates {

    /** Stored in `photos.captureDate` once a photo was scanned and no date could be found. */
    const val UNKNOWN = 0

    private val EXIF_TAGS = listOf(
        ExifInterface.TAG_DATETIME_ORIGINAL,
        ExifInterface.TAG_DATETIME_DIGITIZED,
        ExifInterface.TAG_DATETIME
    )

    // Matches the dates camera apps and messengers put in file names, e.g. IMG_20231213_101112.jpg,
    // PXL_20231213_..., IMG-20190101-WA0001.jpg and Screenshot_2023-12-13-10-11-12.png.
    private val FILE_NAME_DATE = Regex("""(?<!\d)((?:19|20)\d{2})[-_.]?(\d{2})[-_.]?(\d{2})(?!\d)""")

    /** Reads the capture date of [file], falling back to a date in [fileName]; [UNKNOWN] if neither has one. */
    fun read(file: File, fileName: String, todayKey: Int = todayKey()): Int =
        fromExif(runCatching { ExifInterface(file) }.getOrNull(), fileName, todayKey)

    /**
     * Reads the capture date of [model] (a [File] or a linked folder's content URI, see
     * [PhotoDecoder.openStream]), falling back to a date in [fileName].
     */
    fun read(context: Context, model: Any, fileName: String, todayKey: Int = todayKey()): Int {
        if (model is File) return read(model, fileName, todayKey)
        val exif = runCatching { PhotoDecoder.openStream(context, model)?.use { ExifInterface(it) } }.getOrNull()
        return fromExif(exif, fileName, todayKey)
    }

    private fun fromExif(exif: ExifInterface?, fileName: String, todayKey: Int): Int {
        val fromExif = exif?.let {
            runCatching { EXIF_TAGS.firstNotNullOfOrNull { tag -> it.getAttribute(tag)?.let(::parseExifDate) } }.getOrNull()
        }
        return (fromExif ?: parseFileNameDate(fileName))
            ?.takeIf { it <= todayKey }
            ?: UNKNOWN
    }

    /** Parses EXIF's `yyyy:MM:dd HH:mm:ss` format (cameras also write `yyyy-MM-dd`). */
    fun parseExifDate(value: String): Int? {
        val trimmed = value.trim()
        if (trimmed.length < 10) return null
        val year = trimmed.substring(0, 4).toIntOrNull() ?: return null
        val month = trimmed.substring(5, 7).toIntOrNull() ?: return null
        val day = trimmed.substring(8, 10).toIntOrNull() ?: return null
        return dateKeyOrNull(year, month, day)
    }

    fun parseFileNameDate(fileName: String): Int? =
        FILE_NAME_DATE.findAll(fileName).firstNotNullOfOrNull { match ->
            val (year, month, day) = match.destructured
            dateKeyOrNull(year.toInt(), month.toInt(), day.toInt())
        }

    /**
     * True when [dateKey] falls on the same month and day as [todayKey] in an earlier year.
     * Photos from 29 February are shown on 28 February in years that have no 29th.
     */
    fun isAnniversary(dateKey: Int, todayKey: Int): Boolean {
        if (dateKey == UNKNOWN) return false
        val year = dateKey / 10000
        val todayYear = todayKey / 10000
        if (year >= todayYear) return false
        val monthDay = dateKey % 10000
        val todayMonthDay = todayKey % 10000
        if (monthDay == todayMonthDay) return true
        return monthDay == LEAP_DAY && todayMonthDay == FEB_28 && !isLeapYear(todayYear)
    }

    /** Whole years between [dateKey] and [todayKey]. */
    fun yearsAgo(dateKey: Int, todayKey: Int): Int = todayKey / 10000 - dateKey / 10000

    fun todayKey(calendar: Calendar = Calendar.getInstance()): Int =
        calendar.get(Calendar.YEAR) * 10000 +
            (calendar.get(Calendar.MONTH) + 1) * 100 +
            calendar.get(Calendar.DAY_OF_MONTH)

    /** The local calendar day [millis] falls on. */
    fun dayKeyOf(millis: Long): Int = todayKey(Calendar.getInstance().apply { timeInMillis = millis })

    private fun dateKeyOrNull(year: Int, month: Int, day: Int): Int? {
        if (year < 1900 || month !in 1..12 || day < 1) return null
        val maxDay = GregorianCalendar(year, month - 1, 1).getActualMaximum(Calendar.DAY_OF_MONTH)
        if (day > maxDay) return null
        return year * 10000 + month * 100 + day
    }

    private fun isLeapYear(year: Int) = GregorianCalendar().isLeapYear(year)

    private const val LEAP_DAY = 229
    private const val FEB_28 = 228
}
