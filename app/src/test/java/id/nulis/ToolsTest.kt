package id.nulis

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ToolsTest {
    @Test
    fun settingsSurviveSaveAndLoad() {
        val changed = ToolSettings()
            .copy(pen = Tool.HIGHLIGHTER, wholeStroke = false, pencilOpacity = 0.4f, favorites = listOf(0xFF102030.toInt()))
            .update(Tool.ERASER) { it.copy(selected = 2).withSize(31f) }
            .update(Tool.PENCIL) { it.copy(color = 0xFFAA0000.toInt()) }
        assertEquals(changed, ToolSettings.decode(changed.encode()))
    }

    @Test
    fun junkOrMissingPrefsFallBackToDefaults() {
        assertEquals(ToolSettings(), ToolSettings.decode(null))
        assertEquals(ToolSettings(), ToolSettings.decode("pen=ERASER\nPEN=a,b;9;x\nopacity=NaN\nfav=zz"))
    }

    @Test
    fun sliderChangesOnlyTheSelectedPresetAndStaysInRange() {
        val s = ToolSettings().update(Tool.ERASER) { it.copy(selected = 1).withSize(20f) }.of(Tool.ERASER)
        assertEquals(listOf(6f, 20f, 24f), s.presets)
        assertEquals(20f, s.size)
        val clamped = ToolSettings.decode("PEN=-5,0,100000;0;-1").of(Tool.PEN)
        assertEquals(listOf(Tool.PEN.minSize, Tool.PEN.minSize, Tool.PEN.maxSize), clamped.presets)
    }

    @Test
    fun savedRemovedMarkerFallsBackToPen() {
        val old = ToolSettings.decode("pen=MARKER\nMARKER=3.0,5.0,9.0;1;-1\nwhole=false")
        assertEquals(Tool.PEN, old.pen)
        assertEquals(false, old.wholeStroke) // setelan lain tetap terbaca
        assertNull(Tool.entries.find { it.name == "MARKER" })
    }

    @Test
    fun hexAcceptsSixDigitsOnly() {
        assertEquals(0xFF1A2B3C.toInt(), parseHex(" #1a2B3c "))
        assertEquals(0xFF000000.toInt(), parseHex("000000"))
        assertNull(parseHex("#12345"))
        assertNull(parseHex("-12345"))
        assertNull(parseHex("gggggg"))
        assertEquals("#1A2B3C", hex(0x801A2B3C.toInt()))
    }

    @Test
    fun nearBlackInkTurnsLightOnDarkPaperOnly() {
        assertEquals(0xFF111111.toInt(), inkColor(0xFF111111.toInt(), dark = false))
        assertEquals(0xFFF2F2F2.toInt(), inkColor(0xFF111111.toInt(), dark = true))
        assertEquals(0x80F2F2F2.toInt(), inkColor(0x80000000.toInt(), dark = true)) // alfa (pensil) dipertahankan
        assertEquals(0xFF1565C0.toInt(), inkColor(0xFF1565C0.toInt(), dark = true))
    }
}
