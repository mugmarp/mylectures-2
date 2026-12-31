package com.lectures.features.calendar

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.History
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lectures.ui.LocalExtendedColors
import com.lectures.ui.MotionSpec
import com.lectures.ui.components.desktopHandCursor
import com.lectures.ui.components.desktopHoverable
import com.lectures.ui.rememberPrefersReducedMotion
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

internal enum class MilestoneSemesterFilter(val label: String) {
    ALL("All Year"),
    SEM1("Sem 1"),
    SEM2("Sem 2")
}

internal enum class MilestoneCategoryFilter(val label: String) {
    ALL("All"),
    ASSESSMENTS("Exams & Tests"),
    DEADLINES("Deadlines"),
    HOLIDAYS("Holidays"),
    ACADEMIC("Academic")
}

internal fun milestoneBelongsToSemester(milestone: AcademicMilestone, semester: MilestoneSemesterFilter): Boolean {
    if (semester == MilestoneSemesterFilter.ALL) return true
    val isSem2 = milestone.id.startsWith("sem2_") || milestone.startYmd >= 20270123
    return when (semester) {
        MilestoneSemesterFilter.SEM1 -> !isSem2
        MilestoneSemesterFilter.SEM2 -> isSem2
        MilestoneSemesterFilter.ALL -> true
    }
}

internal fun milestoneMatchesCategory(milestone: AcademicMilestone, filter: MilestoneCategoryFilter): Boolean {
    return when (filter) {
        MilestoneCategoryFilter.ALL -> true
        MilestoneCategoryFilter.ASSESSMENTS -> milestone.category == MilestoneCategory.ASSESSMENT ||
            milestone.phase == AcademicPhase.EXAMINATIONS ||
            milestone.phase == AcademicPhase.MID_SEM_TESTS ||
            milestone.phase == AcademicPhase.REVISION
        MilestoneCategoryFilter.DEADLINES -> milestone.category == MilestoneCategory.DEADLINE
        MilestoneCategoryFilter.HOLIDAYS -> milestone.category == MilestoneCategory.HOLIDAY ||
            milestone.category == MilestoneCategory.BREAK ||
            milestone.isHoliday
        MilestoneCategoryFilter.ACADEMIC -> milestone.category == MilestoneCategory.ACADEMIC ||
            milestone.category == MilestoneCategory.CEREMONY
    }
}

@Composable
internal fun MilestonesFilterHeader(
    academicYear: String,
    selectedSemester: MilestoneSemesterFilter,
    selectedCategory: MilestoneCategoryFilter,
    totalShown: Int,
    onSelectSemester: (MilestoneSemesterFilter) -> Unit,
    onSelectCategory: (MilestoneCategoryFilter) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "$academicYear Timeline",
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = "$totalShown event${if (totalShown == 1) "" else "s"}",
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        Spacer(modifier = Modifier.height(10.dp))

        // Compact semester segmented row
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier.padding(3.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                MilestoneSemesterFilter.entries.forEach { sem ->
                    val selected = sem == selectedSemester
                    Surface(
                        shape = RoundedCornerShape(9.dp),
                        color = if (selected) MaterialTheme.colorScheme.surface else androidx.compose.ui.graphics.Color.Transparent,
                        shadowElevation = if (selected) 1.dp else 0.dp,
                        modifier = Modifier
                            .weight(1f)
                            .defaultMinSize(minHeight = 40.dp)
                            .minimumInteractiveComponentSize()
                            .clip(RoundedCornerShape(9.dp))
                            .desktopHandCursor()
                            .clickable { onSelectSemester(sem) }
                            .testTag("milestone_sem_${sem.name.lowercase(Locale.ROOT)}")
                    ) {
                        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(vertical = 8.dp)) {
                            Text(
                                text = sem.label,
                                fontSize = 12.5.sp,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            items(MilestoneCategoryFilter.entries) { filter ->
                val selected = filter == selectedCategory
                FilterChip(
                    selected = selected,
                    onClick = { onSelectCategory(filter) },
                    label = { Text(filter.label, fontSize = 12.sp, maxLines = 1, softWrap = false) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = MaterialTheme.colorScheme.primary,
                        selectedLabelColor = MaterialTheme.colorScheme.onPrimary
                    ),
                    modifier = Modifier.desktopHandCursor()
                )
            }
        }
    }
}

@Composable
internal fun PastMilestonesToggleRow(
    count: Int,
    expanded: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
        modifier = modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 48.dp)
            .clip(RoundedCornerShape(12.dp))
            .desktopHandCursor()
            .clickable(onClick = onToggle)
            .testTag("milestones_past_toggle")
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    Icons.Outlined.History,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = if (expanded) "Hide past events ($count)" else "Show past events ($count)",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Icon(
                imageVector = if (expanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                contentDescription = if (expanded) "Collapse" else "Expand",
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
internal fun AcademicMilestoneCard(
    milestone: AcademicMilestone,
    isLiveNow: Boolean,
    isNextUp: Boolean = false,
    isSelectedDate: Boolean,
    isPast: Boolean = false,
    modifier: Modifier = Modifier,
    outerPadding: PaddingValues = PaddingValues(horizontal = 20.dp, vertical = 4.dp),
    onClick: () -> Unit
) {
    var expanded by remember(milestone.id) { mutableStateOf(isLiveNow || isNextUp) }
    val reducedMotion = rememberPrefersReducedMotion()
    val ext = LocalExtendedColors.current
    val accent = calendarMilestoneColor(milestone)

    val monthShort = remember(milestone.startMonth) {
        SimpleDateFormat("MMM", Locale.getDefault()).format(
            Calendar.getInstance().apply { set(Calendar.MONTH, milestone.startMonth) }.time
        ).uppercase(Locale.ROOT)
    }

    val containerColor by animateColorAsState(
        targetValue = when {
            isLiveNow -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.36f)
            isNextUp -> MaterialTheme.colorScheme.surface
            isPast -> ext.surfaceCard.copy(alpha = 0.65f)
            else -> MaterialTheme.colorScheme.surface
        },
        animationSpec = MotionSpec.stateTween(MotionSpec.STATE_COLOR_MS, reducedMotion),
        label = "milestone_bg"
    )

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .padding(outerPadding)
            .clip(RoundedCornerShape(14.dp))
            .desktopHoverable()
            .desktopHandCursor()
            .clickable { expanded = !expanded },
        shape = RoundedCornerShape(14.dp),
        color = containerColor,
        border = when {
            isLiveNow -> BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary)
            isNextUp -> BorderStroke(1.2.dp, accent.copy(alpha = 0.55f))
            isSelectedDate -> BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            else -> BorderStroke(1.dp, ext.borderSubtle.copy(alpha = 0.65f))
        }
    ) {
        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Compact left date badge
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = accent.copy(alpha = if (isPast) 0.08f else 0.13f),
                    modifier = Modifier.width(52.dp)
                ) {
                    Column(
                        modifier = Modifier.padding(vertical = 6.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = monthShort,
                            fontSize = 9.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (isPast) MaterialTheme.colorScheme.onSurfaceVariant else accent,
                            letterSpacing = 0.4.sp
                        )
                        Text(
                            text = "${milestone.startDay}",
                            fontSize = 16.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = if (isPast) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                            lineHeight = 18.sp
                        )
                    }
                }

                Spacer(modifier = Modifier.width(12.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .background(accent, CircleShape)
                        )
                        Text(
                            text = milestone.displayBadgeLabel.uppercase(Locale.ROOT),
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (isPast) MaterialTheme.colorScheme.onSurfaceVariant else accent,
                            maxLines = 1,
                            softWrap = false
                        )
                        if (isLiveNow) {
                            Surface(shape = RoundedCornerShape(5.dp), color = ext.successBg) {
                                Text(
                                    text = "Now",
                                    fontSize = 9.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = ext.successText,
                                    modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                                )
                            }
                        } else if (isNextUp) {
                            Surface(shape = RoundedCornerShape(5.dp), color = MaterialTheme.colorScheme.primaryContainer) {
                                Text(
                                    text = "Next up",
                                    fontSize = 9.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                                )
                            }
                        } else if (milestone.status != MilestoneStatus.CONFIRMED) {
                            Surface(shape = RoundedCornerShape(5.dp), color = ext.warningBg) {
                                Text(
                                    text = milestone.status.badgeLabel,
                                    fontSize = 9.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = ext.warningText,
                                    modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(2.dp))

                    Text(
                        text = milestone.title,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = if (isPast) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                        maxLines = if (expanded) 3 else 1,
                        overflow = TextOverflow.Ellipsis
                    )

                    Text(
                        text = milestone.dateDisplay,
                        fontSize = 11.5.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Icon(
                    imageVector = if (expanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                    contentDescription = if (expanded) "Collapse details" else "Expand details",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp)
                )
            }

            AnimatedVisibility(visible = expanded) {
                Column(modifier = Modifier.padding(top = 8.dp, start = 64.dp)) {
                    Text(
                        text = milestone.description,
                        fontSize = 12.5.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        lineHeight = 18.sp
                    )
                    if (!milestone.sourceRef.isNullOrBlank()) {
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "Source: ${milestone.sourceRef}",
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f)
                        )
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    TextButton(
                        onClick = onClick,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                        modifier = Modifier.defaultMinSize(minHeight = 48.dp).desktopHandCursor()
                    ) {
                        Icon(
                            Icons.Outlined.CalendarMonth,
                            contentDescription = null,
                            modifier = Modifier.size(15.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Open in Month Planner", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }
}
