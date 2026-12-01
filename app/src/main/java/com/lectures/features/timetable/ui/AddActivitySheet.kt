package com.lectures.features.timetable.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Notes
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lectures.core.util.TimeUtil
import com.lectures.features.timetable.domain.ActivityCategory
import com.lectures.features.timetable.domain.CustomEvent
import com.lectures.ui.components.AdaptiveSheetOrDialog
import com.lectures.ui.components.DedicatedTimePickerDialog
import com.lectures.ui.components.ExactAlarmPermissionNotice
import com.lectures.ui.components.RoomFloorBadge
import com.lectures.ui.components.desktopHandCursor
import com.lectures.ui.components.onCtrlEnter
import com.lectures.ui.contrastOnColor
import com.lectures.ui.rememberLecturesWindow

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun AddActivitySheet(
    initialDayOfWeek: String = TimeUtil.todayName(),
    eventToEdit: CustomEvent? = null,
    onDismiss: () -> Unit,
    onSave: (CustomEvent) -> Unit
) {
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val windowInfo = rememberLecturesWindow()

    val isEditMode = eventToEdit != null
    val initialAlarm = if (eventToEdit != null) eventToEdit.alarmMinutes else 30
    val standardAlarmOptions = listOf(10, 15, 30, 60)
    val isCustomAlarmInitial = initialAlarm != null && initialAlarm !in standardAlarmOptions

    var title by remember { mutableStateOf(eventToEdit?.title ?: "") }
    var selectedCategory by remember {
        mutableStateOf(
            if (eventToEdit != null) ActivityCategory.fromName(eventToEdit.category) else ActivityCategory.STUDY
        )
    }
    var selectedDay by remember {
        mutableStateOf(
            eventToEdit?.dayOfWeek ?: if (initialDayOfWeek.isNotBlank()) initialDayOfWeek else TimeUtil.todayName()
        )
    }
    var startTime by remember { mutableStateOf(eventToEdit?.startTime ?: "14:00") }
    var endTime by remember { mutableStateOf(eventToEdit?.endTime ?: "15:30") }
    var location by remember { mutableStateOf(eventToEdit?.location ?: "") }
    var notes by remember { mutableStateOf(eventToEdit?.notes ?: "") }
    var repeatWeekly by remember { mutableStateOf(eventToEdit?.repeatWeekly ?: true) }
    var alarmMinutes by remember { mutableStateOf<Int?>(initialAlarm) }
    var isCustomAlarm by remember { mutableStateOf(isCustomAlarmInitial) }
    var customMinutesText by remember { mutableStateOf(if (isCustomAlarmInitial) initialAlarm.toString() else "") }
    var hasError by remember { mutableStateOf(false) }
    var hasTimeError by remember { mutableStateOf(false) }

    var showStartTimePicker by remember { mutableStateOf(false) }
    var showEndTimePicker by remember { mutableStateOf(false) }

    val effectiveAlarmMinutes = if (isCustomAlarm) customMinutesText.toIntOrNull() else alarmMinutes

    val saveAction: () -> Unit = {
        val cleanStart = startTime.trim()
        val cleanEnd = endTime.trim()
        val isTimeValid = TimeUtil.toMinutes(cleanEnd) > TimeUtil.toMinutes(cleanStart)
        if (title.isBlank() || !isTimeValid) {
            if (title.isBlank()) hasError = true
            if (!isTimeValid) hasTimeError = true
        } else {
            val baseEvent = eventToEdit?.copy(
                title = title.trim(),
                dayOfWeek = selectedDay,
                startTime = cleanStart,
                endTime = cleanEnd,
                location = location.trim(),
                notes = notes.trim(),
                repeatWeekly = repeatWeekly,
                alarmMinutes = effectiveAlarmMinutes,
                category = selectedCategory.name,
                colorTag = selectedCategory.colorHex,
                updatedAt = System.currentTimeMillis()
            ) ?: CustomEvent(
                title = title.trim(),
                dayOfWeek = selectedDay,
                startTime = cleanStart,
                endTime = cleanEnd,
                location = location.trim(),
                notes = notes.trim(),
                repeatWeekly = repeatWeekly,
                alarmMinutes = effectiveAlarmMinutes,
                category = selectedCategory.name,
                colorTag = selectedCategory.colorHex
            )
            focusManager.clearFocus()
            keyboardController?.hide()
            onSave(baseEvent)
            onDismiss()
        }
    }

    AdaptiveSheetOrDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        desktopMaxWidth = 620.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .imePadding()
                .onCtrlEnter(onSubmit = saveAction)
        ) {
            // Scrollable Content Column (takes available height, but scrolls smoothly if content exceeds screen)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .padding(horizontal = 20.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                // Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = if (isEditMode) "Edit Activity" else "Add New Activity",
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = if (isEditMode) "Update schedule, venue, category, or notes" else "Schedule custom study, lab, sports, or club events",
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    IconButton(
                        onClick = {
                            focusManager.clearFocus()
                            keyboardController?.hide()
                            onDismiss()
                        },
                        modifier = Modifier
                            .size(48.dp)
                            .desktopHandCursor()
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Close",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                // Title input
                OutlinedTextField(
                    value = title,
                    onValueChange = {
                        title = it
                        if (it.isNotBlank()) hasError = false
                    },
                    label = { Text("Activity Title *") },
                    placeholder = { Text("e.g., Biochemistry Revision, Gym Session") },
                    isError = hasError && title.isBlank(),
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                    keyboardActions = KeyboardActions(onNext = { focusManager.moveFocus(FocusDirection.Down) }),
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp)
                )
                if (hasError && title.isBlank()) {
                    Text(
                        text = "Please enter an activity title",
                        color = MaterialTheme.colorScheme.error,
                        fontSize = 12.sp,
                        modifier = Modifier.padding(start = 4.dp, top = 2.dp)
                    )
                }

                Spacer(modifier = Modifier.height(12.dp))

                // Category Selection
                Text(
                    text = "Activity Category & Color",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(modifier = Modifier.height(6.dp))
                if (windowInfo.isTablet) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        ActivityCategory.entries.forEach { cat ->
                            val isSelected = cat == selectedCategory
                            val selectedFg = contrastOnColor(cat.color)
                            Surface(
                                modifier = Modifier
                                    .defaultMinSize(minHeight = 48.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .desktopHandCursor()
                                    .clickable { selectedCategory = cat },
                                shape = RoundedCornerShape(12.dp),
                                color = if (isSelected) cat.color else cat.color.copy(alpha = 0.1f),
                                border = if (isSelected) null else BorderStroke(1.dp, cat.color.copy(alpha = 0.4f))
                            ) {
                                Row(
                                    modifier = Modifier
                                        .defaultMinSize(minHeight = 48.dp)
                                        .padding(horizontal = 12.dp, vertical = 7.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(10.dp)
                                            .background(if (isSelected) selectedFg else cat.color, CircleShape)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = cat.displayName,
                                        fontSize = 12.sp,
                                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                        color = if (isSelected) selectedFg else cat.color
                                    )
                                }
                            }
                        }
                    }
                } else {
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        items(ActivityCategory.entries.toTypedArray()) { cat ->
                            val isSelected = cat == selectedCategory
                            val selectedFg = contrastOnColor(cat.color)
                            Surface(
                                modifier = Modifier
                                    .defaultMinSize(minHeight = 48.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .desktopHandCursor()
                                    .clickable { selectedCategory = cat },
                                shape = RoundedCornerShape(12.dp),
                                color = if (isSelected) cat.color else cat.color.copy(alpha = 0.1f),
                                border = if (isSelected) null else BorderStroke(1.dp, cat.color.copy(alpha = 0.4f))
                            ) {
                                Row(
                                    modifier = Modifier
                                        .defaultMinSize(minHeight = 48.dp)
                                        .padding(horizontal = 12.dp, vertical = 7.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(10.dp)
                                            .background(if (isSelected) selectedFg else cat.color, CircleShape)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = cat.displayName,
                                        fontSize = 12.sp,
                                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                        color = if (isSelected) selectedFg else cat.color
                                    )
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                // Day of Week Selection
                Text(
                    text = "Day of Week",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(modifier = Modifier.height(6.dp))
                if (windowInfo.isTablet) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        TimeUtil.DAYS.forEach { day ->
                            val isSelected = day.equals(selectedDay, ignoreCase = true)
                            FilterChip(
                                selected = isSelected,
                                onClick = { selectedDay = day },
                                label = { Text(day.take(3), fontSize = 12.sp) },
                                modifier = Modifier.desktopHandCursor(),
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = MaterialTheme.colorScheme.primary,
                                    selectedLabelColor = contrastOnColor(MaterialTheme.colorScheme.primary)
                                )
                            )
                        }
                    }
                } else {
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        items(TimeUtil.DAYS) { day ->
                            val isSelected = day.equals(selectedDay, ignoreCase = true)
                            FilterChip(
                                selected = isSelected,
                                onClick = { selectedDay = day },
                                label = { Text(day.take(3), fontSize = 12.sp) },
                                modifier = Modifier.desktopHandCursor(),
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = MaterialTheme.colorScheme.primary,
                                    selectedLabelColor = contrastOnColor(MaterialTheme.colorScheme.primary)
                                )
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                // Time range row (Tap to open circular time picker)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    // Start Time Selector Tile
                    Surface(
                        onClick = { showStartTimePicker = true },
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier
                            .weight(1f)
                            .defaultMinSize(minHeight = 48.dp)
                            .desktopHandCursor()
                            .testTag("add_activity_start_time_input")
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 8.dp)
                        ) {
                            Text(
                                text = "Start Time",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Medium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = startTime.ifBlank { "14:00" },
                                fontSize = 15.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }

                    // End Time Selector Tile
                    Surface(
                        onClick = { showEndTimePicker = true },
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(
                            1.dp,
                            if (hasTimeError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.outlineVariant
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .defaultMinSize(minHeight = 48.dp)
                            .desktopHandCursor()
                            .testTag("add_activity_end_time_input")
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 8.dp)
                        ) {
                            Text(
                                text = "End Time",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Medium,
                                color = if (hasTimeError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = endTime.ifBlank { "15:30" },
                                fontSize = 15.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
                if (hasTimeError) {
                    Text(
                        text = "End time must be after start time",
                        color = MaterialTheme.colorScheme.error,
                        fontSize = 12.sp,
                        modifier = Modifier.padding(start = 4.dp, top = 4.dp)
                    )
                }

                // Quick time suggestions
                Spacer(modifier = Modifier.height(6.dp))
                val presets = listOf(
                    "08:00 - 09:30" to ("08:00" to "09:30"),
                    "10:00 - 12:00" to ("10:00" to "12:00"),
                    "14:00 - 15:30" to ("14:00" to "15:30"),
                    "16:00 - 18:00" to ("16:00" to "18:00")
                )
                if (windowInfo.isTablet) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        presets.forEach { (label, times) ->
                            SuggestionChip(
                                onClick = {
                                    startTime = times.first
                                    endTime = times.second
                                    hasTimeError = false
                                },
                                modifier = Modifier.desktopHandCursor(),
                                label = { Text(label, fontSize = 11.sp) }
                            )
                        }
                    }
                } else {
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        items(presets) { (label, times) ->
                            SuggestionChip(
                                onClick = {
                                    startTime = times.first
                                    endTime = times.second
                                    hasTimeError = false
                                },
                                modifier = Modifier.desktopHandCursor(),
                                label = { Text(label, fontSize = 11.sp) }
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                // Location input
                OutlinedTextField(
                    value = location,
                    onValueChange = { location = it },
                    label = { Text("Location (Optional)") },
                    placeholder = { Text("e.g., Library Study Room 4, Sports Hall") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                    keyboardActions = KeyboardActions(onNext = { focusManager.moveFocus(FocusDirection.Down) }),
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    leadingIcon = {
                        Icon(Icons.Outlined.MeetingRoom, contentDescription = "Venue", modifier = Modifier.size(18.dp))
                    },
                    trailingIcon = {
                        if (location.isNotBlank()) {
                            RoomFloorBadge(roomName = location, compact = true)
                        }
                    }
                )

                Spacer(modifier = Modifier.height(10.dp))

                // Alarm Notification
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = "Alarm Notification",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(modifier = Modifier.height(6.dp))
                val alarmOptions = listOf(
                    "None" to null,
                    "10m" to 10,
                    "15m" to 15,
                    "30m" to 30,
                    "1h" to 60
                )
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    alarmOptions.forEach { (label, minutes) ->
                        val isSelected = !isCustomAlarm && alarmMinutes == minutes
                        FilterChip(
                            selected = isSelected,
                            onClick = {
                                isCustomAlarm = false
                                alarmMinutes = minutes
                            },
                            label = { Text(label, fontSize = 12.sp) },
                            leadingIcon = if (isSelected && minutes != null) {
                                { Icon(Icons.Outlined.NotificationsActive, contentDescription = null, modifier = Modifier.size(14.dp)) }
                            } else null,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.desktopHandCursor()
                        )
                    }
                    FilterChip(
                        selected = isCustomAlarm,
                        onClick = {
                            isCustomAlarm = !isCustomAlarm
                            if (!isCustomAlarm) {
                                alarmMinutes = null
                            } else {
                                alarmMinutes = customMinutesText.toIntOrNull()
                            }
                        },
                        label = { Text("Custom", fontSize = 12.sp) },
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.desktopHandCursor()
                    )
                }
                if (isCustomAlarm) {
                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedTextField(
                        value = customMinutesText,
                        onValueChange = { input ->
                            val filtered = input.filter { it.isDigit() }.take(3)
                            customMinutesText = filtered
                            alarmMinutes = filtered.toIntOrNull()
                        },
                        label = { Text("Custom lead minutes") },
                        placeholder = { Text("e.g. 20, 45, 90") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Number,
                            imeAction = ImeAction.Next
                        ),
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp)
                    )
                }

                if (alarmMinutes != null && alarmMinutes!! > 0) {
                    Spacer(modifier = Modifier.height(8.dp))
                    ExactAlarmPermissionNotice(visible = true)
                }

                Spacer(modifier = Modifier.height(10.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 48.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .desktopHandCursor()
                        .clickable { repeatWeekly = !repeatWeekly }
                        .padding(vertical = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Repeat weekly",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = if (repeatWeekly) "Repeats every $selectedDay" else "One-time session on next $selectedDay",
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = repeatWeekly,
                        onCheckedChange = { repeatWeekly = it },
                        modifier = Modifier.desktopHandCursor()
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))

                // Notes input (compact default, expands smoothly)
                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it },
                    label = { Text("Notes / Description (Optional)") },
                    placeholder = { Text("e.g., Bring past questions and calculator") },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    maxLines = 3,
                    leadingIcon = {
                        Icon(Icons.AutoMirrored.Outlined.Notes, contentDescription = null, modifier = Modifier.size(18.dp))
                    }
                )

                Spacer(modifier = Modifier.height(12.dp))
            }

            // Pinned/Sticky Bottom Action Bar - ALWAYS VISIBLE, ZERO SCROLLING REQUIRED!
            Surface(
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 3.dp,
                shadowElevation = 8.dp,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(horizontal = 20.dp, vertical = 10.dp)
                ) {
                    Button(
                        onClick = saveAction,
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 48.dp)
                            .desktopHandCursor()
                            .testTag("add_activity_save_button"),
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = selectedCategory.color,
                            contentColor = contrastOnColor(selectedCategory.color)
                        )
                    ) {
                        Icon(if (isEditMode) Icons.Outlined.Check else Icons.Outlined.Add, contentDescription = null)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = if (isEditMode) "Save Changes" else "Add Activity",
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }
    }

    if (showStartTimePicker) {
        DedicatedTimePickerDialog(
            initialTime = startTime,
            title = "Select Start Time",
            onTimeSelected = { picked ->
                startTime = picked
                hasTimeError = TimeUtil.toMinutes(endTime) <= TimeUtil.toMinutes(picked)
                showStartTimePicker = false
            },
            onDismiss = { showStartTimePicker = false }
        )
    }

    if (showEndTimePicker) {
        DedicatedTimePickerDialog(
            initialTime = endTime,
            title = "Select End Time",
            onTimeSelected = { picked ->
                endTime = picked
                hasTimeError = TimeUtil.toMinutes(picked) <= TimeUtil.toMinutes(startTime)
                showEndTimePicker = false
            },
            onDismiss = { showEndTimePicker = false }
        )
    }
}
