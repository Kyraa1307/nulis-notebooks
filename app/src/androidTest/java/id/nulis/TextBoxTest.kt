package id.nulis

import android.view.View.MeasureSpec
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class TextBoxTest {
    /** Kolom ketik harus membungkus baris persis seperti yang digambar di halaman, miniatur, dan PDF. */
    @Test
    fun fieldWrapsLikeTheDrawnText() = InstrumentationRegistry.getInstrumentation().runOnMainSync {
        val view = TextBoxView(InstrumentationRegistry.getInstrumentation().targetContext)
        val text = "Kalimat yang cukup panjang supaya terbungkus beberapa baris, é 漢 \nbaris baru"
        for (size in listOf(25f, 50f, 137f)) {
            val box = PageObject(0f, 0f, 600f, 1f, text, size, -16777216)
            view.edit.setText(text)
            view.show(box, box.color, 1.3f)
            val spec = MeasureSpec.makeMeasureSpec(2000, MeasureSpec.EXACTLY)
            view.measure(spec, spec)
            view.layout(0, 0, 2000, 2000)
            val drawn = textLayout(box)
            val typed = view.edit.layout
            assertEquals(drawn.lineCount, typed.lineCount)
            for (i in 0 until drawn.lineCount) assertEquals(drawn.getLineStart(i), typed.getLineStart(i))
            assertEquals(drawn.height, typed.height)
        }
    }
}
