package com.lectures.features.timetable.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.CalendarToday
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.Gavel
import androidx.compose.material.icons.filled.MeetingRoom
import androidx.compose.material.icons.filled.School
import androidx.compose.material.icons.filled.TaskAlt
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogProperties
import com.lectures.R
import com.lectures.TimetableApplication
import com.lectures.core.alarm.AlarmSyncCoordinator
import com.lectures.core.auth.AuthRepository
import com.lectures.core.sync.SyncState
import com.lectures.core.sync.UserSettingsSyncManager
import com.lectures.features.settings.PrivacyDialog
import com.lectures.ui.LocalAppTheme
import com.lectures.ui.LocalExtendedColors
import com.lectures.ui.components.desktopHandCursor
import com.lectures.ui.components.onEscapeKey
import com.lectures.ui.rememberLecturesWindow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun WelcomeScreen(
    onGetStarted: () -> Unit,
    onCloudRestoreComplete: (() -> Unit)? = null
) {
    val context = LocalContext.current
    val app = context.applicationContext as? TimetableApplication
    val scope = rememberCoroutineScope()
    val isDark = LocalAppTheme.current.isDark
    val ext = LocalExtendedColors.current
    val windowInfo = rememberLecturesWindow()

    var showDisclaimerDialog by remember { mutableStateOf(false) }
    var showTermsDialog by remember { mutableStateOf(false) }
    var showPrivacyDialog by remember { mutableStateOf(false) }
    var isRestoringCloud by remember { mutableStateOf(false) }
    var restoreFeedback by remember { mutableStateOf<String?>(null) }

    val primaryBlue = MaterialTheme.colorScheme.primary
    val bgGradient = if (isDark) {
        Brush.verticalGradient(listOf(ext.surfaceBase, ext.surfaceSubtle, ext.surfaceCard))
    } else {
        Brush.verticalGradient(listOf(Color(0xFFE0E7FF), Color(0xFFEEF2FF), Color(0xFFF8FAFC)))
    }
    val cardBg = ext.surfaceCard
    val textPrimary = ext.textPrimary
    val textSecondary = ext.textSecondary
    val textMuted = ext.textMuted

    // Institutional Disclaimer Dialog
    if (showDisclaimerDialog) {
        AlertDialog(
            onDismissRequest = { showDisclaimerDialog = false },
            properties = DialogProperties(usePlatformDefaultWidth = !windowInfo.preferDesktopDialogs),
            modifier = Modifier
                .then(if (windowInfo.preferDesktopDialogs) Modifier.widthIn(min = 420.dp, max = 560.dp) else Modifier)
                .onEscapeKey { showDisclaimerDialog = false },
            containerColor = ext.surfaceCard,
            icon = { Icon(Icons.Default.VerifiedUser, contentDescription = null, tint = primaryBlue) },
            title = {
                Text(
                    text = "Institutional Disclaimer",
                    fontWeight = FontWeight.Bold,
                    fontSize = 17.sp,
                    color = textPrimary
                )
            },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "1. Independent Student Companion",
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp,
                        color = primaryBlue
                    )
                    Text(
                        text = "Lectures is an independent student companion tool designed for academic schedule tracking, note-taking, and coursework planning.",
                        fontSize = 12.sp,
                        color = textSecondary
                    )

                    Text(
                        text = "2. Non-Affiliation Notice",
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp,
                        color = primaryBlue
                    )
                    Text(
                        text = "Lectures is NOT an official application of, nor is it endorsed by or associated with Mbarara University of Science and Technology (MUST) or its departments.",
                        fontSize = 12.sp,
                        color = textSecondary
                    )

                    Text(
                        text = "3. Verification of Timetables",
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp,
                        color = primaryBlue
                    )
                    Text(
                        text = "Schedule slots are compiled for personal student assistance. Students should cross-reference official university online portals (timetable.must.ac.ug) for official announcements.",
                        fontSize = 12.sp,
                        color = textSecondary
                    )

                    Text(
                        text = "4. Schedule Accuracy",
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp,
                        color = primaryBlue
                    )
                    Text(
                        text = "Timetables sync with official releases when online and are cached locally on your device for fast offline access. Students are encouraged to consult official university online systems for examination and room allocation updates.",
                        fontSize = 12.sp,
                        color = textSecondary
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = { showDisclaimerDialog = false },
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .defaultMinSize(minHeight = 48.dp)
                        .desktopHandCursor(),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = primaryBlue,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    )
                ) {
                    Text("I Understand")
                }
            }
        )
    }

    // Terms & Regulations Dialog
    if (showTermsDialog) {
        AlertDialog(
            onDismissRequest = { showTermsDialog = false },
            properties = DialogProperties(usePlatformDefaultWidth = !windowInfo.preferDesktopDialogs),
            modifier = Modifier
                .then(if (windowInfo.preferDesktopDialogs) Modifier.widthIn(min = 420.dp, max = 560.dp) else Modifier)
                .onEscapeKey { showTermsDialog = false },
            containerColor = ext.surfaceCard,
            icon = { Icon(Icons.Default.Gavel, contentDescription = null, tint = primaryBlue) },
            title = {
                Text(
                    text = "Disclaimer & Terms",
                    fontWeight = FontWeight.Bold,
                    fontSize = 17.sp,
                    color = textPrimary
                )
            },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "1. Permitted Personal Use",
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp,
                        color = primaryBlue
                    )
                    Text(
                        text = "Lectures is provided for personal, non-commercial academic schedule tracking, note-taking, and coursework management.",
                        fontSize = 12.sp,
                        color = textSecondary
                    )

                    Text(
                        text = "2. 'As-Is' Warranty Disclaimer",
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp,
                        color = primaryBlue
                    )
                    Text(
                        text = "The software is provided on an 'AS IS' basis without warranties. The developer assumes no liability for missed classes or schedule changes.",
                        fontSize = 12.sp,
                        color = textSecondary
                    )

                    Text(
                        text = "3. Developer Details",
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp,
                        color = primaryBlue
                    )
                    Text(
                        text = "Developed by MUGENDAWALA MARK PAUL as an independent student tool for academic schedule tracking, vacant study hall finding, and offline coursework productivity.",
                        fontSize = 12.sp,
                        color = textSecondary
                    )

                    Text(
                        text = "4. Data Privacy & Local Storage",
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp,
                        color = primaryBlue
                    )
                    Text(
                        text = "All notes, personal tasks, and timetable schedules are stored locally on your device in secure SQLite storage with transparent service diagnostics.",
                        fontSize = 12.sp,
                        color = textSecondary
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = { showTermsDialog = false },
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .defaultMinSize(minHeight = 48.dp)
                        .desktopHandCursor(),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = primaryBlue,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    )
                ) {
                    Text("I Understand")
                }
            }
        )
    }

    if (showPrivacyDialog) {
        PrivacyDialog(onDismiss = { showPrivacyDialog = false })
    }

    val logoSize = if (windowInfo.isShort) 68.dp else 92.dp
    val logoImageSize = if (windowInfo.isShort) 54.dp else 76.dp

    val heroHeader: @Composable (Alignment.Horizontal) -> Unit = { horizontalAlign ->
        Column(
            horizontalAlignment = horizontalAlign,
            modifier = Modifier.fillMaxWidth()
        ) {
            Spacer(modifier = Modifier.height(2.dp))

            Surface(
                modifier = Modifier.size(logoSize),
                shape = RoundedCornerShape(26.dp),
                color = if (isDark) Color(0xFFF1F5F9) else Color.White,
                shadowElevation = 6.dp,
                border = BorderStroke(1.5.dp, if (isDark) ext.borderSubtle else Color(0xFFDBEAFE))
            ) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    Image(
                        painter = painterResource(R.drawable.app_logo),
                        contentDescription = "Lectures App Logo",
                        modifier = Modifier
                            .size(logoImageSize)
                            .clip(RoundedCornerShape(20.dp))
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            Text(
                text = "Lectures",
                fontSize = if (windowInfo.isDualPane) 36.sp else 32.sp,
                fontWeight = FontWeight.ExtraBold,
                color = textPrimary,
                textAlign = if (horizontalAlign == Alignment.Start) TextAlign.Start else TextAlign.Center,
                letterSpacing = (-0.5).sp
            )

            Spacer(modifier = Modifier.height(6.dp))

            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .background(
                        if (isDark) ext.surfaceElevated.copy(alpha = 0.85f) else Color.White.copy(alpha = 0.9f),
                        RoundedCornerShape(20.dp)
                    )
                    .border(
                        1.dp,
                        if (isDark) ext.borderSubtle else Color(0xFFE2E8F0),
                        RoundedCornerShape(20.dp)
                    )
                    .padding(horizontal = 12.dp, vertical = 4.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(16.dp)
                        .background(primaryBlue, CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        Icons.Default.School,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(10.dp)
                    )
                }
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    "The Campus Companion",
                    color = primaryBlue,
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp
                )
            }

            Spacer(modifier = Modifier.height(8.dp))

            Text(
                text = "Offline timetables, vacant study rooms & coursework manager.",
                fontSize = 13.sp,
                color = textSecondary,
                textAlign = if (horizontalAlign == Alignment.Start) TextAlign.Start else TextAlign.Center,
                lineHeight = 18.sp,
                modifier = if (horizontalAlign == Alignment.Start) Modifier else Modifier.padding(horizontal = 16.dp)
            )
        }
    }

    val bentoShowcase: @Composable () -> Unit = {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                WelcomeBentoCard(
                    modifier = Modifier.weight(1f),
                    icon = Icons.Default.CalendarToday,
                    iconBg = if (isDark) Color(0xFF1E3A8A).copy(alpha = 0.45f) else Color(0xFFDBEAFE),
                    iconTint = primaryBlue,
                    tag = "Timetable",
                    title = "Your Lectures",
                    description = "Daily classes, halls & lecturers",
                    isDark = isDark,
                    cardBg = cardBg,
                    textPrimary = textPrimary,
                    textSecondary = textSecondary
                )

                WelcomeBentoCard(
                    modifier = Modifier.weight(1f),
                    icon = Icons.Default.MeetingRoom,
                    iconBg = if (isDark) Color(0xFF064E3B).copy(alpha = 0.45f) else Color(0xFFDCFCE7),
                    iconTint = if (isDark) Color(0xFF34D399) else Color(0xFF047857),
                    tag = "Campus",
                    title = "Free Rooms",
                    description = "Locate empty halls for revision",
                    isDark = isDark,
                    cardBg = cardBg,
                    textPrimary = textPrimary,
                    textSecondary = textSecondary
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                WelcomeBentoCard(
                    modifier = Modifier.weight(1f),
                    icon = Icons.Default.TaskAlt,
                    iconBg = if (isDark) Color(0xFF78350F).copy(alpha = 0.4f) else Color(0xFFFEF3C7),
                    iconTint = if (isDark) Color(0xFFFBBF24) else Color(0xFFB45309),
                    tag = "Tasks",
                    title = "Coursework",
                    description = "Track assignments, tests & deadlines",
                    isDark = isDark,
                    cardBg = cardBg,
                    textPrimary = textPrimary,
                    textSecondary = textSecondary
                )

                WelcomeBentoCard(
                    modifier = Modifier.weight(1f),
                    icon = Icons.Default.School,
                    iconBg = if (isDark) Color(0xFF581C87).copy(alpha = 0.4f) else Color(0xFFF3E8FF),
                    iconTint = if (isDark) Color(0xFFA78BFA) else Color(0xFF7C3AED),
                    tag = "100% Local",
                    title = "Study Notes",
                    description = "Write summaries linked to courses",
                    isDark = isDark,
                    cardBg = cardBg,
                    textPrimary = textPrimary,
                    textSecondary = textSecondary
                )
            }
        }
    }

    val disclaimerNoticeCard: @Composable () -> Unit = {
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = cardBg,
            border = BorderStroke(1.dp, if (isDark) ext.borderSubtle else Color(0xFFCBD5E1)),
            shadowElevation = 2.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            Icons.Default.VerifiedUser,
                            contentDescription = null,
                            tint = primaryBlue,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Disclaimer & Terms",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = textPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .desktopHandCursor()
                                .clickable { showDisclaimerDialog = true }
                                .padding(horizontal = 8.dp)
                                .testTag("welcome_disclaimer_button"),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "Disclaimer",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = primaryBlue
                            )
                        }
                        Text("•", color = textMuted, fontSize = 10.sp)
                        Box(
                            modifier = Modifier
                                .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .desktopHandCursor()
                                .clickable { showTermsDialog = true }
                                .padding(horizontal = 8.dp)
                                .testTag("welcome_terms_button"),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "Terms",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = primaryBlue
                            )
                        }
                        Text("•", color = textMuted, fontSize = 10.sp)
                        Box(
                            modifier = Modifier
                                .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .desktopHandCursor()
                                .clickable { showPrivacyDialog = true }
                                .padding(horizontal = 8.dp)
                                .testTag("welcome_privacy_button"),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "Privacy",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = primaryBlue
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(4.dp))

                Text(
                    text = "Lectures is an independent student companion. Timetable slots and schedules are organized for student study convenience.",
                    fontSize = 11.sp,
                    lineHeight = 15.sp,
                    color = textSecondary
                )
            }
        }
    }

    val ctaSection: @Composable (Alignment.Horizontal) -> Unit = { horizontalAlign ->
        Column(
            horizontalAlignment = horizontalAlign,
            modifier = Modifier.fillMaxWidth()
        ) {
            if (restoreFeedback != null) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = ext.infoBg,
                    border = BorderStroke(1.dp, ext.infoBorder),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 8.dp)
                ) {
                    Text(
                        text = restoreFeedback.orEmpty(),
                        fontSize = 12.sp,
                        color = ext.infoText,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                    )
                }
            }

            Button(
                onClick = onGetStarted,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .desktopHandCursor()
                    .testTag("get_started_button"),
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = primaryBlue,
                    contentColor = MaterialTheme.colorScheme.onPrimary
                )
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    Text(
                        "Get Started",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onPrimary
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Icon(
                        Icons.AutoMirrored.Filled.ArrowForward,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            OutlinedButton(
                onClick = {
                    if (isRestoringCloud) return@OutlinedButton
                    scope.launch {
                        isRestoringCloud = true
                        restoreFeedback = null
                        val authRepo = AuthRepository.getInstance()
                        val signInResult = authRepo.signInWithGoogle(context)
                        signInResult.fold(
                            onSuccess = { user ->
                                val application = app
                                if (application == null) {
                                    isRestoringCloud = false
                                    restoreFeedback = "Signed in as ${user.email ?: "your account"}. Tap Get Started to pick your class."
                                } else {
                                    val settingsMgr = UserSettingsSyncManager(
                                        application.etagStore,
                                        application.onboardingDataStore
                                    )
                                    val stats = withContext(application.applicationScope.coroutineContext) {
                                        application.syncRepository.performFullUserSync(
                                            user.uid,
                                            settingsMgr
                                        )
                                    }
                                    val restoredProgramme = application.repository.getInitialProgramme()
                                    if (!restoredProgramme.isNullOrBlank()) {
                                        application.repository.setOnboardingCompleted(true)
                                        AlarmSyncCoordinator.resyncAll(
                                            context = context,
                                            repository = application.repository,
                                            force = true,
                                            reason = "welcome_cloud_restore"
                                        )
                                        isRestoringCloud = false
                                        onCloudRestoreComplete?.invoke()
                                    } else if (stats.status == SyncState.ERROR) {
                                        isRestoringCloud = false
                                        restoreFeedback = stats.errorMessage ?: "Could not reach cloud backup. Continue via Get Started."
                                    } else {
                                        isRestoringCloud = false
                                        restoreFeedback = "Signed in (${stats.notesCount} notes synced), but no saved class group was found — pick your programme below."
                                    }
                                }
                            },
                            onFailure = { err ->
                                isRestoringCloud = false
                                restoreFeedback = err.localizedMessage ?: "Google restore cancelled or unavailable."
                            }
                        )
                    }
                },
                enabled = !isRestoringCloud,
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, ext.borderSubtle),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = primaryBlue),
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 48.dp)
                    .desktopHandCursor(enabled = !isRestoringCloud)
                    .testTag("welcome_restore_button")
            ) {
                if (isRestoringCloud) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                        color = primaryBlue
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Restoring from Google...", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                } else {
                    Icon(
                        imageVector = Icons.Default.CloudDownload,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Returning student? Restore from Google",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "By clicking Get Started, you agree to our Disclaimer & Terms",
                fontSize = 11.sp,
                color = textMuted,
                textAlign = if (horizontalAlign == Alignment.Start) TextAlign.Start else TextAlign.Center
            )

            Spacer(modifier = Modifier.height(2.dp))
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(bgGradient),
        contentAlignment = Alignment.Center
    ) {
        if (windowInfo.isDualPane) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 32.dp, vertical = 24.dp),
                contentAlignment = Alignment.Center
            ) {
                Row(
                    modifier = Modifier
                        .widthIn(max = 1080.dp)
                        .fillMaxWidth()
                        .testTag("welcome_desktop_showcase"),
                    horizontalArrangement = Arrangement.spacedBy(32.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(18.dp)
                    ) {
                        heroHeader(Alignment.Start)
                        disclaimerNoticeCard()
                        ctaSection(Alignment.Start)
                    }

                    Column(
                        modifier = Modifier.weight(1.1f),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        bentoShowcase()
                    }
                }
            }
        } else {
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding(),
                contentAlignment = Alignment.TopCenter
            ) {
                Column(
                    modifier = Modifier
                        .widthIn(max = 680.dp)
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .heightIn(min = maxHeight)
                        .padding(horizontal = 20.dp, vertical = 16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = if (windowInfo.isShort) Arrangement.spacedBy(16.dp) else Arrangement.SpaceBetween
                ) {
                    heroHeader(Alignment.CenterHorizontally)
                    bentoShowcase()
                    disclaimerNoticeCard()
                    ctaSection(Alignment.CenterHorizontally)
                }
            }
        }
    }
}

@Composable
fun WelcomeBentoCard(
    modifier: Modifier = Modifier,
    icon: ImageVector,
    iconBg: Color,
    iconTint: Color,
    tag: String,
    title: String,
    description: String,
    isDark: Boolean,
    cardBg: Color,
    textPrimary: Color,
    textSecondary: Color
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = cardBg,
        border = BorderStroke(1.dp, LocalExtendedColors.current.borderSubtle),
        shadowElevation = 1.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(iconBg),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = iconTint,
                        modifier = Modifier.size(18.dp)
                    )
                }

                Box(
                    modifier = Modifier
                        .background(
                            iconBg.copy(alpha = if (isDark) 0.35f else 0.7f),
                            RoundedCornerShape(6.dp)
                        )
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = tag,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Bold,
                        color = iconTint
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            Text(
                text = title,
                fontWeight = FontWeight.Bold,
                fontSize = 13.sp,
                color = textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = description,
                fontSize = 11.sp,
                lineHeight = 14.sp,
                color = textSecondary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
