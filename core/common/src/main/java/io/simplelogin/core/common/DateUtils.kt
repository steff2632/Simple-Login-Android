package io.simplelogin.core.common

import android.content.Context
import android.text.format.DateFormat
import android.text.format.DateUtils
import android.util.LruCache
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

private const val RELATIVE_CACHE_SIZE = 512

private data class RelativeTimeKey(
    val kind: Int,
    val timestampMillis: Long,
    val nowMinute: Long,
    val locale: Locale,
    val timeZoneId: String,
    val is24Hour: Boolean
)

// DateUtils' relative formatting is slow enough to cause dropped frames when list rows
// are composed while scrolling, so results are memoized per minute and formatting settings.
private val relativeTimeCache = LruCache<RelativeTimeKey, String>(RELATIVE_CACHE_SIZE)

private const val KIND_DATE_TIME = 0
private const val KIND_TIME_SPAN = 1

private inline fun cachedRelative(
    kind: Int,
    timestampMillis: Long,
    nowMillis: Long,
    locale: Locale,
    is24Hour: Boolean,
    format: () -> String
): String {
    val key = RelativeTimeKey(
        kind = kind,
        timestampMillis = timestampMillis,
        nowMinute = nowMillis / DateUtils.MINUTE_IN_MILLIS,
        locale = locale,
        timeZoneId = TimeZone.getDefault().id,
        is24Hour = is24Hour
    )
    return relativeTimeCache.get(key) ?: format().also { relativeTimeCache.put(key, it) }
}

fun Double.relativeDateTime(context: Context): String {
    val timestampMillis = (this * 1_000).toLong()
    return cachedRelative(
        kind = KIND_DATE_TIME,
        timestampMillis = timestampMillis,
        nowMillis = System.currentTimeMillis(),
        locale = context.resources.configuration.locales[0],
        is24Hour = DateFormat.is24HourFormat(context)
    ) {
        DateUtils.getRelativeDateTimeString(
            context,
            timestampMillis,
            DateUtils.MINUTE_IN_MILLIS,
            DateUtils.WEEK_IN_MILLIS,
            DateUtils.FORMAT_SHOW_DATE or
                DateUtils.FORMAT_SHOW_TIME or
                DateUtils.FORMAT_SHOW_YEAR or
                DateUtils.FORMAT_ABBREV_RELATIVE or
                DateUtils.FORMAT_ABBREV_MONTH
        ).toString()
    }
}

fun Double.timeAndFullDate(): String {
    val dateFormat = SimpleDateFormat("HH:mm MMMM d, yyyy", Locale.getDefault())
    return dateFormat.format(Date((this * 1_000).toLong()))
}

fun Double.relativeTimeSpan(): String {
    val timestampMillis = (this * 1_000).toLong()
    val nowMillis = System.currentTimeMillis()
    return cachedRelative(
        kind = KIND_TIME_SPAN,
        timestampMillis = timestampMillis,
        nowMillis = nowMillis,
        locale = Locale.getDefault(),
        is24Hour = false
    ) {
        DateUtils.getRelativeTimeSpanString(
            timestampMillis,
            nowMillis,
            DateUtils.MINUTE_IN_MILLIS
        ).toString()
    }
}
