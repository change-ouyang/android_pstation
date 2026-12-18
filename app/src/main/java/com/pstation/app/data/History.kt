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
        save(merged)
        return merged
    }

    /** 删掉单条，返回删完后的列表 */
    fun remove(id: Long): List<Long> {
        val rest = ids().filterNot { it == id }
        save(rest)
        return rest
    }

    fun clear(): List<Long> {
        sp.edit().clear().apply()
        return emptyList()
    }

    private fun save(ids: List<Long>) {
        sp.edit().putString(KEY, ids.joinToString(",")).apply()
    }

    companion object {
        private const val KEY = "ids"
        private const val MAX = 30
    }
}