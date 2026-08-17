package com.voicenote.domain.reminder

import android.Manifest
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.ActivityCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.net.toUri
import com.voicenote.MainActivity
import com.voicenote.VoiceNoteApp

/**
 * 알림 발생 시점 (스펙 §7).
 *  - "reminders" 채널로 알림 표시
 *  - 탭 → MainActivity 딥링크(voicenote://memo/{memoId})
 *  - API 33+에서는 POST_NOTIFICATIONS 권한 체크 (없으면 조용히 종료)
 *
 * 현재는 기본 액션(탭=상세 이동)만 — 완료/미루기 액션 버튼은 M3 후반에 추가.
 */
class ReminderReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val reminderId = intent.getIntExtra(AlarmReminderScheduler.EXTRA_REMINDER_ID, -1)
        val memoId = intent.getLongExtra(AlarmReminderScheduler.EXTRA_MEMO_ID, -1L)
        val title = intent.getStringExtra(AlarmReminderScheduler.EXTRA_TITLE) ?: "할 일"
        if (reminderId < 0 || memoId < 0) return

        // POST_NOTIFICATIONS는 API 33+ 권한
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ActivityCompat.checkSelfPermission(
                context, Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) return
        }

        val openIntent = Intent(context, MainActivity::class.java).apply {
            action = Intent.ACTION_VIEW
            data = "voicenote://memo/$memoId".toUri()
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val contentPI = PendingIntent.getActivity(
            context, reminderId, openIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

        // 액션: 완료 / 30분 미루기
        val completePI = buildActionPi(
            context, reminderId, memoId,
            action = ReminderActionReceiver.ACTION_COMPLETE,
            requestCodeOffset = OFFSET_COMPLETE,
        )
        val snoozePI = buildActionPi(
            context, reminderId, memoId,
            action = ReminderActionReceiver.ACTION_SNOOZE,
            requestCodeOffset = OFFSET_SNOOZE,
        )

        val notif = NotificationCompat.Builder(context, VoiceNoteApp.CHANNEL_REMINDERS)
            .setSmallIcon(android.R.drawable.ic_popup_reminder)
            .setContentTitle(title.ifBlank { "할 일" })
            .setContentText("탭하여 메모 열기")
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setAutoCancel(true)
            .setContentIntent(contentPI)
            .addAction(android.R.drawable.checkbox_on_background, "완료", completePI)
            .addAction(android.R.drawable.ic_menu_recent_history, "30분 후", snoozePI)
            .build()

        NotificationManagerCompat.from(context).notify(reminderId, notif)
    }

    private fun buildActionPi(
        context: Context,
        reminderId: Int,
        memoId: Long,
        action: String,
        requestCodeOffset: Int,
    ): PendingIntent {
        val intent = Intent(action).apply {
            // 같은 컴포넌트라도 data가 다르면 filterEquals 시 별도로 인식.
            data = "voicenote://reminder/$reminderId/$requestCodeOffset".toUri()
            `package` = context.packageName
            putExtra(AlarmReminderScheduler.EXTRA_REMINDER_ID, reminderId)
            putExtra(AlarmReminderScheduler.EXTRA_MEMO_ID, memoId)
            setClass(context, ReminderActionReceiver::class.java)
        }
        return PendingIntent.getBroadcast(
            context,
            // requestCode 충돌 회피: reminderId 베이스 + offset (complete=1, snooze=2)
            reminderId * 10 + requestCodeOffset,
            intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
    }

    companion object {
        private const val OFFSET_COMPLETE = 1
        private const val OFFSET_SNOOZE = 2
    }
}
