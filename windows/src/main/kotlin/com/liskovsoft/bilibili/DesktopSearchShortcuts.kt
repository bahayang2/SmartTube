package com.liskovsoft.bilibili

internal class DesktopSearchShortcuts(val owner: String, val original: String) {
    val queries = original.split('\n').map { it.trim() }
        .filter { it.length in 1..100 && it.none(Char::isISOControl) }.distinct()

    fun edit(index: Int, input: String): List<String> {
        val query = input.trim()
        require(query.isNotEmpty()) { "請輸入關鍵字" }
        require(query.length <= 100) { "關鍵字最多 100 個字元" }
        require(query.none(Char::isISOControl)) { "請輸入單行文字，勿使用控制字元" }
        require(query !in queries || queries.indexOf(query) == index) { "已有相同的關鍵字" }
        return if (index == -1) queries + query else queries.toMutableList().apply { set(index, query) }
    }

    fun move(from: Int, to: Int) = queries.toMutableList().apply { add(to, removeAt(from)) }

    companion object {
        fun key(owner: String) = "search_shortcuts_${owner.ifEmpty { "guest" }}"
    }
}
