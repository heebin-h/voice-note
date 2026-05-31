package com.voicenote

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import com.voicenote.ui.navigation.VoiceNoteNavHost
import com.voicenote.ui.theme.VoiceNoteTheme
import dagger.hilt.android.AndroidEntryPoint

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            VoiceNoteTheme {
                VoiceNoteNavHost()
                // TODO: 딥링크(voicenote://memo/{id}) 처리 → detail 라우트로 이동
            }
        }
    }
}
