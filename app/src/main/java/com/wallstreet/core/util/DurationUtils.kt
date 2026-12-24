package com.wallstreet.core.util

/** Rough length of time for people: "45 sec", "12 min", "2h 15m", "3d 4h". */
fun formatHoldingTime(millis: Long): String {
    val seconds = millis / 1000
    val minutes = seconds / 60
    val hours = minutes / 60
    val days = hours / 24
    return when {
        days > 0 -> if (hours % 24 == 0L) "${days}d" else "${days}d ${hours % 24}h"
        hours > 0 -> if (minutes % 60 == 0L) "${hours}h" else "${hours}h ${minutes % 60}m"
        minutes > 0 -> "$minutes min"
        else -> "$seconds sec"
    }
}
