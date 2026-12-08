# Keep WorkManager workers referenced by class name in WorkSpec database
-keep class com.xguard.app.worker.maintenance.RetentionCleanupWorker { *; }
-keep class com.xguard.app.worker.telegram.TelegramAlertWorker { *; }

# Keep DeviceAdminReceiver, StopAlarmReceiver, and Room database/entity classes
-keep class com.xguard.app.service.admin.XGuardDeviceAdminReceiver { *; }
-keep class com.xguard.app.service.alarm.StopAlarmReceiver { *; }
-keep class com.xguard.app.data.local.database.** { *; }
-keep class com.xguard.app.data.local.entity.** { *; }

# Keep AndroidX CameraX Camera2 config provider if referenced reflectively
-keep class androidx.camera.camera2.Camera2Config$DefaultProvider { *; }
