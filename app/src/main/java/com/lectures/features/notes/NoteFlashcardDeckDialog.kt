package com.lectures.features.notes

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Flip
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Style
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.lectures.ui.LocalExtendedColors
import com.lectures.ui.components.desktopHandCursor

@Composable
internal fun NoteFlashcardDeckDialog(
    deckTitle: String,
    cards: List<StudyFlashcard>,
    onInsertTemplate: (() -> Unit)? = null,
    onDismiss: () -> Unit
) {
    val ext = LocalExtendedColors.current
    val density = LocalDensity.current.density

    // Snapshot the deck on open so background note updates do not reset study progress mid-session
    val sessionCards = remember { cards.toList() }
    val queue = remember { mutableStateListOf<StudyFlashcard>().apply { addAll(sessionCards) } }
    val missedCards = remember { mutableStateListOf<StudyFlashcard>() }
    var currentIndex by remember { mutableIntStateOf(0) }
    var isFlipped by remember { mutableStateOf(false) }
    var easyCount by remember { mutableIntStateOf(0) }
    var goodCount by remember { mutableIntStateOf(0) }
    var againCount by remember { mutableIntStateOf(0) }

    val activeCard = queue.getOrNull(currentIndex)
    val isFinished = sessionCards.isNotEmpty() && activeCard == null
    val totalInitial = sessionCards.size.coerceAtLeast(1)
    val completedProgress = (currentIndex.toFloat() / queue.size.coerceAtLeast(1).toFloat()).coerceIn(0f, 1f)

    val rateCard: (FlashcardRating) -> Unit = { rating ->
        val card = activeCard
        if (card != null) {
            when (rating) {
                FlashcardRating.AGAIN -> {
                    againCount++
                    if (missedCards.none { it.id == card.id }) missedCards.add(card)
                    // Re-queue 2 slots ahead or at end so user practices it again this session
                    val insertPos = (currentIndex + 3).coerceAtMost(queue.size)
                    queue.add(insertPos, card)
                }
                FlashcardRating.GOOD -> goodCount++
                FlashcardRating.EASY -> easyCount++
            }
            isFlipped = false
            currentIndex++
        }
    }

    val rotation by animateFloatAsState(
        targetValue = if (isFlipped) 180f else 0f,
        animationSpec = tween(durationMillis = 280, easing = FastOutSlowInEasing),
        label = "flashcard_flip"
    )

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            color = ext.surfaceBase,
            modifier = Modifier
                .fillMaxSize()
                .onPreviewKeyEvent { event ->
                    if (event.type == KeyEventType.KeyDown && activeCard != null) {
                        when (event.key) {
                            Key.Spacebar -> {
                                isFlipped = !isFlipped
                                true
                            }
                            Key.One -> if (isFlipped) { rateCard(FlashcardRating.AGAIN); true } else false
                            Key.Two -> if (isFlipped) { rateCard(FlashcardRating.GOOD); true } else false
                            Key.Three -> if (isFlipped) { rateCard(FlashcardRating.EASY); true } else false
                            Key.Escape -> {
                                onDismiss()
                                true
                            }
                            else -> false
                        }
                    } else false
                }
                .testTag("flashcard_deck_dialog")
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                // Header
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 640.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Style,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        Column {
                            Text(
                                text = deckTitle,
                                fontSize = 17.sp,
                                fontWeight = FontWeight.Bold,
                                color = ext.textPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = if (sessionCards.isEmpty()) {
                                    "Active Recall Study"
                                } else if (isFinished) {
                                    "Session complete"
                                } else {
                                    "Card ${currentIndex + 1} of ${queue.size}"
                                },
                                fontSize = 12.sp,
                                color = ext.textMuted
                            )
                        }
                    }
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .size(48.dp)
                            .desktopHandCursor()
                            .testTag("flashcard_close_btn")
                    ) {
                        Icon(Icons.Default.Close, contentDescription = "Close Flashcards", tint = ext.textPrimary)
                    }
                }

                if (sessionCards.isNotEmpty() && !isFinished) {
                    Spacer(modifier = Modifier.height(10.dp))
                    LinearProgressIndicator(
                        progress = { completedProgress },
                        modifier = Modifier
                            .fillMaxWidth()
                            .widthIn(max = 640.dp)
                            .height(6.dp)
                            .clip(RoundedCornerShape(3.dp)),
                        color = MaterialTheme.colorScheme.primary,
                        trackColor = ext.borderSubtle
                    )
                }

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .widthIn(max = 640.dp),
                    contentAlignment = Alignment.Center
                ) {
                    when {
                        sessionCards.isEmpty() -> {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .verticalScroll(rememberScrollState())
                                    .padding(vertical = 20.dp, horizontal = 8.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(64.dp)
                                        .clip(RoundedCornerShape(18.dp))
                                        .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.Style,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(30.dp)
                                    )
                                }
                                Text(
                                    text = "Turn your notes into cards",
                                    fontSize = 19.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = ext.textPrimary,
                                    textAlign = TextAlign.Center
                                )
                                Text(
                                    text = "Cards are created automatically from any of these three patterns in your notes:",
                                    fontSize = 13.sp,
                                    color = ext.textSecondary,
                                    textAlign = TextAlign.Center,
                                    lineHeight = 19.sp,
                                    modifier = Modifier.padding(horizontal = 8.dp)
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                FlashcardPatternExampleTile(
                                    badge = "CLOZE",
                                    title = "Highlight key terms",
                                    snippet = "Time complexity is ==O(n log n)==."
                                )
                                FlashcardPatternExampleTile(
                                    badge = "TERM",
                                    title = "Bold term & definition",
                                    snippet = "**Recursion**: A function calling itself."
                                )
                                FlashcardPatternExampleTile(
                                    badge = "Q&A",
                                    title = "Question callout block",
                                    snippet = "> [!QUESTION] Why index a table?\n> Faster lookups without full scans."
                                )
                                Spacer(modifier = Modifier.height(8.dp))
                                if (onInsertTemplate != null) {
                                    Button(
                                        onClick = onInsertTemplate,
                                        shape = RoundedCornerShape(16.dp),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .defaultMinSize(minHeight = 48.dp)
                                            .desktopHandCursor()
                                            .testTag("flashcard_insert_template_btn")
                                    ) {
                                        Text(
                                            text = "Insert Q&A Template",
                                            fontSize = 14.sp,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    }
                                    TextButton(
                                        onClick = onDismiss,
                                        modifier = Modifier
                                            .defaultMinSize(minHeight = 48.dp)
                                            .desktopHandCursor()
                                    ) {
                                        Text("Back to Note", fontSize = 13.sp)
                                    }
                                } else {
                                    OutlinedButton(
                                        onClick = onDismiss,
                                        shape = RoundedCornerShape(16.dp),
                                        modifier = Modifier
                                            .defaultMinSize(minHeight = 48.dp)
                                            .desktopHandCursor()
                                    ) {
                                        Text("Got It", fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold)
                                    }
                                }
                            }
                        }

                        isFinished -> {
                            val totalRated = (easyCount + goodCount + againCount).coerceAtLeast(1)
                            val masteryPct = (((easyCount + goodCount).toFloat() / totalRated.toFloat()) * 100f).toInt()
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(14.dp),
                                modifier = Modifier.padding(24.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.CheckCircle,
                                    contentDescription = null,
                                    tint = Color(0xFF16A34A),
                                    modifier = Modifier.size(56.dp)
                                )
                                Text(
                                    text = "Deck Complete!",
                                    fontSize = 22.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = ext.textPrimary
                                )
                                Text(
                                    text = "$totalInitial cards studied · $masteryPct% confident recall",
                                    fontSize = 14.sp,
                                    color = ext.textSecondary
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                    StatPill("Easy", easyCount, Color(0xFF16A34A))
                                    StatPill("Good", goodCount, MaterialTheme.colorScheme.primary)
                                    StatPill("Again", againCount, MaterialTheme.colorScheme.error)
                                }
                                Spacer(modifier = Modifier.height(6.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    if (missedCards.isNotEmpty()) {
                                        OutlinedButton(
                                            onClick = {
                                                val retry = missedCards.toList()
                                                queue.clear()
                                                queue.addAll(retry)
                                                missedCards.clear()
                                                currentIndex = 0
                                                isFlipped = false
                                                easyCount = 0; goodCount = 0; againCount = 0
                                            },
                                            modifier = Modifier.defaultMinSize(minHeight = 48.dp).desktopHandCursor()
                                        ) {
                                            Text("Review Missed (${missedCards.size})")
                                        }
                                    }
                                    Button(
                                        onClick = {
                                            queue.clear()
                                            queue.addAll(sessionCards)
                                            missedCards.clear()
                                            currentIndex = 0
                                            isFlipped = false
                                            easyCount = 0; goodCount = 0; againCount = 0
                                        },
                                        modifier = Modifier.defaultMinSize(minHeight = 48.dp).desktopHandCursor()
                                    ) {
                                        Icon(Icons.Outlined.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("Restart")
                                    }
                                }
                            }
                        }

                        activeCard != null -> {
                            val showingBack = rotation > 90f
                            Surface(
                                shape = RoundedCornerShape(24.dp),
                                color = ext.surfaceCard,
                                tonalElevation = 4.dp,
                                border = BorderStroke(
                                    width = 1.2.dp,
                                    color = if (showingBack) MaterialTheme.colorScheme.primary.copy(alpha = 0.45f) else ext.borderSubtle
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 290.dp, max = 460.dp)
                                    .graphicsLayer {
                                        rotationY = rotation
                                        cameraDistance = 12f * density
                                    }
                                    .clip(RoundedCornerShape(24.dp))
                                    .clickable { isFlipped = !isFlipped }
                                    .desktopHandCursor()
                                    .testTag("flashcard_surface")
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .background(
                                            if (showingBack) {
                                                Brush.verticalGradient(
                                                    listOf(
                                                        MaterialTheme.colorScheme.primary.copy(alpha = 0.08f),
                                                        ext.surfaceCard
                                                    )
                                                )
                                            } else {
                                                Brush.verticalGradient(listOf(ext.surfaceCard, ext.surfaceCard))
                                            }
                                        )
                                        .graphicsLayer {
                                            if (showingBack) rotationY = 180f
                                        }
                                        .padding(24.dp)
                                ) {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .verticalScroll(rememberScrollState()),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(16.dp)
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Surface(
                                                shape = RoundedCornerShape(8.dp),
                                                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)
                                            ) {
                                                Text(
                                                    text = "${activeCard.type.badge} · ${activeCard.courseCode}",
                                                    fontSize = 11.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = MaterialTheme.colorScheme.primary,
                                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                                )
                                            }
                                            Text(
                                                text = if (showingBack) "ANSWER" else "PROMPT",
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = ext.textMuted
                                            )
                                        }

                                        Spacer(modifier = Modifier.height(18.dp))

                                        Text(
                                            text = if (showingBack) activeCard.answer else activeCard.prompt,
                                            fontSize = if (showingBack) 19.sp else 21.sp,
                                            fontWeight = if (showingBack) FontWeight.Medium else FontWeight.SemiBold,
                                            color = ext.textPrimary,
                                            textAlign = TextAlign.Center,
                                            lineHeight = 29.sp
                                        )

                                        Spacer(modifier = Modifier.height(18.dp))

                                        Text(
                                            text = activeCard.sourceNoteTitle,
                                            fontSize = 12.sp,
                                            color = ext.textMuted,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        if (!showingBack) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Outlined.Flip,
                                                    contentDescription = null,
                                                    tint = MaterialTheme.colorScheme.primary,
                                                    modifier = Modifier.size(16.dp)
                                                )
                                                Text(
                                                    text = "Tap card to reveal answer",
                                                    fontSize = 12.5.sp,
                                                    fontWeight = FontWeight.Medium,
                                                    color = MaterialTheme.colorScheme.primary
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // Bottom Rating Controls
                if (activeCard != null) {
                    Spacer(modifier = Modifier.height(14.dp))
                    AnimatedContent(
                        targetState = isFlipped,
                        transitionSpec = { fadeIn() togetherWith fadeOut() },
                        modifier = Modifier
                            .fillMaxWidth()
                            .widthIn(max = 640.dp),
                        label = "flashcard_controls"
                    ) { revealed ->
                        if (!revealed) {
                            Button(
                                onClick = { isFlipped = true },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .defaultMinSize(minHeight = 52.dp)
                                    .desktopHandCursor()
                                    .testTag("flashcard_reveal_btn")
                            ) {
                                Icon(Icons.Outlined.Flip, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Show Answer", fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                            }
                        } else {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                OutlinedButton(
                                    onClick = { rateCard(FlashcardRating.AGAIN) },
                                    colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.5f)),
                                    modifier = Modifier
                                        .weight(1f)
                                        .defaultMinSize(minHeight = 52.dp)
                                        .desktopHandCursor()
                                        .testTag("flashcard_rate_again_btn")
                                ) {
                                    Text("Again", fontWeight = FontWeight.Bold)
                                }
                                Button(
                                    onClick = { rateCard(FlashcardRating.GOOD) },
                                    modifier = Modifier
                                        .weight(1f)
                                        .defaultMinSize(minHeight = 52.dp)
                                        .desktopHandCursor()
                                        .testTag("flashcard_rate_good_btn")
                                ) {
                                    Text("Good", fontWeight = FontWeight.Bold)
                                }
                                Button(
                                    onClick = { rateCard(FlashcardRating.EASY) },
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = Color(0xFF16A34A),
                                        contentColor = Color.White
                                    ),
                                    modifier = Modifier
                                        .weight(1f)
                                        .defaultMinSize(minHeight = 52.dp)
                                        .desktopHandCursor()
                                        .testTag("flashcard_rate_easy_btn")
                                ) {
                                    Text("Easy", fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FlashcardPatternExampleTile(
    badge: String,
    title: String,
    snippet: String
) {
    val ext = LocalExtendedColors.current
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = ext.surfaceCard,
        border = BorderStroke(1.dp, ext.borderSubtle),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)
                ) {
                    Text(
                        text = badge,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
                Text(
                    text = title,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = ext.textPrimary
                )
            }
            Text(
                text = snippet,
                fontSize = 12.sp,
                color = ext.textSecondary,
                lineHeight = 17.sp
            )
        }
    }
}

@Composable
private fun StatPill(label: String, count: Int, color: Color) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = color.copy(alpha = 0.12f)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(text = "$count", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = color)
            Text(text = label, fontSize = 11.sp, color = color.copy(alpha = 0.85f))
        }
    }
}
