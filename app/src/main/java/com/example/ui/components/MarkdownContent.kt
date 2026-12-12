package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.ClickableText
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.AttachmentPreviewItem
import com.example.data.model.SourceLink
import com.example.ui.theme.BorderLine
import com.example.ui.theme.CyanAccent
import com.example.ui.theme.CyanBorder
import com.example.ui.theme.DmMonoFontFamily
import com.example.ui.theme.SurfaceCode
import com.example.ui.theme.SurfaceElevated
import com.example.ui.theme.SurfaceInput
import com.example.ui.theme.TextBody
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import kotlinx.coroutines.delay

private sealed interface MarkdownBlock {
    data class CodeBlock(val language: String, val code: String) : MarkdownBlock
    data class TextBlock(val lines: List<String>) : MarkdownBlock
}

private val INLINE_TOKEN_REGEX = Regex(
    "(\\*\\*[^*\\n]+\\*\\*|`[^`\\n]+`|\\*[^*\\n]+\\*|(?:https?://[^\\s)]+))"
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MarkdownMessageContent(
    content: String,
    attachmentItems: List<AttachmentPreviewItem>,
    modifier: Modifier = Modifier,
) {
    val (parsedNames, body) = remember(content) { parseAttachmentPrefix(content) }
    val displayItems = remember(attachmentItems, parsedNames) {
        if (attachmentItems.isNotEmpty()) attachmentItems
        else parsedNames.map { AttachmentPreviewItem(name = it) }
    }
    val blocks = remember(body) { splitMarkdownBlocks(body) }

    Column(modifier = modifier) {
        if (displayItems.isNotEmpty()) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.padding(bottom = 8.dp),
            ) {
                displayItems.forEach { item ->
                    if (item.previewBitmap != null) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = SurfaceInput,
                            border = BorderStroke(1.dp, CyanBorder),
                            modifier = Modifier.widthIn(max = 200.dp),
                        ) {
                            Column(modifier = Modifier.padding(6.dp)) {
                                Image(
                                    bitmap = item.previewBitmap.asImageBitmap(),
                                    contentDescription = item.name,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(max = 150.dp)
                                        .clip(RoundedCornerShape(7.dp)),
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = item.name,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = Color(0xFF9CC2DF),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    } else {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = SurfaceInput,
                            border = BorderStroke(1.dp, CyanBorder),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Description,
                                    contentDescription = null,
                                    tint = CyanAccent,
                                    modifier = Modifier.size(14.dp),
                                )
                                Text(
                                    text = item.name,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = Color(0xFFD7F2FF),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            }
        }

        blocks.forEach { block ->
            when (block) {
                is MarkdownBlock.CodeBlock -> {
                    CodeBlockCard(language = block.language, code = block.code)
                }
                is MarkdownBlock.TextBlock -> {
                    block.lines.forEach { line ->
                        val trimmed = line.trim()
                        when {
                            trimmed.isEmpty() -> {
                                Spacer(modifier = Modifier.height(6.dp))
                            }
                            trimmed.startsWith("### ") || trimmed.startsWith("## ") || trimmed.startsWith("# ") -> {
                                val heading = trimmed.replaceFirst(Regex("^#{1,3}\\s+"), "")
                                InlineRichText(
                                    text = heading,
                                    baseColor = TextPrimary,
                                    fontSizeSp = 15,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(top = 6.dp, bottom = 3.dp),
                                )
                            }
                            Regex("^[-*•]\\s+").containsMatchIn(trimmed) -> {
                                val itemText = trimmed.replaceFirst(Regex("^[-*•]\\s+"), "")
                                Row(
                                    verticalAlignment = Alignment.Top,
                                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                                    modifier = Modifier.padding(vertical = 2.dp),
                                ) {
                                    Text(
                                        text = "•",
                                        color = CyanAccent,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 14.sp,
                                    )
                                    InlineRichText(
                                        text = itemText,
                                        baseColor = TextBody,
                                        fontSizeSp = 14,
                                        fontWeight = FontWeight.Normal,
                                    )
                                }
                            }
                            else -> {
                                InlineRichText(
                                    text = line,
                                    baseColor = TextBody,
                                    fontSizeSp = 14,
                                    fontWeight = FontWeight.Normal,
                                    modifier = Modifier.padding(vertical = 1.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CodeBlockCard(language: String, code: String) {
    val clipboardManager = LocalClipboardManager.current
    var copied by remember { mutableStateOf(false) }

    LaunchedEffect(copied) {
        if (copied) {
            delay(1800)
            copied = false
        }
    }

    Surface(
        shape = RoundedCornerShape(10.dp),
        color = SurfaceCode,
        border = BorderStroke(1.dp, BorderLine),
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
    ) {
        Column {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier
                    .fillMaxWidth()
                    .background(SurfaceElevated)
                    .padding(horizontal = 12.dp, vertical = 4.dp),
            ) {
                Text(
                    text = language.uppercase(),
                    style = MaterialTheme.typography.labelSmall,
                    color = TextSecondary,
                )
                TextButton(
                    onClick = {
                        clipboardManager.setText(AnnotatedString(code))
                        copied = true
                    },
                ) {
                    Icon(
                        imageVector = if (copied) Icons.Default.Check else Icons.Default.ContentCopy,
                        contentDescription = if (copied) "Code copié" else "Copier le code",
                        tint = CyanAccent,
                        modifier = Modifier.size(14.dp),
                    )
                    Spacer(modifier = Modifier.size(4.dp))
                    Text(
                        text = if (copied) "Copié" else "Copier",
                        style = MaterialTheme.typography.bodySmall,
                        color = Color(0xFFB7D7F0),
                    )
                }
            }
            Text(
                text = code,
                fontFamily = DmMonoFontFamily,
                fontSize = 12.sp,
                lineHeight = 19.sp,
                color = Color(0xFFBFEAFF),
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(12.dp),
            )
        }
    }
}

@Suppress("DEPRECATION")
@Composable
private fun InlineRichText(
    text: String,
    baseColor: Color,
    fontSizeSp: Int,
    fontWeight: FontWeight,
    modifier: Modifier = Modifier,
) {
    val uriHandler = LocalUriHandler.current
    val annotated = remember(text, baseColor, fontWeight) {
        buildAnnotatedString {
            var lastIdx = 0
            for (match in INLINE_TOKEN_REGEX.findAll(text)) {
                if (match.range.first > lastIdx) {
                    append(text.substring(lastIdx, match.range.first))
                }
                val token = match.value
                when {
                    token.startsWith("**") && token.endsWith("**") -> {
                        pushStyle(SpanStyle(color = TextPrimary, fontWeight = FontWeight.Bold))
                        append(token.substring(2, token.length - 2))
                        pop()
                    }
                    token.startsWith("*") && token.endsWith("*") -> {
                        pushStyle(SpanStyle(color = Color(0xFFC9E4FF), fontStyle = FontStyle.Italic))
                        append(token.substring(1, token.length - 1))
                        pop()
                    }
                    token.startsWith("`") && token.endsWith("`") -> {
                        pushStyle(
                            SpanStyle(
                                fontFamily = DmMonoFontFamily,
                                color = Color(0xFF9CE7FF),
                                background = SurfaceInput,
                            )
                        )
                        append(" ${token.substring(1, token.length - 1)} ")
                        pop()
                    }
                    token.startsWith("http://") || token.startsWith("https://") -> {
                        pushStringAnnotation(tag = "URL", annotation = token)
                        pushStyle(
                            SpanStyle(
                                color = Color(0xFF7EE2FF),
                                textDecoration = TextDecoration.Underline,
                            )
                        )
                        append(token)
                        pop()
                        pop()
                    }
                    else -> append(token)
                }
                lastIdx = match.range.last + 1
            }
            if (lastIdx < text.length) {
                append(text.substring(lastIdx))
            }
        }
    }

    ClickableText(
        text = annotated,
        style = MaterialTheme.typography.bodyMedium.copy(
            color = baseColor,
            fontSize = fontSizeSp.sp,
            lineHeight = (fontSizeSp + 8).sp,
            fontWeight = fontWeight,
        ),
        modifier = modifier,
        onClick = { offset ->
            annotated.getStringAnnotations(tag = "URL", start = offset, end = offset)
                .firstOrNull()?.let { annotation ->
                    try {
                        uriHandler.openUri(annotation.item)
                    } catch (_: Exception) {
                        // Ignore malformed URLs
                    }
                }
        },
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SourceLinksRow(sources: List<SourceLink>, modifier: Modifier = Modifier) {
    val uriHandler = LocalUriHandler.current
    if (sources.isEmpty()) return

    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
        modifier = modifier.padding(top = 10.dp),
    ) {
        sources.forEach { src ->
            Surface(
                onClick = {
                    try {
                        uriHandler.openUri(src.uri)
                    } catch (_: Exception) {
                        // Ignore
                    }
                },
                shape = RoundedCornerShape(8.dp),
                color = SurfaceElevated.copy(alpha = 0.85f),
                border = BorderStroke(1.dp, BorderLine),
                modifier = Modifier.widthIn(max = 260.dp),
            ) {
                Text(
                    text = "↗ ${src.title}",
                    style = MaterialTheme.typography.bodySmall,
                    color = Color(0xFF8AD9F5),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                )
            }
        }
    }
}

private fun parseAttachmentPrefix(content: String): Pair<List<String>, String> {
    val match = Regex("^\\[Pièces jointes\\s*:\\s*([^\\]]+)\\](?:\\n\\n([\\s\\S]*))?$")
        .find(content) ?: return emptyList<String>() to content
    val names = match.groupValues[1]
        .split(",")
        .map { it.trim() }
        .filter { it.isNotEmpty() }
    val body = match.groupValues.getOrElse(2) { "" }.trim()
    return names to body
}

private fun splitMarkdownBlocks(body: String): List<MarkdownBlock> {
    if (body.isEmpty()) return emptyList()
    val result = mutableListOf<MarkdownBlock>()
    val fenceRegex = Regex("```([a-zA-Z0-9_+\\-]*)\\n?([\\s\\S]*?)```")
    var lastIdx = 0
    for (match in fenceRegex.findAll(body)) {
        if (match.range.first > lastIdx) {
            val plain = body.substring(lastIdx, match.range.first)
            if (plain.isNotEmpty()) {
                result.add(MarkdownBlock.TextBlock(plain.split("\n")))
            }
        }
        val lang = match.groupValues[1].ifBlank { "code" }
        val code = match.groupValues[2].trimEnd('\n')
        result.add(MarkdownBlock.CodeBlock(language = lang, code = code))
        lastIdx = match.range.last + 1
    }
    if (lastIdx < body.length) {
        val remaining = body.substring(lastIdx)
        if (remaining.isNotEmpty()) {
            result.add(MarkdownBlock.TextBlock(remaining.split("\n")))
        }
    }
    return result
}
