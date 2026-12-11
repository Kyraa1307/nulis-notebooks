package id.nulis

import androidx.compose.ui.geometry.Offset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.fail
import org.junit.Test
import java.io.IOException
import java.util.UUID

class ObjectsTest {
    private val text = PageObject(10f, 20f, 300f, 60f, text = "Halo é 漢\nbaris 2", textSize = 50f, color = -65536)
    private val photo = PageObject(100f, 100f, 400f, 200f, image = IMAGE_DIR + UUID.randomUUID())

    @Test
    fun roundTrip() {
        assertEquals(listOf(text, photo), decodeObjects(encodeObjects(listOf(text, photo))))
        // Kolom bawaan migrasi = kosong.
        assertEquals(0, encodeObjects(emptyList()).size)
        assertEquals(emptyList<PageObject>(), decodeObjects(ByteArray(0)))
    }

    @Test
    fun badDataIsRejected() {
        val good = encodeObjects(listOf(text, photo))
        val bad = listOf(
            "halo".toByteArray(),
            good.copyOf(good.size - 3),
            good + 0,
            encodeObjects(listOf(photo.copy(image = "images/../../databases/nulis.db"))),
            encodeObjects(listOf(photo.copy(width = Float.NaN))),
            encodeObjects(listOf(text.copy(text = " "))),
            encodeObjects(List(MAX_OBJECTS + 1) { text }),
        )
        for ((i, bytes) in bad.withIndex()) {
            try {
                decodeObjects(bytes)
                fail("data $i harus ditolak")
            } catch (_: IOException) {
            }
        }
    }

    @Test
    fun hitTakesTopmostOfThatKindOnly() {
        val over = photo.copy(x = 200f)
        val all = listOf(photo, over, text)
        assertEquals(over, objectAt(all, Offset(250f, 150f), photos = true))
        assertNull(objectAt(all, Offset(250f, 150f), photos = false))
        assertEquals(text, objectAt(all, Offset(15f, 25f), photos = false))
    }

    @Test
    fun moveStaysOnPageAndResizeKeepsRatio() {
        assertEquals(photo.copy(x = 0f, y = 800f), photo.movedWithin(Offset(-999f, 9999f), 1000f, 1000f))
        assertEquals(photo.copy(width = 600f, height = 300f), photo.resizedTo(Offset(700f, 150f), 1000f, 1000f))
        assertEquals(photo.copy(width = 900f, height = 450f), photo.resizedTo(Offset(9999f, 9999f), 1000f, 1000f))
        assertEquals(photo.copy(width = 200f, height = 100f), photo.resizedTo(Offset(0f, 0f), 1000f, 1000f))
    }

    @Test
    fun newPhotoFitsThePage() {
        val p = placePhoto("images/x", 4000, 1000, 1000f, 2000f, Offset(990f, 10f))
        assertEquals(600f, p.width)
        assertEquals(150f, p.height)
        assertEquals(400f, p.x)
        assertEquals(0f, p.y)
    }

    @Test
    fun textWidthStaysOnThePage() {
        assertEquals(500f, text.rewrapped(500f, 1000f).width)
        assertEquals(990f, text.rewrapped(5000f, 1000f).width) // x = 10
        assertEquals(MIN_TEXT_WIDTH, text.rewrapped(-20f, 1000f).width)
    }

    @Test
    fun replacingAddsChangesOrRemovesOneBox() {
        val new = text.copy(text = "baru")
        assertEquals(listOf(photo, new), listOf(photo).replaced(null, new))
        assertEquals(listOf(new, photo), listOf(text, photo).replaced(text, new))
        assertEquals(listOf(photo), listOf(text, photo).replaced(text, null))
    }
}
