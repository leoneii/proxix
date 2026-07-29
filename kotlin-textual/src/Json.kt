// Минимальный самописный JSON parser/writer - как и в java-textual/
// (в стандартной библиотеке нет ни Java, ни Kotlin JSON), портирован
// один в один на идиоматичный Kotlin: JSON-значение - это `Any?`
// (String/Boolean/Double/Map<String, Any?>/List<Any?>/null), разбор -
// через `when` вместо цепочки if/else.
object Json {
    fun parse(text: String): Any? {
        val p = Parser(text)
        return p.parseValue()
    }

    fun write(value: Any?): String {
        val sb = StringBuilder()
        writeValue(value, sb, 0)
        return sb.toString()
    }

    @Suppress("UNCHECKED_CAST")
    private fun writeValue(value: Any?, sb: StringBuilder, indent: Int) {
        when (value) {
            null -> sb.append("null")
            is String -> writeString(value, sb)
            is Boolean, is Number -> sb.append(value.toString())
            is Map<*, *> -> writeObject(value as Map<String, Any?>, sb, indent)
            is List<*> -> writeArray(value, sb, indent)
            else -> throw IllegalArgumentException("Неподдерживаемый тип для JSON: ${value::class}")
        }
    }

    private fun writeObject(map: Map<String, Any?>, sb: StringBuilder, indent: Int) {
        if (map.isEmpty()) {
            sb.append("{}")
            return
        }
        sb.append("{\n")
        val entries = map.entries.toList()
        entries.forEachIndexed { i, (key, value) ->
            indent(sb, indent + 1)
            writeString(key, sb)
            sb.append(": ")
            writeValue(value, sb, indent + 1)
            if (i < entries.size - 1) sb.append(',')
            sb.append('\n')
        }
        indent(sb, indent)
        sb.append('}')
    }

    private fun writeArray(list: List<*>, sb: StringBuilder, indent: Int) {
        if (list.isEmpty()) {
            sb.append("[]")
            return
        }
        sb.append("[\n")
        list.forEachIndexed { i, value ->
            indent(sb, indent + 1)
            writeValue(value, sb, indent + 1)
            if (i < list.size - 1) sb.append(',')
            sb.append('\n')
        }
        indent(sb, indent)
        sb.append(']')
    }

    private fun indent(sb: StringBuilder, level: Int) {
        repeat(level) { sb.append("  ") }
    }

    private fun writeString(s: String, sb: StringBuilder) {
        sb.append('"')
        for (c in s) {
            when (c) {
                '"' -> sb.append("\\\"")
                '\\' -> sb.append("\\\\")
                '\n' -> sb.append("\\n")
                '\r' -> sb.append("\\r")
                '\t' -> sb.append("\\t")
                else -> if (c.code < 0x20) sb.append("\\u%04x".format(c.code)) else sb.append(c)
            }
        }
        sb.append('"')
    }

    private class Parser(private val s: String) {
        private var pos = 0

        fun skipWs() {
            while (pos < s.length && s[pos].isWhitespace()) pos++
        }

        fun parseValue(): Any? {
            skipWs()
            return when (peek()) {
                '{' -> parseObject()
                '[' -> parseArray()
                '"' -> parseString()
                't', 'f' -> parseBoolean()
                'n' -> parseNull()
                else -> parseNumber()
            }
        }

        fun parseObject(): MutableMap<String, Any?> {
            expect('{')
            val map = LinkedHashMap<String, Any?>()
            skipWs()
            if (peek() == '}') {
                pos++
                return map
            }
            while (true) {
                skipWs()
                val key = parseString()
                skipWs()
                expect(':')
                map[key] = parseValue()
                skipWs()
                val c = next()
                if (c == '}') break
                if (c != ',') throw error("ожидалась ',' или '}'")
            }
            return map
        }

        fun parseArray(): MutableList<Any?> {
            expect('[')
            val list = ArrayList<Any?>()
            skipWs()
            if (peek() == ']') {
                pos++
                return list
            }
            while (true) {
                list.add(parseValue())
                skipWs()
                val c = next()
                if (c == ']') break
                if (c != ',') throw error("ожидалась ',' или ']'")
            }
            return list
        }

        fun parseString(): String {
            expect('"')
            val sb = StringBuilder()
            while (true) {
                val c = next()
                if (c == '"') break
                if (c == '\\') {
                    when (val esc = next()) {
                        '"' -> sb.append('"')
                        '\\' -> sb.append('\\')
                        '/' -> sb.append('/')
                        'b' -> sb.append('\b')
                        'f' -> sb.append('\u000C')
                        'n' -> sb.append('\n')
                        'r' -> sb.append('\r')
                        't' -> sb.append('\t')
                        'u' -> {
                            val hex = s.substring(pos, pos + 4)
                            pos += 4
                            sb.append(hex.toInt(16).toChar())
                        }
                        else -> throw error("неизвестный escape: \\$esc")
                    }
                } else {
                    sb.append(c)
                }
            }
            return sb.toString()
        }

        fun parseBoolean(): Boolean {
            if (s.startsWith("true", pos)) {
                pos += 4
                return true
            }
            if (s.startsWith("false", pos)) {
                pos += 5
                return false
            }
            throw error("ожидался true/false")
        }

        fun parseNull(): Any? {
            if (s.startsWith("null", pos)) {
                pos += 4
                return null
            }
            throw error("ожидался null")
        }

        fun parseNumber(): Double {
            val start = pos
            while (pos < s.length && s[pos] in "-+.eE0123456789") pos++
            val num = s.substring(start, pos)
            if (num.isEmpty()) throw error("ожидалось значение")
            return num.toDouble()
        }

        fun peek(): Char {
            if (pos >= s.length) throw error("неожиданный конец JSON")
            return s[pos]
        }

        fun next(): Char {
            if (pos >= s.length) throw error("неожиданный конец JSON")
            return s[pos++]
        }

        fun expect(c: Char) {
            skipWs()
            val actual = next()
            if (actual != c) throw error("ожидался '$c', получено '$actual'")
        }

        fun error(msg: String) = IllegalArgumentException("$msg (позиция $pos)")
    }
}
