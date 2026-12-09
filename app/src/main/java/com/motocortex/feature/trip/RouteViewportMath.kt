package com.motocortex.feature.trip

import com.motocortex.data.local.entity.TelemetrySampleEntity
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min

/**
 * Pure Kotlin geographic projection, peak lookup, and zoom/pan viewport math
 * used by the Route Speed Trace preview and expanded interactive viewer.
 */
object RouteViewportMath {

    const val MIN_ZOOM = 1f
    const val MAX_ZOOM = 16f

    data class RouteBounds(
        val minLat: Double,
        val maxLat: Double,
        val minLon: Double,
        val maxLon: Double,
        val cosMidLat: Double
    )

    data class ProjectedPoint(
        val baseX: Float,
        val baseY: Float
    )

    data class ZoomPanState(
        val zoom: Float,
        val panX: Float,
        val panY: Float
    )

    fun computeBounds(points: List<TelemetrySampleEntity>): RouteBounds? {
        var minLat = Double.POSITIVE_INFINITY
        var maxLat = Double.NEGATIVE_INFINITY
        var minLon = Double.POSITIVE_INFINITY
        var maxLon = Double.NEGATIVE_INFINITY
        var any = false

        for (p in points) {
            val lat = p.latitude ?: continue
            val lon = p.longitude ?: continue
            any = true
            if (lat < minLat) minLat = lat
            if (lat > maxLat) maxLat = lat
            if (lon < minLon) minLon = lon
            if (lon > maxLon) maxLon = lon
        }
        if (!any) return null

        val midLat = (minLat + maxLat) * 0.5
        val cosMid = cos(Math.toRadians(midLat)).coerceIn(0.1, 1.0)
        return RouteBounds(
            minLat = minLat,
            maxLat = maxLat,
            minLon = minLon,
            maxLon = maxLon,
            cosMidLat = cosMid
        )
    }

    /**
     * Maps a geographic coordinate onto aspect-ratio-true canvas base coordinates centered inside [width] x [height].
     */
    fun projectBase(
        lat: Double,
        lon: Double,
        bounds: RouteBounds,
        width: Float,
        height: Float,
        padding: Float
    ): ProjectedPoint {
        val drawWidth = (width - padding * 2f).coerceAtLeast(1f)
        val drawHeight = (height - padding * 2f).coerceAtLeast(1f)

        val lonSpan = max((bounds.maxLon - bounds.minLon) * bounds.cosMidLat, 0.0002)
        val latSpan = max(bounds.maxLat - bounds.minLat, 0.0002)

        val scale = min(drawWidth / lonSpan, drawHeight / latSpan)
        val projectedW = (lonSpan * scale).toFloat()
        val projectedH = (latSpan * scale).toFloat()

        val offsetX = padding + (drawWidth - projectedW) * 0.5f
        val offsetY = padding + (drawHeight - projectedH) * 0.5f

        val dx = ((lon - bounds.minLon) * bounds.cosMidLat) / lonSpan
        val dy = (bounds.maxLat - lat) / latSpan

        return ProjectedPoint(
            baseX = offsetX + (dx * projectedW).toFloat(),
            baseY = offsetY + (dy * projectedH).toFloat()
        )
    }

    fun applyTransformToScreen(
        baseX: Float,
        baseY: Float,
        viewportWidth: Float,
        viewportHeight: Float,
        zoom: Float,
        panX: Float,
        panY: Float
    ): ProjectedPoint {
        val cx = viewportWidth * 0.5f
        val cy = viewportHeight * 0.5f
        return ProjectedPoint(
            baseX = cx + (baseX - cx) * zoom + panX,
            baseY = cy + (baseY - cy) * zoom + panY
        )
    }

    /**
     * Updates zoom & pan while keeping the touch centroid stationary under the user's fingers.
     */
    fun updateTransform(
        currentZoom: Float,
        currentPanX: Float,
        currentPanY: Float,
        zoomFactor: Float,
        panDeltaX: Float,
        panDeltaY: Float,
        focalX: Float,
        focalY: Float,
        viewportWidth: Float,
        viewportHeight: Float,
        minZoom: Float = MIN_ZOOM,
        maxZoom: Float = MAX_ZOOM
    ): ZoomPanState {
        val safeZoom = currentZoom.coerceIn(minZoom, maxZoom)
        val newZoom = (safeZoom * zoomFactor).coerceIn(minZoom, maxZoom)
        val effectiveFactor = newZoom / safeZoom

        val cx = viewportWidth * 0.5f
        val cy = viewportHeight * 0.5f

        val rawPanX = currentPanX * effectiveFactor + (focalX - cx) * (1f - effectiveFactor) + panDeltaX
        val rawPanY = currentPanY * effectiveFactor + (focalY - cy) * (1f - effectiveFactor) + panDeltaY

        val (clampedX, clampedY) = clampPan(
            panX = rawPanX,
            panY = rawPanY,
            viewportWidth = viewportWidth,
            viewportHeight = viewportHeight,
            zoom = newZoom
        )
        return ZoomPanState(zoom = newZoom, panX = clampedX, panY = clampedY)
    }

    fun clampPan(
        panX: Float,
        panY: Float,
        viewportWidth: Float,
        viewportHeight: Float,
        zoom: Float
    ): Pair<Float, Float> {
        if (zoom <= MIN_ZOOM + 0.001f || viewportWidth <= 0f || viewportHeight <= 0f) {
            return 0f to 0f
        }
        val maxPanX = viewportWidth * 0.5f * (zoom - 1f) + viewportWidth * 0.12f
        val maxPanY = viewportHeight * 0.5f * (zoom - 1f) + viewportHeight * 0.12f
        return panX.coerceIn(-maxPanX, maxPanX) to panY.coerceIn(-maxPanY, maxPanY)
    }

    fun findPeakSpeedIndex(points: List<TelemetrySampleEntity>): Int {
        if (points.isEmpty()) return -1
        var bestIdx = 0
        var bestSpeed = points[0].speedKmh
        for (i in 1 until points.size) {
            if (points[i].speedKmh > bestSpeed) {
                bestSpeed = points[i].speedKmh
                bestIdx = i
            }
        }
        return bestIdx
    }
}
