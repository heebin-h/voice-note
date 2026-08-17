# VoiceNote — 핵심 시나리오 흐름

> 코드를 처음 보는 사람이 "이 기능이 어떻게 동작하는가"를 파일·클래스·메서드 단위로 추적할 수 있도록 작성했다.
> 아키텍처 설계 이유는 `VoiceNote_Architecture.md`, 파일 역할은 `VoiceNote_Codebase_Map.md` 참조.

---

## 시나리오 1: 음성 녹음 → 저장

가장 핵심적인 흐름. 마이크 탭부터 메모가 DB에 저장되고 홈에 보일 때까지.

```
[RecorderScreen]
  onTap → vm.start()

[RecorderViewModel.start()]
  1. _state.update { Idle 상태로 초기화 }
  2. startRecordingService()   ← ContextCompat.startForegroundService(ACTION_START)
  3. stt.start(locale="ko-KR", preferOffline=true)

[RecordingForegroundService.onStartCommand(ACTION_START)]
  → startForeground(NOTIF_ID, "녹음 중" 알림)   ← 포그라운드 유지

[AndroidSpeechRecognizerEngine.start()]
  → SpeechRecognizer.startListening()
  → onRmsChanged → SttState.Listening + rms 갱신
  → onPartialResults → SttState.Partial(text)
  → onResults(final) → 누적 → keepListening=true → 자동 재시작
  → [침묵 5초 감지] → stop() 호출

[SpeechRecognizer 자동 재시작 루프]
  onResults → lastResult 누적 → SpeechRecognizer.startListening() 재호출
  (사용자가 stop()을 호출할 때까지 반복)

[사용자: 완료 버튼 탭]
  RecorderScreen → vm.stop() → stt.stop()

[AndroidSpeechRecognizerEngine.stop()]
  → keepListening = false
  → paused 상태이면 → finishDone(null)   ← 직접 Done 발행
  → 아니면 → recognizer.stopListening()
  → onResults → finishDone(text + confidence)

[finishDone(text)]
  → 누적 텍스트 합산 → SttState.Done(text, confidence)

[RecorderViewModel (stt.state.collect)]
  SttState.Done → onTranscribed(text, confidence)
  → lastConfidence = confidence
  → _state.update { previewing = true, editableText = text }

[RecorderScreen: previewing=true → PreviewBody 렌더]
  사용자가 텍스트 편집 후 "저장" 탭

[RecorderViewModel.save()]
  1. isSaving = true
  2. runCatching { repo.addFromStt(editableText, lastConfidence) }
  3. 성공:
     - stopRecordingService()   ← ctx.stopService()
     - _state.update { isSaving=false, saved=true }
  4. 실패:
     - _state.update { isSaving=false }
     - _events.tryEmit(SaveFailed)

[RecorderScreen: state.saved=true → nav.popBackStack()]

[MemoRepositoryImpl.addFromStt(text, confidence)] (Dispatchers.Default)
  1. settings.snapshot()   ← DataStore 1회 읽기
  2. memoFormatter.format(text)   ← 구두점/줄바꿈 삽입
  3. textProcessor.process(formatted)   ← 요약/TODO/카테고리/키워드
  4. MemoDao.insert(entity)   ← Room suspend insert
  5. if (autoScheduleReminders) todos에 dueAt 있으면 reminder.schedule()
  6. reminderId 저장 위해 dao.update()
  7. return id

[HomeScreen]
  dao.observeAll() Flow가 갱신됨 → HomeViewModel.state 재계산 → 리컴포지션
```

---

## 시나리오 2: 리마인더 알림 발화 → TODO 완료

```
[AlarmManager] → 설정된 dueAt 도달

[ReminderReceiver.onReceive()]
  extras: reminderId, memoId, title
  1. POST_NOTIFICATIONS 권한 확인 (API 33+)
  2. NotificationCompat.Builder
     - 탭: voicenote://memo/{memoId} PendingIntent
     - 액션 "완료": ReminderActionReceiver(ACTION_COMPLETE)
     - 액션 "30분 후": ReminderActionReceiver(ACTION_SNOOZE)
  3. NotificationManagerCompat.notify(reminderId, notif)

[사용자: "완료" 버튼 탭]
[ReminderActionReceiver.onReceive(ACTION_COMPLETE)]
  1. NotificationManagerCompat.cancel(reminderId)   ← 즉시 dismiss
  2. goAsync() + CoroutineScope(SupervisorJob + IO)
  3. repo.completeTodoByReminderId(memoId, reminderId)
     → dao.getById → indexOfFirst { reminderId } → reminder.cancel(reminderId) → done=true, reminderId=null → dao.update

[사용자: "30분 후" 버튼 탭]
[ReminderActionReceiver.onReceive(ACTION_SNOOZE)]
  1. dismiss
  2. goAsync()
  3. repo.snoozeTodoByReminderId(memoId, reminderId, 30분)
     → reminder.cancel(reminderId)
     → newDue = now + 30분
     → reminder.schedule(todo.copy(dueAt=newDue), memoId) → newReminderId
     → todo.copy(dueAt=newDue, reminderId=newReminderId) → dao.update

[AlarmReminderScheduler.schedule()]
  → settings.snapshot() (runBlocking, Dispatchers.Default에서 호출)
  → canScheduleExactAlarms() 확인
  → setWindow() or setExactAndAllowWhileIdle()
  → return reminderId
```

---

## 시나리오 3: 홈 위젯 탭 → 녹음 화면

```
[홈 화면 위젯] 탭

[RecordWidget.WidgetContent]
  actionStartActivity(Intent(ACTION_VIEW, "voicenote://recorder").apply {
    setPackage(context.packageName)
    flags = NEW_TASK | SINGLE_TOP
  })

[MainActivity.onNewIntent(intent)]
  isRecorderDeeplink(intent) → true
  → openRecorderFlow.value = true

[Compose: openRecorder by openRecorderFlow.collectAsStateWithLifecycle()]
  → VoiceNoteNavHost(openRecorder = true)

[VoiceNoteNavHost.LaunchedEffect(openRecorder=true)]
  → nav.navigate(Routes.RECORDER)
  → onRecorderOpened()   ← openRecorderFlow.value = false

[RecorderScreen 표시]
  (권한 있으면 자동 vm.start() 없음 — 사용자가 마이크 탭해야 시작)
```

---

## 시나리오 4: 알림 탭 → 메모 상세 딥링크

```
[사용자: 리마인더 알림 탭]

[ReminderReceiver.buildNotification()]
  contentIntent: voicenote://memo/{memoId} → MainActivity

[MainActivity.onNewIntent(intent) 또는 onCreate()]
  extractMemoId(intent) → memoId: Long
  → deeplinkFlow.value = memoId

[Compose: memoId by deeplinkFlow.collectAsStateWithLifecycle()]
  → VoiceNoteNavHost(deeplinkMemoId = memoId)

[VoiceNoteNavHost.LaunchedEffect(deeplinkMemoId)]
  → nav.navigate(Routes.detail(memoId))
  → onDeeplinkConsumed()   ← deeplinkFlow.value = null

[DetailScreen]
  DetailViewModel.memoId = savedStateHandle["memoId"]
  → repo.observeById(memoId).stateIn() → state.memo 갱신
```

---

## 시나리오 5: 부팅 후 알람 재예약

AlarmManager 예약은 기기 재부팅 시 모두 초기화된다.

```
[기기 재부팅 완료]

[BootReceiver.onReceive(ACTION_BOOT_COMPLETED)]
  1. goAsync()
  2. CoroutineScope(SupervisorJob + IO).launch
  3. repo.observeAll().first()   ← DB에서 전체 메모 1회 조회
  4. memos.forEach { memo →
       memo.todos.forEach { todo →
         if (todo.dueAt != null && todo.dueAt > now)
           scheduler.schedule(todo, memo.id)   ← 미래 dueAt만 재예약
       }
     }
  5. pending.finish()
```

**주의**: `BootReceiver`는 `@AndroidEntryPoint`라 Hilt 주입을 받는다. `directBootAware` 미설정이므로 사용자 언락 전에는 수신되지 않는다 — 이 동작이 의도적이다(잠금 화면 전 DB 접근 복잡도 회피).

---

## 시나리오 6: 홈에서 메모 삭제 → Undo

```
[HomeScreen]
  SwipeToDismissBox 오른쪽으로 스와이프
  → confirmValueChange { EndToStart → onDelete(memo) }

[HomeViewModel.delete(memo)]
  runCatching { repo.deleteMemoById(memo.id) }
  성공 → _events.tryEmit(HomeEvent.Deleted(memo))
  실패 → _events.tryEmit(HomeEvent.DeleteFailed(message))

[repo.deleteMemoById(id)]
  dao.getById(id) → todos의 모든 reminderId cancel → dao.deleteById(id)

[HomeScreen.LaunchedEffect(Unit) { events.collect }]
  HomeEvent.Deleted →
    snackbarHostState.showSnackbar("메모를 삭제했어요", actionLabel="되돌리기", Long)
    result == ActionPerformed → vm.undoDelete(ev.memo)

  HomeEvent.DeleteFailed →
    snackbarHostState.showSnackbar("삭제에 실패했어요", Short)

[HomeViewModel.undoDelete(memo)]
  repo.restoreMemo(memo)

[repo.restoreMemo(memo)]
  1. memo.copy(id=0).toEntity()   ← autoGenerate가 새 id 발급
  2. dao.insert(entity) → newId
  3. if (autoScheduleReminders) 미래 dueAt 있는 todos 재예약
  4. return newId
```

---

## 시나리오 7: 상세 화면에서 TODO 마감 편집

```
[DetailScreen]
  TodoRow의 DateRange 아이콘 탭 → editingDueAtIdx = idx

[TodoDueDialog 표시]
  Step.Date → DatePickerDialog
    "다음" 탭 → pickedDateMs = state.selectedDateMillis → Step.Time

  Step.Time → AlertDialog with TimePicker
    "확인" 탭 → combineDateAndTime(pickedDateMs, hour, minute)
    → onConfirm(epochMs) 호출

[DetailScreen.onConfirm(ms)]
  vm.updateTodoDueAt(idx, ms)
  editingDueAtIdx = null

[DetailViewModel.updateTodoDueAt(index, dueAt)]
  runCatching { repo.updateTodoDueAt(memoId, index, dueAt) }
  실패 → DetailEvent.SaveFailed

[MemoRepositoryImpl.updateTodoDueAt(memoId, todoIndex, dueAt)]
  1. dao.getById(memoId)
  2. cur.reminderId?.let(reminder::cancel)   ← 이전 알람 취소
  3. if (dueAt != null && dueAt > now && autoScheduleReminders)
       newReminderId = reminder.schedule(cur.copy(dueAt=dueAt), memoId)
     else newReminderId = null
  4. cur.copy(dueAt=dueAt, reminderId=newReminderId)
  5. dao.update(entity.copy(todos=..., updatedAt=now))
```

---

## 시나리오 8: 설정 변경 → 즉시 반영

```
[SettingsScreen]
  Switch 토글 → vm.toggleAutoReminders()

[SettingsViewModel.toggleAutoReminders()]
  settings.update { it.copy(autoScheduleReminders = !it.autoScheduleReminders) }

[DataStoreSettingsRepository.update(transform)]
  context.dataStore.edit { prefs →
    val s = transform(prefs.toSettings())
    prefs[Keys.autoRemind] = s.autoScheduleReminders
    ...
  }

[DataStore Flow 갱신]
  → SettingsViewModel.state (settings.settings.stateIn) 자동 갱신
  → SettingsScreen 리컴포지션

[다음 addFromStt / schedule 호출 시]
  settings.snapshot() → 새 값 반영
```

---

## 공통 패턴 정리

### reminderId 생명주기

```
schedule() → returns reminderId
  ↓ Repository가 TodoItem.reminderId에 저장 (dao.update)
  ↓
  ├─ toggleTodoDone(done=true): reminderId cancel → reminderId=null
  ├─ updateTodoDueAt: 이전 cancel → 새 schedule → 새 reminderId 저장
  ├─ snoozeTodoByReminderId: cancel → schedule(newDue) → 새 reminderId
  ├─ completeTodoByReminderId: cancel → done=true, reminderId=null
  ├─ deleteMemoById: 모든 reminderId cancel → delete
  └─ restoreMemo: 미래 dueAt에 한해 재schedule → 새 reminderId 저장
```

**불변 규칙**: `done=true`로 변경할 때는 항상 `reminderId cancel + null`. 하지 않으면 알람이 발화되어도 아무 TODO와 매칭되지 않는 고아 알람이 된다.

### Dispatchers 분배

| 작업 | Dispatcher |
|---|---|
| DB 쿼리 (Room) | `Dispatchers.IO` (Room이 자동 전환) |
| 텍스트 후처리 (CPU) | `Dispatchers.Default` (MemoRepositoryImpl `withContext`) |
| SpeechRecognizer 조작 | Main thread 필수 (엔진 내부 Handler로 보장) |
| DataStore read/write | `Dispatchers.IO` (DataStore 내부) |
| BroadcastReceiver goAsync | `Dispatchers.IO` (BootReceiver, ReminderActionReceiver) |
