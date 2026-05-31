package com.voicenote.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.fillMaxSize

/**
 * 테마 골격 (스펙 §8). 색/타이포는 추후 디자인 토큰으로 확장.
 *
 * Surface로 한 번 감싸서 시스템 배경(흰색)이 그대로 보이는 현상을 막는다.
 * (M0 골격 단계에서 화면 본문이 비어 있어도 colorScheme.background로 채워짐.)
 */
@Composable
fun VoiceNoteTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    val scheme = if (darkTheme) darkColorScheme() else lightColorScheme()
    MaterialTheme(colorScheme = scheme) {
        Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            content()
        }
    }
}
