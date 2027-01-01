package com.lectures.core.notification

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.lectures.MainActivity
import com.lectures.R
import com.lectures.core.alarm.TaskActionReceiver

object NotificationHelper {

    const val CHANNEL_ACADEMIC_TASKS = "academic_task_reminders"
    const val CHANNEL_ACADEMIC_TASKS_NO_VIBRATE = "academic_task_reminders_no_vibrate"
    const val CHANNEL_CLASSES = "class_reminders"
    const val CHANNEL_CLASSES_NO_VIBRATE = "class_reminders_no_vibrate"
    const val CHANNEL_CLASS_ALARMS = "class_alarms"
    const val CHANNEL_CLASS_ALARMS_NO_VIBRATE = "class_alarms_no_vibrate"
    const val CHANNEL_DAILY_DIGEST = "daily_class_digest"
    const val CHANNEL_TIMETABLE_UPDATES = "timetable_updates"

    const val EXTRA_NAV_TAB = "EXTRA_NAV_TAB"
    const val EXTRA_TASK_ID = "EXTRA_TASK_ID"
    const val EXTRA_DAY_OF_WEEK = "EXTRA_DAY_OF_WEEK"
    const val EXTRA_LECTURE_KEY = "EXTRA_LECTURE_KEY"
    const val EXTRA_CUSTOM_EVENT_ID = "EXTRA_CUSTOM_EVENT_ID"

    private const val TAG = "NotificationHelper"

    internal fun resolveAlertChannelId(context: Context, baseChannelId: String): String {
        val vibrateEnabled = (context.applicationContext as? com.lectures.TimetableApplication)
            ?.etagStore?.isAlarmVibrationEnabled()
            ?: com.lectures.features.timetable.data.ETagStore(context).isAlarmVibrationEnabled()
        if (vibrateEnabled) return baseChannelId

        val noVibrateId = when (baseChannelId) {
            CHANNEL_ACADEMIC_TASKS -> CHANNEL_ACADEMIC_TASKS_NO_VIBRATE
            CHANNEL_CLASSES -> CHANNEL_CLASSES_NO_VIBRATE
            CHANNEL_CLASS_ALARMS -> CHANNEL_CLASS_ALARMS_NO_VIBRATE
            else -> return baseChannelId
        }
        ensureNoVibrateChannel(context, baseChannelId, noVibrateId)
        return noVibrateId
    }

    private fun ensureNoVibrateChannel(context: Context, baseChannelId: String, noVibrateId: String) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        if (nm.getNotificationChannel(noVibrateId) != null) return

        val channel = when (baseChannelId) {
            CHANNEL_ACADEMIC_TASKS -> NotificationChannel(
                noVibrateId,
                "Academic Task Reminders (Silent Vibration)",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Upcoming coursework deadlines without device vibration."
                enableLights(true)
                lightColor = Color.parseColor("#2563EB")
                enableVibration(false)
                vibrationPattern = null
                setShowBadge(true)
                lockscreenVisibility = NotificationCompat.VISIBILITY_PUBLIC
            }
            CHANNEL_CLASSES -> NotificationChannel(
                noVibrateId,
                "Upcoming Class Reminders (Silent Vibration)",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Class reminders without device vibration."
                enableLights(true)
                lightColor = Color.parseColor("#10B981")
                enableVibration(false)
                vibrationPattern = null
                setShowBadge(true)
                lockscreenVisibility = NotificationCompat.VISIBILITY_PUBLIC
            }
            CHANNEL_CLASS_ALARMS -> NotificationChannel(
                noVibrateId,
                "Class Alerts & Alarms (Silent Vibration)",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Urgent class alerts without device vibration."
                enableLights(true)
                lightColor = Color.parseColor("#EF4444")
                enableVibration(false)
                vibrationPattern = null
                val alarmAttrs = android.media.AudioAttributes.Builder()
                    .setUsage(android.media.AudioAttributes.USAGE_ALARM)
                    .setContentType(android.media.AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
                val alarmSound = android.media.RingtoneManager.getDefaultUri(android.media.RingtoneManager.TYPE_ALARM)
                    ?: android.media.RingtoneManager.getDefaultUri(android.media.RingtoneManager.TYPE_NOTIFICATION)
                setSound(alarmSound, alarmAttrs)
                setShowBadge(true)
                lockscreenVisibility = NotificationCompat.VISIBILITY_PUBLIC
            }
            else -> return
        }
        nm.createNotificationChannel(channel)
    }

    private fun postNotificationIfPermitted(
        context: Context,
        notificationId: Int,
        notification: Notification
    ): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            Log.w(TAG, "Skipping system notification $notificationId: POST_NOTIFICATIONS permission not granted")
            return false
        }
        val manager = NotificationManagerCompat.from(context)
        if (!manager.areNotificationsEnabled()) {
            Log.w(TAG, "Skipping system notification $notificationId: notifications disabled in Android settings")
            return false
        }
        return try {
            manager.notify(notificationId, notification)
            true
        } catch (se: SecurityException) {
            Log.w(TAG, "SecurityException posting notification $notificationId: ${se.message}")
            false
        }
    }

    fun taskNotificationId(taskId: Long): Int {
        val positive = kotlin.math.abs(if (taskId == Long.MIN_VALUE) 1L else taskId)
        return 200_000_000 + (positive % 200_000_000L).toInt()
    }

    private fun stablePositiveId(key: String): Int {
        val h = key.hashCode()
        val positive = if (h == Int.MIN_VALUE) 1 else kotlin.math.abs(h)
        return 1_000_000 + (positive % 199_000_000)
    }

    private fun ensureNotificationChannels(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
            if (nm.getNotificationChannel(CHANNEL_CLASS_ALARMS) != null &&
                nm.getNotificationChannel(CHANNEL_TIMETABLE_UPDATES) != null
            ) {
                return
            }
        }
        createNotificationChannels(context)
    }

    /**
     * Creates and registers Notification Channels with Android OS (API 26+).
     * Sounds and vibration per channel are managed natively by Android system channel settings.
     */
    fun createNotificationChannels(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
                ?: return

            // Channel 1: Academic Tasks & Coursework Deadlines
            val taskChannel = NotificationChannel(
                CHANNEL_ACADEMIC_TASKS,
                "Academic Task & Deadline Reminders",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Notifies you of upcoming assignments, coursework deadlines, tests, and academic tasks."
                enableLights(true)
                lightColor = Color.parseColor("#2563EB")
                enableVibration(true)
                vibrationPattern = longArrayOf(0, 350, 200, 350)
                setShowBadge(true)
                lockscreenVisibility = NotificationCompat.VISIBILITY_PUBLIC
            }

            // Channel 2: Class & Lecture Reminders
            val classChannel = NotificationChannel(
                CHANNEL_CLASSES,
                "Upcoming Class Reminders",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Reminders before scheduled lectures, practical labs, and tutorials."
                enableLights(true)
                lightColor = Color.parseColor("#10B981")
                enableVibration(true)
                vibrationPattern = longArrayOf(0, 250, 150, 250)
                setShowBadge(true)
                lockscreenVisibility = NotificationCompat.VISIBILITY_PUBLIC
            }

            // Channel 3: Class Alarms (Urgent Alarm Stream)
            val alarmChannel = NotificationChannel(
                CHANNEL_CLASS_ALARMS,
                "Class Alerts & Alarms",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Immediate alerts and sound alarms for upcoming lectures."
                enableLights(true)
                lightColor = Color.parseColor("#EF4444")
                enableVibration(true)
                vibrationPattern = longArrayOf(0, 500, 200, 500, 200, 500)
                val alarmAttrs = android.media.AudioAttributes.Builder()
                    .setUsage(android.media.AudioAttributes.USAGE_ALARM)
                    .setContentType(android.media.AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
                val alarmSound = android.media.RingtoneManager.getDefaultUri(android.media.RingtoneManager.TYPE_ALARM)
                    ?: android.media.RingtoneManager.getDefaultUri(android.media.RingtoneManager.TYPE_NOTIFICATION)
                setSound(alarmSound, alarmAttrs)
                setShowBadge(true)
                lockscreenVisibility = NotificationCompat.VISIBILITY_PUBLIC
            }

            // Channel 4: Daily Class Schedule Digest
            val digestChannel = NotificationChannel(
                CHANNEL_DAILY_DIGEST,
                "Daily Schedule Digest",
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = "Morning overview of your scheduled classes and venues for the day."
                enableLights(true)
                lightColor = Color.parseColor("#3B82F6")
                setShowBadge(true)
                lockscreenVisibility = NotificationCompat.VISIBILITY_PUBLIC
            }

            // Channel 5: Timetable Updates & Publishing Announcements
            val updatesChannel = NotificationChannel(
                CHANNEL_TIMETABLE_UPDATES,
                "Timetable Updates",
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = "Notifications when a new timetable version or schedule revision is published."
                enableLights(true)
                lightColor = Color.parseColor("#4F46E5")
                setShowBadge(true)
                lockscreenVisibility = NotificationCompat.VISIBILITY_PUBLIC
            }

            notificationManager.createNotificationChannels(listOf(taskChannel, classChannel, alarmChannel, digestChannel, updatesChannel))
            Log.d(TAG, "Notification channels registered successfully")
        }
    }

    /**
     * Builds and displays a rich notification for an upcoming academic task reminder.
     */
    fun showTaskReminderNotification(
        context: Context,
        taskId: Long,
        title: String,
        courseCode: String,
        dueDate: String,
        priority: String
    ): Boolean {
        ensureNotificationChannels(context)

        val notificationId = taskNotificationId(taskId)

        // 1. Content Intent: Launch app into Tasks tab
        val openAppIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_CLEAR_TOP or
                Intent.FLAG_ACTIVITY_SINGLE_TOP
            data = Uri.parse("lectures://nav/task/$taskId")
            putExtra(EXTRA_NAV_TAB, 3) // Tasks tab
            putExtra(EXTRA_TASK_ID, taskId)
        }
        val contentPendingIntent = PendingIntent.getActivity(
            context,
            notificationId,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        // 2. Action Intent: Mark as Done directly from notification shade
        val markDoneIntent = Intent(context, TaskActionReceiver::class.java).apply {
            action = TaskActionReceiver.ACTION_MARK_TASK_DONE
            data = Uri.parse("lectures://action/task_done/$taskId")
            putExtra(TaskActionReceiver.EXTRA_TASK_ID, taskId)
        }
        val markDonePendingIntent = PendingIntent.getBroadcast(
            context,
            stablePositiveId("task_done_$taskId"),
            markDoneIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val priorityText = priority.replaceFirstChar { it.uppercase(java.util.Locale.ROOT) }
        val notificationTitle = "Due Soon: $title"
        val notificationSnippet = "$courseCode • Due: $dueDate ($priorityText Priority)"
        val bigText = buildString {
            append("📌 Academic Task Reminder\n\n")
            append("Course: $courseCode\n")
            append("Task: $title\n")
            append("Due: $dueDate\n")
            append("Priority: $priorityText\n\n")
            append("Be sure to review and submit your coursework on time!")
        }

        // Dismiss action
        val dismissIntent = Intent(context, com.lectures.core.alarm.ClassAlarmReceiver::class.java).apply {
            action = com.lectures.core.alarm.ClassAlarmReceiver.ACTION_DISMISS_CLASS_ALARM
            data = Uri.parse("lectures://action/dismiss/task/$notificationId")
            putExtra(com.lectures.core.alarm.ClassAlarmReceiver.EXTRA_NOTIFICATION_ID, notificationId)
        }
        val dismissPendingIntent = PendingIntent.getBroadcast(
            context,
            stablePositiveId("task_dismiss_$taskId"),
            dismissIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val channelId = resolveAlertChannelId(context, CHANNEL_ACADEMIC_TASKS)
        val builder = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(R.drawable.ic_stat_notification)
            .setContentTitle(notificationTitle)
            .setContentText(notificationSnippet)
            .setStyle(NotificationCompat.BigTextStyle().bigText(bigText))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setAutoCancel(true)
            .setContentIntent(contentPendingIntent)
            .setColor(Color.parseColor("#2563EB"))
            .addAction(R.drawable.ic_stat_notification, "Mark Done", markDonePendingIntent)
            .addAction(R.drawable.ic_stat_notification, "Dismiss", dismissPendingIntent)
            .addAction(R.drawable.ic_stat_notification, "View Tasks", contentPendingIntent)

        return try {
            val posted = postNotificationIfPermitted(context, notificationId, builder.build())
            if (posted) {
                Log.d(TAG, "Notification posted for task $taskId: $title")
                InAppNotificationStore.getInstance(context).recordNotification(
                    type = NotificationItemType.TASK_REMINDER,
                    title = "Due Soon: $title",
                    message = "$courseCode • Due: $dueDate ($priorityText Priority)",
                    relatedKey = taskId.toString(),
                    navTab = 3,
                    emitForegroundBanner = false
                )
            }
            posted
        } catch (e: Exception) {
            Log.e(TAG, "Failed to post task reminder notification: ${e.message}")
            false
        }
    }

    /**
     * Builds and displays a notification for an upcoming lecture/class reminder.
     * Format requested:
     * Title: Upcoming class
     * Content: Object Oriented Programming - SWE2101
     *          starts in 30 minutes in SFL01 (Computer Lab).
     */
    fun showClassReminderNotification(
        context: Context,
        courseCode: String,
        courseTitle: String,
        room: String,
        startTime: String,
        minutesBefore: Int = 30,
        lecturer: String = "",
        naturalKey: String? = null,
        dayOfWeek: String? = null,
        isSnoozed: Boolean = false,
        isCustomEvent: Boolean = false,
        customEventId: Long = -1L
    ): Boolean {
        ensureNotificationChannels(context)

        val idSeed = "reminder_${naturalKey ?: "$courseCode|$room|$startTime|${dayOfWeek.orEmpty()}"}"
        val notificationId = stablePositiveId(idSeed)

        val openAppIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_CLEAR_TOP or
                Intent.FLAG_ACTIVITY_SINGLE_TOP
            data = Uri.parse("lectures://nav/class_reminder/$notificationId")
            putExtra(EXTRA_NAV_TAB, 0) // Timetable tab
            dayOfWeek?.takeIf { it.isNotBlank() }?.let { putExtra(EXTRA_DAY_OF_WEEK, it) }
            if (isCustomEvent && customEventId > 0L) {
                putExtra(EXTRA_CUSTOM_EVENT_ID, customEventId)
            } else {
                naturalKey?.takeIf { it.isNotBlank() }?.let { putExtra(EXTRA_LECTURE_KEY, it) }
            }
        }
        val contentPendingIntent = PendingIntent.getActivity(
            context,
            notificationId,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val dismissIntent = Intent(context, com.lectures.core.alarm.ClassAlarmReceiver::class.java).apply {
            action = com.lectures.core.alarm.ClassAlarmReceiver.ACTION_DISMISS_CLASS_ALARM
            data = Uri.parse("lectures://action/dismiss/class_reminder/$notificationId")
            putExtra(com.lectures.core.alarm.ClassAlarmReceiver.EXTRA_NOTIFICATION_ID, notificationId)
        }
        val dismissPendingIntent = PendingIntent.getBroadcast(
            context,
            stablePositiveId("dismiss_$idSeed"),
            dismissIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val title = when {
            isCustomEvent && isSnoozed -> "Snoozed activity reminder"
            isCustomEvent -> "Upcoming activity"
            isSnoozed -> "Snoozed class reminder"
            else -> "Upcoming class"
        }
        val headerSubject = if (courseTitle.isNotBlank() && courseTitle != courseCode) {
            "$courseTitle - $courseCode"
        } else {
            courseCode
        }

        val leadTimeText = if (minutesBefore > 0) "starts in $minutesBefore minutes" else "starts now"
        val locationText = if (room.isNotBlank()) " in $room" else ""
        val subtitle = "$leadTimeText$locationText."
        val lecturerDetails = if (lecturer.isNotBlank()) "\nLecturer: $lecturer" else ""
        val detailedText = "$headerSubject\n$subtitle$lecturerDetails"

        val channelId = resolveAlertChannelId(context, CHANNEL_CLASSES)
        val builder = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(R.drawable.ic_stat_notification)
            .setContentTitle(title)
            .setContentText(subtitle)
            .setStyle(
                NotificationCompat.BigTextStyle().bigText(detailedText)
            )
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_EVENT)
            .setAutoCancel(true)
            .setContentIntent(contentPendingIntent)
            .setColor(Color.parseColor("#10B981"))
            .addAction(R.drawable.ic_stat_notification, "Dismiss", dismissPendingIntent)
            .addAction(R.drawable.ic_stat_notification, if (isCustomEvent) "View Activity" else "View Class", contentPendingIntent)

        return try {
            val posted = postNotificationIfPermitted(context, notificationId, builder.build())
            if (posted) {
                InAppNotificationStore.getInstance(context).recordNotification(
                    type = NotificationItemType.CLASS_REMINDER,
                    title = "$title: $headerSubject",
                    message = subtitle,
                    relatedKey = courseCode,
                    navTab = 0,
                    emitForegroundBanner = false
                )
            }
            posted
        } catch (e: Exception) {
            Log.e(TAG, "Failed to post class reminder notification: ${e.message}")
            false
        }
    }

    /**
     * Builds and displays an alarm alert for a scheduled class alarm.
     */
    fun showClassAlarmNotification(
        context: Context,
        courseCode: String,
        courseTitle: String,
        room: String,
        startTime: String,
        minutesBefore: Int = 30,
        lecturer: String = "",
        naturalKey: String? = null,
        dayOfWeek: String? = null,
        isSnoozed: Boolean = false,
        isCustomEvent: Boolean = false,
        customEventId: Long = -1L
    ): Boolean {
        ensureNotificationChannels(context)

        val idSeed = "alarm_${naturalKey ?: "$courseCode|$room|$startTime|${dayOfWeek.orEmpty()}"}"
        val notificationId = stablePositiveId(idSeed)

        val openAppIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_CLEAR_TOP or
                Intent.FLAG_ACTIVITY_SINGLE_TOP
            data = Uri.parse("lectures://nav/class_alarm/$notificationId")
            putExtra(EXTRA_NAV_TAB, 0) // Timetable tab
            dayOfWeek?.takeIf { it.isNotBlank() }?.let { putExtra(EXTRA_DAY_OF_WEEK, it) }
            if (isCustomEvent && customEventId > 0L) {
                putExtra(EXTRA_CUSTOM_EVENT_ID, customEventId)
            } else {
                naturalKey?.takeIf { it.isNotBlank() }?.let { putExtra(EXTRA_LECTURE_KEY, it) }
            }
        }
        val contentPendingIntent = PendingIntent.getActivity(
            context,
            notificationId,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val dismissIntent = Intent(context, com.lectures.core.alarm.ClassAlarmReceiver::class.java).apply {
            action = com.lectures.core.alarm.ClassAlarmReceiver.ACTION_DISMISS_CLASS_ALARM
            data = Uri.parse("lectures://action/dismiss/class_alarm/$notificationId")
            putExtra(com.lectures.core.alarm.ClassAlarmReceiver.EXTRA_NOTIFICATION_ID, notificationId)
        }
        val dismissPendingIntent = PendingIntent.getBroadcast(
            context,
            stablePositiveId("dismiss_$idSeed"),
            dismissIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val snoozeIntent = Intent(context, com.lectures.core.alarm.ClassAlarmReceiver::class.java).apply {
            action = com.lectures.core.alarm.ClassAlarmReceiver.ACTION_SNOOZE_CLASS_ALARM
            data = Uri.parse("lectures://action/snooze/class_alarm/$notificationId")
            putExtra(com.lectures.core.alarm.ClassAlarmReceiver.EXTRA_NOTIFICATION_ID, notificationId)
            putExtra("COURSE_CODE", courseCode)
            putExtra("COURSE_TITLE", courseTitle)
            putExtra("ROOM", room)
            putExtra("START_TIME", startTime)
            putExtra("MINUTES_BEFORE", minutesBefore)
            putExtra("LECTURER", lecturer)
            putExtra("IS_CUSTOM_EVENT", isCustomEvent)
            putExtra("IS_ALARM", true)
            if (customEventId > 0L) putExtra("CUSTOM_EVENT_ID", customEventId)
            naturalKey?.let { putExtra("NATURAL_KEY", it) }
            dayOfWeek?.let { putExtra("DAY_OF_WEEK", it) }
        }
        val snoozePendingIntent = PendingIntent.getBroadcast(
            context,
            stablePositiveId("snooze_$idSeed"),
            snoozeIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val title = when {
            isCustomEvent && isSnoozed -> "Snoozed Activity Alert"
            isCustomEvent -> "Activity Alert"
            isSnoozed -> "Snoozed Class Alert"
            else -> "Class Alert"
        }
        val headerSubject = if (courseTitle.isNotBlank() && courseTitle != courseCode) {
            "$courseTitle - $courseCode"
        } else {
            courseCode
        }

        val startsAtText = "Starts at $startTime"
        val venueText = if (room.isNotBlank()) "In $room" else ""
        val lecturerText = if (lecturer.isNotBlank()) "\nLecturer: $lecturer" else ""
        val detailedText = "$headerSubject\n$startsAtText\n$venueText$lecturerText".trimEnd()

        val channelId = resolveAlertChannelId(context, CHANNEL_CLASS_ALARMS)
        val builder = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(R.drawable.ic_stat_notification)
            .setContentTitle(title)
            .setContentText("$headerSubject • $startsAtText")
            .setStyle(
                NotificationCompat.BigTextStyle().bigText(detailedText)
            )
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setAutoCancel(true)
            .setContentIntent(contentPendingIntent)
            .setColor(Color.parseColor("#EF4444"))
            .addAction(R.drawable.ic_stat_notification, "Dismiss", dismissPendingIntent)
            .addAction(R.drawable.ic_stat_notification, "Snooze 10m", snoozePendingIntent)

        return try {
            val posted = postNotificationIfPermitted(context, notificationId, builder.build())
            if (posted) {
                val inAppTitle = if (isSnoozed) "Snoozed Class Alert: $headerSubject" else "Class Alert: $headerSubject"
                InAppNotificationStore.getInstance(context).recordNotification(
                    type = NotificationItemType.CLASS_ALARM,
                    title = inAppTitle,
                    message = "$startsAtText $venueText".trim(),
                    relatedKey = courseCode,
                    navTab = 0,
                    emitForegroundBanner = false
                )
            }
            posted
        } catch (e: Exception) {
            Log.e(TAG, "Failed to post class alarm notification: ${e.message}")
            false
        }
    }

    /**
     * Builds and displays a daily morning digest summarizing the student's scheduled lectures,
     * personal activities, and deadlines due today.
     */
    fun showDailyDigestNotification(
        context: Context,
        dayOfWeek: String,
        classes: List<com.lectures.features.timetable.domain.TimetableEntry>,
        customEvents: List<com.lectures.features.timetable.domain.CustomEvent> = emptyList(),
        dueTodayTasks: List<com.lectures.features.timetable.domain.Assignment> = emptyList(),
        pausedPhase: com.lectures.features.calendar.AcademicPhase? = null
    ): Boolean {
        ensureNotificationChannels(context)

        val notificationId = 88002

        val openAppIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_CLEAR_TOP or
                Intent.FLAG_ACTIVITY_SINGLE_TOP
            data = Uri.parse("lectures://nav/daily_digest")
            putExtra(EXTRA_NAV_TAB, 0) // Timetable tab
            dayOfWeek.takeIf { it.isNotBlank() }?.let { putExtra(EXTRA_DAY_OF_WEEK, it) }
        }
        val contentPendingIntent = PendingIntent.getActivity(
            context,
            notificationId,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val title = if (pausedPhase != null) {
            "${pausedPhase.badgeLabel} • $dayOfWeek"
        } else {
            "Today's Schedule • $dayOfWeek"
        }
        val snippet: String
        val bigText: String

        if (classes.isEmpty() && customEvents.isEmpty() && dueTodayTasks.isEmpty()) {
            if (pausedPhase != null) {
                snippet = "Regular lectures are paused (${pausedPhase.displayName})."
                bigText = buildString {
                    append("Good morning!\n\n")
                    append("Regular lectures are paused (${pausedPhase.displayName}).\n\n")
                    append("No personal activities or assignment deadlines are due today ($dayOfWeek).")
                }
            } else {
                snippet = "No lectures scheduled for today. Great day for coursework!"
                bigText = buildString {
                    append("Good morning!\n\n")
                    append("You have no scheduled lectures, practical labs, or personal activities today ($dayOfWeek).\n\n")
                    append("Use this time to review lecture notes, work on assignments, or prepare ahead.")
                }
            }
        } else {
            val summaryParts = buildList {
                if (classes.isNotEmpty()) add("${classes.size} class${if (classes.size > 1) "es" else ""}")
                if (customEvents.isNotEmpty()) add("${customEvents.size} activit${if (customEvents.size > 1) "ies" else "y"}")
                if (dueTodayTasks.isNotEmpty()) add("${dueTodayTasks.size} due")
            }.joinToString(" • ")

            val firstClass = classes.firstOrNull()
            val firstEvent = customEvents.firstOrNull()
            val firstLead = when {
                firstClass != null -> {
                    val venue = if (!firstClass.room.isNullOrBlank()) " in ${firstClass.room}" else ""
                    "First: ${firstClass.courseCode} at ${firstClass.startTime}$venue"
                }
                firstEvent != null -> "First: ${firstEvent.title} at ${firstEvent.startTime}"
                else -> "Top deadline: ${dueTodayTasks.first().title}"
            }
            snippet = if (pausedPhase != null) {
                "Lectures paused · $summaryParts today. $firstLead"
            } else {
                "$summaryParts today. $firstLead"
            }

            bigText = buildString {
                if (pausedPhase != null) {
                    append("Good morning! Regular lectures are paused (${pausedPhase.displayName}).\n")
                    append("Overview for $dayOfWeek ($summaryParts):\n\n")
                } else {
                    append("Good morning! Overview for $dayOfWeek ($summaryParts):\n\n")
                }
                if (classes.isNotEmpty()) {
                    append("Lectures & Labs:\n")
                    classes.forEachIndexed { index, entry ->
                        val roomText = if (!entry.room.isNullOrBlank()) " @ ${entry.room}" else ""
                        val timeRange = if (entry.endTime.isNotBlank()) "${entry.startTime} – ${entry.endTime}" else entry.startTime
                        append("${index + 1}. ${entry.courseCode} ($timeRange)$roomText\n")
                        if (entry.courseTitle.isNotBlank() && entry.courseTitle != entry.courseCode) {
                            append("   ${entry.courseTitle}\n")
                        }
                    }
                }
                if (customEvents.isNotEmpty()) {
                    if (classes.isNotEmpty()) append("\n")
                    append("Personal Activities:\n")
                    customEvents.forEachIndexed { index, event ->
                        val venue = if (event.location.isNotBlank()) " @ ${event.location}" else ""
                        append("${index + 1}. ${event.title} (${event.startTime} – ${event.endTime})$venue\n")
                    }
                }
                if (dueTodayTasks.isNotEmpty()) {
                    if (classes.isNotEmpty() || customEvents.isNotEmpty()) append("\n")
                    append("Deadlines Due Today:\n")
                    dueTodayTasks.forEachIndexed { index, task ->
                        val coursePrefix = if (task.courseCode.isNotBlank()) "[${task.courseCode}] " else ""
                        append("${index + 1}. $coursePrefix${task.title}\n")
                    }
                }
                append("\nHave a productive academic day!")
            }
        }

        val builder = NotificationCompat.Builder(context, CHANNEL_DAILY_DIGEST)
            .setSmallIcon(R.drawable.ic_stat_notification)
            .setContentTitle(title)
            .setContentText(snippet)
            .setStyle(NotificationCompat.BigTextStyle().bigText(bigText))
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setCategory(NotificationCompat.CATEGORY_EVENT)
            .setAutoCancel(true)
            .setContentIntent(contentPendingIntent)
            .setColor(Color.parseColor("#3B82F6"))

        return try {
            val posted = postNotificationIfPermitted(context, notificationId, builder.build())
            if (posted) {
                Log.d(TAG, "Daily digest notification posted for $dayOfWeek with ${classes.size} classes, ${customEvents.size} events, ${dueTodayTasks.size} tasks")
                InAppNotificationStore.getInstance(context).recordNotification(
                    type = NotificationItemType.DAILY_DIGEST,
                    title = title,
                    message = snippet,
                    navTab = 0,
                    emitForegroundBanner = false
                )
            }
            posted
        } catch (e: Exception) {
            Log.e(TAG, "Failed to post daily digest notification: ${e.message}")
            false
        }
    }

    /**
     * Builds and displays a notification when a new version of the timetable is published.
     */
    fun showTimetableUpdatedNotification(
        context: Context,
        versionLabel: String,
        releaseNotes: String? = null
    ): Boolean {
        ensureNotificationChannels(context)

        val notificationId = 998877

        val openAppIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_CLEAR_TOP or
                Intent.FLAG_ACTIVITY_SINGLE_TOP
            data = Uri.parse("lectures://nav/timetable_update/${Uri.encode(versionLabel)}")
            putExtra("EXTRA_NAV_TAB", 0) // Timetable tab
        }
        val contentPendingIntent = PendingIntent.getActivity(
            context,
            notificationId,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val title = "Timetable Updated"
        val content = "New version published: $versionLabel"
        val detailedText = if (!releaseNotes.isNullOrBlank()) {
            "New version published: $versionLabel\n$releaseNotes"
        } else {
            "New version published: $versionLabel. Your class schedules and venues have been synchronized."
        }

        val builder = NotificationCompat.Builder(context, CHANNEL_TIMETABLE_UPDATES)
            .setSmallIcon(R.drawable.ic_stat_notification)
            .setContentTitle(title)
            .setContentText(content)
            .setStyle(NotificationCompat.BigTextStyle().bigText(detailedText))
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .setAutoCancel(true)
            .setContentIntent(contentPendingIntent)
            .setColor(Color.parseColor("#4F46E5"))
            .addAction(R.drawable.ic_stat_notification, "View Schedule", contentPendingIntent)

        return try {
            val posted = postNotificationIfPermitted(context, notificationId, builder.build())
            if (posted) {
                Log.d(TAG, "Timetable update notification posted: $versionLabel")
                InAppNotificationStore.getInstance(context).recordNotification(
                    type = NotificationItemType.SYSTEM,
                    title = "Timetable Updated: $versionLabel",
                    message = releaseNotes ?: "New timetable version published. Class schedules synchronized.",
                    relatedKey = versionLabel,
                    navTab = 0,
                    emitForegroundBanner = false
                )
            }
            posted
        } catch (e: Exception) {
            Log.e(TAG, "Failed to post timetable update notification: ${e.message}")
            false
        }
    }

    /**
     * Builds and displays a notification alerting students when a confirmed app release is available.
     * Tapping opens MainActivity with extras to immediately display the seamless InAppUpdateDialog.
     */
    fun showAppUpdateNotification(
        context: Context,
        updateInfo: com.lectures.core.update.AppUpdateInfo
    ): Boolean {
        ensureNotificationChannels(context)

        val notificationId = 998899

        val openAppIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_CLEAR_TOP or
                Intent.FLAG_ACTIVITY_SINGLE_TOP
            data = Uri.parse("lectures://nav/app_update/${updateInfo.versionCode}")
            putExtra("EXTRA_SHOW_UPDATE_DIALOG", true)
            putExtra("EXTRA_UPDATE_VERSION_CODE", updateInfo.versionCode)
            putExtra("EXTRA_UPDATE_VERSION_NAME", updateInfo.versionName)
            putExtra("EXTRA_UPDATE_RELEASE_NOTES", updateInfo.releaseNotes)
            putExtra("EXTRA_UPDATE_DOWNLOAD_URL", updateInfo.downloadUrl)
            putExtra("EXTRA_UPDATE_FILE_SIZE", updateInfo.fileSizeBytes)
            putExtra("EXTRA_UPDATE_SHA256", updateInfo.sha256)
            putExtra("EXTRA_UPDATE_IS_MANDATORY", updateInfo.isMandatory)
            putExtra("EXTRA_UPDATE_HAS_EXPLICIT_CODE", updateInfo.hasExplicitVersionCode)
        }
        val contentPendingIntent = PendingIntent.getActivity(
            context,
            notificationId,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val title = "New Update Available: v${updateInfo.versionName}"
        val content = if (updateInfo.releaseNotes.isNotBlank()) {
            updateInfo.releaseNotes.lines().firstOrNull() ?: "Tap to view release notes and update."
        } else {
            "Tap to view release notes and get the latest version."
        }
        val detailedText = buildString {
            append("Version ${updateInfo.versionName} is ready.")
            if (updateInfo.releaseNotes.isNotBlank()) {
                append("\n\n").append(updateInfo.releaseNotes)
            }
            append("\n\nTap to review the update and open the official release page. All your notes, tasks, and settings are preserved.")
        }

        val builder = NotificationCompat.Builder(context, CHANNEL_TIMETABLE_UPDATES)
            .setSmallIcon(R.drawable.ic_stat_notification)
            .setContentTitle(title)
            .setContentText(content)
            .setStyle(NotificationCompat.BigTextStyle().bigText(detailedText))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .setAutoCancel(true)
            .setContentIntent(contentPendingIntent)
            .setColor(Color.parseColor("#2563EB"))
            .addAction(R.drawable.ic_stat_notification, "Update Now", contentPendingIntent)

        return try {
            val posted = postNotificationIfPermitted(context, notificationId, builder.build())
            if (posted) {
                Log.d(TAG, "App update notification posted: v${updateInfo.versionName}")
                InAppNotificationStore.getInstance(context).recordNotification(
                    type = NotificationItemType.SYSTEM,
                    title = title,
                    message = updateInfo.releaseNotes.ifBlank { "New version v${updateInfo.versionName} available." },
                    relatedKey = "app_update_${updateInfo.versionCode}",
                    navTab = 0,
                    emitForegroundBanner = false
                )
            }
            posted
        } catch (e: Exception) {
            Log.e(TAG, "Failed to post app update notification: ${e.message}")
            false
        }
    }

    fun cancelNotification(context: Context, notificationId: Int) {
        try {
            NotificationManagerCompat.from(context).cancel(notificationId)
        } catch (e: Exception) {
            Log.e(TAG, "Error canceling notification: ${e.message}")
        }
    }
}
