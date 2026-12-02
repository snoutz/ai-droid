package com.example.llama

import android.content.Context
import android.text.method.LinkMovementMethod
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import io.noties.markwon.Markwon
import io.noties.markwon.ext.latex.JLatexMathPlugin
import io.noties.markwon.ext.tables.TablePlugin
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

        fun buildMarkwon(context: Context): Markwon {
            // Empty grammar locator: code blocks render as styled blocks without per-language colors
            val prism4j = Prism4j(object : GrammarLocator {
                override fun grammar(prism4j: Prism4j, language: String): Prism4j.Grammar? = null
                override fun languages(): Set<String> = emptySet()
            })
            return Markwon.builder(context)
                .usePlugin(SyntaxHighlightPlugin.create(prism4j, Prism4jThemeDarkula.create()))
                .usePlugin(TablePlugin.create(context))
                .usePlugin(JLatexMathPlugin.create(0.9f))
                .build()
        }

        // Model sering menulis rumus pakai [ ... ] (mis. [d = \sqrt{p^2+l^2}]).
        // JLatexMathPlugin 4.6.2 HANYA mengenali $$...$$ (regex inline-nya: (\${2})([\s\S]+?)\1),
        // jadi ubah kurung berisi karakter khas rumus menjadi $$...$$ agar ter-render.
        private val bracketLatex = Regex("""(?<![\$\\])\[([^\[\]]*[\\=^_][^\[\]]*)\]""")
        // Model juga kadang menulis $...$ satu dolar — konversi juga ke $$...$$ bila mengandung \
        private val singleDollarLatex = Regex("""(?<!\$)\$([^$\n]*\\[^$\n]*)\$(?!\$)""")

        fun String.toRenderableMarkdown(): String =
            singleDollarLatex.replace(bracketLatex.replace(this) { m -> "$$${m.groupValues[1].trim()}$$" })
            { m -> "$$${m.groupValues[1].trim()}$$" }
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
            markwon?.setMarkdown(textView, message.content.toRenderableMarkdown())
        } else {
            textView.text = message.content
        }
    }

    override fun getItemCount(): Int = messages.size

    class UserMessageViewHolder(view: View) : RecyclerView.ViewHolder(view)
    class AssistantMessageViewHolder(view: View) : RecyclerView.ViewHolder(view)
}
