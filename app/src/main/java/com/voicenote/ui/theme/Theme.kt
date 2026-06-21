package com.voicenote.ui.theme

import android.app.Activity
import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat

/**
 * VoiceNote 테마 (스펙 §8).
 *
 * 브랜드 컬러는 Color.kt에 정의:
 *   primary       = BrandTan (#A47663) — 녹음/주요 액션
 *   primaryContainer = BrandBlush (#EBD0CA) — 컨테이너·칩
 *   background    = BrandPaper (#F2F2F2) (라이트) / DarkBackground (다크)
 *
 * 다크모드는 단순 톤 반전이 아닌 흑갈 + 따뜻한 오프화이트 조합으로 가독성·편안함 확보.
 *
 * SideEffect로 시스템 status bar 색상을 background와 맞춰 edge-to-edge 일관성 확보.
 */
private val LightColors = lightColorScheme(
    primary = BrandTan,
    onPrimary = BrandSurfaceWhite,
    primaryContainer = BrandBlush,
    onPrimaryContainer = BrandTanDeep,
    secondary = BrandTan,
    onSecondary = BrandSurfaceWhite,
    secondaryContainer = BrandBlush,
    onSecondaryContainer = BrandTanDeep,
    tertiary = BrandTanDark,
    onTertiary = BrandSurfaceWhite,
    background = BrandPaper,
    onBackground = BrandInk,
    surface = BrandSurfaceWhite,
    onSurface = BrandInk,
    surfaceVariant = BrandBlushLight,
    onSurfaceVariant = BrandTanDark,
    outline = BrandTanDark,
)

private val DarkColors = darkColorScheme(
    primary = BrandBlush,
    onPrimary = BrandTanDeep,
    primaryContainer = BrandTan,
    onPrimaryContainer = BrandBlush,
    secondary = BrandBlush,
    onSecondary = BrandTanDeep,
    secondaryContainer = BrandTanDark,
    onSecondaryContainer = BrandBlush,
    tertiary = BrandBlushLight,
    onTertiary = BrandTanDeep,
    background = DarkBackground,
    onBackground = DarkOnSurface,
    surface = DarkSurface,
    onSurface = DarkOnSurface,
    surfaceVariant = DarkSurfaceVariant,
    onSurfaceVariant = DarkOnSurfaceVariant,
    outline = DarkOutline,
)

@Composable
fun VoiceNoteTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    val scheme = if (darkTheme) DarkColors else LightColors

    // 시스템 status/navigation 바를 콘텐츠 배경과 맞춤 (edge-to-edge).
    // appcompat 비사용/Activity 기반 컴포저이므로 LocalView로 windowInsets 컨트롤.
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val activity = (view.context as? Activity) ?: return@SideEffect
            val window = activity.window
            WindowCompat.setDecorFitsSystemWindows(window, false)
            @Suppress("DEPRECATION")
            window.statusBarColor = Color.Transparent.toArgb()
            @Suppress("DEPRECATION")
            window.navigationBarColor = scheme.background.toArgb()
            val controller = WindowCompat.getInsetsController(window, view)
            controller.isAppearanceLightStatusBars = !darkTheme
            controller.isAppearanceLightNavigationBars = !darkTheme
        }
    }

    MaterialTheme(
        colorScheme = scheme,
        typography = VoiceNoteTypography,
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.background,
        ) {
            content()
        }
    }
}

// (Color.toArgb는 androidx.compose.ui.graphics.toArgb 사용)
@Suppress("unused")
private val sdkApi31Marker = Build.VERSION.SDK_INT
