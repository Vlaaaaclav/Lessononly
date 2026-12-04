package ru.lessonwidget

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class NetSchoolAuthTest {
    @Test
    fun parsesDeviceCodeFromExpectedCallback() {
        assertEquals(12345, parseNetSchoolDeviceCode("irtech://login?pincode=12345"))
        assertEquals(
            12345,
            parseNetSchoolDeviceCode("irtech://login?state=ok&pincode=12345&source=esia"),
        )
    }

    @Test
    fun rejectsNonNetSchoolAndMalformedCallbacks() {
        assertNull(parseNetSchoolDeviceCode("https://example.com/?pincode=12345"))
        assertNull(parseNetSchoolDeviceCode("irtech://login?pincode=abc"))
        assertNull(parseNetSchoolDeviceCode("irtech://login?pincode=123&pincode=456"))
        assertNull(parseNetSchoolDeviceCode("irtech://login"))
        assertNull(parseNetSchoolDeviceCode("irtech://login?pincode=%"))
        assertNull(parseNetSchoolDeviceCode("pincode=12345"))
        assertNull(parseNetSchoolDeviceCode("irtech://user@host?pincode=12345"))
        assertEquals(12345, parseNetSchoolDeviceCode("irtech://login?pincode=12345#fragment"))
    }

    @Test
    fun allowsHttpsRedirectsAndBlocksInsecureNavigation() {
        assertEquals(
            true,
            isAllowedNetSchoolAuthNavigation("https://netschool.edu22.info/authorize/login?mobile"),
        )
        assertEquals(true, isAllowedNetSchoolAuthNavigation("https://esia.gosuslugi.ru/"))
        assertEquals(true, isAllowedNetSchoolAuthNavigation("https://identity-provider.example/"))
        assertEquals(false, isAllowedNetSchoolAuthNavigation("http://netschool.edu22.info/"))
        assertEquals(false, isAllowedNetSchoolAuthNavigation("https://user@netschool.edu22.info/"))
        assertEquals(false, isAllowedNetSchoolAuthNavigation("javascript:alert(1)"))
    }
}
