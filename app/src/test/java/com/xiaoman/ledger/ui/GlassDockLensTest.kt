package com.xiaoman.ledger.ui

import androidx.compose.ui.unit.Density
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GlassDockLensTest {
    private val dockH = 60f
    private val lensH = 70f

    @Test
    fun lensIsVerticallyCenteredOnPressedPill() {
        // 1px = 0.1dp，检查亚 dp 精度；胶囊以底边为锚点按 dock 放大
        val density = Density(10f)
        val dock = 1.035f
        val place = lensPlacementPx(posDp = 100f, p = 1f, cross0 = 30f, cross1 = 30f, dock = dock, density = density)
        val lensTopDp = place.y / 10f
        val lensBottomDp = lensTopDp + lensH
        val pillTopDp = dockH - dockH * dock
        val pillBottomDp = dockH
        val topExposure = pillTopDp - lensTopDp
        val bottomExposure = lensBottomDp - pillBottomDp
        assertEquals("上露 ${topExposure}dp / 下露 ${bottomExposure}dp 应对称", topExposure, bottomExposure, 0.15f)
    }

    @Test
    fun lensPlacementAtEmulatorDensity() {
        // 280dpi：1dp = 1.75px；按住首页（标签中心 45.5dp）时透镜应为 88×70dp 且垂直居中于放大后的胶囊
        val density = Density(1.75f)
        val place = lensPlacementPx(posDp = 45.5f, p = 1f, cross0 = 30f, cross1 = 30f, dock = 1.035f, density = density)
        assertEquals(3, place.x)
        assertEquals(-11, place.y)
        val lensPx = (lensH * density.density).toInt() + 1
        val pillTopPx = dockH * density.density * (1f - 1.035f)
        val pillBottomPx = dockH * density.density
        val topExposure = pillTopPx - place.y
        val bottomExposure = (place.y + lensPx) - pillBottomPx
        assertTrue("上露 ${topExposure}px / 下露 ${bottomExposure}px 应基本一致", abs(topExposure - bottomExposure) <= 0.5f)
    }

    @Test
    fun lensNotShiftedWhenDockScaleIsOne() {
        val place = lensPlacementPx(posDp = 50f, p = 1f, cross0 = 30f, cross1 = 30f, dock = 1f, density = Density(1f))
        assertEquals(6, place.x)
        assertEquals(-5, place.y)
    }
}
