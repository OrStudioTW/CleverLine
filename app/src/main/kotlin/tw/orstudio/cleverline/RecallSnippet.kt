package tw.orstudio.cleverline

internal object RecallSnippet {
    fun preview(body: String, keyword: String): String {
        val match = body.indexOf(keyword, ignoreCase = true)
        val start = (match - 12).coerceAtLeast(0)
        val end = (start + 180).coerceAtMost(body.length)
        val first = if (start > 0 && body[start].isLowSurrogate()) start - 1 else start
        val last = if (end < body.length && body[end].isLowSurrogate()) end + 1 else end
        return (if (first > 0) "…" else "") +
            body.substring(first, last).replace('\n', ' ').replace('\r', ' ') +
            (if (last < body.length) "…" else "")
    }

    fun matches(body: String, keyword: String): List<IntRange> {
        if (keyword.isEmpty()) return emptyList()
        val ranges = mutableListOf<IntRange>()
        var index = body.indexOf(keyword, ignoreCase = true)
        while (index >= 0) {
            val end = index + keyword.length
            ranges.add(index until end)
            index = body.indexOf(keyword, end, ignoreCase = true)
        }
        return ranges
    }
}
