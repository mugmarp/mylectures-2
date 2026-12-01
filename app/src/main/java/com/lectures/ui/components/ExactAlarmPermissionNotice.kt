package com.lectures.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.lectures.core.util.NotificationPermissionHelper
import com.lectures.ui.LocalExtendedColors

/**
 * Compact inline notice shown inside alarm/reminder pickers when Android 12+/14+
 * exact alarm permission is denied, giving students a 1-tap path to OS Settings.
 */
@Composable
fun ExactAlarmPermissionNotice(
    visible: Boolean = true,
    modifier: Modifier = Modifier
) {
    if (!visible) return
    val context = LocalContext.current
    var canScheduleExact by remember(context) {
        mutableStateOf(NotificationPermissionHelper.canScheduleExactAlarms(context))
    }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        canScheduleExact = NotificationPermissionHelper.canScheduleExactAlarms(context)
    }
    if (canScheduleExact) return

    val ext = LocalExtendedColors.current
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = ext.warningBg,
        border = BorderStroke(1.dp, ext.warningBorder.copy(alpha = 0.55f)),
        modifier = modifier
            .fillMaxWidth()
            .testTag("exact_alarm_permission_notice")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = Icons.Outlined.Schedule,
                contentDescription = null,
                tint = ext.warningIcon,
                modifier = Modifier.size(18.dp)
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Exact alarms are off",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = ext.warningText
                )
                Text(
                    text = "Alerts may ring a few minutes late until enabled in Settings.",
                    fontSize = 11.sp,
                    lineHeight = 14.sp,
                    color = ext.warningText.copy(alpha = 0.88f)
                )
            }
            Spacer(modifier = Modifier.width(2.dp))
            TextButton(
                onClick = { NotificationPermissionHelper.openExactAlarmSettings(context) },
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                modifier = Modifier
                    .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                    .desktopHandCursor()
                    .testTag("exact_alarm_allow_button")
            ) {
                Text(
                    text = "Allow",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = ext.warningText
                )
            }
        }
    }
}
