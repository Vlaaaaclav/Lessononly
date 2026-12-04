package ru.lessonwidget

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class NetSchoolAuthTest {
    @Test
    fun parsesDeviceCodeFromExpectedCallback() {
        assertEquals(12345, parseNetSchoolDeviceCode("irtech://login?pincode=12345"))
    }

    @Test
    fun rejectsNonNetSchoolAndMalformedCallbacks() {
        assertNull(parseNetSchoolDeviceCode("https://example.com/?pincode=12345"))
        assertNull(parseNetSchoolDeviceCode("irtech://login?pincode=abc"))
        assertNull(parseNetSchoolDeviceCode("irtech://login?pincode=123&pincode=456"))
        assertNull(parseNetSchoolDeviceCode("irtech://login"))
        assertNull(parseNetSchoolDeviceCode("irtech://login?pincode=%"))
    }
}
