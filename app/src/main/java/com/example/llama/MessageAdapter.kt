package com.example.llama

import android.content.Context
import android.text.method.LinkMovementMethod
import android.util.TypedValue
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import io.noties.markwon.Markwon
import io.noties.markwon.ext.latex.JLatexMathPlugin
import io.noties.markwon.ext.tables.TablePlugin
import io.noties.markwon.inlineparser.MarkwonInlineParserPlugin
import io.noties.markwon.syntax.SyntaxHighlightPlugin
import io.noties.markwon.syntax.Prism4jThemeDarkula
import io.noties.prism4j.GrammarLocator
import io.noties.prism4j.Prism4j

data class Message(
    val id: String,
    val content: String,
    val isUser: Boolean
)

class MessageAdapter(
    private val messages: List<Message>
) : RecyclerView.Adapter<RecyclerView.ViewHolder>() {

    companion object {
        private const val VIEW_TYPE_USER = 1
        private const val VIEW_TYPE_ASSISTANT = 2

        // Keep in sync with android:textSize of R.id.msg_content (item_message_assistant.xml)
        private const val CHAT_TEXT_SIZE_SP = 16f

        fun buildMarkwon(context: Context): Markwon {
            // Empty grammar locator: code blocks render as styled blocks without per-language colors
            val prism4j = Prism4j(object : GrammarLocator {
                override fun grammar(prism4j: Prism4j, language: String): Prism4j.Grammar? = null
                override fun languages(): Set<String> = emptySet()
            })

            // JLatexMathPlugin expects the formula text size in *pixels*. A small value
            // like 0.9f draws the formula ~1px tall (i.e. invisible), so use the chat
            // message text size instead to make formulas match the surrounding text.
            val latexTextSize = TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_SP,
                CHAT_TEXT_SIZE_SP,
                context.resources.displayMetrics
            )

            return Markwon.builder(context)
                // Required by JLatexMathPlugin when inline ($$..$$ inside a sentence) formulas
                // are enabled — without it inline formulas are never parsed.
                .usePlugin(MarkwonInlineParserPlugin.create())
                .usePlugin(SyntaxHighlightPlugin.create(prism4j, Prism4jThemeDarkula.create()))
                .usePlugin(TablePlugin.create(context))
                .usePlugin(
                    JLatexMathPlugin.create(latexTextSize) { builder ->
                        // Disabled by default: only a standalone $$ block would be recognized
                        builder.inlinesEnabled(true)
                    }
                )
                .build()
        }

        private val codeSpanOrBlock = Regex("""(?s)(```.*?```|~~~.*?~~~|`[^`\n]*`)""")
        // Model sering menulis rumus pakai [ ... ] (mis. [d = \sqrt{p^2+l^2}]).
        // JLatexMathPlugin 4.6.2 HANYA mengenali $$...$$ (regex inline-nya: (\${2})([\s\S]+?)\1),
        // jadi ubah kurung berisi karakter khas rumus menjadi $$...$$ agar ter-render.
        // A bracket directly followed by "(" is a markdown link/image -> never touch it.
        private val bracketLatex = Regex("""(?<![\$\\])\[([^\[\]]*[\\^_={][^\[\]]*)\](?!\()""")
        private val singleDollarLatex = Regex("""(?<!\$)\$(?!\$)([^$\n]+?)\$(?!\$)""")
        private val slashBlockLatex = Regex("""\\\[([\s\S]*?)\\\]""")
        private val slashInlineLatex = Regex("""\\\(([\s\S]*?)\\\)""")
        // Characters that basically only show up inside formulas (never in "$5 and $6" text)
        private val latexSignalChars = Regex("""[\\^_={]""")

        private fun looksLikeLatex(content: String): Boolean =
            latexSignalChars.containsMatchIn(content) ||
                // e.g. "$x+1$" — one uninterrupted token that contains letters
                (content.none { it.isWhitespace() } && content.any { it.isLetter() })

        private fun normalizeLatexSegment(text: String): String {
            // \[ ... \] and \( ... \) are unambiguous LaTeX delimiters
            var result = slashBlockLatex.replace(text) { m ->
                "$$${m.groupValues[1].trim()}$$"
            }
            result = slashInlineLatex.replace(result) { m ->
                "$$${m.groupValues[1].trim()}$$"
            }
            // the regex already requires a formula-only character inside the brackets
            result = bracketLatex.replace(result) { m ->
                "$$${m.groupValues[1].trim()}$$"
            }
            return singleDollarLatex.replace(result) { m ->
                val latex = m.groupValues[1].trim()
                if (looksLikeLatex(latex)) "$$${latex}$$" else m.value
            }
        }

        fun toRenderableMarkdown(text: String): String {
            val result = StringBuilder()
            var previousEnd = 0

            for (match in codeSpanOrBlock.findAll(text)) {
                result.append(normalizeLatexSegment(text.substring(previousEnd, match.range.first)))
                result.append(match.value)
                previousEnd = match.range.last + 1
            }

            result.append(normalizeLatexSegment(text.substring(previousEnd)))
            return result.toString()
        }
    }

    private var markwon: Markwon? = null

    fun attachMarkwon(markwon: Markwon) { this.markwon = markwon }

    override fun getItemViewType(position: Int): Int =
        if (messages[position].isUser) VIEW_TYPE_USER else VIEW_TYPE_ASSISTANT

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        val layoutInflater = LayoutInflater.from(parent.context)
        return if (viewType == VIEW_TYPE_USER) {
            val view = layoutInflater.inflate(R.layout.item_message_user, parent, false)
            UserMessageViewHolder(view)
        } else {
            val view = layoutInflater.inflate(R.layout.item_message_assistant, parent, false)
            AssistantMessageViewHolder(view)
        }
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        val message = messages[position]
        val textView = holder.itemView.findViewById<TextView>(R.id.msg_content)
        if (holder is AssistantMessageViewHolder) {
            textView.movementMethod = LinkMovementMethod.getInstance()
            markwon?.setMarkdown(textView, toRenderableMarkdown(message.content))
        } else {
            textView.text = message.content
        }
    }

    override fun getItemCount(): Int = messages.size

    class UserMessageViewHolder(view: View) : RecyclerView.ViewHolder(view)
    class AssistantMessageViewHolder(view: View) : RecyclerView.ViewHolder(view)
}
