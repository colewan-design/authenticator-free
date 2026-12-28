package com.example.authenticator.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.example.authenticator.R

/** Rounded sans-serif from the reference (Poppins, SIL Open Font License, bundled). */
val Poppins = FontFamily(
    Font(R.font.poppins_regular, FontWeight.Normal),
    Font(R.font.poppins_medium, FontWeight.Medium),
    Font(R.font.poppins_semibold, FontWeight.SemiBold),
    Font(R.font.poppins_bold, FontWeight.Bold),
)

val AppTypography = Typography().let { base ->
    fun TextStyle.poppins(weight: FontWeight? = null) =
        copy(fontFamily = Poppins, fontWeight = weight ?: fontWeight)
    base.copy(
        displayLarge = base.displayLarge.poppins(FontWeight.Bold),
        displayMedium = base.displayMedium.poppins(FontWeight.Bold),
        displaySmall = base.displaySmall.poppins(FontWeight.Bold),
        headlineLarge = base.headlineLarge.poppins(FontWeight.Bold),
        headlineMedium = base.headlineMedium.poppins(FontWeight.SemiBold),
        headlineSmall = base.headlineSmall.poppins(FontWeight.SemiBold),
        titleLarge = base.titleLarge.poppins(FontWeight.SemiBold),
        titleMedium = base.titleMedium.poppins(FontWeight.SemiBold),
        titleSmall = base.titleSmall.poppins(FontWeight.Medium),
        bodyLarge = base.bodyLarge.poppins(FontWeight.Normal),
        bodyMedium = base.bodyMedium.poppins(FontWeight.Normal),
        bodySmall = base.bodySmall.poppins(FontWeight.Normal),
        labelLarge = base.labelLarge.poppins(FontWeight.Medium),
        labelMedium = base.labelMedium.poppins(FontWeight.Medium),
        labelSmall = base.labelSmall.poppins(FontWeight.Medium),
    )
}

/** Distinct code digits (reference "264895"): bold, tabular figures, wide tracking. */
val OtpCodeStyle = TextStyle(
    fontFamily = Poppins,
    fontWeight = FontWeight.SemiBold,
    fontSize = 24.sp,
    lineHeight = 30.sp,
    letterSpacing = 3.sp,
    fontFeatureSettings = "tnum",
)

val SecretKeyStyle = TextStyle(
    fontFamily = FontFamily.Monospace,
    fontWeight = FontWeight.Normal,
    fontSize = 18.sp,
    lineHeight = 26.sp,
    letterSpacing = 1.sp,
)
