package com.keneni.roomfit

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GeometryTest {
    @Test fun distance3d() {
        assertEquals(5.0, Geometry.distance(Vec3(0f,0f,0f), Vec3(3f,4f,0f)), 0.001)
        assertEquals(3.0, Geometry.horizontalDistance(Vec3(0f,0f,0f), Vec3(3f,4f,0f)), 0.001)
    }
    @Test fun bedFitsExampleRoom() {
        val r = Geometry.fit(4.0, 3.5, 2.0, 1.6)
        assertTrue(r.fits); assertFalse(r.fitsRotated)
        assertEquals(14.0, r.roomArea, 0.001)
        assertEquals(3.2, r.itemArea, 0.001)
        assertEquals(10.8, r.remainingArea, 0.001)
        assertEquals(2.0, r.widestWalkway, 0.001)
    }
    @Test fun fitsOnlyRotated() {
        val r = Geometry.fit(2.1, 3.0, 2.8, 1.8)
        assertTrue(r.fits); assertTrue(r.fitsRotated)
    }
    @Test fun doesNotFit() {
        assertFalse(Geometry.fit(2.0, 1.5, 2.0, 1.6).fits)
    }
    @Test fun exactFitIsTight() {
        val r = Geometry.fit(2.0, 1.6, 2.0, 1.6)
        assertTrue(r.fits); assertTrue(r.tight); assertEquals(0.0, r.widestWalkway, 0.001)
    }
    @Test fun rectangleCornersKeepSize() {
        val c = Geometry.floorRectangle(Vec3(1f,0f,1f), 2.0, 1.6, 30.0)
        assertEquals(2.0, Geometry.horizontalDistance(c[0], c[1]), 0.001)
        assertEquals(1.6, Geometry.horizontalDistance(c[1], c[2]), 0.001)
    }
    @Test fun unitsRoundTrip() {
        assertEquals(2.0, Geometry.parseToMetres("200", "cm")!!, 0.001)
        assertEquals(1.0, Geometry.parseToMetres("3.28084", "ft")!!, 0.001)
        assertEquals("2.00 m", Geometry.format(2.0, "m"))
    }
}
