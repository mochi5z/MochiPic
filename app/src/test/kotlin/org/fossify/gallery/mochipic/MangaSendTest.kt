package org.fossify.gallery.mochipic

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MangaSendTest {

    @Test
    fun localHostsAreAllowed() {
        assertTrue(MangaSendActivity.isLocalHost("192.168.11.2"))
        assertTrue(MangaSendActivity.isLocalHost("10.0.0.5"))
        assertTrue(MangaSendActivity.isLocalHost("172.16.0.1"))
        assertTrue(MangaSendActivity.isLocalHost("172.31.255.255"))
        assertTrue(MangaSendActivity.isLocalHost("100.119.76.15"))   // Tailscale
        assertTrue(MangaSendActivity.isLocalHost("mochi.tail1234.ts.net"))
        assertTrue(MangaSendActivity.isLocalHost("localhost"))
        assertTrue(MangaSendActivity.isLocalHost("127.0.0.1"))
    }

    @Test
    fun publicHostsAreRefused() {
        assertFalse(MangaSendActivity.isLocalHost("8.8.8.8"))
        assertFalse(MangaSendActivity.isLocalHost("172.32.0.1"))
        assertFalse(MangaSendActivity.isLocalHost("100.128.0.1"))
        assertFalse(MangaSendActivity.isLocalHost("example.com"))
        assertFalse(MangaSendActivity.isLocalHost("192.168.1"))
        assertFalse(MangaSendActivity.isLocalHost("192.168.1.300"))
        assertFalse(MangaSendActivity.isLocalHost("192.168.evil.com"))
    }

    @Test
    fun namesAreMadeSafeForMultipart() {
        assertEquals("page_01.png", MangaSendActivity.safeName("page\"01.png"))
        assertEquals("a__b.jpg", MangaSendActivity.safeName("a\r\nb.jpg"))
        assertEquals("漫画_01.webp", MangaSendActivity.safeName("漫画/01.webp"))
        assertEquals("image.jpg", MangaSendActivity.safeName("  "))
    }
}
