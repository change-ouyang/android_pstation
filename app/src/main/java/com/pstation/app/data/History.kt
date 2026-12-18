package com.pstation.app.data

import android.content.Context

/** 最近查过的作品 ID，懒人版历史记录（SharedPreferences，不引 Room） */
class History(context: Context) {

    private val sp = context.getSharedPreferences("pstation_history", Context.MODE_PRIVATE)

    fun ids(): List<Long> =
        sp.getString(KEY, "")
            .orEmpty()
            .split(",")
            .mapNotNull { it.trim().toLongOrNull() }

    fun add(id: Long): List<Long> {
        val merged = (listOf(id) + ids()).distinct().take(MAX)
        sp.edit().putString(KEY, merged.joinToString(",")).apply()
        return merged
    }

    fun clear(): List<Long> {
        sp.edit().clear().apply()
        return emptyList()
    }

    companion object {
        private const val KEY = "ids"
        private const val MAX = 30
    }
}