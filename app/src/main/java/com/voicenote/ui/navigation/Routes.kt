package com.voicenote.ui.navigation

/** 스펙 §17-C. */
object Routes {
    const val HOME = "home"
    const val RECORDER = "recorder"
    const val DETAIL = "detail/{memoId}"
    const val SETTINGS = "settings"
    fun detail(memoId: Long) = "detail/$memoId"
}
