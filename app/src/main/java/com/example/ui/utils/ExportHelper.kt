package com.example.ui.utils

import android.content.Context
import android.content.Intent
import android.print.PrintAttributes
import android.print.PrintManager
import android.text.TextUtils
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.core.content.FileProvider
import com.example.data.model.JarvisMode
import com.example.data.model.UiChatMessage
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object ExportHelper {

    fun stripMarkdownForSpeech(raw: String): String {
        return raw
            .replace(Regex("```[\\s\\S]*?```"), " bloc de code. ")
            .replace(Regex("\\[Pièces jointes\\s*:\\s*([^\\]]+)\\]"), "Pièces jointes : $1. ")
            .replace(Regex("`([^`]+)`"), "$1")
            .replace(Regex("\\*\\*([^*]+)\\*\\*"), "$1")
            .replace(Regex("\\*([^*]+)\\*"), "$1")
            .replace(Regex("^#{1,3}\\s+", RegexOption.MULTILINE), "")
            .replace(Regex("https?://[^\\s)]+"), "")
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    fun shareMarkdown(
        context: Context,
        title: String,
        userName: String,
        messages: List<UiChatMessage>,
    ) {
        val dateLabel = SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.FRANCE).format(Date())
        val lines = mutableListOf(
            "# ${title.ifBlank { "Conversation JARVIS" }}",
            "Exporté le $dateLabel",
            "",
        )

        for (msg in messages) {
            val author = if (msg.role == "assistant") "JARVIS" else userName
            val modeNote = if (msg.role == "assistant" && msg.mode != null) {
                if (msg.mode == JarvisMode.ADVANCED) " (Mode Avancé)" else " (Mode Rapide)"
            } else {
                ""
            }
            lines.add("## $author$modeNote")
            lines.add("")
            lines.add(msg.content)
            if (msg.sources.isNotEmpty()) {
                lines.add("")
                lines.add("**Sources :**")
                msg.sources.forEach { src ->
                    lines.add("- [${src.title}](${src.uri})")
                }
            }
            lines.add("")
        }

        val slug = title.lowercase(Locale.ROOT)
            .replace(Regex("[^a-z0-9]+"), "-")
            .trim('-')
            .take(50)
            .ifEmpty { "jarvis-conversation" }

        val exportDir = File(context.cacheDir, "exports").apply { mkdirs() }
        val file = File(exportDir, "$slug.md")
        file.writeText(lines.joinToString("\n"), Charsets.UTF_8)

        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file,
        )
        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/markdown"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, title.ifBlank { "Conversation JARVIS" })
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(shareIntent, "Exporter en Markdown"))
    }

    fun printAsPdf(
        context: Context,
        title: String,
        userName: String,
        messages: List<UiChatMessage>,
    ) {
        val dateLabel = SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.FRANCE).format(Date())
        val safeTitle = TextUtils.htmlEncode(title.ifBlank { "Conversation JARVIS" })

        val bodyHtml = messages.joinToString("") { msg ->
            val author = TextUtils.htmlEncode(if (msg.role == "assistant") "JARVIS" else userName)
            val badge = if (msg.role == "assistant" && msg.mode != null) {
                val label = if (msg.mode == JarvisMode.ADVANCED) "MODE AVANCÉ" else "MODE RAPIDE"
                " <span class=\"badge\">$label</span>"
            } else {
                ""
            }
            val sourcesHtml = if (msg.sources.isNotEmpty()) {
                val items = msg.sources.joinToString(" · ") { src ->
                    "${TextUtils.htmlEncode(src.title)} (${TextUtils.htmlEncode(src.uri)})"
                }
                "<div class=\"sources\"><strong>Sources :</strong> $items</div>"
            } else {
                ""
            }
            val contentHtml = TextUtils.htmlEncode(msg.content).replace("\n", "<br/>")
            """
            <div class="msg ${msg.role}">
              <div class="author">$author$badge</div>
              <div class="content">$contentHtml</div>
              $sourcesHtml
            </div>
            """.trimIndent()
        }

        val html = """
            <!doctype html>
            <html lang="fr">
              <head>
                <meta charset="utf-8" />
                <title>$safeTitle</title>
                <style>
                  body { font-family: sans-serif; color: #111827; margin: 24px; line-height: 1.55; }
                  h1 { font-size: 20px; margin: 0 0 4px; color: #0b2745; }
                  .meta { font-size: 12px; color: #64748b; margin-bottom: 20px; border-bottom: 1px solid #cbd5e1; padding-bottom: 10px; }
                  .msg { margin-bottom: 14px; padding: 12px 14px; border-radius: 10px; border: 1px solid #e2e8f0; page-break-inside: avoid; }
                  .msg.user { background: #eff8ff; border-color: #bae6fd; }
                  .msg.assistant { background: #f8fafc; }
                  .author { font-size: 11px; font-weight: 700; text-transform: uppercase; letter-spacing: .6px; color: #0f4c81; margin-bottom: 6px; }
                  .badge { font-weight: 600; font-size: 10px; color: #0284c7; margin-left: 6px; }
                  .content { font-size: 13px; word-break: break-word; }
                  .sources { margin-top: 8px; font-size: 11px; color: #475569; }
                  .footer { margin-top: 22px; font-size: 11px; color: #64748b; text-align: center; }
                </style>
              </head>
              <body>
                <h1>$safeTitle</h1>
                <div class="meta">Exporté le ${TextUtils.htmlEncode(dateLabel)} · Créé par Bénédiction Charigufi</div>
                $bodyHtml
                <div class="footer">JARVIS est une IA et peut se tromper.</div>
              </body>
            </html>
        """.trimIndent()

        val webView = WebView(context)
        webView.webViewClient = object : WebViewClient() {
            override fun onPageFinished(view: WebView, url: String?) {
                val printManager = context.getSystemService(Context.PRINT_SERVICE) as? PrintManager
                    ?: return
                val printAdapter = view.createPrintDocumentAdapter(title.ifBlank { "JARVIS" })
                printManager.print(
                    title.ifBlank { "JARVIS" },
                    printAdapter,
                    PrintAttributes.Builder().build(),
                )
            }
        }
        webView.loadDataWithBaseURL(null, html, "text/HTML", "UTF-8", null)
    }
}
