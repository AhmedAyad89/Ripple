package app.ripple.ui.parts

import androidx.compose.ui.text.LinkAnnotation
import org.junit.Assert.assertEquals
import org.junit.Test

class MarkdownTest {
    @Test
    fun `paragraphs, headings and lists are told apart`() {
        val text = """
            ## This week
            Two bad days,
            both after short nights.
            - **Mon** was fine
              all day
              * nested
            2. second

            The end.
        """.trimIndent()
        assertEquals(
            listOf(
                Block.Heading("This week"),
                Block.Paragraph("Two bad days,\nboth after short nights."),
                Block.Item("•", "**Mon** was fine\nall day", depth = 0),
                Block.Item("•", "nested", depth = 1),
                Block.Item("2.", "second", depth = 0),
                Block.Paragraph("The end.")
            ),
            blocksOf(text)
        )
    }

    @Test
    fun `bold, italics and links lose their marks, and other stars and brackets stay`() {
        val text = "**Two *bad* days** of 5 * 7, *so* `far` [a review](https://example.org/a) [x](javascript:y) 2*3*4"
        val styled = text.styled()
        assertEquals("Two bad days of 5 * 7, so far a review [x](javascript:y) 2*3*4", styled.text)
        val links = styled.getLinkAnnotations(0, styled.length).map { (it.item as LinkAnnotation.Url).url }
        assertEquals(listOf("https://example.org/a"), links)
        assertEquals(3, styled.spanStyles.size)
    }
}
