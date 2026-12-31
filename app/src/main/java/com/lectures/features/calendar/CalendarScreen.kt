package com.lectures.features.calendar

import android.widget.Toast
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.FormatListBulleted
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Today
import androidx.compose.material.icons.outlined.Event
import androidx.compose.material.icons.outlined.Menu
import androidx.compose.material.icons.outlined.School
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.lectures.TimetableApplication
import com.lectures.core.alarm.AlarmScheduler
import com.lectures.core.alarm.TaskAlarmScheduler
import com.lectures.features.timetable.domain.CustomEvent
import com.lectures.features.timetable.domain.TimetableEntry
import com.lectures.ui.Chrome
import com.lectures.ui.LocalAppTheme
import com.lectures.ui.LocalExtendedColors
import com.lectures.ui.MotionSpec
import com.lectures.ui.components.FloatingIslandTopBar
import com.lectures.ui.components.desktopHandCursor
import com.lectures.ui.contrastOnColor
import com.lectures.ui.rememberLecturesWindow
import com.lectures.ui.rememberPrefersReducedMotion
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

internal sealed class CalendarTimelineItem(val startTime: String) {
    data class Lecture(val entry: TimetableEntry) : CalendarTimelineItem(entry.startTime)
    data class Activity(val event: CustomEvent) : CalendarTimelineItem(event.startTime)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CalendarScreen(
    onBack: (() -> Unit)? = null,
    onSettingsClick: () -> Unit = {},
    onReconfigureAcademicProfile: () -> Unit = {},
    onNavigateToTimetable: () -> Unit = {},
    onPeekProgramme: (String) -> Unit = {},
    onResetToEnrolled: () -> Unit = {},
    onSetOfficialProgramme: (String) -> Unit = {},
    activeProgrammeOverride: String? = null,
    enrolledProgrammeOverride: String? = null,
    isPeeking: Boolean = false
) {
    val context = LocalContext.current
    val app = context.applicationContext as? TimetableApplication
    val repository = app?.repository

    if (repository == null) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
        }
        return
    }

    val classAlarmScheduler = remember(context) { AlarmScheduler(context) }
    val taskAlarmScheduler = remember(context) { TaskAlarmScheduler(context) }
    val viewModel: CalendarViewModel = viewModel(
        factory = CalendarViewModel.provideFactory(repository, classAlarmScheduler, taskAlarmScheduler)
    )

    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val userMessage by viewModel.userMessage.collectAsStateWithLifecycle()

    LaunchedEffect(userMessage) {
        userMessage?.let {
            Toast.makeText(context, it, Toast.LENGTH_SHORT).show()
            viewModel.clearUserMessage()
        }
    }

    val clockPulse = com.lectures.core.util.rememberLiveClockPulse()
    LaunchedEffect(clockPulse) {
        viewModel.refreshTodayIfNeeded()
    }

    var showAddActivitySheet by rememberSaveable { mutableStateOf(false) }
    var editingActivityId by rememberSaveable { mutableStateOf<Long?>(null) }
    var editingTaskId by rememberSaveable { mutableStateOf<Long?>(null) }
    var showProfileSheet by rememberSaveable { mutableStateOf(false) }
    var deleteEventId by rememberSaveable { mutableStateOf<Long?>(null) }
    var deleteTaskId by rememberSaveable { mutableStateOf<Long?>(null) }
    var detailActivityId by rememberSaveable { mutableStateOf<Long?>(null) }
    var quickDetailLectureKey by rememberSaveable { mutableStateOf<String?>(null) }
    var detailLectureKey by rememberSaveable { mutableStateOf<String?>(null) }
    var quickDetailTaskId by rememberSaveable { mutableStateOf<Long?>(null) }
    var detailMilestoneId by rememberSaveable { mutableStateOf<String?>(null) }

    var milestoneSemesterFilter by rememberSaveable { mutableStateOf(MilestoneSemesterFilter.ALL) }
    var milestoneCategoryFilter by rememberSaveable { mutableStateOf(MilestoneCategoryFilter.ALL) }
    var showPastMilestones by rememberSaveable { mutableStateOf(false) }

    val activityToEdit = remember(editingActivityId, uiState.customEvents) {
        editingActivityId?.let { id -> uiState.customEvents.firstOrNull { it.id == id } }
    }
    val taskToEdit = remember(editingTaskId, uiState.assignments) {
        editingTaskId?.let { id -> uiState.assignments.firstOrNull { it.id == id } }
    }
    val eventToDelete = remember(deleteEventId, uiState.customEvents) {
        deleteEventId?.let { id -> uiState.customEvents.firstOrNull { it.id == id } }
    }
    val taskToDelete = remember(deleteTaskId, uiState.assignments) {
        deleteTaskId?.let { id -> uiState.assignments.firstOrNull { it.id == id } }
    }
    val selectedActivityForDetail = remember(detailActivityId, uiState.customEvents) {
        detailActivityId?.let { id -> uiState.customEvents.firstOrNull { it.id == id } }
    }
    val selectedLectureForQuickDetail = remember(quickDetailLectureKey, uiState.entries) {
        quickDetailLectureKey?.let { key -> uiState.entries.firstOrNull { it.naturalKey == key } }
    }
    val selectedLectureForDetail = remember(detailLectureKey, uiState.entries) {
        detailLectureKey?.let { key -> uiState.entries.firstOrNull { it.naturalKey == key } }
    }
    val selectedTaskForQuickDetail = remember(quickDetailTaskId, uiState.assignments) {
        quickDetailTaskId?.let { id -> uiState.assignments.firstOrNull { it.id == id } }
    }
    val selectedMilestoneForDetail = remember(detailMilestoneId, uiState.milestones) {
        detailMilestoneId?.let { id -> uiState.milestones.firstOrNull { it.id == id } }
    }
    val availableCoursePairs = remember(uiState.entries) {
        uiState.entries
            .filter { it.courseCode.isNotBlank() }
            .map { it.courseCode to it.courseTitle }
            .distinctBy { it.first }
    }
    val defaultTaskLeadHours by repository.taskReminderLeadPref.collectAsStateWithLifecycle(
        initialValue = repository.getTaskReminderLeadHours()
    )

    val isDark = LocalAppTheme.current.isDark

    val selectedDateLabel = remember(uiState.currentMonth, uiState.selectedDay) {
        val monthShort = SimpleDateFormat("MMM", Locale.getDefault()).format(
            Calendar.getInstance().apply { set(Calendar.MONTH, uiState.currentMonth) }.time
        )
        "$monthShort ${uiState.selectedDay}"
    }

    val selectedDayLectures = remember(uiState.entries, uiState.selectedDayOfWeek, uiState.academicContext.isInstructionalDay) {
        if (uiState.academicContext.isInstructionalDay) {
            uiState.entries
                .filter { it.dayOfWeek.equals(uiState.selectedDayOfWeek, ignoreCase = true) }
                .sortedBy { it.startTime }
        } else {
            emptyList()
        }
    }

    val selectedDayActivities = remember(uiState.customEvents, uiState.selectedDayOfWeek) {
        uiState.customEvents
            .filter { it.dayOfWeek.equals(uiState.selectedDayOfWeek, ignoreCase = true) }
            .sortedBy { it.startTime }
    }

    val selectedDayDeadlines = remember(uiState.assignments, uiState.selectedDay, uiState.currentMonth, uiState.currentYear) {
        uiState.assignments.filter { assignment ->
            !assignment.completed && viewModel.isTaskDueOnDay(assignment, uiState.selectedDay)
        }
    }

    val selectedDayMilestones = remember(uiState.milestones, uiState.currentYear, uiState.currentMonth, uiState.selectedDay) {
        uiState.milestones.filter { it.contains(uiState.currentYear, uiState.currentMonth, uiState.selectedDay) }
    }

    val workload = remember(
        uiState.selectedDay,
        uiState.selectedDayOfWeek,
        selectedDayLectures,
        selectedDayActivities,
        selectedDayDeadlines
    ) {
        viewModel.getDayWorkload(
            uiState.selectedDay,
            uiState.selectedDayOfWeek,
            selectedDayLectures,
            selectedDayActivities,
            selectedDayDeadlines
        )
    }

    val timelineItems = remember(
        selectedDayLectures,
        selectedDayActivities,
        uiState.selectedFilter
    ) {
        val list = mutableListOf<CalendarTimelineItem>()
        when (uiState.selectedFilter) {
            CalendarFilter.ALL -> {
                list.addAll(selectedDayLectures.map { CalendarTimelineItem.Lecture(it) })
                list.addAll(selectedDayActivities.map { CalendarTimelineItem.Activity(it) })
            }
            CalendarFilter.LECTURES -> list.addAll(selectedDayLectures.map { CalendarTimelineItem.Lecture(it) })
            CalendarFilter.ACTIVITIES -> list.addAll(selectedDayActivities.map { CalendarTimelineItem.Activity(it) })
            CalendarFilter.TASKS, CalendarFilter.EVENTS -> Unit
        }
        list.sortedBy { it.startTime }
    }

    val showMilestonesInAgenda = uiState.selectedFilter == CalendarFilter.EVENTS ||
        (uiState.selectedFilter == CalendarFilter.ALL && selectedDayMilestones.isNotEmpty())
    val showTasksInAgenda = selectedDayDeadlines.isNotEmpty() &&
        (uiState.selectedFilter == CalendarFilter.ALL || uiState.selectedFilter == CalendarFilter.TASKS)

    val isSelectedViewEmpty = when (uiState.selectedFilter) {
        CalendarFilter.ALL -> timelineItems.isEmpty() && selectedDayDeadlines.isEmpty() && selectedDayMilestones.isEmpty()
        CalendarFilter.LECTURES, CalendarFilter.ACTIVITIES -> timelineItems.isEmpty()
        CalendarFilter.TASKS -> selectedDayDeadlines.isEmpty()
        CalendarFilter.EVENTS -> selectedDayMilestones.isEmpty()
    }

    // Filtered milestones split into past vs upcoming/live for the timeline tab
    val nowYmd = remember(clockPulse) {
        val now = Calendar.getInstance()
        now.get(Calendar.YEAR) * 10000 + (now.get(Calendar.MONTH) + 1) * 100 + now.get(Calendar.DAY_OF_MONTH)
    }
    val filteredMilestones = remember(uiState.milestones, milestoneSemesterFilter, milestoneCategoryFilter) {
        uiState.milestones.filter {
            milestoneBelongsToSemester(it, milestoneSemesterFilter) &&
                milestoneMatchesCategory(it, milestoneCategoryFilter)
        }
    }
    val pastMilestones = remember(filteredMilestones, nowYmd) {
        filteredMilestones.filter { it.endYmd < nowYmd }
    }
    val activeOrUpcomingMilestones = remember(filteredMilestones, nowYmd) {
        filteredMilestones.filter { it.endYmd >= nowYmd }
    }
    val nextUpId = remember(activeOrUpcomingMilestones, nowYmd) {
        val hasLive = activeOrUpcomingMilestones.any { nowYmd in it.startYmd..it.endYmd }
        if (hasLive) null else activeOrUpcomingMilestones.firstOrNull()?.id
    }

    val windowInfo = rememberLecturesWindow()
    val ext = LocalExtendedColors.current
    val reducedMotion = rememberPrefersReducedMotion()
    val navBarBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val listBottomPadding = Chrome.listBottomPadding(navBarBottom, windowInfo.useNavigationRail)
    val listState = rememberLazyListState()
    val monthPaneScrollState = rememberScrollState()
    val milestonesListState = rememberLazyListState()
    val milestonesGridState = rememberLazyGridState()

    val hasOverlayOpen = showAddActivitySheet || editingActivityId != null || editingTaskId != null ||
        showProfileSheet || detailActivityId != null || quickDetailLectureKey != null ||
        detailLectureKey != null || quickDetailTaskId != null || detailMilestoneId != null ||
        eventToDelete != null || taskToDelete != null

    val screenFocusRequester = remember { FocusRequester() }
    LaunchedEffect(windowInfo.useNavigationRail, hasOverlayOpen) {
        if (windowInfo.useNavigationRail && !hasOverlayOpen) {
            runCatching { screenFocusRequester.requestFocus() }
        }
    }

    Scaffold(
        modifier = Modifier
            .focusRequester(screenFocusRequester)
            .focusable(enabled = windowInfo.useNavigationRail)
            .onKeyEvent { event ->
                if (event.type == KeyEventType.KeyDown) {
                    val cmdOrCtrl = event.isCtrlPressed || event.isMetaPressed
                    when {
                        event.key == Key.Escape && hasOverlayOpen -> {
                            showAddActivitySheet = false
                            editingActivityId = null
                            editingTaskId = null
                            showProfileSheet = false
                            detailActivityId = null
                            quickDetailLectureKey = null
                            detailLectureKey = null
                            quickDetailTaskId = null
                            detailMilestoneId = null
                            deleteEventId = null
                            deleteTaskId = null
                            true
                        }
                        !hasOverlayOpen && cmdOrCtrl && event.key == Key.N -> {
                            showAddActivitySheet = true
                            true
                        }
                        !hasOverlayOpen && event.key == Key.DirectionLeft && uiState.activeTabMode == CalendarTabMode.MONTH_PLANNER -> {
                            viewModel.previousDay()
                            true
                        }
                        !hasOverlayOpen && event.key == Key.DirectionRight && uiState.activeTabMode == CalendarTabMode.MONTH_PLANNER -> {
                            viewModel.nextDay()
                            true
                        }
                        else -> false
                    }
                } else false
            },
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        containerColor = ext.surfaceBase,
        floatingActionButton = {
            // Only show FAB on desktop/wide dual-pane; mobile uses the non-overlapping inline '+' button
            if (windowInfo.isDualPane && uiState.activeTabMode == CalendarTabMode.MONTH_PLANNER) {
                ExtendedFloatingActionButton(
                    onClick = { showAddActivitySheet = true },
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                    shape = RoundedCornerShape(16.dp),
                    icon = { Icon(Icons.Default.Add, contentDescription = "Schedule Activity") },
                    text = { Text("Schedule Activity", fontWeight = FontWeight.Bold) },
                    modifier = Modifier
                        .navigationBarsPadding()
                        .padding(bottom = Chrome.fabBottomPadding(windowInfo.useNavigationRail))
                        .desktopHandCursor()
                )
            }
        },
        topBar = {
            FloatingIslandTopBar {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f)
                    ) {
                        if (onBack != null) {
                            IconButton(
                                onClick = onBack,
                                modifier = Modifier.size(48.dp).desktopHandCursor()
                            ) {
                                Icon(
                                    Icons.AutoMirrored.Filled.ArrowBack,
                                    contentDescription = "Back",
                                    tint = MaterialTheme.colorScheme.onSurface
                                )
                            }
                            Spacer(modifier = Modifier.width(4.dp))
                        } else {
                            Box(
                                modifier = Modifier
                                    .size(38.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(MaterialTheme.colorScheme.primary),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    Icons.Outlined.Event,
                                    contentDescription = null,
                                    tint = contrastOnColor(MaterialTheme.colorScheme.primary),
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                            Spacer(modifier = Modifier.width(12.dp))
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                "Academic Calendar",
                                fontWeight = FontWeight.Bold,
                                fontSize = 17.sp,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Spacer(modifier = Modifier.height(1.dp))
                            Text(
                                text = "${uiState.academicContext.academicYear} • ${uiState.academicContext.compactWeekLabel}",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.primary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .desktopHandCursor()
                                .clickable {
                                    viewModel.setTabMode(CalendarTabMode.MONTH_PLANNER)
                                    viewModel.selectToday()
                                }
                                .testTag("calendar_today_chip"),
                            contentAlignment = Alignment.Center
                        ) {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.10f),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        Icons.Default.Today,
                                        contentDescription = "Jump to Today",
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(15.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        "Today",
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 12.sp,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                }
                            }
                        }

                        IconButton(
                            onClick = { showProfileSheet = true },
                            modifier = Modifier
                                .size(48.dp)
                                .desktopHandCursor()
                                .testTag("topbar_academic_info_btn")
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Menu,
                                contentDescription = "Academic Info",
                                tint = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }
                }
            }
        }
    ) { innerPadding ->
        val filterCount: (CalendarFilter) -> Int = { filter ->
            when (filter) {
                CalendarFilter.ALL -> selectedDayLectures.size + selectedDayActivities.size + selectedDayDeadlines.size + selectedDayMilestones.size
                CalendarFilter.LECTURES -> selectedDayLectures.size
                CalendarFilter.EVENTS -> selectedDayMilestones.size
                CalendarFilter.TASKS -> selectedDayDeadlines.size
                CalendarFilter.ACTIVITIES -> selectedDayActivities.size
            }
        }

        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.TopCenter
        ) {
            AnimatedContent(
                targetState = Triple(windowInfo.isDualPane, windowInfo.isTablet, uiState.activeTabMode),
                transitionSpec = { MotionSpec.fadeTransform(reducedMotion = reducedMotion) },
                contentKey = { "${it.first}_${it.second}_${it.third}" },
                label = "calendar_tab_mode_switch"
            ) { (isDualPane, isTablet, tabMode) ->
                if (isDualPane && tabMode == CalendarTabMode.MONTH_PLANNER) {
                    Column(
                        modifier = Modifier
                            .widthIn(max = windowInfo.maxReadingWidth)
                            .fillMaxSize()
                            .padding(top = innerPadding.calculateTopPadding() + 8.dp)
                    ) {
                        CalendarModeSwitchRow(
                            activeTabMode = uiState.activeTabMode,
                            onSelectTabMode = { viewModel.setTabMode(it) },
                            modifier = Modifier
                                .widthIn(max = 520.dp)
                                .padding(horizontal = 20.dp, vertical = 4.dp)
                        )
                        Spacer(modifier = Modifier.height(8.dp))

                        Row(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = 20.dp),
                            horizontalArrangement = Arrangement.spacedBy(20.dp)
                        ) {
                            Column(
                                modifier = Modifier
                                    .weight(1.02f)
                                    .widthIn(max = 540.dp)
                                    .fillMaxHeight()
                                    .verticalScroll(monthPaneScrollState)
                                    .padding(bottom = listBottomPadding)
                                    .testTag("calendar_month_pane"),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(20.dp),
                                    color = MaterialTheme.colorScheme.surface,
                                    border = BorderStroke(1.dp, ext.borderSubtle)
                                ) {
                                    Column(modifier = Modifier.padding(vertical = 12.dp)) {
                                        CalendarMonthGridCard(uiState = uiState, viewModel = viewModel)
                                    }
                                }
                                Surface(
                                    shape = RoundedCornerShape(14.dp),
                                    color = MaterialTheme.colorScheme.surface,
                                    border = BorderStroke(1.dp, ext.borderSubtle)
                                ) {
                                    CalendarLegendStrip(
                                        activeFilter = uiState.selectedFilter,
                                        onToggleFilter = { target ->
                                            viewModel.setFilter(if (uiState.selectedFilter == target) CalendarFilter.ALL else target)
                                        },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 12.dp, vertical = 8.dp)
                                    )
                                }
                            }

                            Column(
                                modifier = Modifier
                                    .weight(1.15f)
                                    .fillMaxHeight()
                                    .testTag("calendar_agenda_pane")
                            ) {
                                SelectedDayHorizonCard(
                                    uiState = uiState,
                                    workload = workload,
                                    viewModel = viewModel,
                                    onOpenMilestone = { detailMilestoneId = it.id },
                                    horizontalPadding = 0.dp
                                )
                                Spacer(modifier = Modifier.height(10.dp))

                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    CalendarFilter.entries.forEach { filter ->
                                        FilterChip(
                                            selected = uiState.selectedFilter == filter,
                                            onClick = { viewModel.setFilter(filter) },
                                            label = { Text("${filter.label} (${filterCount(filter)})") },
                                            colors = FilterChipDefaults.filterChipColors(
                                                selectedContainerColor = MaterialTheme.colorScheme.primary,
                                                selectedLabelColor = MaterialTheme.colorScheme.onPrimary
                                            ),
                                            modifier = Modifier.desktopHandCursor()
                                        )
                                    }
                                }
                                Spacer(modifier = Modifier.height(8.dp))

                                LazyColumn(
                                    state = listState,
                                    modifier = Modifier.weight(1f).fillMaxWidth(),
                                    contentPadding = PaddingValues(bottom = listBottomPadding),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    if (showMilestonesInAgenda) {
                                        items(selectedDayMilestones, key = { "ms_${it.id}" }) { milestone ->
                                            CalendarMilestoneAgendaRow(
                                                milestone = milestone,
                                                onClick = { detailMilestoneId = milestone.id },
                                                modifier = Modifier.animateItem()
                                            )
                                        }
                                    }
                                    if (showTasksInAgenda) {
                                        item(key = "desktop_deadlines_header") {
                                            DeadlinesSectionHeader(dateLabel = selectedDateLabel)
                                        }
                                        items(selectedDayDeadlines, key = { "deadline_${it.id}" }) { task ->
                                            CalendarTaskAgendaRow(
                                                task = task,
                                                selectedDateLabel = selectedDateLabel,
                                                onToggleComplete = { viewModel.toggleTaskComplete(task) },
                                                onClick = { quickDetailTaskId = task.id },
                                                modifier = Modifier.animateItem()
                                            )
                                        }
                                    }
                                    if (!uiState.academicContext.isInstructionalDay &&
                                        (uiState.selectedFilter == CalendarFilter.ALL || uiState.selectedFilter == CalendarFilter.LECTURES)
                                    ) {
                                        item(key = "desktop_non_instructional_notice") {
                                            NonInstructionalNoticeCard(phaseName = uiState.academicContext.phase.displayName)
                                        }
                                    }
                                    if (isSelectedViewEmpty) {
                                        item(key = "desktop_empty_day") {
                                            EmptyDayScheduleCard(
                                                selectedDayOfWeek = uiState.selectedDayOfWeek,
                                                selectedFilter = uiState.selectedFilter
                                            )
                                        }
                                    } else if (timelineItems.isNotEmpty()) {
                                        items(timelineItems, key = { item ->
                                            when (item) {
                                                is CalendarTimelineItem.Lecture -> "lec_${item.entry.naturalKey}"
                                                is CalendarTimelineItem.Activity -> "act_${item.event.id}"
                                            }
                                        }) { item ->
                                            when (item) {
                                                is CalendarTimelineItem.Lecture -> {
                                                    val note = uiState.notes[item.entry.naturalKey]
                                                    CalendarLectureAgendaRow(
                                                        entry = item.entry,
                                                        isInstructionalDay = uiState.academicContext.isInstructionalDay,
                                                        hasNote = note != null && note.content.isNotBlank(),
                                                        hasAlarm = note?.alarmMinutes != null,
                                                        onClick = { quickDetailLectureKey = item.entry.naturalKey },
                                                        modifier = Modifier.animateItem()
                                                    )
                                                }
                                                is CalendarTimelineItem.Activity -> {
                                                    CalendarActivityAgendaRow(
                                                        event = item.event,
                                                        onClick = { detailActivityId = item.event.id },
                                                        modifier = Modifier.animateItem()
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                } else if (isTablet && tabMode == CalendarTabMode.SEMESTER_MILESTONES) {
                    LazyVerticalGrid(
                        state = milestonesGridState,
                        columns = GridCells.Adaptive(minSize = 310.dp),
                        modifier = Modifier
                            .widthIn(max = windowInfo.maxReadingWidth)
                            .fillMaxSize()
                            .testTag("calendar_milestones_grid"),
                        contentPadding = PaddingValues(
                            start = 20.dp,
                            end = 20.dp,
                            top = innerPadding.calculateTopPadding() + 8.dp,
                            bottom = listBottomPadding
                        ),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        item(span = { GridItemSpan(maxLineSpan) }) {
                            Column {
                                CalendarModeSwitchRow(
                                    activeTabMode = uiState.activeTabMode,
                                    onSelectTabMode = { viewModel.setTabMode(it) },
                                    modifier = Modifier.widthIn(max = 520.dp).padding(vertical = 4.dp)
                                )
                                Spacer(modifier = Modifier.height(10.dp))
                                MilestonesFilterHeader(
                                    academicYear = uiState.academicContext.academicYear,
                                    selectedSemester = milestoneSemesterFilter,
                                    selectedCategory = milestoneCategoryFilter,
                                    totalShown = filteredMilestones.size,
                                    onSelectSemester = { milestoneSemesterFilter = it },
                                    onSelectCategory = { milestoneCategoryFilter = it }
                                )
                            }
                        }

                        if (pastMilestones.isNotEmpty()) {
                            item(span = { GridItemSpan(maxLineSpan) }) {
                                PastMilestonesToggleRow(
                                    count = pastMilestones.size,
                                    expanded = showPastMilestones,
                                    onToggle = { showPastMilestones = !showPastMilestones }
                                )
                            }
                            if (showPastMilestones) {
                                items(pastMilestones, key = { "past_${it.id}" }) { milestone ->
                                    AcademicMilestoneCard(
                                        milestone = milestone,
                                        isLiveNow = false,
                                        isPast = true,
                                        isSelectedDate = milestone.contains(uiState.currentYear, uiState.currentMonth, uiState.selectedDay),
                                        outerPadding = PaddingValues(0.dp),
                                        modifier = Modifier.animateItem(),
                                        onClick = {
                                            viewModel.navigateToDate(milestone.startYear, milestone.startMonth, milestone.startDay)
                                            viewModel.setTabMode(CalendarTabMode.MONTH_PLANNER)
                                        }
                                    )
                                }
                            }
                        }

                        items(activeOrUpcomingMilestones, key = { it.id }) { milestone ->
                            val isLiveNow = nowYmd in milestone.startYmd..milestone.endYmd
                            AcademicMilestoneCard(
                                milestone = milestone,
                                isLiveNow = isLiveNow,
                                isNextUp = milestone.id == nextUpId,
                                isSelectedDate = milestone.contains(uiState.currentYear, uiState.currentMonth, uiState.selectedDay),
                                outerPadding = PaddingValues(0.dp),
                                modifier = Modifier.animateItem(),
                                onClick = {
                                    viewModel.navigateToDate(milestone.startYear, milestone.startMonth, milestone.startDay)
                                    viewModel.setTabMode(CalendarTabMode.MONTH_PLANNER)
                                }
                            )
                        }
                    }
                } else {
                    // Compact Phones & Medium Portrait Tablets (< 840dp)
                    LazyColumn(
                        state = if (tabMode == CalendarTabMode.SEMESTER_MILESTONES) milestonesListState else listState,
                        modifier = Modifier
                            .widthIn(max = if (windowInfo.isTablet) 760.dp else windowInfo.maxReadingWidth)
                            .fillMaxWidth()
                            .fillMaxHeight(),
                        contentPadding = PaddingValues(
                            top = innerPadding.calculateTopPadding() + 8.dp,
                            bottom = listBottomPadding
                        )
                    ) {
                        item {
                            CalendarModeSwitchRow(
                                activeTabMode = uiState.activeTabMode,
                                onSelectTabMode = { viewModel.setTabMode(it) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 4.dp)
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                        }

                        if (tabMode == CalendarTabMode.SEMESTER_MILESTONES) {
                            item {
                                MilestonesFilterHeader(
                                    academicYear = uiState.academicContext.academicYear,
                                    selectedSemester = milestoneSemesterFilter,
                                    selectedCategory = milestoneCategoryFilter,
                                    totalShown = filteredMilestones.size,
                                    onSelectSemester = { milestoneSemesterFilter = it },
                                    onSelectCategory = { milestoneCategoryFilter = it },
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
                                )
                                Spacer(modifier = Modifier.height(6.dp))
                            }

                            if (pastMilestones.isNotEmpty()) {
                                item(key = "past_toggle") {
                                    PastMilestonesToggleRow(
                                        count = pastMilestones.size,
                                        expanded = showPastMilestones,
                                        onToggle = { showPastMilestones = !showPastMilestones },
                                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
                                    )
                                }
                                if (showPastMilestones) {
                                    items(pastMilestones, key = { "past_${it.id}" }) { milestone ->
                                        AcademicMilestoneCard(
                                            milestone = milestone,
                                            isLiveNow = false,
                                            isPast = true,
                                            isSelectedDate = milestone.contains(uiState.currentYear, uiState.currentMonth, uiState.selectedDay),
                                            outerPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                                            modifier = Modifier.animateItem(),
                                            onClick = {
                                                viewModel.navigateToDate(milestone.startYear, milestone.startMonth, milestone.startDay)
                                                viewModel.setTabMode(CalendarTabMode.MONTH_PLANNER)
                                            }
                                        )
                                    }
                                }
                            }

                            if (activeOrUpcomingMilestones.isEmpty() && pastMilestones.isEmpty()) {
                                item {
                                    Box(
                                        modifier = Modifier.fillMaxWidth().padding(32.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = "No academic events match this filter.",
                                            fontSize = 13.sp,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            } else {
                                items(activeOrUpcomingMilestones, key = { it.id }) { milestone ->
                                    val isLiveNow = nowYmd in milestone.startYmd..milestone.endYmd
                                    AcademicMilestoneCard(
                                        milestone = milestone,
                                        isLiveNow = isLiveNow,
                                        isNextUp = milestone.id == nextUpId,
                                        isSelectedDate = milestone.contains(uiState.currentYear, uiState.currentMonth, uiState.selectedDay),
                                        outerPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                                        modifier = Modifier.animateItem(),
                                        onClick = {
                                            viewModel.navigateToDate(milestone.startYear, milestone.startMonth, milestone.startDay)
                                            viewModel.setTabMode(CalendarTabMode.MONTH_PLANNER)
                                        }
                                    )
                                }
                            }
                        } else {
                            item {
                                CalendarMonthSection(
                                    uiState = uiState,
                                    workload = workload,
                                    viewModel = viewModel,
                                    onAddActivity = { showAddActivitySheet = true },
                                    onOpenMilestone = { detailMilestoneId = it.id }
                                )

                                Spacer(modifier = Modifier.height(10.dp))

                                LazyRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    contentPadding = PaddingValues(horizontal = 16.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    items(CalendarFilter.entries.toTypedArray()) { filter ->
                                        FilterChip(
                                            selected = uiState.selectedFilter == filter,
                                            onClick = { viewModel.setFilter(filter) },
                                            label = {
                                                Text(
                                                    "${filter.label} (${filterCount(filter)})",
                                                    maxLines = 1,
                                                    softWrap = false
                                                )
                                            },
                                            colors = FilterChipDefaults.filterChipColors(
                                                selectedContainerColor = MaterialTheme.colorScheme.primary,
                                                selectedLabelColor = MaterialTheme.colorScheme.onPrimary
                                            ),
                                            modifier = Modifier.desktopHandCursor()
                                        )
                                    }
                                }

                                Spacer(modifier = Modifier.height(8.dp))
                            }

                            if (showMilestonesInAgenda) {
                                items(selectedDayMilestones, key = { "ms_${it.id}" }) { milestone ->
                                    Box(modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp).animateItem()) {
                                        CalendarMilestoneAgendaRow(
                                            milestone = milestone,
                                            onClick = { detailMilestoneId = milestone.id }
                                        )
                                    }
                                }
                            }

                            if (showTasksInAgenda) {
                                item(key = "mobile_deadlines_header") {
                                    Box(modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) {
                                        DeadlinesSectionHeader(dateLabel = selectedDateLabel)
                                    }
                                }
                                items(selectedDayDeadlines, key = { "deadline_${it.id}" }) { task ->
                                    Box(modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp).animateItem()) {
                                        CalendarTaskAgendaRow(
                                            task = task,
                                            selectedDateLabel = selectedDateLabel,
                                            onToggleComplete = { viewModel.toggleTaskComplete(task) },
                                            onClick = { quickDetailTaskId = task.id }
                                        )
                                    }
                                }
                                item { Spacer(modifier = Modifier.height(4.dp)) }
                            }

                            if (!uiState.academicContext.isInstructionalDay &&
                                (uiState.selectedFilter == CalendarFilter.ALL || uiState.selectedFilter == CalendarFilter.LECTURES)
                            ) {
                                item {
                                    Box(modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
                                        NonInstructionalNoticeCard(phaseName = uiState.academicContext.phase.displayName)
                                    }
                                }
                            }

                            if (isSelectedViewEmpty) {
                                item {
                                    Box(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                                        EmptyDayScheduleCard(
                                            selectedDayOfWeek = uiState.selectedDayOfWeek,
                                            selectedFilter = uiState.selectedFilter
                                        )
                                    }
                                }
                            } else if (timelineItems.isNotEmpty()) {
                                items(timelineItems, key = { item ->
                                    when (item) {
                                        is CalendarTimelineItem.Lecture -> "lec_${item.entry.naturalKey}"
                                        is CalendarTimelineItem.Activity -> "act_${item.event.id}"
                                    }
                                }) { item ->
                                    Box(modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp).animateItem()) {
                                        when (item) {
                                            is CalendarTimelineItem.Lecture -> {
                                                val note = uiState.notes[item.entry.naturalKey]
                                                CalendarLectureAgendaRow(
                                                    entry = item.entry,
                                                    isInstructionalDay = uiState.academicContext.isInstructionalDay,
                                                    hasNote = note != null && note.content.isNotBlank(),
                                                    hasAlarm = note?.alarmMinutes != null,
                                                    onClick = { quickDetailLectureKey = item.entry.naturalKey }
                                                )
                                            }
                                            is CalendarTimelineItem.Activity -> {
                                                CalendarActivityAgendaRow(
                                                    event = item.event,
                                                    onClick = { detailActivityId = item.event.id }
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // Calendar-native lightweight detail dialogs
    selectedLectureForQuickDetail?.let { entry ->
        CalendarLectureQuickDetailDialog(
            entry = entry,
            selectedDateLabel = selectedDateLabel,
            isInstructionalDay = uiState.academicContext.isInstructionalDay,
            phaseName = uiState.academicContext.phase.displayName,
            note = uiState.notes[entry.naturalKey],
            onOpenInTimetable = onNavigateToTimetable,
            onEditFullDetails = {
                quickDetailLectureKey = null
                detailLectureKey = entry.naturalKey
            },
            onDismiss = { quickDetailLectureKey = null }
        )
    }

    selectedTaskForQuickDetail?.let { task ->
        CalendarTaskQuickDetailDialog(
            task = task,
            selectedDateLabel = selectedDateLabel,
            onToggleComplete = { viewModel.toggleTaskComplete(task) },
            onEdit = { editingTaskId = task.id },
            onDelete = { deleteTaskId = task.id },
            onDismiss = { quickDetailTaskId = null }
        )
    }

    selectedMilestoneForDetail?.let { milestone ->
        CalendarMilestoneDetailDialog(
            milestone = milestone,
            onDismiss = { detailMilestoneId = null }
        )
    }

    CalendarActionDialogs(
        selectedActivityForDetail = selectedActivityForDetail,
        activityToEdit = activityToEdit,
        taskToEdit = taskToEdit,
        selectedLectureForDetail = selectedLectureForDetail,
        selectedLectureNote = selectedLectureForDetail?.let { uiState.notes[it.naturalKey] },
        showAddActivitySheet = showAddActivitySheet,
        showProfileSheet = showProfileSheet,
        eventToDelete = eventToDelete,
        taskToDelete = taskToDelete,
        currentProgramme = activeProgrammeOverride?.takeIf { it.isNotBlank() } ?: uiState.currentProgramme,
        enrolledProgramme = enrolledProgrammeOverride?.takeIf { it.isNotBlank() } ?: (repository.getInitialProgramme() ?: ""),
        isPeeking = isPeeking,
        selectedDayOfWeek = uiState.selectedDayOfWeek,
        isDark = isDark,
        availableCoursePairs = availableCoursePairs,
        defaultReminderMinutes = defaultTaskLeadHours * 60,
        onDismissActivityDetail = { detailActivityId = null },
        onEditActivity = { editingActivityId = it },
        onRequestDeleteActivity = { deleteEventId = it },
        onDismissEditActivity = { editingActivityId = null },
        onSaveActivity = { viewModel.addCustomEvent(it) },
        onDismissEditTask = { editingTaskId = null },
        onSaveTask = { viewModel.saveTask(it) },
        onSaveLectureNote = { entry, text, minutes ->
            viewModel.saveNote(entry, text, minutes)
            detailLectureKey = null
        },
        onDismissLectureDetail = { detailLectureKey = null },
        onDismissAddActivity = { showAddActivitySheet = false },
        onDismissProfileSheet = { showProfileSheet = false },
        onConfirmDeleteActivity = {
            viewModel.deleteCustomEvent(it)
            deleteEventId = null
        },
        onDismissDeleteActivity = { deleteEventId = null },
        onConfirmDeleteTask = {
            viewModel.deleteTask(it)
            deleteTaskId = null
        },
        onDismissDeleteTask = { deleteTaskId = null },
        onPeekProgramme = onPeekProgramme,
        onResetToEnrolled = onResetToEnrolled,
        onSetOfficialProgramme = onSetOfficialProgramme,
        onReconfigureAcademicProfile = onReconfigureAcademicProfile,
        onSettingsClick = onSettingsClick,
        onNavigateToTimetable = onNavigateToTimetable
    )
}

@Composable
private fun CalendarModeSwitchRow(
    activeTabMode: CalendarTabMode,
    onSelectTabMode: (CalendarTabMode) -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        FilterChip(
            selected = activeTabMode == CalendarTabMode.MONTH_PLANNER,
            onClick = { onSelectTabMode(CalendarTabMode.MONTH_PLANNER) },
            label = {
                Text(
                    "Month Planner",
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            },
            leadingIcon = {
                Icon(
                    Icons.Default.CalendarMonth,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp)
                )
            },
            colors = FilterChipDefaults.filterChipColors(
                selectedContainerColor = MaterialTheme.colorScheme.primary,
                selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
                selectedLeadingIconColor = MaterialTheme.colorScheme.onPrimary
            ),
            modifier = Modifier
                .weight(1f)
                .defaultMinSize(minHeight = 48.dp)
                .desktopHandCursor()
        )

        FilterChip(
            selected = activeTabMode == CalendarTabMode.SEMESTER_MILESTONES,
            onClick = { onSelectTabMode(CalendarTabMode.SEMESTER_MILESTONES) },
            label = {
                Text(
                    "Milestones",
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            },
            leadingIcon = {
                Icon(
                    Icons.AutoMirrored.Filled.FormatListBulleted,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp)
                )
            },
            colors = FilterChipDefaults.filterChipColors(
                selectedContainerColor = MaterialTheme.colorScheme.primary,
                selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
                selectedLeadingIconColor = MaterialTheme.colorScheme.onPrimary
            ),
            modifier = Modifier
                .weight(1f)
                .defaultMinSize(minHeight = 48.dp)
                .desktopHandCursor()
        )
    }
}

@Composable
private fun DeadlinesSectionHeader(dateLabel: String) {
    val ext = LocalExtendedColors.current
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Surface(
            color = ext.dangerIcon,
            shape = CircleShape,
            modifier = Modifier.size(7.dp)
        ) {}
        Text(
            text = "Due on $dateLabel",
            fontSize = 13.sp,
            fontWeight = FontWeight.Bold,
            color = ext.dangerIcon
        )
    }
}

@Composable
private fun NonInstructionalNoticeCard(phaseName: String) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Outlined.School,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(10.dp))
            Text(
                text = "Regular lectures paused ($phaseName).",
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun EmptyDayScheduleCard(
    selectedDayOfWeek: String,
    selectedFilter: CalendarFilter = CalendarFilter.ALL
) {
    val (headline, subtitle) = when (selectedFilter) {
        CalendarFilter.TASKS ->
            "No deadlines due on $selectedDayOfWeek" to "Nothing due on this date."
        CalendarFilter.LECTURES ->
            "No classes scheduled" to "Check another weekday or switch to All."
        CalendarFilter.EVENTS ->
            "No university events" to "Switch to Milestones to browse the full academic year."
        CalendarFilter.ACTIVITIES ->
            "No personal activities" to "Tap + above to plan a study block or reminder."
        CalendarFilter.ALL ->
            "Open day on $selectedDayOfWeek" to "Tap + above to schedule a study session or personal event."
    }
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .padding(20.dp)
                .fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(
                imageVector = Icons.Outlined.Event,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.55f),
                modifier = Modifier.size(30.dp)
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = headline,
                color = MaterialTheme.colorScheme.onSurface,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = subtitle,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = 12.sp,
                textAlign = TextAlign.Center
            )
        }
    }
}
