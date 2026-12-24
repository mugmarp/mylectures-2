package com.lectures.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.outlined.BeachAccess
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.EditNote
import androidx.compose.material.icons.outlined.EventAvailable
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lectures.features.calendar.AcademicPhase
import com.lectures.features.calendar.DayAcademicContext
import com.lectures.ui.LocalExtendedColors
import com.lectures.ui.contrastOnColor

@Composable
fun AcademicPhaseCountdownCard(
    academicContext: DayAcademicContext,
    modifier: Modifier = Modifier,
    onViewCalendar: (() -> Unit)? = null
) {
    val countdown = academicContext.countdown
    val (containerColor, icon) = phaseColorsAndIcon(academicContext.phase)
    val contentColor = contrastOnColor(containerColor)

    val daysText = countdown?.daysLabel ?: countdown?.daysRemaining?.let { days ->
        when {
            days < 0 -> null
            days == 0 -> "Today"
            days == 1 -> "Tomorrow"
            else -> "in $days days"
        }
    }

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = containerColor,
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp)
            .testTag("academic_phase_countdown_card")
    ) {
        Column(modifier = Modifier.padding(20.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = contentColor.copy(alpha = 0.16f)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            tint = contentColor,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = countdown?.badge ?: academicContext.phase.badgeLabel.uppercase(),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = contentColor,
                            letterSpacing = 0.6.sp
                        )
                    }
                }

                if (daysText != null) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = contentColor.copy(alpha = 0.16f)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Schedule,
                                contentDescription = null,
                                tint = contentColor,
                                modifier = Modifier.size(13.dp)
                            )
                            Text(
                                text = daysText,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = contentColor
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            Text(
                text = countdown?.title ?: academicContext.phase.displayName,
                fontSize = 21.sp,
                lineHeight = 26.sp,
                fontWeight = FontWeight.Bold,
                color = contentColor
            )

            Spacer(modifier = Modifier.height(6.dp))

            Text(
                text = countdown?.subtitle ?: "Regular teaching lectures are currently paused.",
                fontSize = 13.sp,
                lineHeight = 18.sp,
                color = contentColor.copy(alpha = 0.88f)
            )

            if (onViewCalendar != null) {
                Spacer(modifier = Modifier.height(12.dp))
                TextButton(
                    onClick = onViewCalendar,
                    colors = ButtonDefaults.textButtonColors(
                        containerColor = contentColor.copy(alpha = 0.16f),
                        contentColor = contentColor
                    ),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .defaultMinSize(minHeight = 48.dp)
                        .desktopHandCursor()
                        .testTag("academic_phase_calendar_btn")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.CalendarMonth,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "View Academic Calendar",
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 13.sp
                    )
                }
            }
        }
    }
}

@Composable
fun AcademicPhaseCompactStrip(
    academicContext: DayAcademicContext,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null
) {
    val ext = LocalExtendedColors.current
    val accent = MaterialTheme.colorScheme.primary
    val countdown = academicContext.countdown
    val daysSuffix = countdown?.daysLabel?.let { " · $it" }
        ?: countdown?.daysRemaining?.takeIf { it >= 0 }?.let { d ->
            when (d) {
                0 -> " · Today"
                1 -> " · Tomorrow"
                else -> " · in ${d}d"
            }
        } ?: ""

    val rowModifier = modifier
        .clip(RoundedCornerShape(12.dp))
        .background(accent.copy(alpha = 0.08f))
        .then(
            if (onClick != null) {
                Modifier
                    .defaultMinSize(minHeight = 48.dp)
                    .clickable(onClick = onClick)
                    .desktopHandCursor()
            } else Modifier
        )
        .padding(horizontal = 12.dp, vertical = 8.dp)

    Row(
        modifier = rowModifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Surface(
            shape = RoundedCornerShape(8.dp),
            color = accent
        ) {
            Text(
                text = academicContext.phase.badgeLabel.uppercase(),
                fontSize = 10.sp,
                fontWeight = FontWeight.ExtraBold,
                color = contrastOnColor(accent),
                modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
            )
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = (countdown?.title ?: academicContext.phase.displayName) + daysSuffix,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                color = ext.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = countdown?.subtitle ?: "Regular lectures are paused.",
                fontSize = 11.5.sp,
                color = ext.textMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
fun PreExamCountdownStrip(
    academicContext: DayAcademicContext,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null
) {
    val countdown = academicContext.countdown ?: return
    val ext = LocalExtendedColors.current
    val cs = MaterialTheme.colorScheme
    val rowModifier = modifier
        .fillMaxWidth()
        .clip(RoundedCornerShape(14.dp))
        .background(cs.errorContainer.copy(alpha = 0.7f))
        .then(
            if (onClick != null) {
                Modifier
                    .defaultMinSize(minHeight = 48.dp)
                    .clickable(onClick = onClick)
                    .desktopHandCursor()
            } else Modifier
        )
        .padding(horizontal = 14.dp, vertical = 10.dp)
        .testTag("pre_exam_countdown_strip")

    Row(
        modifier = rowModifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Icon(
            imageVector = Icons.Outlined.EditNote,
            contentDescription = null,
            tint = cs.error,
            modifier = Modifier.size(18.dp)
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = countdown.title,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                color = ext.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = countdown.subtitle,
                fontSize = 11.5.sp,
                color = ext.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Surface(
            shape = RoundedCornerShape(8.dp),
            color = cs.error
        ) {
            Text(
                text = countdown.badge,
                fontSize = 10.sp,
                fontWeight = FontWeight.ExtraBold,
                color = contrastOnColor(cs.error),
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
            )
        }
    }
}

@Composable
fun VacantRoomsPhaseNotice(
    academicContext: DayAcademicContext,
    modifier: Modifier = Modifier
) {
    val ext = LocalExtendedColors.current
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = ext.warningBg,
        border = BorderStroke(1.dp, ext.warningBorder),
        modifier = modifier
            .fillMaxWidth()
            .testTag("vacant_rooms_phase_notice")
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = Icons.Outlined.Info,
                contentDescription = null,
                tint = ext.warningIcon,
                modifier = Modifier.size(16.dp)
            )
            Text(
                text = "${academicContext.phase.displayName}: Showing standard teaching timetable occupancy; rooms may differ during breaks or exams.",
                fontSize = 12.sp,
                lineHeight = 16.sp,
                color = ext.warningText,
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
private fun phaseColorsAndIcon(phase: AcademicPhase): Pair<Color, ImageVector> {
    val ext = LocalExtendedColors.current
    val cs = MaterialTheme.colorScheme
    return when (phase) {
        AcademicPhase.EXAMINATIONS -> cs.error to Icons.Outlined.EditNote
        AcademicPhase.REVISION -> cs.tertiary to Icons.AutoMirrored.Outlined.MenuBook
        AcademicPhase.RECESS -> cs.secondary to Icons.Outlined.BeachAccess
        AcademicPhase.ORIENTATION -> ext.successIcon to Icons.Outlined.EventAvailable
        AcademicPhase.TEACHING, AcademicPhase.MID_SEM_TESTS -> cs.primary to Icons.Outlined.CalendarMonth
    }
}
