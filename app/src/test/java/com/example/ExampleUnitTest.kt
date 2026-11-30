package com.example

import com.example.data.network.CoordinateParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class ExampleUnitTest {
    @Test
    fun `coordinate parser parses decimal and hemisphere coordinates`() {
        val decimal = CoordinateParser.parse("41.9028, 12.4964")
        assertNotNull(decimal)
        assertEquals(41.9028, decimal!!.latitude, 0.0001)
        assertEquals(12.4964, decimal.longitude, 0.0001)

        val hemi = CoordinateParser.parse("33.8688° S, 151.2093° E")
        assertNotNull(hemi)
        assertEquals(-33.8688, hemi!!.latitude, 0.0001)
        assertEquals(151.2093, hemi.longitude, 0.0001)

        assertNull(CoordinateParser.parse("95.0, 12.0"))
        assertNull(CoordinateParser.parse("Piazza Navona, Roma"))
    }
}
