package com.voicenote.ui.home

import com.voicenote.data.model.Memo

/** 스펙 §17-D. */
data class HomeUiState(
    val memos: List<Memo> = emptyList(),
    val filterCategory: String? = null,
    val query: String = "",
    val sortDesc: Boolean = true,
    val availableCategories: List<String> = emptyList(),
    val isLoading: Boolean = true,
)

/** 1회성 사이드 이펙트(스낵바 등) 전달용. StateFlow가 아닌 SharedFlow로 흘림. */
sealed interface HomeEvent {
    /** 메모가 삭제됨 — UI에서 Undo 스낵바 노출. payload는 Undo 시 복원할 메모. */
    data class Deleted(val memo: Memo) : HomeEvent
    /** 삭제 실패 — 스낵바로 알림. */
    data class DeleteFailed(val message: String?) : HomeEvent
}
