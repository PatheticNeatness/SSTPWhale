package kittoku.osc.ui.theme

import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color

// Material 3 Expressive Tonal Palette
// Seeded from Open-SSTP-Client's signature Teal (#00796B) primary
// and Deep Orange (#E64A19) tertiary accent.

// Light Scheme
private val PrimaryLight = Color(0xFF006A60)
private val OnPrimaryLight = Color(0xFFFFFFFF)
private val PrimaryContainerLight = Color(0xFF8EF4E4)
private val OnPrimaryContainerLight = Color(0xFF00201C)

private val SecondaryLight = Color(0xFF4A635F)
private val OnSecondaryLight = Color(0xFFFFFFFF)
private val SecondaryContainerLight = Color(0xFFCCE8E3)
private val OnSecondaryContainerLight = Color(0xFF05201C)

private val TertiaryLight = Color(0xFFB53B16)
private val OnTertiaryLight = Color(0xFFFFFFFF)
private val TertiaryContainerLight = Color(0xFFFFDBD1)
private val OnTertiaryContainerLight = Color(0xFF3B0900)

private val ErrorLight = Color(0xFFBA1A1A)
private val OnErrorLight = Color(0xFFFFFFFF)
private val ErrorContainerLight = Color(0xFFFFDAD6)
private val OnErrorContainerLight = Color(0xFF410002)

private val BackgroundLight = Color(0xFFF4FBF8)
private val OnBackgroundLight = Color(0xFF161D1C)
private val SurfaceLight = Color(0xFFF4FBF8)
private val OnSurfaceLight = Color(0xFF161D1C)
private val SurfaceVariantLight = Color(0xFFDAE5E2)
private val OnSurfaceVariantLight = Color(0xFF3F4947)
private val OutlineLight = Color(0xFF6F7977)
private val OutlineVariantLight = Color(0xFFBEC9C6)
private val ScrimLight = Color(0xFF000000)
private val InverseSurfaceLight = Color(0xFF2B3230)
private val InverseOnSurfaceLight = Color(0xFFECF2EF)
private val InversePrimaryLight = Color(0xFF72D7C8)
private val SurfaceDimLight = Color(0xFFD5DBD9)
private val SurfaceBrightLight = Color(0xFFF4FBF8)
private val SurfaceContainerLowestLight = Color(0xFFFFFFFF)
private val SurfaceContainerLowLight = Color(0xFFEFF5F2)
private val SurfaceContainerLight = Color(0xFFE9EFED)
private val SurfaceContainerHighLight = Color(0xFFE3EAE7)
private val SurfaceContainerHighestLight = Color(0xFFDDE4E1)

// Dark Scheme
private val PrimaryDark = Color(0xFF72D7C8)
private val OnPrimaryDark = Color(0xFF003731)
private val PrimaryContainerDark = Color(0xFF005048)
private val OnPrimaryContainerDark = Color(0xFF8EF4E4)

private val SecondaryDark = Color(0xFFB0CCC7)
private val OnSecondaryDark = Color(0xFF1C3531)
private val SecondaryContainerDark = Color(0xFF334B47)
private val OnSecondaryContainerDark = Color(0xFFCCE8E3)

private val TertiaryDark = Color(0xFFFFB59F)
private val OnTertiaryDark = Color(0xFF5F1600)
private val TertiaryContainerDark = Color(0xFF892403)
private val OnTertiaryContainerDark = Color(0xFFFFDBD1)

private val ErrorDark = Color(0xFFFFB4AB)
private val OnErrorDark = Color(0xFF690005)
private val ErrorContainerDark = Color(0xFF93000A)
private val OnErrorContainerDark = Color(0xFFFFDAD6)

private val BackgroundDark = Color(0xFF0E1514)
private val OnBackgroundDark = Color(0xFFDDE4E1)
private val SurfaceDark = Color(0xFF0E1514)
private val OnSurfaceDark = Color(0xFFDDE4E1)
private val SurfaceVariantDark = Color(0xFF3F4947)
private val OnSurfaceVariantDark = Color(0xFFBEC9C6)
private val OutlineDark = Color(0xFF899390)
private val OutlineVariantDark = Color(0xFF3F4947)
private val ScrimDark = Color(0xFF000000)
private val InverseSurfaceDark = Color(0xFFDDE4E1)
private val InverseOnSurfaceDark = Color(0xFF2B3230)
private val InversePrimaryDark = Color(0xFF006A60)
private val SurfaceDimDark = Color(0xFF0E1514)
private val SurfaceBrightDark = Color(0xFF343B39)
private val SurfaceContainerLowestDark = Color(0xFF090F0E)
private val SurfaceContainerLowDark = Color(0xFF161D1C)
private val SurfaceContainerDark = Color(0xFF1A2120)
private val SurfaceContainerHighDark = Color(0xFF252B2A)
private val SurfaceContainerHighestDark = Color(0xFF2F3635)

internal val ExpressiveLightColorScheme = lightColorScheme(
    primary = PrimaryLight,
    onPrimary = OnPrimaryLight,
    primaryContainer = PrimaryContainerLight,
    onPrimaryContainer = OnPrimaryContainerLight,
    secondary = SecondaryLight,
    onSecondary = OnSecondaryLight,
    secondaryContainer = SecondaryContainerLight,
    onSecondaryContainer = OnSecondaryContainerLight,
    tertiary = TertiaryLight,
    onTertiary = OnTertiaryLight,
    tertiaryContainer = TertiaryContainerLight,
    onTertiaryContainer = OnTertiaryContainerLight,
    error = ErrorLight,
    onError = OnErrorLight,
    errorContainer = ErrorContainerLight,
    onErrorContainer = OnErrorContainerLight,
    background = BackgroundLight,
    onBackground = OnBackgroundLight,
    surface = SurfaceLight,
    onSurface = OnSurfaceLight,
    surfaceVariant = SurfaceVariantLight,
    onSurfaceVariant = OnSurfaceVariantLight,
    outline = OutlineLight,
    outlineVariant = OutlineVariantLight,
    scrim = ScrimLight,
    inverseSurface = InverseSurfaceLight,
    inverseOnSurface = InverseOnSurfaceLight,
    inversePrimary = InversePrimaryLight,
    surfaceDim = SurfaceDimLight,
    surfaceBright = SurfaceBrightLight,
    surfaceContainerLowest = SurfaceContainerLowestLight,
    surfaceContainerLow = SurfaceContainerLowLight,
    surfaceContainer = SurfaceContainerLight,
    surfaceContainerHigh = SurfaceContainerHighLight,
    surfaceContainerHighest = SurfaceContainerHighestLight,
)

internal val ExpressiveDarkColorScheme = darkColorScheme(
    primary = PrimaryDark,
    onPrimary = OnPrimaryDark,
    primaryContainer = PrimaryContainerDark,
    onPrimaryContainer = OnPrimaryContainerDark,
    secondary = SecondaryDark,
    onSecondary = OnSecondaryDark,
    secondaryContainer = SecondaryContainerDark,
    onSecondaryContainer = OnSecondaryContainerDark,
    tertiary = TertiaryDark,
    onTertiary = OnTertiaryDark,
    tertiaryContainer = TertiaryContainerDark,
    onTertiaryContainer = OnTertiaryContainerDark,
    error = ErrorDark,
    onError = OnErrorDark,
    errorContainer = ErrorContainerDark,
    onErrorContainer = OnErrorContainerDark,
    background = BackgroundDark,
    onBackground = OnBackgroundDark,
    surface = SurfaceDark,
    onSurface = OnSurfaceDark,
    surfaceVariant = SurfaceVariantDark,
    onSurfaceVariant = OnSurfaceVariantDark,
    outline = OutlineDark,
    outlineVariant = OutlineVariantDark,
    scrim = ScrimDark,
    inverseSurface = InverseSurfaceDark,
    inverseOnSurface = InverseOnSurfaceDark,
    inversePrimary = InversePrimaryDark,
    surfaceDim = SurfaceDimDark,
    surfaceBright = SurfaceBrightDark,
    surfaceContainerLowest = SurfaceContainerLowestDark,
    surfaceContainerLow = SurfaceContainerLowDark,
    surfaceContainer = SurfaceContainerDark,
    surfaceContainerHigh = SurfaceContainerHighDark,
    surfaceContainerHighest = SurfaceContainerHighestDark,
)
