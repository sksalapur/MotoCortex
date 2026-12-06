package com.motocortex.domain.trip

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

class SensorFusionProjectionTest {

    @Test
    fun `deriveForwardFromUp handles upright handlebar mount and tank flat mount cleanly`() {
        val uprightUp = floatArrayOf(0f, 1f, 0f)
        val fwdUpright = ChassisImuProjection.deriveForwardFromUp(uprightUp)
        // Perpendicular to Up and points forward toward -Z_dev
        assertEquals(0f, ChassisImuProjection.dot(uprightUp, fwdUpright), 1e-4f)
        assertEquals(-1f, fwdUpright[2], 1e-4f)

        val flatUp = floatArrayOf(0f, 0f, 1f)
        val fwdFlat = ChassisImuProjection.deriveForwardFromUp(flatUp)
        assertEquals(0f, ChassisImuProjection.dot(flatUp, fwdFlat), 1e-4f)
        assertEquals(1f, fwdFlat[1], 1e-4f)
    }

    @Test
    fun `computeRightAxis forms right-handed Forward cross Up basis`() {
        val up = floatArrayOf(0f, 1f, 0f)
        val fwd = floatArrayOf(0f, 0f, -1f)
        val right = ChassisImuProjection.computeRightAxis(fwd, up)

        assertEquals(1f, right[0], 1e-4f)
        assertEquals(0f, right[1], 1e-4f)
        assertEquals(0f, right[2], 1e-4f)
    }

    @Test
    fun `computeLeanDeg reports positive right lean and negative left lean in calibrated frame`() {
        val calUp = floatArrayOf(0f, 1f, 0f)
        val calFwd = floatArrayOf(0f, 0f, -1f)
        val calRight = ChassisImuProjection.computeRightAxis(calFwd, calUp)

        val rad25 = Math.toRadians(25.0).toFloat()
        // Rolling bike 25 deg right: World Up tilts in -Right direction in device coordinates
        val worldUpRightLean = floatArrayOf(-sin(rad25), cos(rad25), 0f)
        assertEquals(25.0f, ChassisImuProjection.computeLeanDeg(worldUpRightLean, calRight, calUp), 0.1f)

        // Rolling bike 32 deg left: World Up tilts in +Right direction
        val rad32 = Math.toRadians(32.0).toFloat()
        val worldUpLeftLean = floatArrayOf(sin(rad32), cos(rad32), 0f)
        assertEquals(-32.0f, ChassisImuProjection.computeLeanDeg(worldUpLeftLean, calRight, calUp), 0.1f)
    }

    @Test
    fun `projectRoadG remains invariant under 90 degree compass heading rotation`() {
        // Upright phone facing rider: calForwardAxis = -Z_dev, calRight = +X_dev, calUp = +Y_dev
        val calFwd = floatArrayOf(0f, 0f, -1f)
        // Device accelerates +0.5g forward (-Z_dev) and +0.3g rightward (+X_dev)
        val accelDevice = floatArrayOf(2.941995f, 0f, -4.903325f)

        // Upright heading North (+Y_world): X_dev->East(1,0,0), Y_dev->Up(0,0,1), Z_dev->South(0,-1,0)
        val rotNorth = floatArrayOf(
            1f, 0f, 0f,
            0f, 0f, -1f,
            0f, 1f, 0f
        )
        val (longN, latN) = ChassisImuProjection.projectRoadG(rotNorth, accelDevice, calFwd)
        assertEquals(0.5f, longN, 0.01f)
        assertEquals(0.3f, latN, 0.01f)

        // Upright heading East (+X_world): X_dev->South(0,-1,0), Y_dev->Up(0,0,1), Z_dev->West(-1,0,0)
        val rotEast = floatArrayOf(
            0f, 0f, -1f,
            -1f, 0f, 0f,
            0f, 1f, 0f
        )
        val (longE, latE) = ChassisImuProjection.projectRoadG(rotEast, accelDevice, calFwd)
        assertEquals(0.5f, longE, 0.01f)
        assertEquals(0.3f, latE, 0.01f)
    }

    @Test
    fun `normalizeOrDefault falls back cleanly on zero-length degenerate vector`() {
        val fallback = floatArrayOf(0f, 1f, 0f)
        val result = ChassisImuProjection.normalizeOrDefault(floatArrayOf(0f, 0f, 0f), fallback)
        assertTrue(result.contentEquals(fallback))
    }
}
