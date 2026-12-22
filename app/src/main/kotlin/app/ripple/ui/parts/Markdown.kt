package app.ripple.ui.parts

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp

/** What the coach writes: paragraphs, headings and lists, with bold, italics and links. Anything else is shown as is. */
@Composable
fun Markdown(text: String, modifier: Modifier = Modifier, style: TextStyle = MaterialTheme.typography.bodyMedium) {
    val blocks = remember(text) { blocksOf(text) }
    Column(modifier, Arrangement.spacedBy(8.dp)) {
        blocks.forEachIndexed { index, block ->
            when (block) {
                is Block.Heading -> Text(
                    block.text.styled(),
                    Modifier.padding(top = if (index > 0) 8.dp else 0.dp).semantics { heading() },
                    style = MaterialTheme.typography.titleLarge
                )

                is Block.Paragraph -> Text(block.text.styled(), style = style)

                is Block.Item -> Row(
                    Modifier.padding(start = (12 * block.depth).dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(block.mark, style = style)
                    Text(block.text.styled(), style = style)
                }
            }
        }
    }
}

internal sealed interface Block {
    data class Heading(val text: String) : Block

    data class Paragraph(val text: String) : Block

    data class Item(val mark: String, val text: String, val depth: Int) : Block
}

internal fun blocksOf(text: String): List<Block> {
    val blocks = mutableListOf<Block>()
    // Whether the next line still belongs to the block before it.
    var goesOn = false
    for (line in text.lines()) {
        val heading = HEADING.matchEntire(line)
        val item = ITEM.matchEntire(line)
        val before = blocks.lastOrNull()
        when {
            line.isBlank() -> goesOn = false

            heading != null -> {
                blocks += Block.Heading(heading.groupValues[1])
                goesOn = false
            }

            item != null -> {
                val (indent, mark, words) = item.destructured
                blocks += Block.Item(if (mark[0].isDigit()) mark else "•", words, depth = minOf(indent.length / 2, 3))
                goesOn = true
            }

            goesOn && before is Block.Paragraph ->
                blocks[blocks.lastIndex] = Block.Paragraph("${before.text}\n${line.trim()}")

            goesOn && before is Block.Item ->
                blocks[blocks.lastIndex] = before.copy(text = "${before.text}\n${line.trim()}")

            else -> {
                blocks += Block.Paragraph(line.trim())
                goesOn = true
            }
        }
    }
    return blocks
}

private val HEADING = Regex("""#{1,6}\s+(.+?)\s*#*""")
private val ITEM = Regex("""(\s*)([-*•]|\d{1,3}[.)])\s+(.+)""")

@Composable
private fun String.styled(): AnnotatedString {
    val link = MaterialTheme.colorScheme.primary
    return remember(this, link) {
        styled(TextLinkStyles(SpanStyle(link, textDecoration = TextDecoration.Underline)))
    }
}

internal fun String.styled(links: TextLinkStyles? = null): AnnotatedString = buildAnnotatedString {
    var at = 0
    for (match in INLINE.findAll(this@styled)) {
        append(this@styled.substring(at, match.range.first))
        at = match.range.last + 1
        val (bold, italic, code, name, url) = match.destructured
        when {
            // One may stand inside the other.
            bold.isNotEmpty() -> withStyle(SpanStyle(fontWeight = FontWeight.Medium)) { append(bold.styled(links)) }

            italic.isNotEmpty() -> withStyle(SpanStyle(fontStyle = FontStyle.Italic)) { append(italic.styled(links)) }

            code.isNotEmpty() -> append(code)

            else -> withLink(LinkAnnotation.Url(url, links)) { append(name) }
        }
    }
    append(this@styled.substring(at))
}

/**
 * Bold, italic, code, and a link to a web page. A star with a space after it is only a star. Every bracket is escaped,
 * since Android is stricter about that than the tests are.
 */
private val INLINE = Regex(
    """\*\*(?=\S)(.+?)(?<=\S)\*\*|(?<![*\w])\*(?=[^\s*])([^*]+?)(?<=\S)\*(?![*\w])|`([^`]+)`|\[([^\]]+)\]\((https?://[^\s)]+)\)"""
)
