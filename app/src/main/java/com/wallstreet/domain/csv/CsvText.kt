package com.wallstreet.domain.csv

/** Reading and writing CSV as spreadsheets and brokers produce it (RFC 4180, plus their habits). */
object CsvText {

    /** Handles quoted fields, doubled quotes, line breaks inside quotes, BOM and any line ending. */
    fun parse(text: String, delimiter: Char = detectDelimiter(text)): List<List<String>> {
        val rows = ArrayList<List<String>>()
        var row = ArrayList<String>()
        val field = StringBuilder()
        var quoted = false
        var i = if (text.startsWith('\uFEFF')) 1 else 0

        fun endField() {
            row.add(field.toString().trim())
            field.setLength(0)
        }

        fun endRow() {
            endField()
            if (row.any { it.isNotEmpty() }) rows.add(row)
            row = ArrayList()
        }

        while (i < text.length) {
            val c = text[i]
            when {
                quoted && c == '"' && text.getOrNull(i + 1) == '"' -> { field.append('"'); i++ }
                c == '"' && (quoted || field.isBlank()) -> {
                    if (!quoted) field.setLength(0)
                    quoted = !quoted
                }
                quoted -> field.append(c)
                c == delimiter -> endField()
                c == '\r' -> { endRow(); if (text.getOrNull(i + 1) == '\n') i++ }
                c == '\n' -> endRow()
                else -> field.append(c)
            }
            i++
        }
        if (field.isNotEmpty() || row.isNotEmpty()) endRow()
        return rows
    }

    /** Whichever of comma, semicolon or tab appears most in the first lines, outside quotes. */
    internal fun detectDelimiter(text: String): Char {
        val head = text.lineSequence().filter { it.isNotBlank() }.take(5).joinToString("\n")
        val plain = head.replace(Regex("\"[^\"]*\""), "")
        return listOf(',', ';', '\t').maxByOrNull { d -> plain.count { it == d } } ?: ','
    }

    fun write(rows: List<List<String>>): String =
        rows.joinToString("\r\n", postfix = "\r\n") { row -> row.joinToString(",") { escape(it) } }

    private fun escape(value: String): String {
        // A cell starting with = + - @ is run as a formula by spreadsheets. Numbers are safe;
        // anything else gets a leading apostrophe, which [unguard] takes off again.
        val guarded = if (value.isNotEmpty() && value[0] in "=+-@" && value.toDoubleOrNull() == null) "'$value" else value
        return if (guarded.any { it in ",\"\r\n;\t" }) "\"" + guarded.replace("\"", "\"\"") + "\"" else guarded
    }

    internal fun unguard(value: String): String =
        if (value.length > 1 && value[0] == '\'' && value[1] in "=+-@") value.drop(1) else value
}
