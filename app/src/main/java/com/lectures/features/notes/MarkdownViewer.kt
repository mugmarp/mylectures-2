package com.lectures.features.notes

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.BitmapFactory
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.DisableSelection
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.HelpOutline
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import com.lectures.core.storage.AttachmentStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lectures.ui.LocalAppTheme
import com.lectures.ui.LocalExtendedColors
import com.lectures.ui.components.desktopHandCursor
import com.lectures.ui.components.desktopHoverable

@Composable
fun MarkdownViewer(
    markdown: String,
    modifier: Modifier = Modifier,
    onToggleChecklist: ((lineIndex: Int) -> Unit)? = null,
    onWikiLinkClick: ((title: String) -> Unit)? = null,
    onUrlClick: ((url: String) -> Unit)? = null,
    onWikiLinkExists: ((title: String) -> Boolean)? = null
) {
    val context = LocalContext.current
    val isDark = LocalAppTheme.current.isDark
    val ext = LocalExtendedColors.current
    val blocks = remember(markdown) { MarkdownUtils.parseBlocks(markdown) }

    if (markdown.isBlank()) {
        Box(
            modifier = modifier
                .fillMaxWidth()
                .padding(vertical = 24.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                "This note is empty. Switch to Write mode or choose a template to add content.",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = 13.sp,
                fontStyle = FontStyle.Italic
            )
        }
        return
    }

    SelectionContainer(modifier = modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
        blocks.forEachIndexed { blockIdx, block ->
            when (block) {
                // 1. Headers (H1 to H6)
                is MarkdownBlock.Header -> {
                    val (fontSize, fontWeight, color, topPad) = when (block.level) {
                        1 -> Quadruple(22.sp, FontWeight.ExtraBold, MaterialTheme.colorScheme.primary, 12.dp)
                        2 -> Quadruple(18.sp, FontWeight.Bold, MaterialTheme.colorScheme.onSurface, 10.dp)
                        3 -> Quadruple(16.sp, FontWeight.SemiBold, MaterialTheme.colorScheme.onSurface, 8.dp)
                        4 -> Quadruple(15.sp, FontWeight.SemiBold, MaterialTheme.colorScheme.onSurfaceVariant, 6.dp)
                        5 -> Quadruple(14.sp, FontWeight.Medium, MaterialTheme.colorScheme.onSurfaceVariant, 4.dp)
                        else -> Quadruple(13.sp, FontWeight.Medium, MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f), 4.dp)
                    }

                    Spacer(modifier = Modifier.height(topPad))
                    Text(
                        text = MarkdownUtils.renderInlineMarkdown(
                            text = block.text,
                            isDark = isDark,
                            primaryColor = color,
                            onSurfaceColor = color,
                            codeBgColor = ext.surfaceElevated,
                            onWikiLinkClick = onWikiLinkClick,
                            onUrlClick = onUrlClick,
                            onWikiLinkExists = onWikiLinkExists
                        ),
                        fontSize = fontSize,
                        fontWeight = fontWeight,
                        color = color,
                        lineHeight = (fontSize.value * 1.3).sp
                    )
                    if (block.level == 1) {
                        HorizontalDivider(
                            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.25f),
                            thickness = 1.dp,
                            modifier = Modifier.padding(top = 4.dp, bottom = 2.dp)
                        )
                    }
                }

                // 2. Obsidian Callouts (> [!NOTE], > [!WARNING], etc.)
                is MarkdownBlock.Callout -> {
                    val (calloutColor, calloutBg, calloutIcon) = when (block.type) {
                        CalloutType.NOTE -> Triple(
                            if (isDark) Color(0xFF60A5FA) else Color(0xFF2563EB),
                            if (isDark) Color(0xFF172554).copy(alpha = 0.45f) else Color(0xFFEFF6FF),
                            Icons.Outlined.Info
                        )
                        CalloutType.TIP -> Triple(
                            if (isDark) Color(0xFF2DD4BF) else Color(0xFF0D9488),
                            if (isDark) Color(0xFF134E4A).copy(alpha = 0.45f) else Color(0xFFF0FDFA),
                            Icons.Outlined.Lightbulb
                        )
                        CalloutType.IMPORTANT -> Triple(
                            if (isDark) Color(0xFFA78BFA) else Color(0xFF7C3AED),
                            if (isDark) Color(0xFF4C1D95).copy(alpha = 0.42f) else Color(0xFFFAF5FF),
                            Icons.Outlined.PriorityHigh
                        )
                        CalloutType.WARNING -> Triple(
                            if (isDark) Color(0xFFFBBF24) else Color(0xFFD97706),
                            if (isDark) Color(0xFF78350F).copy(alpha = 0.42f) else Color(0xFFFFFBEB),
                            Icons.Outlined.WarningAmber
                        )
                        CalloutType.DANGER -> Triple(
                            if (isDark) Color(0xFFF87171) else Color(0xFFDC2626),
                            if (isDark) Color(0xFF7F1D1D).copy(alpha = 0.45f) else Color(0xFFFEF2F2),
                            Icons.Outlined.ErrorOutline
                        )
                        CalloutType.SUCCESS -> Triple(
                            if (isDark) Color(0xFF4ADE80) else Color(0xFF16A34A),
                            if (isDark) Color(0xFF14532D).copy(alpha = 0.45f) else Color(0xFFF0FDF4),
                            Icons.Outlined.CheckCircle
                        )
                        CalloutType.INFO -> Triple(
                            if (isDark) Color(0xFF38BDF8) else Color(0xFF0284C7),
                            if (isDark) Color(0xFF0C4A6E).copy(alpha = 0.45f) else Color(0xFFF0F9FF),
                            Icons.Outlined.Info
                        )
                        CalloutType.QUESTION -> Triple(
                            if (isDark) Color(0xFFFACC15) else Color(0xFFCA8A04),
                            if (isDark) Color(0xFF713F12).copy(alpha = 0.42f) else Color(0xFFFEFCE8),
                            Icons.AutoMirrored.Outlined.HelpOutline
                        )
                        CalloutType.EXAMPLE -> Triple(
                            if (isDark) Color(0xFF818CF8) else Color(0xFF4F46E5),
                            if (isDark) Color(0xFF312E81).copy(alpha = 0.45f) else Color(0xFFEEF2FF),
                            Icons.Outlined.Science
                        )
                        CalloutType.QUOTE -> Triple(
                            ext.textMuted,
                            ext.surfaceElevated,
                            Icons.Default.FormatQuote
                        )
                    }

                    var isExpanded by remember(blockIdx, block.type, block.defaultCollapsed) {
                        mutableStateOf(!block.isFoldable || !block.defaultCollapsed)
                    }
                    val chevronRotation by animateFloatAsState(
                        targetValue = if (isExpanded) 180f else 0f,
                        label = "callout_chevron_rotation"
                    )

                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp),
                        shape = RoundedCornerShape(12.dp),
                        colors = CardDefaults.cardColors(containerColor = calloutBg),
                        border = BorderStroke(1.5.dp, calloutColor.copy(alpha = 0.5f))
                    ) {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .let { mod ->
                                        if (block.isFoldable) {
                                            mod.defaultMinSize(minHeight = 48.dp)
                                                .desktopHandCursor()
                                                .clickable { isExpanded = !isExpanded }
                                        } else {
                                            mod
                                        }
                                    }
                                    .padding(horizontal = 14.dp, vertical = if (block.isFoldable) 10.dp else 12.dp)
                            ) {
                                Icon(
                                    imageVector = calloutIcon,
                                    contentDescription = null,
                                    tint = calloutColor,
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = block.title,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = calloutColor,
                                    modifier = Modifier.weight(1f)
                                )
                                if (block.isFoldable) {
                                    Icon(
                                        imageVector = Icons.Default.ExpandMore,
                                        contentDescription = if (isExpanded) "Collapse callout" else "Expand callout",
                                        tint = calloutColor,
                                        modifier = Modifier
                                            .size(20.dp)
                                            .rotate(chevronRotation)
                                    )
                                }
                            }
                            AnimatedVisibility(
                                visible = block.content.isNotBlank() && isExpanded,
                                enter = expandVertically() + fadeIn(),
                                exit = shrinkVertically() + fadeOut()
                            ) {
                                val nestedBlocks = remember(block.content) { MarkdownUtils.parseBlocks(block.content) }
                                Column(
                                    verticalArrangement = Arrangement.spacedBy(4.dp),
                                    modifier = Modifier.padding(start = 14.dp, end = 14.dp, bottom = 14.dp)
                                ) {
                                    nestedBlocks.forEach { inner ->
                                        when (inner) {
                                            is MarkdownBlock.BulletItem -> Row(
                                                modifier = Modifier.padding(start = (inner.indentLevel * 14).dp),
                                                verticalAlignment = Alignment.Top
                                            ) {
                                                Box(
                                                    modifier = Modifier
                                                        .padding(top = 8.dp)
                                                        .size(4.dp)
                                                        .clip(CircleShape)
                                                        .background(calloutColor)
                                                )
                                                Spacer(modifier = Modifier.width(8.dp))
                                                Text(
                                                    text = MarkdownUtils.renderInlineMarkdown(
                                                        inner.text, isDark, calloutColor,
                                                        onSurfaceColor = ext.textPrimary,
                                                        codeBgColor = ext.surfaceElevated,
                                                        onWikiLinkClick = onWikiLinkClick,
                                                        onUrlClick = onUrlClick,
                                                        onWikiLinkExists = onWikiLinkExists
                                                    ),
                                                    fontSize = 13.5.sp,
                                                    color = MaterialTheme.colorScheme.onSurface,
                                                    lineHeight = 20.sp
                                                )
                                            }
                                            is MarkdownBlock.NumberedItem -> Row(
                                                modifier = Modifier.padding(start = (inner.indentLevel * 14).dp),
                                                verticalAlignment = Alignment.Top
                                            ) {
                                                Text(
                                                    text = "${inner.number}.",
                                                    fontSize = 13.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = calloutColor
                                                )
                                                Spacer(modifier = Modifier.width(6.dp))
                                                Text(
                                                    text = MarkdownUtils.renderInlineMarkdown(
                                                        inner.text, isDark, calloutColor,
                                                        onSurfaceColor = ext.textPrimary,
                                                        codeBgColor = ext.surfaceElevated,
                                                        onWikiLinkClick = onWikiLinkClick,
                                                        onUrlClick = onUrlClick,
                                                        onWikiLinkExists = onWikiLinkExists
                                                    ),
                                                    fontSize = 13.5.sp,
                                                    color = MaterialTheme.colorScheme.onSurface,
                                                    lineHeight = 20.sp
                                                )
                                            }
                                            is MarkdownBlock.EmptyLine -> Spacer(modifier = Modifier.height(2.dp))
                                            else -> {
                                                val raw = when (inner) {
                                                    is MarkdownBlock.Paragraph -> inner.text
                                                    is MarkdownBlock.Header -> inner.text
                                                    is MarkdownBlock.BlockQuote -> inner.text
                                                    is MarkdownBlock.ChecklistItem -> inner.text
                                                    else -> ""
                                                }
                                                if (raw.isNotBlank()) {
                                                    Text(
                                                        text = MarkdownUtils.renderInlineMarkdown(
                                                            raw, isDark, calloutColor,
                                                            onSurfaceColor = ext.textPrimary,
                                                            codeBgColor = ext.surfaceElevated,
                                                            onWikiLinkClick = onWikiLinkClick,
                                                            onUrlClick = onUrlClick,
                                                            onWikiLinkExists = onWikiLinkExists
                                                        ),
                                                        fontSize = 13.5.sp,
                                                        color = MaterialTheme.colorScheme.onSurface,
                                                        lineHeight = 21.sp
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

                // 3. Markdown Table (| Col 1 | Col 2 |)
                is MarkdownBlock.Table -> {
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 6.dp),
                        shape = RoundedCornerShape(10.dp),
                        colors = CardDefaults.cardColors(containerColor = ext.surfaceCard),
                        border = BorderStroke(1.dp, ext.borderSubtle)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState())
                        ) {
                            // Header Row
                            Row(
                                modifier = Modifier
                                    .background(ext.surfaceElevated)
                                    .padding(horizontal = 4.dp, vertical = 8.dp)
                            ) {
                                block.headers.forEachIndexed { colIndex, header ->
                                    val alignment = block.alignments.getOrElse(colIndex) { TableAlignment.LEFT }
                                    Box(
                                        modifier = Modifier
                                            .widthIn(min = 100.dp, max = 220.dp)
                                            .padding(horizontal = 10.dp, vertical = 4.dp),
                                        contentAlignment = when (alignment) {
                                            TableAlignment.CENTER -> Alignment.Center
                                            TableAlignment.RIGHT -> Alignment.CenterEnd
                                            else -> Alignment.CenterStart
                                        }
                                    ) {
                                        Text(
                                            text = MarkdownUtils.renderInlineMarkdown(
                                                header,
                                                isDark,
                                                MaterialTheme.colorScheme.primary,
                                                onSurfaceColor = ext.textPrimary,
                                                codeBgColor = ext.surfaceElevated,
                                                onWikiLinkClick = onWikiLinkClick,
                                                onUrlClick = onUrlClick,
                                                onWikiLinkExists = onWikiLinkExists
                                            ),
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.primary,
                                            textAlign = when (alignment) {
                                                TableAlignment.CENTER -> TextAlign.Center
                                                TableAlignment.RIGHT -> TextAlign.End
                                                else -> TextAlign.Start
                                            }
                                        )
                                    }
                                }
                            }

                            HorizontalDivider(color = ext.borderStrong, thickness = 1.dp)

                            // Data Rows
                            block.rows.forEachIndexed { rowIndex, row ->
                                val rowBg = if (rowIndex % 2 == 1) {
                                    ext.surfaceBase.copy(alpha = 0.6f)
                                } else Color.Transparent

                                Row(
                                    modifier = Modifier
                                        .background(rowBg)
                                        .padding(horizontal = 4.dp, vertical = 6.dp)
                                ) {
                                    row.forEachIndexed { colIndex, cell ->
                                        val alignment = block.alignments.getOrElse(colIndex) { TableAlignment.LEFT }
                                        Box(
                                            modifier = Modifier
                                                .widthIn(min = 100.dp, max = 220.dp)
                                                .padding(horizontal = 10.dp, vertical = 4.dp),
                                            contentAlignment = when (alignment) {
                                                TableAlignment.CENTER -> Alignment.Center
                                                TableAlignment.RIGHT -> Alignment.CenterEnd
                                                else -> Alignment.CenterStart
                                            }
                                        ) {
                                            Text(
                                                text = MarkdownUtils.renderInlineMarkdown(
                                                    cell,
                                                    isDark,
                                                    MaterialTheme.colorScheme.primary,
                                                    onSurfaceColor = ext.textPrimary,
                                                    codeBgColor = ext.surfaceElevated,
                                                    onWikiLinkClick = onWikiLinkClick,
                                                    onUrlClick = onUrlClick,
                                                    onWikiLinkExists = onWikiLinkExists
                                                ),
                                                fontSize = 12.5.sp,
                                                color = MaterialTheme.colorScheme.onSurface,
                                                lineHeight = 18.sp,
                                                textAlign = when (alignment) {
                                                    TableAlignment.CENTER -> TextAlign.Center
                                                    TableAlignment.RIGHT -> TextAlign.End
                                                    else -> TextAlign.Start
                                                }
                                            )
                                        }
                                    }
                                }
                                if (rowIndex < block.rows.lastIndex) {
                                    HorizontalDivider(color = ext.borderSubtle.copy(alpha = 0.65f), thickness = 0.5.dp)
                                }
                            }
                        }
                    }
                }

                // 4. Math Block ($$ formula $$)
                is MarkdownBlock.MathBlock -> {
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 6.dp),
                        shape = RoundedCornerShape(12.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = if (isDark) ext.surfaceBase else ext.infoBg
                        ),
                        border = BorderStroke(1.dp, if (isDark) ext.borderSubtle else ext.infoBorder)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            DisableSelection {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "EQUATION",
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.primary,
                                        letterSpacing = 0.5.sp
                                    )
                                    IconButton(
                                        onClick = {
                                            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                            clipboard.setPrimaryClip(ClipData.newPlainText("Formula", block.formula))
                                            Toast.makeText(context, "Formula copied", Toast.LENGTH_SHORT).show()
                                        },
                                        modifier = Modifier
                                            .size(48.dp)
                                            .desktopHandCursor()
                                    ) {
                                        Icon(
                                            Icons.Outlined.ContentCopy,
                                            contentDescription = "Copy formula",
                                            tint = ext.textMuted,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                            }
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = remember(block.formula) { MarkdownUtils.prettyFormatEquation(block.formula) },
                                fontFamily = FontFamily.Serif,
                                fontStyle = FontStyle.Italic,
                                fontSize = 16.sp,
                                color = if (isDark) ext.infoText else MaterialTheme.colorScheme.primary,
                                lineHeight = 24.sp,
                                textAlign = TextAlign.Center,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState())
                            )
                        }
                    }
                }

                // 5. Checklist Item (isolated from SelectionContainer for crisp tap handling)
                is MarkdownBlock.ChecklistItem -> {
                    DisableSelection {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 48.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .let { mod ->
                                    if (onToggleChecklist != null) {
                                        mod.desktopHoverable()
                                            .desktopHandCursor()
                                            .clickable { onToggleChecklist.invoke(block.lineIndex) }
                                    } else mod
                                }
                                .padding(vertical = 2.dp, horizontal = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(
                                checked = block.isChecked,
                                onCheckedChange = null,
                                colors = CheckboxDefaults.colors(
                                    checkedColor = MaterialTheme.colorScheme.primary,
                                    uncheckedColor = MaterialTheme.colorScheme.onSurfaceVariant
                                ),
                                modifier = Modifier.size(22.dp)
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(
                                text = MarkdownUtils.renderInlineMarkdown(
                                    block.text,
                                    isDark,
                                    MaterialTheme.colorScheme.primary,
                                    onSurfaceColor = ext.textPrimary,
                                    codeBgColor = ext.surfaceElevated,
                                    onWikiLinkClick = onWikiLinkClick,
                                    onUrlClick = onUrlClick,
                                    onWikiLinkExists = onWikiLinkExists
                                ),
                                fontSize = 14.sp,
                                color = if (block.isChecked) {
                                    MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
                                } else {
                                    MaterialTheme.colorScheme.onSurface
                                },
                                textDecoration = if (block.isChecked) TextDecoration.LineThrough else TextDecoration.None,
                                lineHeight = 20.sp,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }

                // 6. Bullet Item
                is MarkdownBlock.BulletItem -> {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = (block.indentLevel * 16).dp, top = 2.dp, bottom = 2.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Box(
                            modifier = Modifier
                                .padding(top = 7.dp)
                                .size(5.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primary)
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = MarkdownUtils.renderInlineMarkdown(
                                block.text,
                                isDark,
                                MaterialTheme.colorScheme.primary,
                                onSurfaceColor = ext.textPrimary,
                                codeBgColor = ext.surfaceElevated,
                                onWikiLinkClick = onWikiLinkClick,
                                onUrlClick = onUrlClick,
                                onWikiLinkExists = onWikiLinkExists
                            ),
                            fontSize = 14.sp,
                            color = MaterialTheme.colorScheme.onSurface,
                            lineHeight = 22.sp,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                // 7. Numbered Item
                is MarkdownBlock.NumberedItem -> {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = (block.indentLevel * 16).dp, top = 2.dp, bottom = 2.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        DisableSelection {
                            Box(
                                modifier = Modifier
                                    .padding(top = 2.dp)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.primaryContainer)
                                    .padding(horizontal = 6.dp, vertical = 2.dp)
                            ) {
                                Text(
                                    text = block.number,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = MarkdownUtils.renderInlineMarkdown(
                                block.text,
                                isDark,
                                MaterialTheme.colorScheme.primary,
                                onSurfaceColor = ext.textPrimary,
                                codeBgColor = ext.surfaceElevated,
                                onWikiLinkClick = onWikiLinkClick,
                                onUrlClick = onUrlClick,
                                onWikiLinkExists = onWikiLinkExists
                            ),
                            fontSize = 14.sp,
                            color = MaterialTheme.colorScheme.onSurface,
                            lineHeight = 22.sp,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                // 8. BlockQuote
                is MarkdownBlock.BlockQuote -> {
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp),
                        shape = RoundedCornerShape(10.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
                        ),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.Top
                        ) {
                            Icon(
                                Icons.Default.FormatQuote,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = MarkdownUtils.renderInlineMarkdown(
                                    block.text,
                                    isDark,
                                    MaterialTheme.colorScheme.primary,
                                    onSurfaceColor = ext.textPrimary,
                                    codeBgColor = ext.surfaceElevated,
                                    onWikiLinkClick = onWikiLinkClick,
                                    onUrlClick = onUrlClick,
                                    onWikiLinkExists = onWikiLinkExists
                                ),
                                fontSize = 13.sp,
                                fontStyle = FontStyle.Italic,
                                color = MaterialTheme.colorScheme.onSurface,
                                lineHeight = 20.sp
                            )
                        }
                    }
                }

                // 9. Code Block with 1-Tap Copy & Language Badge
                is MarkdownBlock.CodeBlock -> {
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 6.dp),
                        shape = RoundedCornerShape(10.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = if (isDark) Color(0xFF0F172A) else Color(0xFF1E293B)
                        )
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            DisableSelection {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = (block.language ?: "CODE").uppercase(java.util.Locale.ROOT),
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = Color(0xFF38BDF8)
                                    )
                                    IconButton(
                                        onClick = {
                                            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                            clipboard.setPrimaryClip(ClipData.newPlainText("Code", block.code))
                                            Toast.makeText(context, "Code copied to clipboard", Toast.LENGTH_SHORT).show()
                                        },
                                        modifier = Modifier
                                            .size(48.dp)
                                            .desktopHandCursor()
                                    ) {
                                        Icon(
                                            Icons.Outlined.ContentCopy,
                                            contentDescription = "Copy code",
                                            tint = Color(0xFF94A3B8),
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                            }
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = block.code,
                                fontFamily = FontFamily.Monospace,
                                fontSize = 12.sp,
                                color = Color(0xFFF1F5F9),
                                lineHeight = 18.sp,
                                modifier = Modifier.horizontalScroll(rememberScrollState())
                            )
                        }
                    }
                }

                // 9.5 Inline Image Attachment (![alt](attachments/...))
                is MarkdownBlock.Image -> {
                    MarkdownInlineImageBlock(
                        alt = block.alt,
                        relativePath = block.path,
                        context = context
                    )
                }

                // 10. Divider
                MarkdownBlock.Divider -> {
                    HorizontalDivider(
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                        thickness = 1.dp,
                        modifier = Modifier.padding(vertical = 8.dp)
                    )
                }

                // 11. Paragraph
                is MarkdownBlock.Paragraph -> {
                    Text(
                        text = MarkdownUtils.renderInlineMarkdown(
                            block.text,
                            isDark,
                            MaterialTheme.colorScheme.primary,
                            onSurfaceColor = ext.textPrimary,
                            codeBgColor = ext.surfaceElevated,
                            onWikiLinkClick = onWikiLinkClick,
                            onUrlClick = onUrlClick,
                            onWikiLinkExists = onWikiLinkExists
                        ),
                        fontSize = 14.sp,
                        color = MaterialTheme.colorScheme.onSurface,
                        lineHeight = 22.sp
                    )
                }

                // 12. Empty Line
                MarkdownBlock.EmptyLine -> {
                    Spacer(modifier = Modifier.height(4.dp))
                }
            }
        }
    }
    }
}

@Composable
private fun MarkdownInlineImageBlock(
    alt: String,
    relativePath: String,
    context: Context
) {
    val ext = LocalExtendedColors.current
    var showLightbox by remember(relativePath) { mutableStateOf(false) }
    val bitmapState by produceState<ImageBitmap?>(initialValue = null, relativePath, context) {
        value = withContext(Dispatchers.IO) {
            val file = AttachmentStore.resolveFile(context, relativePath) ?: return@withContext null
            decodeExifCorrectedBitmap(file.absolutePath, maxEdge = 1600)?.asImageBitmap()
        }
    }

    if (showLightbox) {
        ImageLightboxDialog(
            relativePath = relativePath,
            caption = alt.ifBlank { relativePath.substringAfterLast('/') },
            context = context,
            onDismiss = { showLightbox = false }
        )
    }

    DisableSelection {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            val imageBitmap = bitmapState
            if (imageBitmap != null) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, ext.borderSubtle),
                    color = ext.surfaceElevated,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .desktopHandCursor()
                        .clickable { showLightbox = true }
                ) {
                    Image(
                        bitmap = imageBitmap,
                        contentDescription = alt.ifBlank { "Embedded lecture image — tap to zoom" },
                        contentScale = ContentScale.FillWidth,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 420.dp)
                            .clip(RoundedCornerShape(12.dp))
                    )
                }
            } else {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = ext.surfaceElevated,
                    border = BorderStroke(1.dp, ext.borderSubtle),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Image,
                            contentDescription = null,
                            tint = ext.textMuted,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = alt.ifBlank { relativePath.substringAfterLast('/') },
                            fontSize = 12.5.sp,
                            color = ext.textSecondary,
                            maxLines = 1
                        )
                    }
                }
            }

            if (alt.isNotBlank() && imageBitmap != null) {
                Text(
                    text = alt,
                    fontSize = 12.sp,
                    color = ext.textMuted,
                    fontStyle = FontStyle.Italic,
                    modifier = Modifier.padding(horizontal = 4.dp)
                )
            }
        }
    }
}

private data class Quadruple<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)
