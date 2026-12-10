export interface ExportableMessage {
  role: "user" | "assistant";
  content: string;
  mode?: "fast" | "advanced";
  sources?: Array<{ title: string; uri: string }>;
}

function escapeHtml(raw: string): string {
  return raw
    .replace(/&/g, "&amp;")
    .replace(/</g, "&lt;")
    .replace(/>/g, "&gt;")
    .replace(/"/g, "&quot;");
}

export function stripMarkdownForSpeech(raw: string): string {
  return raw
    .replace(/```[\s\S]*?```/g, " bloc de code. ")
    .replace(/\[Pièces jointes\s*:\s*([^\]]+)\]/g, "Pièces jointes : $1. ")
    .replace(/`([^`]+)`/g, "$1")
    .replace(/\*\*([^*]+)\*\*/g, "$1")
    .replace(/\*([^*]+)\*/g, "$1")
    .replace(/^#{1,3}\s+/gm, "")
    .replace(/https?:\/\/[^\s)]+/g, "")
    .replace(/\s+/g, " ")
    .trim();
}

export function exportConversationAsMarkdown(params: {
  title: string;
  userName: string;
  messages: ExportableMessage[];
}) {
  const { title, userName, messages } = params;
  const dateLabel = new Date().toLocaleString("fr-FR");
  const lines: string[] = [
    `# ${title || "Conversation JARVIS"}`,
    `Exporté le ${dateLabel}`,
    "",
  ];

  for (const msg of messages) {
    const author = msg.role === "assistant" ? "JARVIS" : userName;
    const modeNote =
      msg.role === "assistant" && msg.mode
        ? ` (${msg.mode === "advanced" ? "Mode Avancé" : "Mode Rapide"})`
        : "";
    lines.push(`## ${author}${modeNote}`);
    lines.push("");
    lines.push(msg.content);
    if (Array.isArray(msg.sources) && msg.sources.length > 0) {
      lines.push("");
      lines.push("**Sources :**");
      for (const src of msg.sources) {
        lines.push(`- [${src.title}](${src.uri})`);
      }
    }
    lines.push("");
  }

  const blob = new Blob([lines.join("\n")], {
    type: "text/markdown;charset=utf-8",
  });
  const url = URL.createObjectURL(blob);
  const slug = (title || "jarvis-conversation")
    .toLowerCase()
    .replace(/[^a-z0-9]+/g, "-")
    .replace(/^-|-$/g, "")
    .slice(0, 50);

  const link = document.createElement("a");
  link.href = url;
  link.download = `${slug || "jarvis-conversation"}.md`;
  document.body.appendChild(link);
  link.click();
  document.body.removeChild(link);
  setTimeout(() => URL.revokeObjectURL(url), 1000);
}

export function exportConversationAsPdf(params: {
  title: string;
  userName: string;
  messages: ExportableMessage[];
}) {
  const { title, userName, messages } = params;
  const dateLabel = new Date().toLocaleString("fr-FR");

  const bodyHtml = messages
    .map((msg) => {
      const author = msg.role === "assistant" ? "JARVIS" : userName;
      const modeBadge =
        msg.role === "assistant" && msg.mode
          ? ` <span class="badge">${msg.mode === "advanced" ? "MODE AVANCÉ" : "MODE RAPIDE"}</span>`
          : "";
      const sourcesHtml =
        Array.isArray(msg.sources) && msg.sources.length > 0
          ? `<div class="sources"><strong>Sources :</strong> ${msg.sources
              .map((s) => `${escapeHtml(s.title)} (${escapeHtml(s.uri)})`)
              .join(" · ")}</div>`
          : "";

      return `
        <div class="msg ${msg.role}">
          <div class="author">${escapeHtml(author)}${modeBadge}</div>
          <div class="content">${escapeHtml(msg.content).replace(/\n/g, "<br/>")}</div>
          ${sourcesHtml}
        </div>
      `;
    })
    .join("");

  const html = `<!doctype html>
<html lang="fr">
  <head>
    <meta charset="utf-8" />
    <title>${escapeHtml(title || "Conversation JARVIS")}</title>
    <style>
      body { font-family: Arial, Helvetica, sans-serif; color: #111827; margin: 28px; line-height: 1.55; }
      h1 { font-size: 20px; margin: 0 0 4px; color: #0b2745; }
      .meta { font-size: 12px; color: #64748b; margin-bottom: 22px; border-bottom: 1px solid #cbd5e1; padding-bottom: 10px; }
      .msg { margin-bottom: 16px; padding: 12px 14px; border-radius: 10px; border: 1px solid #e2e8f0; page-break-inside: avoid; }
      .msg.user { background: #eff8ff; border-color: #bae6fd; }
      .msg.assistant { background: #f8fafc; }
      .author { font-size: 11px; font-weight: 700; text-transform: uppercase; letter-spacing: .6px; color: #0f4c81; margin-bottom: 6px; }
      .badge { font-weight: 600; font-size: 10px; color: #0284c7; margin-left: 6px; }
      .content { font-size: 13px; white-space: normal; word-break: break-word; }
      .sources { margin-top: 8px; font-size: 11px; color: #475569; }
      .footer { margin-top: 24px; font-size: 11px; color: #64748b; text-align: center; }
    </style>
  </head>
  <body>
    <h1>${escapeHtml(title || "Conversation JARVIS")}</h1>
    <div class="meta">Exporté le ${escapeHtml(dateLabel)} · Créé par Bénédiction Charigufi</div>
    ${bodyHtml}
    <div class="footer">JARVIS est une IA et peut se tromper.</div>
  </body>
</html>`;

  const iframe = document.createElement("iframe");
  iframe.style.position = "fixed";
  iframe.style.right = "0";
  iframe.style.bottom = "0";
  iframe.style.width = "0";
  iframe.style.height = "0";
  iframe.style.border = "0";
  iframe.srcdoc = html;
  iframe.onload = () => {
    try {
      iframe.contentWindow?.focus();
      iframe.contentWindow?.print();
    } finally {
      setTimeout(() => {
        if (iframe.parentNode) {
          iframe.parentNode.removeChild(iframe);
        }
      }, 2000);
    }
  };
  document.body.appendChild(iframe);
}
