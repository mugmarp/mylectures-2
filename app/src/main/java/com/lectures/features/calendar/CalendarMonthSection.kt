package com.lectures.features.calendar

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.outlined.Flag
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lectures.core.alarm.TaskDateTimeParser
import com.lectures.ui.LocalExtendedColors
import com.lectures.ui.MotionSpec
import com.lectures.ui.components.desktopHandCursor
import com.lectures.ui.components.desktopHoverable
import com.lectures.ui.rememberLecturesWindow
import com.lectures.ui.rememberPrefersReducedMotion
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

private val CALENDAR_WEEKDAY_HEADERS = listOf("Mo", "Tu", "We", "Th", "Fr", "Sa", "Su")
private val CALENDAR_WEEKDAY_NAMES_LOWER = listOf(
    "monday", "tuesday", "wednesday", "thursday", "friday", "saturday", "sunday"
)

private enum class DayPeriodTint {
    NONE,
    RECESS,
    ORIENTATION,
    ASSESSMENT,
    EXAMS,
    REVISION
}

@Immutable
private data class CalendarDayCellData(
    val dayNum: Int,
    val isToday: Boolean,
    val hasClasses: Boolean,
    val hasActivities: Boolean,
    val hasDeadlines: Boolean,
    val periodTint: DayPeriodTint,
    val singleDayEventCategory: MilestoneCategory?
)

@Immutable
private data class CalendarMonthGridSnapshot(
    val monthEpoch: Int,
    val firstDayOfWeekOffset: Int,
    val cells: List<CalendarDayCellData>
)

@Composable
internal fun CalendarMonthSection(
    uiState: CalendarUiState,
    workload: DayWorkload,
    viewModel: CalendarViewModel,
    onAddActivity: () -> Unit,
    onOpenMilestone: (AcademicMilestone) -> Unit
) {
    CalendarMonthGridCard(uiState = uiState, viewModel = viewModel)
    Spacer(modifier = Modifier.height(10.dp))
    CalendarLegendStrip(
        activeFilter = uiState.selectedFilter,
        onToggleFilter = { target ->
            viewModel.setFilter(if (uiState.selectedFilter == target) CalendarFilter.ALL else target)
        },
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
    )
    Spacer(modifier = Modifier.height(12.dp))
    SelectedDayHorizonCard(
        uiState = uiState,
        workload = workload,
        viewModel = viewModel,
        onAddActivity = onAddActivity,
        onOpenMilestone = onOpenMilestone
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun CalendarLegendStrip(
    activeFilter: CalendarFilter,
    onToggleFilter: (CalendarFilter) -> Unit,
    modifier: Modifier = Modifier
) {
    val ext = LocalExtendedColors.current
    FlowRow(
        modifier = modifier.testTag("calendar_legend_strip"),
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        CalendarLegendRowItem(
            color = MaterialTheme.colorScheme.primary,
            label = "Classes",
            isActive = activeFilter == CalendarFilter.LECTURES,
            onClick = { onToggleFilter(CalendarFilter.LECTURES) }
        )
        CalendarLegendRowItem(
            color = ext.dangerIcon,
            label = "Tasks",
            isActive = activeFilter == CalendarFilter.TASKS,
            onClick = { onToggleFilter(CalendarFilter.TASKS) }
        )
        CalendarLegendRowItem(
            color = ext.successIcon,
            label = "Personal",
            isActive = activeFilter == CalendarFilter.ACTIVITIES,
            onClick = { onToggleFilter(CalendarFilter.ACTIVITIES) }
        )
        CalendarLegendRowItem(
            color = MaterialTheme.colorScheme.tertiary,
            label = "University",
            isSquare = true,
            isActive = activeFilter == CalendarFilter.EVENTS,
            onClick = { onToggleFilter(CalendarFilter.EVENTS) }
        )
    }
}

@Composable
internal fun CalendarMonthGridCard(
    uiState: CalendarUiState,
    viewModel: CalendarViewModel,
    modifier: Modifier = Modifier
) {
    val windowInfo = rememberLecturesWindow()
    val reducedMotion = rememberPrefersReducedMotion()

    val monthEpoch = uiState.currentYear * 12 + uiState.currentMonth
    var prevMonthEpoch by remember { mutableIntStateOf(monthEpoch) }
    val isMonthForward = monthEpoch >= prevMonthEpoch
    SideEffect { prevMonthEpoch = monthEpoch }

    Column(modifier = modifier.fillMaxWidth()) {
        // Month Navigation Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = { viewModel.previousMonth() },
                modifier = Modifier.size(48.dp).desktopHandCursor().testTag("calendar_prev_month_btn")
            ) {
                Icon(
                    Icons.Default.ChevronLeft,
                    contentDescription = "Previous Month",
                    tint = MaterialTheme.colorScheme.onSurface
                )
            }

            AnimatedContent(
                targetState = uiState.yearMonthText to uiState.academicContext.phase.badgeLabel,
                transitionSpec = { MotionSpec.fadeTransform(reducedMotion = reducedMotion) },
                label = "calendar_month_title"
            ) { (monthText, phaseBadge) ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = monthText,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Surface(
                        shape = RoundedCornerShape(99.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant
                    ) {
                        Text(
                            text = phaseBadge,
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            }

            IconButton(
                onClick = { viewModel.nextMonth() },
                modifier = Modifier.size(48.dp).desktopHandCursor().testTag("calendar_next_month_btn")
            ) {
                Icon(
                    Icons.Default.ChevronRight,
                    contentDescription = "Next Month",
                    tint = MaterialTheme.colorScheme.onSurface
                )
            }
        }

        Spacer(modifier = Modifier.height(6.dp))

        // Days of week header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            CALENDAR_WEEKDAY_HEADERS.forEach { name ->
                Text(
                    text = name,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                    textAlign = TextAlign.Center
                )
            }
        }

        Spacer(modifier = Modifier.height(6.dp))

        val taskDaysWithDue = remember(uiState.assignments, uiState.currentMonth, uiState.currentYear) {
            val days = mutableSetOf<Int>()
            val cal = Calendar.getInstance()
            for (assignment in uiState.assignments) {
                if (assignment.completed) continue
                val dueMillis = TaskDateTimeParser.calculateDueMillis(assignment.dueDate) ?: continue
                cal.timeInMillis = dueMillis
                if (cal.get(Calendar.YEAR) == uiState.currentYear &&
                    cal.get(Calendar.MONTH) == uiState.currentMonth
                ) {
                    days.add(cal.get(Calendar.DAY_OF_MONTH))
                }
            }
            days
        }

        val classDaysWithSchedule = remember(uiState.entries) {
            uiState.entries.map { it.dayOfWeek.lowercase(Locale.ROOT) }.toSet()
        }

        val activityDaysWithSchedule = remember(uiState.customEvents) {
            uiState.customEvents.map { it.dayOfWeek.lowercase(Locale.ROOT) }.toSet()
        }

        val monthSnapshot = remember(
            monthEpoch,
            uiState.currentYear,
            uiState.currentMonth,
            uiState.daysInMonth,
            uiState.firstDayOfWeekOffset,
            uiState.todayDay,
            uiState.monthAcademicContexts,
            uiState.milestones,
            classDaysWithSchedule,
            activityDaysWithSchedule,
            taskDaysWithDue
        ) {
            val cells = List(uiState.daysInMonth) { index ->
                val dayNum = index + 1
                val weekdayLower = CALENDAR_WEEKDAY_NAMES_LOWER[(uiState.firstDayOfWeekOffset + index) % 7]
                val cellAcademic = uiState.monthAcademicContexts[dayNum]
                    ?: AcademicCalendarEngine.getAcademicContextForDate(
                        uiState.currentYear,
                        uiState.currentMonth,
                        dayNum
                    )
                val dayMilestones = uiState.milestones.filter {
                    it.contains(uiState.currentYear, uiState.currentMonth, dayNum)
                }
                // Highlight crisp single-day or short (<= 4 day, e.g., Easter) events in the top-right corner
                val prominentEvent = dayMilestones
                    .filter { it.category == MilestoneCategory.HOLIDAY || it.isHoliday || it.startYmd == it.endYmd }
                    .maxByOrNull { m ->
                        when {
                            m.category == MilestoneCategory.HOLIDAY || m.isHoliday -> 4
                            m.category == MilestoneCategory.CEREMONY -> 3
                            m.category == MilestoneCategory.DEADLINE -> 2
                            else -> 1
                        }
                    }

                val tint = when (cellAcademic.phase) {
                    AcademicPhase.EXAMINATIONS -> DayPeriodTint.EXAMS
                    AcademicPhase.MID_SEM_TESTS -> DayPeriodTint.ASSESSMENT
                    AcademicPhase.REVISION -> DayPeriodTint.REVISION
                    AcademicPhase.ORIENTATION -> DayPeriodTint.ORIENTATION
                    AcademicPhase.RECESS -> if (cellAcademic.primaryMilestone?.isHoliday == true) DayPeriodTint.EXAMS else DayPeriodTint.RECESS
                    AcademicPhase.TEACHING -> DayPeriodTint.NONE
                }

                CalendarDayCellData(
                    dayNum = dayNum,
                    isToday = uiState.todayDay == dayNum,
                    hasClasses = cellAcademic.isInstructionalDay && (weekdayLower in classDaysWithSchedule),
                    hasActivities = weekdayLower in activityDaysWithSchedule,
                    hasDeadlines = dayNum in taskDaysWithDue,
                    periodTint = tint,
                    singleDayEventCategory = prominentEvent?.let {
                        if (it.isHoliday) MilestoneCategory.HOLIDAY else it.category
                    }
                )
            }
            CalendarMonthGridSnapshot(
                monthEpoch = monthEpoch,
                firstDayOfWeekOffset = uiState.firstDayOfWeekOffset,
                cells = cells
            )
        }

        val onSelectDay: (Int) -> Unit = remember(viewModel) {
            { day -> viewModel.selectDay(day) }
        }

        val cellHeightDp = if (windowInfo.isWideWorkspace) 52.dp else 48.dp

        AnimatedContent(
            targetState = monthSnapshot,
            transitionSpec = {
                MotionSpec.directionalSlideTransform(
                    forward = isMonthForward,
                    reducedMotion = reducedMotion,
                    useFadeOnly = windowInfo.useNavigationRail
                )
            },
            contentKey = { it.monthEpoch },
            label = "calendar_month_grid_slide"
        ) { snapshot ->
            val snapshotDays = snapshot.cells.size
            val snapshotOffset = snapshot.firstDayOfWeekOffset
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                var currentDay = 1
                for (row in 0..5) {
                    if (currentDay > snapshotDays) break
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        for (col in 0..6) {
                            val cellIndex = row * 7 + col
                            if (cellIndex < snapshotOffset || currentDay > snapshotDays) {
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(cellHeightDp)
                                )
                            } else {
                                val cell = snapshot.cells[currentDay - 1]
                                CalendarDayCell(
                                    cell = cell,
                                    isSelected = cell.dayNum == uiState.selectedDay,
                                    cellHeightDp = cellHeightDp,
                                    reducedMotion = reducedMotion,
                                    onSelectDay = onSelectDay,
                                    modifier = Modifier.weight(1f)
                                )
                                currentDay++
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CalendarDayCell(
    cell: CalendarDayCellData,
    isSelected: Boolean,
    cellHeightDp: Dp,
    reducedMotion: Boolean,
    onSelectDay: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val ext = LocalExtendedColors.current
    val baseTint = when (cell.periodTint) {
        DayPeriodTint.EXAMS -> ext.dangerBg.copy(alpha = 0.65f)
        DayPeriodTint.ASSESSMENT -> ext.warningBg.copy(alpha = 0.6f)
        DayPeriodTint.REVISION -> MaterialTheme.colorScheme.tertiary.copy(alpha = 0.12f)
        DayPeriodTint.ORIENTATION -> ext.successBg.copy(alpha = 0.6f)
        DayPeriodTint.RECESS -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
        DayPeriodTint.NONE -> MaterialTheme.colorScheme.surface
    }
    val cellBg by animateColorAsState(
        targetValue = when {
            isSelected -> MaterialTheme.colorScheme.primary
            cell.isToday -> MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
            else -> baseTint
        },
        animationSpec = MotionSpec.stateTween(MotionSpec.STATE_COLOR_MS, reducedMotion),
        label = "cal_day_bg_${cell.dayNum}"
    )
    val cellTextColor by animateColorAsState(
        targetValue = when {
            isSelected -> MaterialTheme.colorScheme.onPrimary
            cell.isToday -> MaterialTheme.colorScheme.primary
            cell.periodTint == DayPeriodTint.RECESS -> MaterialTheme.colorScheme.onSurfaceVariant
            else -> MaterialTheme.colorScheme.onSurface
        },
        animationSpec = MotionSpec.stateTween(MotionSpec.STATE_COLOR_MS, reducedMotion),
        label = "cal_day_text_${cell.dayNum}"
    )

    val cornerMarkerColor = when (cell.singleDayEventCategory) {
        MilestoneCategory.HOLIDAY -> ext.dangerIcon
        MilestoneCategory.CEREMONY -> ext.successIcon
        MilestoneCategory.DEADLINE -> ext.warningIcon
        MilestoneCategory.ACADEMIC, MilestoneCategory.ASSESSMENT -> MaterialTheme.colorScheme.tertiary
        else -> null
    }

    Box(
        modifier = modifier
            .heightIn(min = 48.dp)
            .height(cellHeightDp)
            .clip(RoundedCornerShape(10.dp))
            .background(cellBg)
            .then(
                if (cell.isToday && !isSelected) {
                    Modifier.border(1.5.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(10.dp))
                } else Modifier
            )
            .desktopHandCursor()
            .desktopHoverable(
                enabled = !isSelected,
                hoverContainerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.08f)
            )
            .clickable { onSelectDay(cell.dayNum) }
    ) {
        // Tiny top-right square marker exclusively for single-day / holiday university events
        if (cornerMarkerColor != null) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 5.dp, end = 5.dp)
                    .size(5.dp)
                    .background(
                        if (isSelected) MaterialTheme.colorScheme.onPrimary else cornerMarkerColor,
                        RoundedCornerShape(1.5.dp)
                    )
            )
        }

        Column(
            modifier = Modifier.align(Alignment.Center),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Text(
                text = "${cell.dayNum}",
                fontSize = 13.sp,
                fontWeight = if (isSelected || cell.isToday) FontWeight.Bold else FontWeight.Medium,
                color = cellTextColor
            )

            // Bottom dot row strictly for actionable day items (max 3 distinct dots)
            if (cell.hasClasses || cell.hasActivities || cell.hasDeadlines) {
                Spacer(modifier = Modifier.height(3.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(2.5.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val selectedColor = MaterialTheme.colorScheme.onPrimary
                    if (cell.hasClasses) {
                        CalendarDot(color = if (isSelected) selectedColor else MaterialTheme.colorScheme.primary)
                    }
                    if (cell.hasDeadlines) {
                        CalendarDot(color = if (isSelected) selectedColor else ext.dangerIcon)
                    }
                    if (cell.hasActivities) {
                        CalendarDot(color = if (isSelected) selectedColor else ext.successIcon)
                    }
                }
            }
        }
    }
}

@Composable
internal fun SelectedDayHorizonCard(
    uiState: CalendarUiState,
    workload: DayWorkload,
    viewModel: CalendarViewModel,
    onAddActivity: (() -> Unit)? = null,
    onOpenMilestone: ((AcademicMilestone) -> Unit)? = null,
    modifier: Modifier = Modifier,
    horizontalPadding: Dp = 16.dp
) {
    val ext = LocalExtendedColors.current
    val monthName = remember(uiState.currentMonth) {
        SimpleDateFormat("MMM", Locale.getDefault()).format(
            Calendar.getInstance().apply { set(Calendar.MONTH, uiState.currentMonth) }.time
        )
    }

    Card(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = horizontalPadding),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, ext.borderSubtle.copy(alpha = 0.7f))
    ) {
        Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "${uiState.selectedDayOfWeek.take(3)}, $monthName ${uiState.selectedDay}",
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    val summaryLine = buildList {
                        if (workload.lectureCount > 0) add("${workload.lectureCount} class${if (workload.lectureCount > 1) "es" else ""} (${workload.totalHoursText})")
                        if (workload.deadlineCount > 0) add("${workload.deadlineCount} due")
                        if (workload.activityCount > 0) add("${workload.activityCount} personal")
                        if (isEmpty()) add(uiState.academicContext.phase.badgeLabel)
                    }.joinToString(" · ")
                    Text(
                        text = summaryLine,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        color = if (workload.deadlineCount > 0) ext.dangerIcon else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = { viewModel.previousDay() },
                        modifier = Modifier.size(48.dp).desktopHandCursor()
                    ) {
                        Icon(
                            Icons.Default.ChevronLeft,
                            contentDescription = "Previous Day",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    IconButton(
                        onClick = { viewModel.nextDay() },
                        modifier = Modifier.size(48.dp).desktopHandCursor()
                    ) {
                        Icon(
                            Icons.Default.ChevronRight,
                            contentDescription = "Next Day",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    if (onAddActivity != null) {
                        FilledTonalIconButton(
                            onClick = onAddActivity,
                            modifier = Modifier
                                .size(48.dp)
                                .desktopHandCursor()
                                .testTag("calendar_inline_add_btn"),
                            colors = IconButtonDefaults.filledTonalIconButtonColors(
                                containerColor = MaterialTheme.colorScheme.primary,
                                contentColor = MaterialTheme.colorScheme.onPrimary
                            )
                        ) {
                            Icon(
                                Icons.Default.Add,
                                contentDescription = "Schedule Activity",
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
            }

            uiState.academicContext.primaryMilestone?.let { milestone ->
                Spacer(modifier = Modifier.height(8.dp))
                val accent = calendarMilestoneColor(milestone)
                val isPublicHoliday = milestone.category == MilestoneCategory.HOLIDAY || milestone.isHoliday
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = if (isPublicHoliday) ext.dangerBg else accent.copy(alpha = 0.08f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .let { mod ->
                            if (onOpenMilestone != null) {
                                mod.minimumInteractiveComponentSize()
                                    .clip(RoundedCornerShape(10.dp))
                                    .desktopHandCursor()
                                    .clickable { onOpenMilestone(milestone) }
                            } else {
                                mod.clip(RoundedCornerShape(10.dp))
                            }
                        }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Flag,
                            contentDescription = null,
                            tint = accent,
                            modifier = Modifier.size(14.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = milestone.title,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (isPublicHoliday) ext.dangerText else MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        if (milestone.status != MilestoneStatus.CONFIRMED) {
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = milestone.status.badgeLabel,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = ext.warningText
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CalendarDot(color: Color) {
    Box(
        modifier = Modifier
            .size(4.5.dp)
            .background(color, CircleShape)
    )
}
