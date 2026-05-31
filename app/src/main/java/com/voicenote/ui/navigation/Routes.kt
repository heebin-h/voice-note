package com.voicenote.ui.navigation

/** 스펙 §17-C. */
object Routes {
    const val HOME = "home"
    const val RECORDER = "recorder"
    const val DETAIL = "detail/{memoId}"
    fun detail(memoId: Long) = "detail/$memoId"
}
