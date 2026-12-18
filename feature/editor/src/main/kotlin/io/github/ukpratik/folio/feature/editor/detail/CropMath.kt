// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.ukpratik.folio.feature.editor.detail

import androidx.compose.ui.geometry.Rect
import io.github.ukpratik.folio.core.model.PointF01
import io.github.ukpratik.folio.core.model.Quad
import io.github.ukpratik.folio.core.ui.geometry.FitRect
import kotlin.math.hypot

/** Corner identity, clockwise from top-left (matches [Quad]). */
enum class Corner { TL, TR, BR, BL }

/**
 * A side of the crop, between two corners. Dragging it moves both corners together, perpendicular to the side:
 * top and bottom move up and down, left and right move sideways.
 */
enum class Edge(val a: Corner, val b: Corner, val vertical: Boolean) {
    TOP(Corner.TL, Corner.TR, vertical = true),
    RIGHT(Corner.TR, Corner.BR, vertical = false),
    BOTTOM(Corner.BR, Corner.BL, vertical = true),
    LEFT(Corner.BL, Corner.TL, vertical = false),
}

/** Pure crop-handle maths (FR-04), kept out of Compose so it's unit-tested on the JVM. */
object CropMath {
    /** 1 % of the image per TalkBack nudge (UX §7). */
    const val NUDGE = 0.01f

    val FULL_IMAGE = Quad(PointF01(0f, 0f), PointF01(1f, 0f), PointF01(1f, 1f), PointF01(0f, 1f))

    fun Quad.point(corner: Corner): PointF01 = when (corner) {
        Corner.TL -> tl
        Corner.TR -> tr
        Corner.BR -> br
        Corner.BL -> bl
    }

    fun Quad.with(corner: Corner, p: PointF01): Quad = when (corner) {
        Corner.TL -> copy(tl = p)
        Corner.TR -> copy(tr = p)
        Corner.BR -> copy(br = p)
        Corner.BL -> copy(bl = p)
    }

    fun toScreen(p: PointF01, rect: FitRect): Pair<Float, Float> = (rect.left + p.x * rect.width) to (rect.top + p.y * rect.height)

    /** Screen → normalised image space, clamped to the image. */
    fun toImage(x: Float, y: Float, rect: FitRect): PointF01 =
        PointF01(((x - rect.left) / rect.width).coerceIn(0f, 1f), ((y - rect.top) / rect.height).coerceIn(0f, 1f))

    /** The handle within [touchRadiusPx] of the touch, nearest first; null if none. */
    fun nearestCorner(quad: Quad, x: Float, y: Float, rect: FitRect, touchRadiusPx: Float): Corner? =
        Corner.entries
            .map { c -> c to toScreen(quad.point(c), rect).let { (sx, sy) -> hypot(sx - x, sy - y) } }
            .filter { (_, d) -> d <= touchRadiusPx }
            .minByOrNull { (_, d) -> d }
            ?.first

    /** What a touch grabs: a [Corner], an [Edge], or nothing. */
    sealed interface Grab {
        data class OfCorner(val corner: Corner) : Grab
        data class OfEdge(val edge: Edge) : Grab
    }

    /**
     * Picks what a touch grabs. Corners have a generous radius ([touchRadiusPx]) so they are easy to hit, but on a
     * short side that radius covers the side's own handle; so when the touch is also on a side's middle part, the
     * corner only wins if the touch is close to it (within [cornerPriorityPx]). Otherwise the side wins.
     */
    fun grab(quad: Quad, x: Float, y: Float, rect: FitRect, touchRadiusPx: Float, cornerPriorityPx: Float): Grab? {
        val corner = nearestCorner(quad, x, y, rect, touchRadiusPx)
        val edge = nearestEdge(quad, x, y, rect, touchRadiusPx / 2)
        if (corner != null && edge != null) {
            val (cx, cy) = toScreen(quad.point(corner), rect)
            return if (hypot(cx - x, cy - y) <= cornerPriorityPx) Grab.OfCorner(corner) else Grab.OfEdge(edge)
        }
        return corner?.let { Grab.OfCorner(it) } ?: edge?.let { Grab.OfEdge(it) }
    }

    fun nudge(quad: Quad, corner: Corner, dx: Float, dy: Float): Quad {
        val p = quad.point(corner)
        return quad.with(corner, PointF01((p.x + dx).coerceIn(0f, 1f), (p.y + dy).coerceIn(0f, 1f)))
    }

    fun midpoint(quad: Quad, edge: Edge): PointF01 {
        val a = quad.point(edge.a)
        val b = quad.point(edge.b)
        return PointF01((a.x + b.x) / 2, (a.y + b.y) / 2)
    }

    /**
     * The side whose middle part is within [touchRadiusPx] of the touch, nearest first; null if none. Only the
     * middle of a side counts (not its ends), so a touch near a corner still grabs the corner.
     */
    fun nearestEdge(quad: Quad, x: Float, y: Float, rect: FitRect, touchRadiusPx: Float): Edge? =
        Edge.entries
            .mapNotNull { e ->
                val (ax, ay) = toScreen(quad.point(e.a), rect)
                val (bx, by) = toScreen(quad.point(e.b), rect)
                val dx = bx - ax
                val dy = by - ay
                val len2 = dx * dx + dy * dy
                if (len2 == 0f) return@mapNotNull null
                val t = ((x - ax) * dx + (y - ay) * dy) / len2
                if (t < EDGE_GRAB_FROM || t > 1 - EDGE_GRAB_FROM) return@mapNotNull null
                val d = hypot(ax + t * dx - x, ay + t * dy - y)
                if (d <= touchRadiusPx) e to d else null
            }
            .minByOrNull { (_, d) -> d }
            ?.first

    /**
     * Moves both corners of [edge] by the same amount, along the edge's axis only, clamped so neither corner
     * leaves the image. [dx] and [dy] are in normalised image units; the component along the side is ignored.
     */
    fun moveEdge(quad: Quad, edge: Edge, dx: Float, dy: Float): Quad {
        val a = quad.point(edge.a)
        val b = quad.point(edge.b)
        return if (edge.vertical) {
            val d = dy.coerceIn(-minOf(a.y, b.y), 1f - maxOf(a.y, b.y))
            quad.with(edge.a, PointF01(a.x, a.y + d)).with(edge.b, PointF01(b.x, b.y + d))
        } else {
            val d = dx.coerceIn(-minOf(a.x, b.x), 1f - maxOf(a.x, b.x))
            quad.with(edge.a, PointF01(a.x + d, a.y)).with(edge.b, PointF01(b.x + d, b.y))
        }
    }

    /**
     * The area kept free of the system Back gesture around a handle's touch box (side [boxPx], in the box's own
     * coordinates). When the crop spans the full width, corners and side handles sit on the screen edge, where
     * Android's edge swipe would otherwise win and leave the editor. The box is widened by [reachPx] on both sides
     * and keeps its height, so the three handles on a side (2 corners + the side handle) stay well within
     * Android's 200 dp exclusion limit per screen edge.
     */
    fun gestureExclusion(boxPx: Float, reachPx: Float): Rect = Rect(-reachPx, 0f, boxPx + reachPx, boxPx)

    /** The middle 60 % of a side grabs the side; the outer 20 % at each end is left to the corners. */
    private const val EDGE_GRAB_FROM = 0.2f
}
