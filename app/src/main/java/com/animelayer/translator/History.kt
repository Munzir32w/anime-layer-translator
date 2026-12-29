package com.animelayer.translator

import android.content.Context
import org.json.JSONArray
import java.io.File

class History(context: Context) {
    private val file = File(context.filesDir, "history.jsonl")

    fun all(): List<Pair<String, String>> =
        if (!file.exists()) emptyList() else file.readLines().mapNotNull {
            runCatching { JSONArray(it).let { a -> a.getString(0) to a.getString(1) } }.getOrNull()
        }

    fun add(items: List<Pair<String, String>>) = save(all() + items)

    fun save(items: List<Pair<String, String>>) =
        file.writeText(items.takeLast(200).joinToString("") { JSONArray(listOf(it.first, it.second)).toString() + "\n" })
}
