package com.lumina.captions.util

import java.util.Locale
import kotlin.math.roundToLong

fun formatDuration(ms: Long): String {
    val total = (ms.coerceAtLeast(0L) / 1000.0).roundToLong()
    val h = total / 3600
    val m = (total % 3600) / 60
    val s = total % 60
    return if (h > 0) String.format(Locale.US, "%d:%02d:%02d", h, m, s)
    else String.format(Locale.US, "%02d:%02d", m, s)
}

fun formatPreciseTime(ms: Long): String {
    val t = ms.coerceAtLeast(0L)
    val m = t / 60_000
    val s = (t % 60_000) / 1000
    val tenth = (t % 1000) / 100
    return String.format(Locale.US, "%02d:%02d.%d", m, s, tenth)
}

fun formatTimecodeInput(ms: Long): String {
    val t = ms.coerceAtLeast(0L)
    val h = t / 3_600_000
    val m = (t % 3_600_000) / 60_000
    val s = (t % 60_000) / 1000
    val milli = t % 1000
    return String.format(Locale.US, "%02d:%02d:%02d,%03d", h, m, s, milli)
}

fun formatBytes(bytes: Long): String {
    if (bytes <= 0L) return "未知大小"
    val kb = 1024.0
    return when {
        bytes < kb -> "$bytes B"
        bytes < kb * kb -> String.format(Locale.US, "%.0f KB", bytes / kb)
        bytes < kb * kb * kb -> String.format(Locale.US, "%.1f MB", bytes / (kb * kb))
        else -> String.format(Locale.US, "%.2f GB", bytes / (kb * kb * kb))
    }
}

fun formatUsd(value: Double): String {
    val safe = if (value.isFinite()) value.coerceAtLeast(0.0) else 0.0
    return when {
        safe == 0.0 -> "$0.00"
        safe < 0.0001 -> "<$0.0001"
        safe < 0.01 -> String.format(Locale.US, "$%.4f", safe)
        else -> String.format(Locale.US, "$%.2f", safe)
    }
}

fun formatRelativeTime(timestamp: Long, now: Long = System.currentTimeMillis()): String {
    val diff = (now - timestamp).coerceAtLeast(0L)
    return when {
        diff < 60_000L -> "刚刚"
        diff < 3_600_000L -> "${diff / 60_000L} 分钟前"
        diff < 86_400_000L -> "${diff / 3_600_000L} 小时前"
        diff < 7 * 86_400_000L -> "${diff / 86_400_000L} 天前"
        else -> java.text.SimpleDateFormat("MM-dd HH:mm", Locale.getDefault()).format(java.util.Date(timestamp))
    }
}

fun formatDateTime(timestamp: Long): String =
    java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()).format(java.util.Date(timestamp))

fun sanitizeFileName(raw: String): String {
    val base = raw.substringBeforeLast('.', raw).ifBlank { "video" }
    return base.replace(Regex("[\\\\/:*?\"<>|\\p{Cntrl}]"), "_").take(60).ifBlank { "video" }
}
