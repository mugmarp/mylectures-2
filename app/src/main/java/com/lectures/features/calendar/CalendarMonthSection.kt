package com.lectures.features.calendar

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.outlined.Flag
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.School
import androidx.compose.material.icons.outlined.TaskAlt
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
import androidx.compose.ui.graphics.vector.ImageVector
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

@Immutable
private data class CalendarDayCellData(
    val dayNum: Int,
    val isToday: Boolean,
    val hasClasses: Boolean,
    val hasActivities: Boolean,
    val hasDeadlines: Boolean,
    val hasMilestone: Boolean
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
    viewModel: CalendarViewModel
) {
    CalendarMonthGridCard(uiState = uiState, viewModel = viewModel)
    Spacer(modifier = Modifier.height(14.dp))
    SelectedDayHorizonCard(uiState = uiState, workload = workload, viewModel = viewModel)
}

@Composable
internal fun CalendarMonthGridCard(
    uiState: CalendarUiState,
    viewModel: CalendarViewModel,
    modifier: Modifier = Modifier
) {
    val windowInfo = rememberLecturesWindow()
    val reducedMotion = rememberPrefersReducedMotion()
    val useCompactDesktopCells = windowInfo.isTablet

    val monthEpoch = uiState.currentYear * 12 + uiState.currentMonth
    var prevMonthEpoch by remember { mutableIntStateOf(monthEpoch) }
    val isMonthForward = monthEpoch >= prevMonthEpoch
    SideEffect { prevMonthEpoch = monthEpoch }

    Column(modifier = modifier.fillMaxWidth()) {
        // Month Navigation Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 6.dp),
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
                targetState = uiState.yearMonthText to uiState.academicContext.phase.displayName,
                transitionSpec = { MotionSpec.fadeTransform(reducedMotion = reducedMotion) },
                label = "calendar_month_title"
            ) { (monthText, phaseName) ->
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = monthText,
                        fontSize = 19.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = phaseName,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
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

        Spacer(modifier = Modifier.height(8.dp))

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
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                    textAlign = TextAlign.Center
                )
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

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
                CalendarDayCellData(
                    dayNum = dayNum,
                    isToday = uiState.todayDay == dayNum,
                    hasClasses = cellAcademic.isInstructionalDay && (weekdayLower in classDaysWithSchedule),
                    hasActivities = weekdayLower in activityDaysWithSchedule,
                    hasDeadlines = dayNum in taskDaysWithDue,
                    hasMilestone = cellAcademic.primaryMilestone != null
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

        val cellHeightDp = when {
            windowInfo.isWideWorkspace -> 54.dp
            useCompactDesktopCells -> 50.dp
            else -> 50.dp
        }

        // Calendar Grid with directional month transition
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
                verticalArrangement = Arrangement.spacedBy(6.dp)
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
    val cellBg by animateColorAsState(
        targetValue = when {
            isSelected -> MaterialTheme.colorScheme.primary
            cell.isToday -> MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
            else -> MaterialTheme.colorScheme.surfaceVariant
        },
        animationSpec = MotionSpec.stateTween(MotionSpec.STATE_COLOR_MS, reducedMotion),
        label = "cal_day_bg_${cell.dayNum}"
    )
    val cellTextColor by animateColorAsState(
        targetValue = when {
            isSelected -> MaterialTheme.colorScheme.onPrimary
            cell.isToday -> MaterialTheme.colorScheme.primary
            else -> MaterialTheme.colorScheme.onSurface
        },
        animationSpec = MotionSpec.stateTween(MotionSpec.STATE_COLOR_MS, reducedMotion),
        label = "cal_day_text_${cell.dayNum}"
    )

    Box(
        modifier = modifier
            .heightIn(min = 48.dp)
            .height(cellHeightDp)
            .clip(RoundedCornerShape(10.dp))
            .background(cellBg)
            .then(
                if (cell.isToday && !isSelected) {
                    Modifier.border(
                        1.5.dp,
                        MaterialTheme.colorScheme.primary,
                        RoundedCornerShape(10.dp)
                    )
                } else Modifier
            )
            .desktopHandCursor()
            .desktopHoverable(
                enabled = !isSelected,
                hoverContainerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.08f)
            )
            .clickable { onSelectDay(cell.dayNum) },
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Text(
                text = "${cell.dayNum}",
                fontSize = 13.sp,
                fontWeight = if (isSelected || cell.isToday) FontWeight.Bold else FontWeight.Medium,
                color = cellTextColor
            )

            if (cell.hasClasses || cell.hasActivities || cell.hasDeadlines || cell.hasMilestone) {
                Spacer(modifier = Modifier.height(2.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val selectedDotColor = MaterialTheme.colorScheme.onPrimary
                    if (cell.hasDeadlines) {
                        CalendarDot(color = if (isSelected) selectedDotColor else ext.dangerIcon)
                    }
                    if (cell.hasClasses) {
                        CalendarDot(color = if (isSelected) selectedDotColor else MaterialTheme.colorScheme.primary)
                    }
                    if (cell.hasActivities) {
                        CalendarDot(color = if (isSelected) selectedDotColor else ext.successIcon)
                    }
                    if (cell.hasMilestone && !cell.hasClasses && !cell.hasDeadlines) {
                        CalendarDot(color = if (isSelected) selectedDotColor else MaterialTheme.colorScheme.tertiary)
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
    modifier: Modifier = Modifier,
    horizontalPadding: Dp = 20.dp
) {
    val ext = LocalExtendedColors.current
    // Selected Day Academic Horizon Card
    Card(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = horizontalPadding),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    val monthName = remember(uiState.currentMonth) {
                        SimpleDateFormat("MMM", Locale.getDefault()).format(
                            Calendar.getInstance().apply { set(Calendar.MONTH, uiState.currentMonth) }.time
                        )
                    }
                    Text(
                        text = "${uiState.selectedDayOfWeek}, $monthName ${uiState.selectedDay}",
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = "${uiState.academicContext.semesterLabel} • ${uiState.academicContext.weekLabel}",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary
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
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    IconButton(
                        onClick = { viewModel.nextDay() },
                        modifier = Modifier.size(48.dp).desktopHandCursor()
                    ) {
                        Icon(
                            Icons.Default.ChevronRight,
                            contentDescription = "Next Day",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            uiState.academicContext.primaryMilestone?.let { milestone ->
                Spacer(modifier = Modifier.height(10.dp))
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = if (milestone.isHoliday) {
                        ext.dangerBg
                    } else {
                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Flag,
                            contentDescription = null,
                            tint = if (milestone.isHoliday) ext.dangerIcon else MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Column {
                            Text(
                                text = milestone.title,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (milestone.isHoliday) ext.dangerText else MaterialTheme.colorScheme.primary
                            )
                            Text(
                                text = milestone.description,
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                WorkloadPill(
                    label = "Classes",
                    value = if (workload.lectureCount > 0) "${workload.lectureCount} (${workload.totalHoursText})" else "None",
                    icon = Icons.Outlined.School,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.weight(1f)
                )

                WorkloadPill(
                    label = "Deadlines",
                    value = if (workload.deadlineCount > 0) "${workload.deadlineCount} Due" else "None",
                    icon = Icons.Outlined.TaskAlt,
                    color = if (workload.deadlineCount > 0) ext.dangerIcon else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f)
                )

                WorkloadPill(
                    label = "Activities",
                    value = if (workload.activityCount > 0) "${workload.activityCount}" else "0",
                    icon = Icons.Outlined.Schedule,
                    color = ext.successIcon,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
private fun WorkloadPill(
    label: String,
    value: String,
    icon: ImageVector,
    color: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = color,
                modifier = Modifier.size(16.dp)
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = value,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = label,
                fontSize = 10.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun CalendarDot(color: Color) {
    Box(
        modifier = Modifier
            .size(4.dp)
            .background(color, CircleShape)
    )
}
