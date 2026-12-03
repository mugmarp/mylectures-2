package com.lectures.features.onboarding

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.outlined.BusinessCenter
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Computer
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.LocalHospital
import androidx.compose.material.icons.outlined.MedicalServices
import androidx.compose.material.icons.outlined.PrecisionManufacturing
import androidx.compose.material.icons.outlined.School
import androidx.compose.material.icons.outlined.Science
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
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
import com.lectures.features.timetable.domain.TimetableEntry
import com.lectures.features.timetable.domain.TimetableMatcher
import com.lectures.ui.LocalExtendedColors
import com.lectures.ui.MotionSpec
import com.lectures.ui.components.desktopHandCursor
import com.lectures.ui.components.desktopHoverable
import com.lectures.ui.contrastOnColor
import com.lectures.ui.rememberLecturesWindow
import com.lectures.ui.rememberPrefersReducedMotion

private fun facultyIconFor(iconKey: String): ImageVector = when (iconKey) {
    "Stethoscope" -> Icons.Outlined.MedicalServices
    "FlaskConical" -> Icons.Outlined.Science
    "Cog" -> Icons.Outlined.PrecisionManufacturing
    "Cpu" -> Icons.Outlined.Computer
    "Briefcase" -> Icons.Outlined.BusinessCenter
    "Users" -> Icons.Outlined.Groups
    else -> Icons.Outlined.School
}

@Composable
fun OnboardingProgressBar(currentStep: Int, totalSteps: Int = 3) {
    val reducedMotion = rememberPrefersReducedMotion()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        for (step in 1..totalSteps) {
            val isActive = step <= currentStep
            val fillFraction by animateFloatAsState(
                targetValue = if (isActive) 1f else 0f,
                animationSpec = if (reducedMotion) MotionSpec.stateTween(0, true) else MotionSpec.standardSpring(),
                label = "onboarding_step_fill_$step"
            )
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(4.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(MaterialTheme.colorScheme.outlineVariant)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(fillFraction)
                        .fillMaxHeight()
                        .background(MaterialTheme.colorScheme.primary)
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FacultySelectionScreen(
    onSelectFaculty: (Faculty) -> Unit,
    onBack: () -> Unit,
    onQuickSelectProgramme: ((Faculty, Programme) -> Unit)? = null,
    onQuickSelectGroup: ((Faculty, Programme, String) -> Unit)? = null
) {
    val windowInfo = rememberLecturesWindow()
    val ext = LocalExtendedColors.current
    var searchQuery by rememberSaveable { mutableStateOf("") }
    val searchResults = remember(searchQuery) {
        searchAcademicCatalog(searchQuery)
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            Surface(
                color = MaterialTheme.colorScheme.background.copy(alpha = com.lectures.ui.Chrome.TopBarGlassAlpha),
                tonalElevation = 0.dp,
                shadowElevation = 0.dp,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Box(
                    modifier = Modifier.fillMaxWidth().statusBarsPadding(),
                    contentAlignment = Alignment.TopCenter
                ) {
                    Column(modifier = Modifier.widthIn(max = windowInfo.maxReadingWidth).fillMaxWidth()) {
                        IconButton(
                            onClick = onBack,
                            modifier = Modifier
                                .padding(start = 8.dp)
                                .size(48.dp)
                                .desktopHandCursor()
                        ) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = MaterialTheme.colorScheme.onBackground)
                        }
                        OnboardingProgressBar(currentStep = 1)
                        Column(modifier = Modifier.padding(horizontal = 24.dp, vertical = 6.dp)) {
                            Text(
                                text = "Choose your faculty",
                                fontSize = 28.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onBackground
                            )
                            Text(
                                text = "Select your faculty or search directly by course code",
                                fontSize = 14.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(modifier = Modifier.height(12.dp))
                            OutlinedTextField(
                                value = searchQuery,
                                onValueChange = { searchQuery = it },
                                placeholder = {
                                    Text(
                                        text = "Search BCS II, Pharmacy, Software, BBA...",
                                        fontSize = 13.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                },
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Default.Search,
                                        contentDescription = "Search programmes",
                                        tint = MaterialTheme.colorScheme.primary
                                    )
                                },
                                trailingIcon = {
                                    if (searchQuery.isNotEmpty()) {
                                        IconButton(
                                            onClick = { searchQuery = "" },
                                            modifier = Modifier.size(48.dp).desktopHandCursor()
                                        ) {
                                            Icon(Icons.Default.Close, contentDescription = "Clear search")
                                        }
                                    }
                                },
                                singleLine = true,
                                shape = RoundedCornerShape(14.dp),
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedContainerColor = ext.surfaceCard,
                                    unfocusedContainerColor = ext.surfaceCard,
                                    focusedBorderColor = MaterialTheme.colorScheme.primary,
                                    unfocusedBorderColor = ext.borderSubtle
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(bottom = 8.dp)
                                    .testTag("onboarding_search_input")
                            )
                        }
                    }
                }
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter
        ) {
            if (searchQuery.isNotBlank()) {
                if (searchResults.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(32.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Icon(
                                imageVector = Icons.Default.Search,
                                contentDescription = null,
                                tint = ext.textMuted,
                                modifier = Modifier.size(36.dp)
                            )
                            Spacer(modifier = Modifier.height(10.dp))
                            Text(
                                text = "No programmes matched \"$searchQuery\"",
                                fontSize = 15.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = ext.textPrimary
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = "Try a degree code like BCS, MBR, PHA, BSE or clear search to browse faculties.",
                                fontSize = 13.sp,
                                color = ext.textMuted
                            )
                        }
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxSize()
                            .widthIn(max = windowInfo.maxReadingWidth)
                            .padding(horizontal = 20.dp)
                            .testTag("onboarding_search_results"),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        contentPadding = PaddingValues(vertical = 12.dp)
                    ) {
                        items(searchResults, key = { "${it.faculty.id}_${it.programme.code}" }) { match ->
                            Card(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(16.dp))
                                    .desktopHandCursor()
                                    .clickable {
                                        if (onQuickSelectProgramme != null) {
                                            onQuickSelectProgramme(match.faculty, match.programme)
                                        } else {
                                            onSelectFaculty(match.faculty)
                                        }
                                    }
                                    .testTag("onboarding_search_match_${match.programme.code}"),
                                shape = RoundedCornerShape(16.dp),
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                border = BorderStroke(1.dp, ext.borderSubtle),
                                elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .desktopHoverable()
                                        .padding(16.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Surface(
                                            shape = RoundedCornerShape(8.dp),
                                            color = MaterialTheme.colorScheme.primaryContainer
                                        ) {
                                            Text(
                                                text = match.programme.code,
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                            )
                                        }
                                        Spacer(modifier = Modifier.width(10.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = match.programme.name,
                                                fontSize = 15.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = MaterialTheme.colorScheme.onSurface,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = match.faculty.name,
                                                fontSize = 12.sp,
                                                color = ext.textMuted
                                            )
                                        }
                                        Icon(
                                            Icons.AutoMirrored.Filled.ArrowForward,
                                            contentDescription = null,
                                            tint = ext.textMuted
                                        )
                                    }
                                    if (match.matchedGroups.isNotEmpty() && onQuickSelectGroup != null) {
                                        Spacer(modifier = Modifier.height(10.dp))
                                        FlowRow(
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            verticalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            match.matchedGroups.take(4).forEach { group ->
                                                AssistChip(
                                                    onClick = { onQuickSelectGroup(match.faculty, match.programme, group) },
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
                                                        .testTag("onboarding_search_group_${group.replace(" ", "_")}")
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            } else if (windowInfo.isTablet) {
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(minSize = 280.dp),
                    modifier = Modifier
                        .fillMaxSize()
                        .widthIn(max = windowInfo.maxReadingWidth)
                        .padding(horizontal = 20.dp)
                        .testTag("onboarding_faculty_list"),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                    contentPadding = PaddingValues(vertical = 12.dp)
                ) {
                    gridItems(FacultyCatalog.faculties) { faculty ->
                        FacultyCard(faculty = faculty, onClick = { onSelectFaculty(faculty) })
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .widthIn(max = windowInfo.maxReadingWidth)
                        .padding(horizontal = 20.dp)
                        .testTag("onboarding_faculty_list"),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    contentPadding = PaddingValues(vertical = 12.dp)
                ) {
                    items(FacultyCatalog.faculties) { faculty ->
                        FacultyCard(faculty = faculty, onClick = { onSelectFaculty(faculty) })
                    }
                }
            }
        }
    }
}

@Composable
fun FacultyCard(faculty: Faculty, onClick: () -> Unit) {
    val ext = LocalExtendedColors.current
    val primary = MaterialTheme.colorScheme.primary
    val topCodes = remember(faculty) {
        val codes = faculty.programmes.take(3).joinToString(" · ") { it.code }
        val extra = (faculty.programmes.size - 3).coerceAtLeast(0)
        if (extra > 0) "$codes · +$extra" else codes
    }
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .desktopHandCursor()
            .clickable(onClick = onClick)
            .testTag("onboarding_faculty_${faculty.id}"),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, ext.borderSubtle),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .desktopHoverable()
                .padding(horizontal = 18.dp, vertical = 16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .background(primary.copy(alpha = 0.12f), RoundedCornerShape(12.dp)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = facultyIconFor(faculty.icon),
                    contentDescription = null,
                    tint = primary,
                    modifier = Modifier.size(22.dp)
                )
            }
            Spacer(modifier = Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = faculty.name,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 16.sp,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    faculty.subtitle?.let { sub ->
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = MaterialTheme.colorScheme.primaryContainer
                        ) {
                            Text(
                                text = sub,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }
                }
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "${faculty.programmes.size} Programmes · $topCodes",
                    fontSize = 12.5.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            Icon(
                Icons.AutoMirrored.Filled.ArrowForward,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
            )
        }
    }
}

@Composable
fun ProgrammeSelectionScreen(
    faculty: Faculty,
    onSelectProgramme: (Programme) -> Unit,
    onBack: () -> Unit
) {
    val windowInfo = rememberLecturesWindow()
    val ext = LocalExtendedColors.current
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            Surface(
                color = MaterialTheme.colorScheme.background.copy(alpha = com.lectures.ui.Chrome.TopBarGlassAlpha),
                tonalElevation = 0.dp,
                shadowElevation = 0.dp,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Box(
                    modifier = Modifier.fillMaxWidth().statusBarsPadding(),
                    contentAlignment = Alignment.TopCenter
                ) {
                    Column(modifier = Modifier.widthIn(max = windowInfo.maxReadingWidth).fillMaxWidth()) {
                        IconButton(
                            onClick = onBack,
                            modifier = Modifier
                                .padding(start = 8.dp)
                                .size(48.dp)
                                .desktopHandCursor()
                        ) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = MaterialTheme.colorScheme.onBackground)
                        }
                        OnboardingProgressBar(currentStep = 2)
                        Column(modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp)) {
                            Text(
                                text = "Select your programme",
                                fontSize = 28.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onBackground
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = MaterialTheme.colorScheme.primaryContainer,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.25f))
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = facultyIconFor(faculty.icon),
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                        modifier = Modifier.size(15.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = faculty.name,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter
        ) {
            val programmeCard: @Composable (Programme) -> Unit = { programme ->
                val isClinical = CLINICAL_PROGRAMMES.contains(programme.code)
                val durationLabel = "${programme.years} ${if (programme.years == 1) "Year" else "Years"}"
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .desktopHandCursor()
                        .clickable { onSelectProgramme(programme) }
                        .testTag("onboarding_programme_${programme.code}"),
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, ext.borderSubtle),
                    elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .desktopHoverable()
                            .padding(horizontal = 18.dp, vertical = 16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = programme.code,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 16.sp,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Surface(
                                    shape = RoundedCornerShape(6.dp),
                                    color = ext.surfaceElevated
                                ) {
                                    Text(
                                        text = durationLabel,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = ext.textSecondary,
                                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                    )
                                }
                                if (programme.tracks.isNotEmpty()) {
                                    Surface(
                                        shape = RoundedCornerShape(6.dp),
                                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f)
                                    ) {
                                        Text(
                                            text = "Tracks",
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                        )
                                    }
                                } else if (isClinical) {
                                    Surface(
                                        shape = RoundedCornerShape(6.dp),
                                        color = ext.infoBg
                                    ) {
                                        Text(
                                            text = "Clinical",
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = ext.infoText,
                                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                        )
                                    }
                                }
                            }
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = programme.name,
                                fontSize = 13.5.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowForward,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
                        )
                    }
                }
            }

            if (windowInfo.isTablet) {
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(minSize = 280.dp),
                    modifier = Modifier
                        .fillMaxSize()
                        .widthIn(max = windowInfo.maxReadingWidth)
                        .padding(horizontal = 20.dp),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                    contentPadding = PaddingValues(vertical = 12.dp)
                ) {
                    gridItems(faculty.programmes) { programme -> programmeCard(programme) }
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .widthIn(max = windowInfo.maxReadingWidth)
                        .padding(horizontal = 20.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    contentPadding = PaddingValues(vertical = 12.dp)
                ) {
                    items(faculty.programmes) { programme -> programmeCard(programme) }
                }
            }
        }
    }
}

@Composable
fun ClassGroupSelectionScreen(
    programme: Programme,
    faculty: Faculty? = null,
    entryCounts: Map<String, Int> = emptyMap(),
    onConfirm: (String) -> Unit,
    onBack: () -> Unit,
    initialSelectedGroup: String? = null,
    sampleEntriesByGroup: Map<String, List<TimetableEntry>> = emptyMap()
) {
    val ext = LocalExtendedColors.current
    val groups = remember(programme) {
        programme.allGroups
    }
    val resolvedCounts = remember(programme, entryCounts) {
        groups.associateWith { grp ->
            entryCounts[grp] ?: TimetableMatcher.getGroupCount(grp)
        }
    }
    val initialActiveGroup = remember(programme, resolvedCounts, initialSelectedGroup) {
        initialSelectedGroup?.takeIf { it in groups }
            ?: groups.firstOrNull { (resolvedCounts[it] ?: 0) > 0 }
            ?: groups.firstOrNull()
            ?: "${programme.code} I"
    }
    val windowInfo = rememberLecturesWindow()
    val primaryInk = contrastOnColor(MaterialTheme.colorScheme.primary)
    var selectedGroup by remember(programme, initialSelectedGroup) { mutableStateOf(initialActiveGroup) }
    var yearFilter by remember(programme) { mutableStateOf<String?>(null) }

    val showYearFilter = programme.tracks.isNotEmpty() && programme.defaultYears.size > 1
    val displayedGroups = remember(groups, yearFilter, programme) {
        if (!showYearFilter || yearFilter == null) {
            groups
        } else {
            groups.filter { extractGroupYear(programme, it) == yearFilter }
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            Surface(
                color = MaterialTheme.colorScheme.background.copy(alpha = com.lectures.ui.Chrome.TopBarGlassAlpha),
                tonalElevation = 0.dp,
                shadowElevation = 0.dp,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Box(
                    modifier = Modifier.fillMaxWidth().statusBarsPadding(),
                    contentAlignment = Alignment.TopCenter
                ) {
                    Column(modifier = Modifier.widthIn(max = windowInfo.maxReadingWidth).fillMaxWidth()) {
                        IconButton(
                            onClick = onBack,
                            modifier = Modifier
                                .padding(start = 8.dp)
                                .size(48.dp)
                                .desktopHandCursor()
                        ) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = MaterialTheme.colorScheme.onBackground)
                        }
                        OnboardingProgressBar(currentStep = 3)
                        Column(modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp)) {
                            Text(
                                text = "Choose your class group",
                                fontSize = 24.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onBackground
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = "Select your cohort, preview its schedule, then continue",
                                fontSize = 14.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        },
        bottomBar = {
            Surface(
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 2.dp,
                shadowElevation = 8.dp,
                border = BorderStroke(
                    width = 1.dp,
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                ),
                modifier = Modifier.fillMaxWidth()
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(horizontal = 20.dp, vertical = 14.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.widthIn(max = 500.dp).fillMaxWidth()
                    ) {
                        Text(
                            text = "Enrolling in $selectedGroup",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(bottom = 6.dp)
                        )
                        Button(
                            onClick = { onConfirm(selectedGroup) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(54.dp)
                                .desktopHandCursor()
                                .testTag("onboarding_continue_button"),
                            shape = RoundedCornerShape(16.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.primary,
                                contentColor = primaryInk
                            )
                        ) {
                            Text("Continue to Timetable", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = primaryInk)
                        }
                    }
                }
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter
        ) {
            val selectedSamples = remember(selectedGroup, sampleEntriesByGroup) {
                sampleEntriesByGroup[selectedGroup].orEmpty()
            }
            val selectedCount = resolvedCounts[selectedGroup] ?: 0

            val summaryHeader: @Composable () -> Unit = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.primaryContainer,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.25f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                            if (faculty != null) {
                                Text(
                                    text = faculty.name,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                                Spacer(modifier = Modifier.height(2.dp))
                            }
                            Text(
                                text = "${programme.code} · ${programme.name}",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        }
                    }

                    // Live schedule preview for selected group
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = ext.surfaceCard,
                        border = BorderStroke(1.dp, ext.borderSubtle),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("onboarding_schedule_preview")
                    ) {
                        Column(modifier = Modifier.padding(14.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        imageVector = if (CLINICAL_PROGRAMMES.contains(programme.code) && selectedCount == 0) {
                                            Icons.Outlined.LocalHospital
                                        } else {
                                            Icons.Outlined.CalendarMonth
                                        },
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = "Preview · $selectedGroup",
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = ext.textPrimary
                                    )
                                }
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)
                                ) {
                                    Text(
                                        text = if (selectedCount > 0) "$selectedCount classes/wk" else if (CLINICAL_PROGRAMMES.contains(programme.code)) "Clinical" else "0 entries",
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                    )
                                }
                            }
                            if (selectedSamples.isNotEmpty()) {
                                Spacer(modifier = Modifier.height(8.dp))
                                val distinctCourses = selectedSamples
                                    .distinctBy { it.courseCode }
                                    .take(3)
                                    .joinToString(" · ") { "${it.courseCode} ${it.courseTitle}" }
                                val daysText = selectedSamples
                                    .map { it.day.take(3) }
                                    .distinct()
                                    .joinToString(", ")
                                Text(
                                    text = distinctCourses,
                                    fontSize = 12.sp,
                                    color = ext.textSecondary,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (daysText.isNotBlank()) {
                                    Spacer(modifier = Modifier.height(2.dp))
                                    Text(
                                        text = "Active days: $daysText",
                                        fontSize = 11.sp,
                                        color = ext.textMuted
                                    )
                                }
                            } else {
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = if (CLINICAL_PROGRAMMES.contains(programme.code)) {
                                        "Includes hospital rotation support — you can add custom clinical sessions and study tasks."
                                    } else {
                                        "No pre-scheduled university slots yet for this cohort."
                                    },
                                    fontSize = 12.sp,
                                    color = ext.textMuted
                                )
                            }
                        }
                    }

                    if (showYearFilter) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            FilterChip(
                                selected = yearFilter == null,
                                onClick = { yearFilter = null },
                                label = { Text("All Years", fontSize = 12.sp, fontWeight = FontWeight.SemiBold) },
                                modifier = Modifier.defaultMinSize(minHeight = 48.dp).desktopHandCursor()
                            )
                            programme.defaultYears.forEach { yr ->
                                FilterChip(
                                    selected = yearFilter == yr,
                                    onClick = { yearFilter = if (yearFilter == yr) null else yr },
                                    label = { Text("Year $yr", fontSize = 12.sp, fontWeight = FontWeight.SemiBold) },
                                    modifier = Modifier.defaultMinSize(minHeight = 48.dp).desktopHandCursor()
                                )
                            }
                        }
                    }
                }
            }

            val reducedMotion = rememberPrefersReducedMotion()
            val groupCard: @Composable (String) -> Unit = { group ->
                val isSelected = group == selectedGroup
                val count = resolvedCounts[group] ?: 0
                val trackDisplay = remember(programme, group) { extractGroupTrackDisplay(programme, group) }
                val yearDisplay = remember(programme, group) { extractGroupYear(programme, group) }
                val cardContainerColor by animateColorAsState(
                    targetValue = if (isSelected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
                    animationSpec = MotionSpec.stateTween(MotionSpec.STATE_COLOR_MS, reducedMotion),
                    label = "group_card_bg"
                )
                val cardBorderColor by animateColorAsState(
                    targetValue = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                    animationSpec = MotionSpec.stateTween(MotionSpec.STATE_COLOR_MS, reducedMotion),
                    label = "group_card_border"
                )
                val cardBorderWidth by animateDpAsState(
                    targetValue = if (isSelected) 2.dp else 1.dp,
                    animationSpec = if (reducedMotion) MotionSpec.stateTween(0, true) else MotionSpec.standardSpring(),
                    label = "group_card_border_w"
                )
                val checkBgColor by animateColorAsState(
                    targetValue = if (isSelected) MaterialTheme.colorScheme.primary else Color.Transparent,
                    animationSpec = MotionSpec.stateTween(MotionSpec.STATE_COLOR_MS, reducedMotion),
                    label = "group_check_bg"
                )
                val titleColor by animateColorAsState(
                    targetValue = if (isSelected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
                    animationSpec = MotionSpec.stateTween(MotionSpec.STATE_COLOR_MS, reducedMotion),
                    label = "group_card_title_color"
                )
                val subtitleColor by animateColorAsState(
                    targetValue = if (isSelected) {
                        MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f)
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    animationSpec = MotionSpec.stateTween(MotionSpec.STATE_COLOR_MS, reducedMotion),
                    label = "group_card_subtitle_color"
                )

                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .desktopHandCursor()
                        .clickable { selectedGroup = group }
                        .border(cardBorderWidth, cardBorderColor, RoundedCornerShape(16.dp))
                        .testTag("onboarding_group_${group.replace(" ", "_")}"),
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = cardContainerColor),
                    elevation = CardDefaults.cardElevation(defaultElevation = if (isSelected) 2.dp else 1.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .desktopHoverable(enabled = !isSelected)
                            .padding(20.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            if (trackDisplay != null) {
                                Text(
                                    text = "${programme.code} · $trackDisplay (Year $yearDisplay)",
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 16.sp,
                                    color = titleColor
                                )
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = group,
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = subtitleColor
                                )
                            } else {
                                Text(
                                    text = group,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 17.sp,
                                    color = titleColor
                                )
                            }
                            Spacer(modifier = Modifier.height(4.dp))
                            val subtitle = when {
                                count > 0 -> "$count scheduled timetable classes"
                                CLINICAL_PROGRAMMES.contains(programme.code) -> "Clinical hospital rotations (off-campus schedule)"
                                else -> "0 scheduled timetable entries this semester"
                            }
                            Text(
                                text = subtitle,
                                fontSize = 13.5.sp,
                                color = subtitleColor
                            )
                        }
                        Box(
                            modifier = Modifier
                                .size(28.dp)
                                .clip(CircleShape)
                                .background(checkBgColor, CircleShape)
                                .then(
                                    if (!isSelected) Modifier.border(1.5.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape)
                                    else Modifier
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            androidx.compose.animation.AnimatedVisibility(
                                visible = isSelected,
                                enter = if (reducedMotion) fadeIn() else scaleIn(MotionSpec.bouncyCheckSpring()) + fadeIn(),
                                exit = if (reducedMotion) fadeOut() else scaleOut() + fadeOut()
                            ) {
                                Icon(
                                    Icons.Default.Check,
                                    contentDescription = "Selected",
                                    tint = primaryInk,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
            }

            if (windowInfo.isTablet) {
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(minSize = 280.dp),
                    modifier = Modifier
                        .fillMaxSize()
                        .widthIn(max = windowInfo.maxReadingWidth)
                        .padding(horizontal = 20.dp),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                    contentPadding = PaddingValues(vertical = 12.dp)
                ) {
                    item(key = "program_summary_header", span = { GridItemSpan(maxLineSpan) }) {
                        summaryHeader()
                    }
                    gridItems(displayedGroups) { group -> groupCard(group) }
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .widthIn(max = windowInfo.maxReadingWidth)
                        .padding(horizontal = 20.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    contentPadding = PaddingValues(vertical = 12.dp)
                ) {
                    item(key = "program_summary_header") {
                        summaryHeader()
                    }
                    items(displayedGroups) { group -> groupCard(group) }
                }
            }
        }
    }
}
