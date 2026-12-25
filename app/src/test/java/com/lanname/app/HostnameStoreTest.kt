package com.lanname.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HostnameStoreTest {
    private val validLabel = Regex("[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?")

    @Test
    fun normalizesToSingleDnsLabel() {
        assertEquals("sonamsec", HostnameStore.normalize("sonamsec.local"))
        assertEquals("my-phone", HostnameStore.normalize("  My Phone  "))
        assertEquals("tecno-kg7n", HostnameStore.normalize("TECNO KG7n"))
        assertEquals("android", HostnameStore.normalize("---"))
        assertEquals(63, HostnameStore.normalize("a".repeat(80)).length)
    }

    @Test
    fun stripsPathsAndMarkup() {
        assertEquals("etc-passwd", HostnameStore.normalize("../../etc/passwd"))
        assertEquals("script-alert-1-script", HostnameStore.normalize("<script>alert(1)</script>"))
        assertEquals("android", HostnameStore.normalize("...."))
    }

    @Test
    fun generatesDeviceSpecificDefault() {
        assertEquals("tecno-kg7n-5f2a", HostnameStore.generateDefault("TECNO KG7n", "abcdef0123455f2a"))
        assertEquals("pixel-7-00ff", HostnameStore.generateDefault("Pixel 7", "00ff"))
        assertEquals("android-0000", HostnameStore.generateDefault("", "0000"))
        assertTrue(HostnameStore.generateDefault("Very Long Model Name ".repeat(10), "abcd").length <= 63)
        assertTrue(HostnameStore.generateDefault("Very Long Model Name ".repeat(10), "abcd").matches(validLabel))
    }

    @Test
    fun sanitizesTxtRecords() {
        assertEquals("path=/, version=1", HostnameStore.sanitizeTxt(" path=/ , version=1, bad, =x, path=override "))
        assertEquals("path=/, version=1", HostnameStore.sanitizeTxt("path=/,,version=1"))
        assertEquals("", HostnameStore.sanitizeTxt("no-equals-sign"))
        assertEquals(mapOf("path" to "/", "version" to "1"), HostnameStore.parseTxt("path=/, version=1"))
    }

    @Test
    fun neverProducesInvalidLabel() {
        val inputs = listOf(
            "A".repeat(1000),
            "-".repeat(70),
            "UPPER_case.local",
            "hello world",
            "../../../etc/passwd",
            "\uD83D\uDCA5".repeat(100),
            "a--b",
        )
        inputs.forEach { raw ->
            val name = HostnameStore.normalize(raw)
            assertTrue("invalid label for '$raw': '$name'", name.matches(validLabel))
        }
    }
}
