package uz.mros.stone

import org.junit.Assert.*
import org.junit.Test

class ParseTest {
    @Test fun versiya() {
        assertEquals("17.0.1", Ver.parse("MROS Keyboard v17.0.1"))
        assertEquals("17.0.0", Ver.parse("Reliz", "v17.0.0-b60"))
        assertNull(Ver.parse("build-52", null))
        assertTrue(Ver.newer("17.0.10", "17.0.9"))
        assertTrue(Ver.newer("27.1.0", "27.0"))
        assertFalse(Ver.newer("17.0.0", "17.0"))
        assertFalse(Ver.newer("16.9.9", "17.0.0"))
    }

    @Test fun korinish() {
        assertEquals("17.0.1", Ver.shown("17.0.1", true, 37))
        assertEquals("16.9.9 (1)", Ver.shown("17.0.1", true, 36))
        assertEquals("16.9.9 (0)", Ver.shown("17.0.0", true, 36))
        assertEquals("16.9.9 (1.0)", Ver.shown("17.1.0", true, 36))
        assertEquals("27.1.0", Ver.shown("27.1.0", false, 36))
        assertEquals("4.0.7", Ver.shown("4.0.7", true, 34))
    }

    @Test fun sahifa() {
        val r = Github.parseAssets("sms", "v17.0.0-b60", """<a href="/$OWNER/sms/releases/download/v17.0.0-b60/MROS-Xabarlar.apk" rel="nofollow">""")!!
        assertEquals("17.0.0", r.version)
        assertEquals("https://github.com/$OWNER/sms/releases/download/v17.0.0-b60/MROS-Xabarlar.apk", r.url)
        assertNull(Github.parseAssets("sms", "v1.0", "<a href=\"/x/y.zip\">"))
    }

    @Test fun izoh() {
        assertEquals("MROS 27.1\n• Android 17: xabar", Github.cleanNotes("## MROS 27.1\n- **Android 17**: xabar\n\nCo-Authored-By: x\nClaude-Session: y"))
    }
}
