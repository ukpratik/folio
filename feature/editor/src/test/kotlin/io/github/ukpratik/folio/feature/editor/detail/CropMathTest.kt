// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.ukpratik.folio.feature.editor.detail

import io.github.ukpratik.folio.core.ui.geometry.FitRect
import com.google.common.truth.Truth.assertThat
import io.github.ukpratik.folio.core.model.PointF01
import io.github.ukpratik.folio.feature.editor.detail.CropMath.point
import org.junit.Test

class CropMathTest {
    private val rect = FitRect.fit(imageWidth = 600, imageHeight = 800, canvasWidth = 1000f, canvasHeight = 1000f)

    @Test fun fitCentresPortraitImage() {
        assertThat(rect).isEqualTo(FitRect(125f, 0f, 750f, 1000f))
    }

    @Test fun screenImageRoundTripAndClamp() {
        val (x, y) = CropMath.toScreen(PointF01(0.5f, 0.25f), rect)
        assertThat(CropMath.toImage(x, y, rect)).isEqualTo(PointF01(0.5f, 0.25f))
        assertThat(CropMath.toImage(-50f, 2000f, rect)).isEqualTo(PointF01(0f, 1f))
    }

    @Test fun picksNearestHandleWithinTouchRadius() {
        val quad = CropMath.FULL_IMAGE
        assertThat(CropMath.nearestCorner(quad, 130f, 10f, rect, touchRadiusPx = 72f)).isEqualTo(Corner.TL)
        assertThat(CropMath.nearestCorner(quad, 500f, 500f, rect, touchRadiusPx = 72f)).isNull()
    }

    @Test fun nudgeMovesOnePercentAndClamps() {
        val moved = CropMath.nudge(CropMath.FULL_IMAGE, Corner.BR, -CropMath.NUDGE, 0f)
        assertThat(moved.point(Corner.BR).x).isWithin(1e-6f).of(0.99f)
        assertThat(CropMath.nudge(CropMath.FULL_IMAGE, Corner.TL, -CropMath.NUDGE, 0f)).isEqualTo(CropMath.FULL_IMAGE)
    }

    @Test fun picksEdgeFromTheMiddleOfASideOnly() {
        val quad = CropMath.FULL_IMAGE
        // Middle of the top side (x = 500 is the image centre), just below it.
        assertThat(CropMath.nearestEdge(quad, 500f, 20f, rect, touchRadiusPx = 36f)).isEqualTo(Edge.TOP)
        assertThat(CropMath.nearestEdge(quad, 860f, 500f, rect, touchRadiusPx = 36f)).isEqualTo(Edge.RIGHT)
        // Near a corner: left to the corner handle.
        assertThat(CropMath.nearestEdge(quad, 140f, 5f, rect, touchRadiusPx = 36f)).isNull()
        // Centre of the image: nothing.
        assertThat(CropMath.nearestEdge(quad, 500f, 500f, rect, touchRadiusPx = 36f)).isNull()
    }

    @Test fun movingTopEdgeMovesBothTopCornersVerticallyOnly() {
        val moved = CropMath.moveEdge(CropMath.FULL_IMAGE, Edge.TOP, dx = 0.3f, dy = 0.2f)
        assertThat(moved.point(Corner.TL)).isEqualTo(PointF01(0f, 0.2f))
        assertThat(moved.point(Corner.TR)).isEqualTo(PointF01(1f, 0.2f))
        assertThat(moved.point(Corner.BR)).isEqualTo(PointF01(1f, 1f))
    }

    @Test fun movingLeftEdgeMovesSidewaysAndClampsToImage() {
        val skewed = CropMath.FULL_IMAGE.let { q ->
            CropMath.nudge(CropMath.nudge(q, Corner.TL, 0.1f, 0f), Corner.BL, 0.3f, 0f)
        }
        val moved = CropMath.moveEdge(skewed, Edge.LEFT, dx = -0.5f, dy = 0.4f)
        // Clamped by the corner nearest the image edge (TL at 0.1), so both move by -0.1 and keep their shape.
        assertThat(moved.point(Corner.TL).x).isWithin(1e-6f).of(0f)
        assertThat(moved.point(Corner.BL).x).isWithin(1e-6f).of(0.2f)
        assertThat(moved.point(Corner.TL).y).isEqualTo(0f)
        assertThat(moved.point(Corner.BL).y).isEqualTo(1f)
    }

    @Test fun midpointIsHalfwayBetweenTheCorners() {
        assertThat(CropMath.midpoint(CropMath.FULL_IMAGE, Edge.BOTTOM)).isEqualTo(PointF01(0.5f, 1f))
    }

    @Test fun onAShortSideTheSideHandleWinsUnlessTheTouchIsCloseToACorner() {
        // A crop whose bottom side is short (about 150 px on screen), so the corner radius (72 px) reaches its middle.
        val quad = CropMath.FULL_IMAGE.let { q ->
            CropMath.nudge(CropMath.nudge(q, Corner.BL, 0.4f, 0f), Corner.BR, -0.4f, 0f)
        }
        val (blx, bly) = CropMath.toScreen(quad.point(Corner.BL), rect)
        val (brx, _) = CropMath.toScreen(quad.point(Corner.BR), rect)
        val midX = (blx + brx) / 2
        // Off-centre on the side handle, 70 px from the corner: the side.
        assertThat(CropMath.grab(quad, blx + 70f, bly - 5f, rect, touchRadiusPx = 72f, cornerPriorityPx = 48f))
            .isEqualTo(CropMath.Grab.OfEdge(Edge.BOTTOM))
        assertThat(CropMath.grab(quad, midX, bly, rect, touchRadiusPx = 72f, cornerPriorityPx = 48f))
            .isEqualTo(CropMath.Grab.OfEdge(Edge.BOTTOM))
        // Right on the corner: the corner.
        assertThat(CropMath.grab(quad, blx + 10f, bly - 10f, rect, touchRadiusPx = 72f, cornerPriorityPx = 48f))
            .isEqualTo(CropMath.Grab.OfCorner(Corner.BL))
    }

    @Test fun aHandleOnTheScreenEdgeIsKeptFreeOfTheBackGesture() {
        val dp = 2.625f // 420 dpi
        val box = 48 * dp
        val exclusion = CropMath.gestureExclusion(boxPx = box, reachPx = 24 * dp)
        // A corner on the left screen edge: its 48 dp box is centred on x = 0, so it starts at -24 dp.
        val boxLeftOnScreen = -box / 2
        val blockedFromEdge = boxLeftOnScreen + exclusion.right
        // Back is blocked across the whole handle and well past Android's edge-swipe inset (24–40 dp).
        assertThat(boxLeftOnScreen + exclusion.left).isAtMost(0f)
        assertThat(blockedFromEdge / dp).isAtLeast(48f)
        // Two corners and a side handle per screen edge stay within Android's 200 dp limit.
        assertThat(3 * exclusion.height / dp).isAtMost(200f)
    }
}
