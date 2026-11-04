package com.example.customme

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/** Форматирование времени в чатах. */
object TimeFormat {

    /** «14:35» для сегодняшних сообщений, «03.11» — для более старых. */
    fun chatTime(timestamp: Long): String {
        if (timestamp <= 0L) return ""

        val pattern = if (isSameDay(timestamp, System.currentTimeMillis())) "HH:mm" else "dd.MM"
        return SimpleDateFormat(pattern, Locale.getDefault()).format(Date(timestamp))
    }

    /** «14:35» — время сообщения в пузыре. */
    fun messageTime(timestamp: Long): String {
        if (timestamp <= 0L) return ""

        return SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(timestamp))
    }

    /** «14:35» для сегодняшних комментариев, «03.11» — для более старых. */
    fun commentTime(timestamp: Long): String = chatTime(timestamp)

    private fun isSameDay(first: Long, second: Long): Boolean {
        val a = Calendar.getInstance().apply { timeInMillis = first }
        val b = Calendar.getInstance().apply { timeInMillis = second }

        return a.get(Calendar.YEAR) == b.get(Calendar.YEAR) &&
            a.get(Calendar.DAY_OF_YEAR) == b.get(Calendar.DAY_OF_YEAR)
    }
}
