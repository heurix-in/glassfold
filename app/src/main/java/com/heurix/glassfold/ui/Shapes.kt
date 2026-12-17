package com.heurix.glassfold.ui

import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection

/** Small path builder working in design units that are scaled to the real size. */
private class PathScaler(val p: Path, val sx: Float, val sy: Float) {
    private var lx = 0f
    private var ly = 0f
    fun m(x: Float, y: Float) { p.moveTo(x * sx, y * sy); lx = x; ly = y }
    fun l(x: Float, y: Float) { p.lineTo(x * sx, y * sy); lx = x; ly = y }
    fun c(x1: Float, y1: Float, x2: Float, y2: Float, x: Float, y: Float) {
        p.cubicTo(x1 * sx, y1 * sy, x2 * sx, y2 * sy, x * sx, y * sy); lx = x; ly = y
    }
    /** Quadratic curve, written as a cubic. */
    fun q(cx: Float, cy: Float, x: Float, y: Float) {
        c(lx + 2f / 3f * (cx - lx), ly + 2f / 3f * (cy - ly), x + 2f / 3f * (cx - x), y + 2f / 3f * (cy - y), x, y)
    }
}

private class DesignShape(val w: Float, val h: Float, val draw: PathScaler.() -> Unit) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val path = Path()
        PathScaler(path, size.width / w, size.height / h).draw()
        path.close()
        return Outline.Generic(path)
    }
}

/** Back plate of the folder (340 x 272) with its tab on the left. */
val BackShape: Shape = DesignShape(340f, 272f) {
    m(0f, 16f); q(0f, 0f, 16f, 0f); l(112f, 0f)
    c(126f, 0f, 131f, 4f, 139f, 12f); c(147f, 20f, 152f, 23f, 164f, 23f)
    l(324f, 23f); q(340f, 23f, 340f, 39f); l(340f, 254f); q(340f, 272f, 322f, 272f)
    l(18f, 272f); q(0f, 272f, 0f, 254f); l(0f, 16f)
}

/** Frosted front panel (340 x 204), raised on the right. */
val FrontShape: Shape = DesignShape(340f, 204f) {
    m(0f, 36f); q(0f, 21f, 15f, 21f); l(146f, 21f)
    c(160f, 21f, 165f, 17f, 173f, 10f); c(181f, 3f, 186f, 0f, 198f, 0f)
    l(324f, 0f); q(340f, 0f, 340f, 16f); l(340f, 186f); q(340f, 204f, 322f, 204f)
    l(18f, 204f); q(0f, 204f, 0f, 186f); l(0f, 36f)
}
