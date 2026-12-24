package com.isecure.app

import com.isecure.app.core.i18n.LOCALE_STRINGS
import com.isecure.app.core.i18n.SUPPORTED_LOCALES
import com.isecure.app.core.i18n.stringsFor
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class LocalesTest {
    @Test
    fun allElevenLocalesHaveIdenticalKeySetsAndProperRtl() {
        assertEquals(11, SUPPORTED_LOCALES.size)
        val enKeys = LOCALE_STRINGS.getValue("en").keys.sorted()
        for (option in SUPPORTED_LOCALES) {
            val map = LOCALE_STRINGS.getValue(option.code)
            assertEquals(enKeys, map.keys.sorted(), "Key mismatch for locale ${option.code}")
        }
        assertTrue(stringsFor("fa").isRTL)
        assertTrue(stringsFor("ar").isRTL)
        assertFalse(stringsFor("en").isRTL)
        assertEquals("iSecure", stringsFor("fa").appName)
        assertEquals("en", stringsFor("xx").localeCode)
    }
}
