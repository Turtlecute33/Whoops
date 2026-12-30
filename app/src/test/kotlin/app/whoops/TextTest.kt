package app.whoops

import app.whoops.rest.spoken
import kotlin.test.Test
import kotlin.test.assertEquals

class TextTest {
    @Test
    fun aTimeInWords() {
        assertEquals("15 seconds", spoken(15))
        assertEquals("1 minute", spoken(60))
        assertEquals("1 minute 30 seconds", spoken(90))
        assertEquals("2 minutes 1 second", spoken(121))
        assertEquals("0 seconds", spoken(0))
    }
}
