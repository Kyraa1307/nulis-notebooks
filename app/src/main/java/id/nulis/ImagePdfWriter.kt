package id.nulis

import java.io.OutputStream

/**
 * PDF minimal: tiap halaman satu gambar JPEG selebar halaman, ditulis langsung ke [out] sehingga memori tidak
 * tumbuh dengan jumlah halaman. (android.graphics.pdf.PdfDocument menahan semua halaman sampai writeTo.)
 * Pemanggil menutup [out]. Tanpa [finish] filenya tidak sah.
 */
class ImagePdfWriter(private val out: OutputStream) {
    private var written = 0L
    private val offsets = mutableListOf(0L, 0L) // indeks = nomor objek - 1; 1 = katalog, 2 = daftar halaman
    private val pages = mutableListOf<Int>()

    init {
        text("%PDF-1.4\n%âãÏÓ\n") // komentar byte tinggi: menandai file biner
    }

    fun page(widthPt: Float, heightPt: Float, jpeg: ByteArray, widthPx: Int, heightPx: Int) {
        val image = add(
            "<< /Type /XObject /Subtype /Image /Width $widthPx /Height $heightPx /ColorSpace /DeviceRGB " +
                "/BitsPerComponent 8 /Filter /DCTDecode /Length ${jpeg.size} >>",
            jpeg,
        )
        val draw = "q $widthPt 0 0 $heightPt 0 0 cm /P Do Q".toByteArray()
        val content = add("<< /Length ${draw.size} >>", draw)
        pages += add(
            "<< /Type /Page /Parent 2 0 R /MediaBox [0 0 $widthPt $heightPt] " +
                "/Resources << /XObject << /P $image 0 R >> >> /Contents $content 0 R >>",
        )
    }

    fun finish() {
        obj(1, "<< /Type /Catalog /Pages 2 0 R >>")
        obj(2, "<< /Type /Pages /Count ${pages.size} /Kids [${pages.joinToString(" ") { "$it 0 R" }}] >>")
        val xref = written
        text("xref\n0 ${offsets.size + 1}\n0000000000 65535 f \n")
        for (at in offsets) text(at.toString().padStart(10, '0') + " 00000 n \n")
        text("trailer\n<< /Size ${offsets.size + 1} /Root 1 0 R >>\nstartxref\n$xref\n%%EOF\n")
        out.flush()
    }

    private fun add(body: String, stream: ByteArray? = null): Int {
        offsets.add(0L)
        return offsets.size.also { obj(it, body, stream) }
    }

    private fun obj(number: Int, body: String, stream: ByteArray? = null) {
        offsets[number - 1] = written
        text("$number 0 obj\n$body\n")
        if (stream != null) {
            text("stream\n")
            raw(stream)
            text("\nendstream\n")
        }
        text("endobj\n")
    }

    private fun text(s: String) = raw(s.toByteArray(Charsets.ISO_8859_1))

    private fun raw(bytes: ByteArray) {
        out.write(bytes)
        written += bytes.size
    }
}
