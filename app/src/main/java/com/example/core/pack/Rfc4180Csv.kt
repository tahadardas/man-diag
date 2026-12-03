package com.example.core.pack

/** Minimal strict RFC 4180 reader: quoted fields, doubled quotes, embedded separators and newlines, BOM. */
object Rfc4180Csv {

    fun parse(text: String, maxRows: Int = 200_000): List<List<String>> {
        val input = text.removePrefix("﻿")
        val rows = mutableListOf<List<String>>()
        var row = mutableListOf<String>()
        val field = StringBuilder()
        var quoted = false
        var wasQuoted = false
        var i = 0
        var line = 1

        fun endField() {
            row.add(field.toString())
            field.setLength(0)
            wasQuoted = false
        }
        fun endRow() {
            endField()
            if (!(row.size == 1 && row[0].isBlank())) {
                rows.add(row)
                require(rows.size <= maxRows) { "تجاوز عدد صفوف CSV المسموح ($maxRows)." }
            }
            row = mutableListOf()
        }

        while (i < input.length) {
            val c = input[i]
            if (quoted) {
                if (c == '"') {
                    if (i + 1 < input.length && input[i + 1] == '"') {
                        field.append('"')
                        i++
                    } else quoted = false
                } else {
                    if (c == '\n') line++
                    field.append(c)
                }
            } else when (c) {
                '"' -> {
                    require(field.isEmpty() && !wasQuoted) { "علامة اقتباس غير متوقعة في السطر $line." }
                    quoted = true
                    wasQuoted = true
                }
                ',' -> endField()
                '\r' -> if (i + 1 >= input.length || input[i + 1] != '\n') {
                    endRow()
                    line++
                }
                '\n' -> {
                    endRow()
                    line++
                }
                else -> {
                    require(!wasQuoted) { "نص بعد علامة الإغلاق في السطر $line." }
                    field.append(c)
                }
            }
            i++
        }
        require(!quoted) { "حقل مقتبس غير مغلق." }
        if (field.isNotEmpty() || row.isNotEmpty() || wasQuoted) endRow()
        return rows
    }
}
