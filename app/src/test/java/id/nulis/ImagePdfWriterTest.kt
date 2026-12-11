package id.nulis

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream

class ImagePdfWriterTest {
    @Test
    fun xrefPointsAtEveryObjectAndPagesAreListed() {
        val out = ByteArrayOutputStream()
        val jpeg = ByteArray(1000) { it.toByte() } // isi biner apa pun: offset harus tetap benar
        ImagePdfWriter(out).apply {
            page(595.3f, 841.9f, jpeg, 100, 141)
            page(800f, 400f, jpeg, 200, 100)
            finish()
        }
        val text = out.toByteArray().toString(Charsets.ISO_8859_1)

        assertTrue(text.startsWith("%PDF-1."))
        assertTrue(text.endsWith("%%EOF\n"))
        val xref = text.substringAfterLast("startxref\n").substringBefore("\n").toInt()
        assertTrue(text.startsWith("xref\n0 9\n", xref))
        val entries = text.substring(xref).lines().drop(3).take(8)
        entries.forEachIndexed { i, line -> assertTrue("objek ${i + 1}", text.startsWith("${i + 1} 0 obj\n", line.take(10).toInt())) }
        assertTrue("/Count 2" in text)
        assertTrue("/MediaBox [0 0 595.3 841.9]" in text)
        assertTrue("/MediaBox [0 0 800.0 400.0]" in text)
        assertEquals(2, Regex("/Filter /DCTDecode /Length 1000 ").findAll(text).count())
    }
}
