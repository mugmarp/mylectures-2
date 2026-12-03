package com.lectures.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.lectures.TimetableApplication
import com.lectures.features.onboarding.CLINICAL_PROGRAMMES
import com.lectures.features.onboarding.FACULTIES
import com.lectures.features.onboarding.Programme
import com.lectures.features.onboarding.extractGroupYear
import com.lectures.features.onboarding.formatTrackDisplayName
import com.lectures.features.onboarding.searchAcademicCatalog
import com.lectures.features.timetable.domain.TimetableEntry
import com.lectures.features.timetable.domain.TimetableMatcher
import com.lectures.ui.LocalExtendedColors
import com.lectures.ui.rememberDialogEntranceModifier
import com.lectures.ui.rememberLecturesWindow
import com.lectures.ui.rememberPrefersReducedMotion
import kotlinx.coroutines.flow.flowOf

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun QuickChangeProgrammeDialog(
    viewingProgramme: String,
    enrolledProgramme: String,
    isPeeking: Boolean,
    isDark: Boolean,
    onDismiss: () -> Unit,
    onPeekSelected: (String) -> Unit = {},
    onProgrammeSelected: (String) -> Unit,
    onOpenFullReconfigure: () -> Unit,
    entryCounts: Map<String, Int>? = null,
    sampleEntries: List<TimetableEntry>? = null
) {
    val context = LocalContext.current
    val repository = (context.applicationContext as? TimetableApplication)?.repository
    val liveEntries by (repository?.getAllEntries() ?: flowOf(emptyList()))
        .collectAsState(initial = emptyList())
    val activeEntries = sampleEntries ?: liveEntries

    val effectiveActive = viewingProgramme.ifBlank { enrolledProgramme }
    val currentProgCode = effectiveActive.substringBefore(" ").trim()
    val parsedCurrent = remember(effectiveActive) { TimetableMatcher.parseGroupParts(effectiveActive) }
    val initialYear = parsedCurrent?.year?.ifBlank { "I" } ?: "I"

    val initialFaculty = remember(currentProgCode) {
        FACULTIES.find { f -> f.programmes.any { it.code.equals(currentProgCode, ignoreCase = true) } }
            ?: FACULTIES.first()
    }
    val initialProg = remember(initialFaculty, currentProgCode) {
        initialFaculty.programmes.find { it.code.equals(currentProgCode, ignoreCase = true) }
            ?: initialFaculty.programmes.first()
    }
    val initialSelectedYear = remember(initialProg, initialYear) {
        if (initialYear in initialProg.defaultYears) initialYear else initialProg.defaultYears.firstOrNull() ?: "I"
    }
    val initialTracksForYear = initialProg.tracks[initialSelectedYear].orEmpty()
    val initialSelectedTrack = remember(initialTracksForYear, parsedCurrent) {
        val found = initialTracksForYear.find { track ->
            parsedCurrent != null && (
                track.equals(parsedCurrent.subject, ignoreCase = true) ||
                    parsedCurrent.subject.contains(track, ignoreCase = true) ||
                    track.contains(parsedCurrent.subject, ignoreCase = true) ||
                    (parsedCurrent.subject.startsWith("BIOLOG") && track.startsWith("BIOLOG"))
                )
        }
        found ?: initialTracksForYear.firstOrNull().orEmpty()
    }

    var selectedFacultyId by remember { mutableStateOf(initialFaculty.id) }
    var selectedProgrammeCode by remember { mutableStateOf(initialProg.code) }
    var selectedYear by remember { mutableStateOf(initialSelectedYear) }
    var selectedTrack by remember { mutableStateOf(initialSelectedTrack) }
    var quickSearchQuery by remember { mutableStateOf("") }

    val selectedFaculty = remember(selectedFacultyId) {
        FACULTIES.find { it.id == selectedFacultyId } ?: FACULTIES.first()
    }
    val selectedProgramme = remember(selectedFaculty, selectedProgrammeCode) {
        selectedFaculty.programmes.find { it.code == selectedProgrammeCode } ?: selectedFaculty.programmes.first()
    }
    val tracksForYear = remember(selectedProgramme, selectedYear) {
        selectedProgramme.tracks[selectedYear] ?: emptyList()
    }

    val selectYearAndTrack: (Programme, String) -> Unit = { prog, yr ->
        selectedYear = yr
        val tracks = prog.tracks[yr].orEmpty()
        selectedTrack = if (selectedTrack in tracks) selectedTrack else tracks.firstOrNull().orEmpty()
    }

    val selectProgramme: (Programme) -> Unit = { prog ->
        selectedProgrammeCode = prog.code
        val nextYear = if (selectedYear in prog.defaultYears) {
            selectedYear
        } else {
            prog.defaultYears.firstOrNull() ?: "I"
        }
        selectYearAndTrack(prog, nextYear)
    }

    val liveCohortCounts by remember(repository, selectedProgramme.code) {
        repository?.getCohortCounts(selectedProgramme.code) ?: flowOf(emptyMap())
    }.collectAsState(initial = emptyMap())

    val selectedClassGroup = remember(selectedProgramme, selectedYear, selectedTrack, tracksForYear) {
        if (tracksForYear.isEmpty()) {
            "${selectedProgramme.code} $selectedYear"
        } else if (selectedProgramme.code == "HEAP") {
            "${selectedProgramme.code} $selectedTrack"
        } else {
            "${selectedProgramme.code} $selectedTrack $selectedYear"
        }
    }

    val quickSearchResults = remember(quickSearchQuery) {
        searchAcademicCatalog(quickSearchQuery)
    }

    var facultyDropdownExpanded by remember { mutableStateOf(false) }
    var programmeDropdownExpanded by remember { mutableStateOf(false) }

    val primaryColor = MaterialTheme.colorScheme.primary

    val handleDismiss = {
        facultyDropdownExpanded = false
        programmeDropdownExpanded = false
        onDismiss()
    }

    val windowInfo = rememberLecturesWindow()
    val ext = LocalExtendedColors.current
    val reducedMotion = rememberPrefersReducedMotion()

    Dialog(
        onDismissRequest = handleDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = !windowInfo.preferDesktopDialogs,
            dismissOnBackPress = true,
            dismissOnClickOutside = true
        )
    ) {
        val dialogModifier = Modifier
            .then(rememberDialogEntranceModifier(reducedMotion))
            .then(
                if (windowInfo.preferDesktopDialogs) {
                    Modifier
                        .padding(horizontal = 24.dp, vertical = 20.dp)
                        .widthIn(min = 420.dp, max = 600.dp)
                        .heightIn(max = (windowInfo.heightDp - 48).coerceAtLeast(360).dp)
                        .fillMaxWidth()
                        .onEscapeKey(handleDismiss)
                } else {
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp)
                }
            )
        Card(
            shape = RoundedCornerShape(24.dp),
            colors = CardDefaults.cardColors(containerColor = ext.surfaceCard),
            border = BorderStroke(1.dp, ext.borderSubtle),
            modifier = dialogModifier
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(20.dp)
            ) {
                // Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Switch Programme",
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "Search directly or pick your faculty, programme and cohort",
                            fontSize = 12.sp,
                            color = ext.textMuted
                        )
                    }
                    IconButton(
                        onClick = handleDismiss,
                        modifier = Modifier
                            .size(48.dp)
                            .desktopHandCursor()
                    ) {
                        Icon(Icons.Default.Close, contentDescription = "Close", modifier = Modifier.size(20.dp))
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                // Quick omni-search across programmes and cohorts
                OutlinedTextField(
                    value = quickSearchQuery,
                    onValueChange = {
                        quickSearchQuery = it
                        facultyDropdownExpanded = false
                        programmeDropdownExpanded = false
                    },
                    placeholder = {
                        Text(
                            text = "Quick jump: e.g. BCS II, PHA IV, Accounting...",
                            fontSize = 12.5.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Default.Search,
                            contentDescription = "Search programmes",
                            tint = primaryColor,
                            modifier = Modifier.size(18.dp)
                        )
                    },
                    trailingIcon = {
                        if (quickSearchQuery.isNotEmpty()) {
                            IconButton(
                                onClick = { quickSearchQuery = "" },
                                modifier = Modifier.size(48.dp).desktopHandCursor()
                            ) {
                                Icon(Icons.Default.Close, contentDescription = "Clear search", modifier = Modifier.size(16.dp))
                            }
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = ext.surfaceBase,
                        unfocusedContainerColor = ext.surfaceBase,
                        focusedBorderColor = primaryColor,
                        unfocusedBorderColor = ext.borderSubtle
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("quick_change_search_input")
                )

                if (quickSearchQuery.isNotBlank()) {
                    Spacer(modifier = Modifier.height(8.dp))
                    if (quickSearchResults.isEmpty()) {
                        Text(
                            text = "No matching programmes for \"$quickSearchQuery\"",
                            fontSize = 12.sp,
                            color = ext.textMuted,
                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp)
                        )
                    } else {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            quickSearchResults.take(3).forEach { match ->
                                match.matchedGroups.take(3).forEach { group ->
                                    AssistChip(
                                        onClick = {
                                            selectedFacultyId = match.faculty.id
                                            selectedProgrammeCode = match.programme.code
                                            val targetYear = extractGroupYear(match.programme, group)
                                            selectedYear = targetYear
                                            val yrTracks = match.programme.tracks[targetYear].orEmpty()
                                            val parsedGroup = TimetableMatcher.parseGroupParts(group)
                                            selectedTrack = yrTracks.find { trk ->
                                                if (match.programme.code == "HEAP") {
                                                    group.removePrefix("HEAP").trim().equals(trk, ignoreCase = true)
                                                } else {
                                                    parsedGroup != null && (
                                                        trk.equals(parsedGroup.subject, ignoreCase = true) ||
                                                            parsedGroup.subject.contains(trk, ignoreCase = true) ||
                                                            trk.contains(parsedGroup.subject, ignoreCase = true) ||
                                                            (parsedGroup.subject.startsWith("BIOLOG") && trk.startsWith("BIOLOG"))
                                                        )
                                                }
                                            } ?: yrTracks.firstOrNull().orEmpty()
                                            quickSearchQuery = ""
                                        },
                                        label = {
                                            Text(
                                                text = group,
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.SemiBold
                                            )
                                        },
                                        modifier = Modifier
                                            .defaultMinSize(minHeight = 48.dp)
                                            .desktopHandCursor()
                                            .testTag("quick_change_search_chip_${group.replace(" ", "_")}")
                                    )
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                // 1. Faculty Dropdown Selector
                Text(
                    text = "1. Faculty",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = primaryColor
                )
                Spacer(modifier = Modifier.height(6.dp))

                ProfileSelectorBox(
                    expanded = facultyDropdownExpanded,
                    onExpandedChange = { expand ->
                        programmeDropdownExpanded = false
                        facultyDropdownExpanded = expand
                    },
                    isDark = isDark,
                    primaryColor = primaryColor,
                    triggerContent = {
                        Text(
                            text = selectedFaculty.name,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                    },
                    dropdownContent = {
                        FACULTIES.forEach { faculty ->
                            val isSelected = faculty.id == selectedFacultyId
                            ProfileDropdownOptionRow(
                                isSelected = isSelected,
                                isDark = isDark,
                                primaryColor = primaryColor,
                                title = faculty.name,
                                subtitle = null,
                                onClick = {
                                    selectedFacultyId = faculty.id
                                    selectProgramme(faculty.programmes.first())
                                    facultyDropdownExpanded = false
                                }
                            )
                        }
                    }
                )

                Spacer(modifier = Modifier.height(14.dp))

                // 2. Degree / Diploma Programme Dropdown Selector
                Text(
                    text = "2. Programme (${selectedFaculty.programmes.size} available)",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = primaryColor
                )
                Spacer(modifier = Modifier.height(6.dp))

                ProfileSelectorBox(
                    expanded = programmeDropdownExpanded,
                    onExpandedChange = { expand ->
                        facultyDropdownExpanded = false
                        programmeDropdownExpanded = expand
                    },
                    isDark = isDark,
                    primaryColor = primaryColor,
                    triggerContent = {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "${selectedProgramme.code} · ${selectedProgramme.name}",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "${selectedProgramme.years} Year Curriculum",
                                fontSize = 11.sp,
                                color = ext.textMuted
                            )
                        }
                    },
                    dropdownContent = {
                        selectedFaculty.programmes.forEach { prog ->
                            val isSelected = prog.code == selectedProgrammeCode
                            ProfileDropdownOptionRow(
                                isSelected = isSelected,
                                isDark = isDark,
                                primaryColor = primaryColor,
                                title = "${prog.code} · ${prog.name}",
                                subtitle = "${prog.years} Years Curriculum",
                                onClick = {
                                    selectProgramme(prog)
                                    programmeDropdownExpanded = false
                                }
                            )
                        }
                    }
                )

                Spacer(modifier = Modifier.height(14.dp))

                // 3. Year of Study & Specialization Track Selector
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "3. Class Group",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = primaryColor
                    )
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = primaryColor.copy(alpha = 0.12f)
                    ) {
                        Text(
                            text = selectedClassGroup,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = primaryColor,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                        )
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))

                Text(
                    text = "Year of Study",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                    color = ext.textMuted
                )
                Spacer(modifier = Modifier.height(4.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    selectedProgramme.defaultYears.forEach { yr ->
                        val isSelected = yr == selectedYear
                        FilterChip(
                            selected = isSelected,
                            onClick = { selectYearAndTrack(selectedProgramme, yr) },
                            label = {
                                Text(
                                    text = yr,
                                    fontSize = 13.sp,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                                )
                            },
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .defaultMinSize(minHeight = 48.dp)
                                .desktopHandCursor()
                        )
                    }
                }

                if (tracksForYear.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = "Subject Track / Specialization",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                        color = ext.textMuted
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        tracksForYear.forEach { trk ->
                            val isSelected = trk == selectedTrack
                            val displayLabel = formatTrackDisplayName(trk)
                            FilterChip(
                                selected = isSelected,
                                onClick = { selectedTrack = trk },
                                label = {
                                    Text(
                                        text = displayLabel,
                                        fontSize = 12.sp,
                                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                                    )
                                },
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .defaultMinSize(minHeight = 48.dp)
                                    .desktopHandCursor()
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                // Live Group Snapshot
                val chosenGroup = selectedClassGroup
                val matchedEntriesForChosen = remember(chosenGroup, activeEntries) {
                    if (activeEntries.isEmpty()) emptyList()
                    else TimetableMatcher.filterTimetable(activeEntries, chosenGroup)
                }
                val chosenCount = remember(chosenGroup, matchedEntriesForChosen, liveCohortCounts, entryCounts) {
                    entryCounts?.get(chosenGroup)
                        ?: if (matchedEntriesForChosen.isNotEmpty()) {
                            matchedEntriesForChosen.size
                        } else {
                            TimetableMatcher.getGroupCount(
                                group = chosenGroup,
                                entries = null,
                                cohortCounts = liveCohortCounts
                            )
                        }
                }
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = ext.surfaceBase,
                    border = BorderStroke(1.dp, ext.borderSubtle),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("quick_change_snapshot")
                ) {
                    Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Outlined.CalendarMonth,
                                    contentDescription = null,
                                    tint = primaryColor,
                                    modifier = Modifier.size(15.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = chosenGroup,
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = ext.textPrimary
                                )
                            }
                            Text(
                                text = when {
                                    chosenCount > 0 -> "$chosenCount classes/wk"
                                    CLINICAL_PROGRAMMES.contains(selectedProgramme.code) -> "Clinical rotations"
                                    else -> "0 entries"
                                },
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = primaryColor
                            )
                        }
                        if (matchedEntriesForChosen.isNotEmpty()) {
                            Spacer(modifier = Modifier.height(4.dp))
                            val coursesSummary = matchedEntriesForChosen
                                .distinctBy { it.courseCode }
                                .take(2)
                                .joinToString(" · ") { "${it.courseCode} ${it.courseTitle}" }
                            Text(
                                text = coursesSummary,
                                fontSize = 11.5.sp,
                                color = ext.textMuted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                val isDifferentFromViewing = chosenGroup.trim() != viewingProgramme.trim()
                val isDifferentFromEnrolled = chosenGroup.trim() != enrolledProgramme.trim()
                val canReturnToEnrolled = isPeeking && !isDifferentFromEnrolled

                Column(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    val previewEnabled = isDifferentFromViewing || canReturnToEnrolled
                    OutlinedButton(
                        onClick = {
                            facultyDropdownExpanded = false
                            programmeDropdownExpanded = false
                            onPeekSelected(chosenGroup)
                        },
                        enabled = previewEnabled,
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 48.dp)
                            .desktopHandCursor(enabled = previewEnabled),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(
                            1.dp,
                            if (previewEnabled) ext.warningBorder else ext.borderSubtle
                        ),
                        colors = ButtonDefaults.outlinedButtonColors(
                            contentColor = ext.warningText,
                            disabledContentColor = ext.textMuted.copy(alpha = 0.6f)
                        )
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Visibility,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = when {
                                canReturnToEnrolled -> "Return to My Programme ($enrolledProgramme)"
                                isDifferentFromViewing -> "Preview $chosenGroup"
                                else -> "Currently Viewing"
                            },
                            fontWeight = FontWeight.Bold
                        )
                    }

                    Button(
                        onClick = {
                            facultyDropdownExpanded = false
                            programmeDropdownExpanded = false
                            onProgrammeSelected(chosenGroup)
                        },
                        enabled = isDifferentFromEnrolled,
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 48.dp)
                            .desktopHandCursor(enabled = isDifferentFromEnrolled),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = primaryColor,
                            disabledContainerColor = ext.surfaceBase,
                            disabledContentColor = ext.textMuted.copy(alpha = 0.6f)
                        )
                    ) {
                        Text(
                            text = if (isDifferentFromEnrolled) "Set as My Programme" else "Enrolled Programme",
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                Spacer(modifier = Modifier.height(6.dp))

                TextButton(
                    onClick = {
                        facultyDropdownExpanded = false
                        programmeDropdownExpanded = false
                        onOpenFullReconfigure()
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 48.dp)
                        .desktopHandCursor()
                ) {
                    Text("Browse All Faculties (Step-by-Step)", fontSize = 12.sp)
                }
            }
        }
    }
}

@Composable
private fun ProfileSelectorBox(
    expanded: Boolean,
    onExpandedChange: (Boolean) -> Unit,
    isDark: Boolean,
    primaryColor: Color,
    triggerContent: @Composable RowScope.() -> Unit,
    dropdownContent: @Composable ColumnScope.() -> Unit
) {
    val ext = LocalExtendedColors.current
    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
        val triggerWidth = maxWidth
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = ext.surfaceBase,
            border = BorderStroke(1.dp, ext.borderSubtle),
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = 48.dp)
                .clip(RoundedCornerShape(12.dp))
                .desktopHoverable()
                .clickable { onExpandedChange(!expanded) }
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                triggerContent()
                Icon(
                    imageVector = Icons.Default.ArrowDropDown,
                    contentDescription = "Select option",
                    tint = primaryColor
                )
            }
        }

        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { onExpandedChange(false) },
            modifier = Modifier
                .width(triggerWidth)
                .heightIn(max = 240.dp)
                .background(ext.surfaceCard, RoundedCornerShape(12.dp))
                .border(1.dp, ext.borderSubtle, RoundedCornerShape(12.dp))
        ) {
            dropdownContent()
        }
    }
}

@Composable
private fun ProfileDropdownOptionRow(
    isSelected: Boolean,
    isDark: Boolean,
    primaryColor: Color,
    title: String,
    subtitle: String?,
    onClick: () -> Unit
) {
    val ext = LocalExtendedColors.current
    DropdownMenuItem(
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp, vertical = 2.dp)
            .clip(RoundedCornerShape(8.dp))
            .desktopHandCursor()
            .background(
                if (isSelected) (if (isDark) primaryColor.copy(alpha = 0.28f) else primaryColor.copy(alpha = 0.16f))
                else Color.Transparent
            )
            .border(
                width = if (isSelected) 1.5.dp else 0.dp,
                color = if (isSelected) primaryColor else Color.Transparent,
                shape = RoundedCornerShape(8.dp)
            ),
        text = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title,
                        fontSize = 13.sp,
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                        color = if (isSelected) primaryColor else MaterialTheme.colorScheme.onSurface
                    )
                    if (subtitle != null) {
                        Text(
                            text = subtitle,
                            fontSize = 10.sp,
                            color = if (isSelected) primaryColor.copy(alpha = 0.85f) else ext.textMuted
                        )
                    }
                }
                if (isSelected) {
                    Surface(
                        shape = RoundedCornerShape(4.dp),
                        color = primaryColor.copy(alpha = 0.18f)
                    ) {
                        Text(
                            text = "Selected",
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = primaryColor,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }
            }
        },
        onClick = onClick
    )
}
