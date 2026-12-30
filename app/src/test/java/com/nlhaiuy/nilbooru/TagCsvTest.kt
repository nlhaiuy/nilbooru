package com.nlhaiuy.nilbooru

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class TagCsvTest {

    @Test
    fun quotedFieldWithCommaQuoteAndNewline() {
        val rows = parseCsv(
            "tag,category,aliases,zh,count,notes\n" +
                "foo,0,,福,10,\"含,逗号和\"\"引号\"\"\n第二行\"\n" +
                "bar,0,,巴,5,普通注释\n",
        )
        assertEquals(3, rows.size)
        assertEquals("含,逗号和\"引号\"\n第二行", rows[1][5])
        assertEquals("bar", rows[2][0])
    }

    @Test
    fun quoteInMiddleOfFieldIsLiteral() {
        // 注释中间的引号不是引号字段开头，不能吞掉后面的逗号/换行
        val rows = parseCsv("a,b\nx,他说\"你好\",后续\nc,d\n")
        assertEquals(listOf("x", "他说\"你好\"", "后续"), rows[1])
        assertEquals(listOf("c", "d"), rows[2])
    }

    @Test
    fun unclosedQuoteThrows() {
        assertThrows(IllegalArgumentException::class.java) {
            parseCsv("a,b\nx,\"未闭合\n")
        }
    }

    @Test
    fun garbageAfterClosingQuoteThrows() {
        assertThrows(IllegalStateException::class.java) {
            parseCsv("a,b\nx,\"闭合\"垃圾\n")
        }
    }

    @Test
    fun crlfAndEmptyLines() {
        val rows = parseCsv("a,b\r\n\r\nx,y\r\n")
        assertEquals(listOf(listOf("a", "b"), listOf("x", "y")), rows)
    }
}
