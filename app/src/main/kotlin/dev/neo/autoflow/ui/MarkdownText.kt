package dev.neo.autoflow.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckBox
import androidx.compose.material.icons.filled.CheckBoxOutlineBlank
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.neo.autoflow.core.MarkdownBlock
import dev.neo.autoflow.core.MarkdownInline
import dev.neo.autoflow.core.MarkdownParser

@Composable
internal fun MarkdownText(
    markdown: String,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
    maxBlocks: Int = Int.MAX_VALUE,
    onOpenUrl: ((String) -> Unit)? = null,
) {
    val allBlocks = remember(markdown) { MarkdownParser.parse(markdown) }
    val blocks = remember(allBlocks, maxBlocks) {
        if (allBlocks.size > maxBlocks) allBlocks.take(maxBlocks) else allBlocks
    }
    if (blocks.isEmpty()) return

    val colors = MaterialTheme.colorScheme
    val codeBg = colors.surfaceContainerHighest.copy(alpha = 0.72f)
    val codeFg = colors.primary
    val linkColor = colors.primary
    val bodyStyle = if (compact) MaterialTheme.typography.bodySmall else MaterialTheme.typography.bodyMedium
    val baseTextColor = colors.onSurfaceVariant

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(if (compact) 5.dp else 8.dp),
    ) {
        blocks.forEachIndexed { index, block ->
            when (block) {
                is MarkdownBlock.Heading -> {
                    val headingStyle = when (block.level) {
                        1 -> if (compact) MaterialTheme.typography.titleSmall else MaterialTheme.typography.titleMedium
                        2 -> if (compact) MaterialTheme.typography.titleSmall else MaterialTheme.typography.titleSmall
                        else -> MaterialTheme.typography.labelLarge
                    }.copy(fontWeight = FontWeight.SemiBold)
                    val topPad = if (index == 0) 0.dp else if (compact) 2.dp else 4.dp
                    Text(
                        text = buildMarkdownAnnotatedString(block.content, codeBg, codeFg, linkColor, onOpenUrl),
                        style = headingStyle,
                        color = colors.onSurface,
                        modifier = Modifier.padding(top = topPad),
                    )
                }

                is MarkdownBlock.Paragraph -> {
                    Text(
                        text = buildMarkdownAnnotatedString(block.content, codeBg, codeFg, linkColor, onOpenUrl),
                        style = bodyStyle,
                        color = baseTextColor,
                        maxLines = if (compact) 3 else Int.MAX_VALUE,
                        overflow = if (compact) TextOverflow.Ellipsis else TextOverflow.Clip,
                    )
                }

                is MarkdownBlock.BulletItem -> {
                    val startPad = (block.indent.coerceAtMost(4) * 14).dp
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(start = startPad),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.Top,
                    ) {
                        Box(
                            modifier = Modifier
                                .padding(top = if (compact) 7.dp else 8.dp)
                                .size(if (block.indent == 0) 5.dp else 4.dp)
                                .clip(CircleShape)
                                .background(if (block.indent == 0) colors.primary else colors.outline),
                        )
                        Text(
                            text = buildMarkdownAnnotatedString(block.content, codeBg, codeFg, linkColor, onOpenUrl),
                            style = bodyStyle,
                            color = baseTextColor,
                            maxLines = if (compact) 3 else Int.MAX_VALUE,
                            overflow = if (compact) TextOverflow.Ellipsis else TextOverflow.Clip,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }

                is MarkdownBlock.OrderedItem -> {
                    val startPad = (block.indent.coerceAtMost(4) * 14).dp
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(start = startPad),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.Top,
                    ) {
                        Text(
                            text = "${block.number}.",
                            style = bodyStyle.copy(fontWeight = FontWeight.SemiBold, fontFamily = FontFamily.Monospace),
                            color = colors.primary,
                        )
                        Text(
                            text = buildMarkdownAnnotatedString(block.content, codeBg, codeFg, linkColor, onOpenUrl),
                            style = bodyStyle,
                            color = baseTextColor,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }

                is MarkdownBlock.TaskItem -> {
                    val startPad = (block.indent.coerceAtMost(4) * 14).dp
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(start = startPad),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.Top,
                    ) {
                        Icon(
                            imageVector = if (block.checked) Icons.Default.CheckBox else Icons.Default.CheckBoxOutlineBlank,
                            contentDescription = if (block.checked) "已完成" else "未完成",
                            tint = if (block.checked) colors.tertiary else colors.outline,
                            modifier = Modifier.padding(top = 1.dp).size(if (compact) 15.dp else 17.dp),
                        )
                        Text(
                            text = buildMarkdownAnnotatedString(block.content, codeBg, codeFg, linkColor, onOpenUrl),
                            style = bodyStyle,
                            color = baseTextColor,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }

                is MarkdownBlock.Blockquote -> {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = colors.primaryContainer.copy(alpha = 0.28f),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
                            Box(
                                modifier = Modifier
                                    .width(3.dp)
                                    .fillMaxHeight()
                                    .background(colors.primary.copy(alpha = 0.78f)),
                            )
                            Column(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = if (compact) 6.dp else 8.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                block.lines.forEach { line ->
                                    Text(
                                        text = buildMarkdownAnnotatedString(line, codeBg, codeFg, linkColor, onOpenUrl),
                                        style = bodyStyle,
                                        color = colors.onSurface,
                                    )
                                }
                            }
                        }
                    }
                }

                is MarkdownBlock.CodeBlock -> {
                    if (!compact) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = colors.surfaceContainerHighest.copy(alpha = 0.55f),
                            border = BorderStroke(0.75.dp, colors.outlineVariant.copy(alpha = 0.5f)),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                if (block.language.isNotBlank()) {
                                    Text(
                                        block.language,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = colors.primary,
                                        fontFamily = FontFamily.Monospace,
                                    )
                                }
                                Text(
                                    text = block.code,
                                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                                    color = colors.onSurface,
                                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                                )
                            }
                        }
                    }
                }

                is MarkdownBlock.Table -> {
                    if (!compact) {
                        MarkdownTableView(block, bodyStyle, codeBg, codeFg, linkColor, onOpenUrl)
                    }
                }

                MarkdownBlock.Divider -> {
                    HorizontalDivider(
                        modifier = Modifier.padding(vertical = if (compact) 2.dp else 4.dp),
                        thickness = 0.75.dp,
                        color = colors.outlineVariant.copy(alpha = 0.55f),
                    )
                }
            }
        }
    }
}

@Composable
private fun MarkdownTableView(
    table: MarkdownBlock.Table,
    bodyStyle: TextStyle,
    codeBg: Color,
    codeFg: Color,
    linkColor: Color,
    onOpenUrl: ((String) -> Unit)?,
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = colors.surfaceContainerLowest,
        border = BorderStroke(0.75.dp, colors.outlineVariant.copy(alpha = 0.55f)),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.horizontalScroll(rememberScrollState())) {
            Row(
                modifier = Modifier
                    .background(colors.surfaceContainer)
                    .padding(horizontal = 10.dp, vertical = 7.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                table.headers.forEach { cell ->
                    Text(
                        text = buildMarkdownAnnotatedString(cell, codeBg, codeFg, linkColor, onOpenUrl),
                        style = bodyStyle.copy(fontWeight = FontWeight.SemiBold),
                        color = colors.onSurface,
                        modifier = Modifier.width(if (table.headers.size <= 2) 140.dp else 112.dp),
                    )
                }
            }
            table.rows.forEach { row ->
                HorizontalDivider(thickness = 0.5.dp, color = colors.outlineVariant.copy(alpha = 0.45f))
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.Top,
                ) {
                    row.forEach { cell ->
                        Text(
                            text = buildMarkdownAnnotatedString(cell, codeBg, codeFg, linkColor, onOpenUrl),
                            style = bodyStyle,
                            color = colors.onSurfaceVariant,
                            modifier = Modifier.width(if (table.headers.size <= 2) 140.dp else 112.dp),
                        )
                    }
                }
            }
        }
    }
}

private fun buildMarkdownAnnotatedString(
    inlines: List<MarkdownInline>,
    codeBg: Color,
    codeFg: Color,
    linkColor: Color,
    onOpenUrl: ((String) -> Unit)?,
): AnnotatedString = buildAnnotatedString {
    fun appendInlines(items: List<MarkdownInline>) {
        items.forEach { item ->
            when (item) {
                is MarkdownInline.Plain -> append(item.text)
                is MarkdownInline.Bold -> {
                    val start = length
                    appendInlines(item.children)
                    addStyle(SpanStyle(fontWeight = FontWeight.SemiBold), start, length)
                }
                is MarkdownInline.Italic -> {
                    val start = length
                    appendInlines(item.children)
                    addStyle(SpanStyle(fontStyle = FontStyle.Italic), start, length)
                }
                is MarkdownInline.Strike -> {
                    val start = length
                    appendInlines(item.children)
                    addStyle(SpanStyle(textDecoration = TextDecoration.LineThrough), start, length)
                }
                is MarkdownInline.Code -> {
                    val start = length
                    append(item.code)
                    addStyle(
                        SpanStyle(
                            fontFamily = FontFamily.Monospace,
                            background = codeBg,
                            color = codeFg,
                        ),
                        start,
                        length,
                    )
                }
                is MarkdownInline.Link -> {
                    val linkStyle = TextLinkStyles(
                        style = SpanStyle(
                            color = linkColor,
                            fontWeight = FontWeight.Medium,
                            textDecoration = TextDecoration.Underline,
                        ),
                    )
                    val annotation = if (onOpenUrl != null) {
                        LinkAnnotation.Clickable(
                            tag = "markdown_link",
                            styles = linkStyle,
                            linkInteractionListener = { onOpenUrl(item.url) },
                        )
                    } else {
                        LinkAnnotation.Url(url = item.url, styles = linkStyle)
                    }
                    pushLink(annotation)
                    appendInlines(item.label)
                    pop()
                }
            }
        }
    }
    appendInlines(inlines)
}
