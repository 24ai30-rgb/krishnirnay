package com.krishinirnay.designsystem

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import com.krishinirnay.core.designsystem.theme.*
import org.junit.Assert.assertTrue
import org.junit.Test

/** Read in bright sun, often by older eyes: every text colour keeps at least WCAG AA contrast (4.5 : 1). */
class ContrastTest {
    private fun contrast(a: Color, b: Color): Float {
        val (hi, lo) = listOf(a.luminance(), b.luminance()).sortedDescending()
        return (hi + 0.05f) / (lo + 0.05f)
    }

    private fun check(vararg pairs: Pair<Color, Color>) = pairs.forEachIndexed { i, (text, ground) ->
        assertTrue("pair $i: ${contrast(text, ground)}", contrast(text, ground) >= 4.5f)
    }

    @Test
    fun `light theme`() = check(
        RiskLow to RiskLowContainer, RiskMedium to RiskMediumContainer, RiskHigh to RiskHighContainer, RiskUnknown to RiskUnknownContainer,
        Accent to AccentContainer, Info to InfoContainer, Secondary to SecondaryContainer, TextSecondary to SurfaceAlt, TextPrimary to Background,
        RiskLow to Surface, RiskMedium to Surface, RiskHigh to Surface, RiskUnknown to Surface, Primary to PrimaryContainer, OnLime to Lime, Color.White to HeroEnd,
    )

    @Test
    fun `dark theme`() = check(
        DarkRiskLow to DarkRiskLowContainer, DarkRiskMedium to DarkRiskMediumContainer, DarkRiskHigh to DarkRiskHighContainer,
        DarkRiskUnknown to DarkRiskUnknownContainer, DarkAccent to DarkAccentContainer, DarkInfo to DarkInfoContainer,
        DarkTextSecondary to DarkSurfaceAlt, DarkTextPrimary to DarkBackground, Color.White to DarkHeroEnd, NavBarMuted to NavBarInk,
    )
}
