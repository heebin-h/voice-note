package com.voicenote.ui.theme

import androidx.compose.ui.graphics.Color

/**
 * VoiceNote 브랜드 팔레트.
 *
 *  - [BrandTan]      #A47663 — 따뜻한 브라운/탄. 주요 액션/녹음 인디케이터.
 *  - [BrandBlush]    #EBD0CA — 연한 베이지/블러시. 컨테이너·칩·서브 강조.
 *  - [BrandPaper]    #F2F2F2 — 라이트 그레이. 배경.
 *
 * 다크모드용 톤도 별도 정의 — 단순 톤 반전이 아닌 차분한 흑갈/오프화이트 조합.
 */
val BrandTan = Color(0xFFA47663)
val BrandBlush = Color(0xFFEBD0CA)
val BrandPaper = Color(0xFFF2F2F2)

// 파생 — 텍스트/컨테이너 대비 확보용
val BrandTanDark = Color(0xFF7A4F3D)      // 진한 브라운 (라이트 onSurfaceVariant)
val BrandTanDeep = Color(0xFF3D2418)      // 거의 흑갈 (라이트 onPrimaryContainer)
val BrandBlushLight = Color(0xFFF7E6E1)   // 더 옅은 블러시 (surface 변형)
val BrandInk = Color(0xFF1C1B1A)          // 본문 텍스트
val BrandSurfaceWhite = Color(0xFFFFFFFF) // 카드 등 표면

// 다크모드 토큰 — 흑갈 + 따뜻한 오프화이트 (눈에 편함)
val DarkBackground = Color(0xFF14110F)    // near-black with warm tint
val DarkSurface = Color(0xFF1F1B17)        // 카드 톤
val DarkSurfaceVariant = Color(0xFF2C2520) // 카드 안 보조면
val DarkOnSurface = Color(0xFFEDE6E1)      // warm offwhite 본문
val DarkOnSurfaceVariant = Color(0xFFB8AEA6)
val DarkOutline = Color(0xFF55483F)
