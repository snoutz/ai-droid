package com.example.llama

import org.junit.Assert.assertEquals
import org.junit.Test

class MessageAdapterTest {
    @Test
    fun convertsBracketLatex() {
        val markdown = MessageAdapter.toRenderableMarkdown("[d = \\sqrt{p^2+l^2}]")

        assertEquals("\$\$d = \\sqrt{p^2+l^2}\$\$", markdown)
    }

    @Test
    fun convertsStandardLatexDelimiters() {
        val block = MessageAdapter.toRenderableMarkdown("\\[x^2 + y^2\\]")
        val inline = MessageAdapter.toRenderableMarkdown("The answer is \\(x + 1\\).")

        assertEquals("\$\$x^2 + y^2\$\$", block)
        assertEquals("The answer is \$\$x + 1\$\$.", inline)
    }

    @Test
    fun convertsSingleDollarLatex() {
        val markdown = MessageAdapter.toRenderableMarkdown("Energy: \$E = mc^2\$")

        assertEquals("Energy: \$\$E = mc^2\$\$", markdown)
    }

    @Test
    fun preservesExistingDoubleDollarAndCode() {
        val markdown = MessageAdapter.toRenderableMarkdown(
            "Formula: \$\$x^2\$\$. Code: `\$x + y\$`"
        )

        assertEquals("Formula: \$\$x^2\$\$. Code: `\$x + y\$`", markdown)
    }

    @Test
    fun doesNotConvertCurrencyAmounts() {
        val markdown = MessageAdapter.toRenderableMarkdown("It costs \$100 and \$200 total")

        assertEquals("It costs \$100 and \$200 total", markdown)
    }

    @Test
    fun preservesMarkdownLinks() {
        val markdown = MessageAdapter.toRenderableMarkdown(
            "See [docs_here](https://example.com/a_b) for details"
        )

        assertEquals("See [docs_here](https://example.com/a_b) for details", markdown)
    }

    @Test
    fun convertsShortSingleDollarFormula() {
        val markdown = MessageAdapter.toRenderableMarkdown("So we get \$x+1\$ here")

        assertEquals("So we get \$\$x+1\$\$ here", markdown)
    }
}
