package com.motocortex.feature.trip

import com.motocortex.data.local.entity.TelemetrySampleEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class RouteViewportMathTest {

    private fun sample(
        lat: Double?,
        lon: Double?,
        speed: Int = 30
    ) = TelemetrySampleEntity(
        tripId = "t1",
        timestampMs = 1000L,
        latitude = lat,
        longitude = lon,
        speedKmh = speed,
        rpm = 3000,
        coolantTempC = 80,
        throttlePct = 20f,
        engineLoadPct = 35f,
        instantFuelRateKmL = 38f,
        leanAngleDeg = 0f
    )

    @Test
    fun `computeBounds skips null GPS points and returns null when empty`() {
        assertNull(RouteViewportMath.computeBounds(emptyList()))
        assertNull(RouteViewportMath.computeBounds(listOf(sample(null, null))))

        val bounds = RouteViewportMath.computeBounds(
            listOf(
                sample(15.800, 74.490, 20),
                sample(null, null, 25),
                sample(15.820, 74.510, 55)
            )
        )
        assertNotNull(bounds)
        assertEquals(15.800, bounds!!.minLat, 1e-6)
        assertEquals(15.820, bounds.maxLat, 1e-6)
        assertEquals(74.490, bounds.minLon, 1e-6)
        assertEquals(74.510, bounds.maxLon, 1e-6)
        assertTrue(bounds.cosMidLat in 0.90..0.98)
    }

    @Test
    fun `projectBase preserves geographic aspect ratio and guards zero spans`() {
        val points = listOf(
            sample(0.0, 0.0),
            sample(0.01, 0.01)
        )
        val bounds = RouteViewportMath.computeBounds(points)!!
        val sw = RouteViewportMath.projectBase(0.0, 0.0, bounds, 1000f, 500f, 50f)
        val ne = RouteViewportMath.projectBase(0.01, 0.01, bounds, 1000f, 500f, 50f)

        val deltaX = abs(ne.baseX - sw.baseX)
        val deltaY = abs(sw.baseY - ne.baseY)
        assertEquals(400f, deltaY, 1f)
        assertEquals(400f, deltaX, 1f) // height limits scale so 1:1 spans stay equal

        // Single-point degenerate route must produce finite coordinates centered in canvas
        val single = listOf(sample(15.81, 74.49))
        val singleBounds = RouteViewportMath.computeBounds(single)!!
        val pt = RouteViewportMath.projectBase(15.81, 74.49, singleBounds, 400f, 400f, 20f)
        assertTrue(pt.baseX.isFinite() && pt.baseY.isFinite())
    }

    @Test
    fun `updateTransform pins focal point accurately and clamps pan at 1x`() {
        val w = 1000f
        val h = 800f
        val baseX = 720f
        val baseY = 260f

        // Zoom 3x centered at (720, 260): the point must stay at (720, 260) on screen
        val step1 = RouteViewportMath.updateTransform(
            currentZoom = 1f,
            currentPanX = 0f,
            currentPanY = 0f,
            zoomFactor = 3f,
            panDeltaX = 0f,
            panDeltaY = 0f,
            focalX = baseX,
            focalY = baseY,
            viewportWidth = w,
            viewportHeight = h
        )
        assertEquals(3f, step1.zoom, 1e-4f)
        val projected = RouteViewportMath.applyTransformToScreen(
            baseX = baseX,
            baseY = baseY,
            viewportWidth = w,
            viewportHeight = h,
            zoom = step1.zoom,
            panX = step1.panX,
            panY = step1.panY
        )
        assertEquals(baseX, projected.baseX, 1f)
        assertEquals(baseY, projected.baseY, 1f)

        // Zooming back out to 1x snaps pan cleanly back to 0, 0
        val reset = RouteViewportMath.updateTransform(
            currentZoom = step1.zoom,
            currentPanX = step1.panX,
            currentPanY = step1.panY,
            zoomFactor = 0.1f,
            panDeltaX = 250f,
            panDeltaY = -200f,
            focalX = 500f,
            focalY = 400f,
            viewportWidth = w,
            viewportHeight = h
        )
        assertEquals(1f, reset.zoom, 1e-4f)
        assertEquals(0f, reset.panX, 1e-4f)
        assertEquals(0f, reset.panY, 1e-4f)
    }

    @Test
    fun `findPeakSpeedIndex locates fastest GPS point`() {
        assertEquals(-1, RouteViewportMath.findPeakSpeedIndex(emptyList()))
        val idx = RouteViewportMath.findPeakSpeedIndex(
            listOf(
                sample(15.80, 74.49, 28),
                sample(15.81, 74.49, 63),
                sample(15.82, 74.50, 41)
            )
        )
        assertEquals(1, idx)
    }
}
