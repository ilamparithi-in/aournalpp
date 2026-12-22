# ADR 0020: Notification Architecture and Foreground Service Lifecycle

## Status
Accepted

## Context
1. **Fragmented Notifications & Poor Multi-Service Visibility**: Earlier builds posted ad-hoc notifications from `BackupWorker` and `CanvasSessionService` without consistent channel groups, legacy channel cleanup, monochrome status icons, or per-service grouping. Concurrent sync jobs overwrote each other's progress/error state, and completed or retried alerts could linger stale.
2. **Android 14+ / 15+ Foreground Service (`dataSync`) Quotas**: On modern Android (especially API 35+), `FOREGROUND_SERVICE_TYPE_DATA_SYNC` services are subject to rolling 24-hour background runtime quotas and system `Service.onTimeout(startId, fgsType)` termination. If a persistent X11 canvas session stays in the background indefinitely, the OS can forcibly terminate the `:canvas` process without saving open notes.
3. **Notification Reliability & User Control**: Users need actionable notifications (retry sync, dismiss error, review conflicts, review mass deletions, cancel sync) that work reliably across process death and keep UI state synchronized with the notification shade.

---

## Decision

### 1. Centralized Notification Subsystem (`app/.../notifications/`)
- **`NotificationChannels`**: Defines structured channel groups (`GROUP_CLOUD_SYNC`, `GROUP_CANVAS_SESSION`) and dedicated channels:
  - `channel_sync_progress`, `channel_sync_completed`, `channel_sync_errors`, `channel_sync_action_required`
  - `channel_canvas_active`, `channel_canvas_alerts`
  - Performs legacy channel cleanup on startup and uses monochrome vector status icons (`ic_stat_sync`, `ic_stat_done`, `ic_stat_alert`, `ic_stat_canvas`).
- **`NotificationIds`**: Reserves non-overlapping ID ranges and group keys (`GROUP_SYNC_PROGRESS`, `GROUP_SYNC_ERRORS`, `GROUP_SYNC_ACTIONS`) with a 30-minute completion timeout (`COMPLETION_TIMEOUT_MS`).
- **`NotificationPolicy`**: Pure, unit-testable policy module governing notification emission, grouping, throttling, and dismissal rules (`NotificationPolicyTest`).
- **`SyncAlertStore`**: Persists active sync alerts and error generations in `aournal_sync_alerts_store` so swipe-dismiss, retry, and clear actions stay consistent across restarts.
- **`NotificationCoordinator` & `AppNotificationManager`**: Reactively observe transfer/alert state (throttling progress updates to `>= 450ms`), post per-service progress and error notifications (with Android `ProgressStyle` Live Updates support via `POST_PROMOTED_NOTIFICATIONS`), and auto-dismiss stale alerts on retry/clear/success.
- **`NotificationActionReceiver`**: Non-exported broadcast receiver handling `ACTION_NOTIF_RETRY_SYNC` and `ACTION_NOTIF_DISMISS_ERROR` with generation guards to prevent stale-button races.

### 2. Deep Links & Queue Controls
- Action-required notifications deep-link directly to the relevant screen (transfer queue, conflict resolution, or mass-deletion review).
- `FileTransferQueueManager` provides **Clear Failed** and **Clear All** actions while preserving in-flight transfers (`FileTransferQueueClearTest`).

### 3. `CanvasSessionService` Hardening & API 35+ Quota Protection
- Runs in `:canvas` with `android:foregroundServiceType="dataSync"` and returns `START_NOT_STICKY` so the OS does not silently restart a dead X11 engine.
- Calls `stopSelf()` cleanly if `startForeground()` fails (`27563de`).
- **Rolling 24h Background Quota Tracking**: Tracks cumulative *background* duration (via `canvas_quota_prefs` with `QUOTA_WINDOW_MS = 24h` and 60s poll interval) only when the canvas is not in the foreground.
- **Graceful Auto-Save & Close**: When approaching the quota limit, triggers `QuotaAction.AUTO_SAVE_AND_CLOSE` to save active documents and shut down cleanly before the OS kills the process.
- **`onTimeout(startId, fgsType)` Handling**: Cancels the quota monitor job, posts a user-visible timeout alert notification on `CHANNEL_CANVAS_ALERTS`, and terminates cleanly.

### 4. Sync Scheduling Alignment
- Aligns periodic sync with WorkManager's minimum interval constraint: removed the invalid 5-minute option (auto-migrating legacy values to 15m) and supports `0, 15, 30, 60, 1440` minutes (see [CLOUD_SYNC_SPECIFICATION.md § 10](../CLOUD_SYNC_SPECIFICATION.md#10-automation-scheduling--workmanager-execution)).

---

## Consequences
- Concurrent cloud syncs report accurate per-service progress and errors without clobbering each other.
- Active X11 sessions survive normal multitasking while protecting against silent API 35+ `dataSync` quota kills.
- Notification logic is isolated in pure policy helpers covered by host JVM unit tests (`NotificationPolicyTest`, `CanvasSessionServiceTest`, `FileTransferQueueClearTest`, `BackupWorkerPolicyTest`).
