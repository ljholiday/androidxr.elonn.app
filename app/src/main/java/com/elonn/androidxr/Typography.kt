package com.elonn.androidxr

import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp
import com.elonn.androidxr.core.ResolvedTheme

/**
 * 1 canonical `relative`-type typography token unit = this many sp -- the same base
 * web.elonn.local's CSS adapter uses for rem (1 unit = 1rem = 16px by default), and Theme.kt's
 * TOKEN_BASE_DP uses for spacing/radius.
 */
private const val TYPE_BASE_SP = 16f

private fun interFamily(theme: ResolvedTheme): FontFamily {
    val regular = theme.weight("typography.weight-regular") ?: 400
    val bold = theme.weight("typography.weight-bold") ?: 700
    return FontFamily(
        Font(R.font.inter_variable, weight = FontWeight.Normal, variationSettings = FontVariation.Settings(FontVariation.weight(regular))),
        Font(R.font.inter_variable, weight = FontWeight.Bold, variationSettings = FontVariation.Settings(FontVariation.weight(bold))),
    )
}

/**
 * Builds a Typography from the member's resolved theme: self-hosted Inter everywhere
 * (replacing Material3's unstyled default), with font sizes read from the canonical
 * typography.xs/sm/md/lg/xl tokens wherever a Material3 role already sits at (or next to)
 * one of those five sizes. Material3's own larger literal sizes (display*, headlineMedium/
 * Large) and its "Medium" (500) weight tier -- both ranges the two-level canonical scale
 * (regular/bold only, xl topping out at 24sp) has no equivalent for -- are kept as
 * Material3's own native values, the same precedent elonnColorScheme() (Theme.kt) already
 * set for the Container/on-accent color roles.
 */
@Composable
internal fun elonnTypography(theme: ResolvedTheme): Typography {
    fun size(key: String, fallbackSp: Float): TextUnit {
        val relative = theme.relative(key) ?: return fallbackSp.sp
        return (relative.toFloat() * TYPE_BASE_SP).sp
    }

    val family = interFamily(theme)
    val base = Typography()
    return base.copy(
        displayLarge = base.displayLarge.copy(fontFamily = family),
        displayMedium = base.displayMedium.copy(fontFamily = family),
        displaySmall = base.displaySmall.copy(fontFamily = family),
        headlineLarge = base.headlineLarge.copy(fontFamily = family),
        headlineMedium = base.headlineMedium.copy(fontFamily = family),
        headlineSmall = base.headlineSmall.copy(fontFamily = family, fontSize = size("typography.xl", 24f)),
        titleLarge = base.titleLarge.copy(fontFamily = family, fontSize = size("typography.lg", 20f)),
        titleMedium = base.titleMedium.copy(fontFamily = family, fontSize = size("typography.md", 16f)),
        titleSmall = base.titleSmall.copy(fontFamily = family, fontSize = size("typography.sm", 14f)),
        bodyLarge = base.bodyLarge.copy(fontFamily = family, fontSize = size("typography.md", 16f)),
        bodyMedium = base.bodyMedium.copy(fontFamily = family, fontSize = size("typography.sm", 14f)),
        bodySmall = base.bodySmall.copy(fontFamily = family, fontSize = size("typography.xs", 12f)),
        labelLarge = base.labelLarge.copy(fontFamily = family, fontSize = size("typography.sm", 14f)),
        labelMedium = base.labelMedium.copy(fontFamily = family, fontSize = size("typography.xs", 12f)),
        labelSmall = base.labelSmall.copy(fontFamily = family),
    )
}
