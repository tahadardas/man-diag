package com.example.core.pack

/** RFC 4180 CSV parser: quoted fields, escaped quotes, embedded commas/newlines, CRLF, UTF-8 BOM. */
object CsvParser {

    class CsvFormatException(message: String) : IllegalArgumentException(message)

    fun parse(text: String, delimiter: Char = ','): List<List<String>> {
        val src = text.removePrefix("﻿")
        val rows = mutableListOf<List<String>>()
        var row = mutableListOf<String>()
        val field = StringBuilder()
        var inQuotes = false
        var fieldWasQuoted = false
        var i = 0
        fun endField() { row.add(if (fieldWasQuoted) field.toString() else field.toString().trim()); field.clear(); fieldWasQuoted = false }
        fun endRow() {
            endField()
            if (!(row.size == 1 && row[0].isEmpty())) rows.add(row)
            row = mutableListOf()
        }
        while (i < src.length) {
            val c = src[i]
            if (inQuotes) {
                if (c == '"') {
                    if (i + 1 < src.length && src[i + 1] == '"') { field.append('"'); i++ } else inQuotes = false
                } else field.append(c)
            } else when {
                c == '"' && field.isBlank() -> { inQuotes = true; fieldWasQuoted = true; field.clear() }
                c == '"' -> throw CsvFormatException("علامة اقتباس غير متوقعة داخل حقل غير مقتبس عند الموضع $i")
                c == delimiter -> endField()
                c == '\r' -> { if (i + 1 < src.length && src[i + 1] == '\n') i++; endRow() }
                c == '\n' -> endRow()
                else -> field.append(c)
            }
            i++
        }
        if (inQuotes) throw CsvFormatException("حقل مقتبس غير مغلق في نهاية الملف")
        if (field.isNotEmpty() || row.isNotEmpty() || fieldWasQuoted) endRow()
        return rows
    }
}
