import React, { useState } from "react";
import { Check, Copy, FileText } from "lucide-react";

function renderInline(text: string, keyPrefix: string): React.ReactNode[] {
  const tokens: React.ReactNode[] = [];
  const pattern = /(\*\*[^*\n]+\*\*|`[^`\n]+`|\*[^*\n]+\*|(?:https?:\/\/[^\s)]+))/g;
  let lastIndex = 0;
  let match: RegExpExecArray | null;
  let partIdx = 0;

  while ((match = pattern.exec(text)) !== null) {
    if (match.index > lastIndex) {
      tokens.push(text.slice(lastIndex, match.index));
    }

    const token = match[0];
    const key = `${keyPrefix}_${partIdx++}`;

    if (token.startsWith("**") && token.endsWith("**")) {
      tokens.push(<strong key={key}>{token.slice(2, -2)}</strong>);
    } else if (token.startsWith("*") && token.endsWith("*")) {
      tokens.push(<em key={key}>{token.slice(1, -1)}</em>);
    } else if (token.startsWith("`") && token.endsWith("`")) {
      tokens.push(
        <code key={key} className="inline-code">
          {token.slice(1, -1)}
        </code>,
      );
    } else if (/^https?:\/\//i.test(token)) {
      tokens.push(
        <a
          key={key}
          href={token}
          target="_blank"
          rel="noopener noreferrer"
          className="inline-link"
        >
          {token}
        </a>,
      );
    } else {
      tokens.push(token);
    }

    lastIndex = pattern.lastIndex;
  }

  if (lastIndex < text.length) {
    tokens.push(text.slice(lastIndex));
  }

  return tokens;
}

function CodeBlock({ raw }: { raw: string }) {
  const [copied, setCopied] = useState(false);
  const body = raw.slice(3, -3);
  const langMatch = body.match(/^([a-zA-Z0-9_+-]+)\n/);
  const lang = langMatch ? langMatch[1] : "code";
  const code = langMatch ? body.slice(langMatch[0].length) : body.replace(/^\n/, "");

  async function handleCopyCode() {
    try {
      await navigator.clipboard.writeText(code);
      setCopied(true);
      setTimeout(() => setCopied(false), 1800);
    } catch {
      // Ignore clipboard failures in restricted contexts
    }
  }

  return (
    <div className="code-block-wrap">
      <div className="code-block-head">
        <span>{lang}</span>
        <button
          type="button"
          className="code-copy-btn"
          onClick={handleCopyCode}
          aria-label="Copier le code"
        >
          {copied ? <Check size={12} /> : <Copy size={12} />}
          <span>{copied ? "Copié" : "Copier"}</span>
        </button>
      </div>
      <pre className="code-block">
        <code>{code}</code>
      </pre>
    </div>
  );
}

export interface AttachmentPreviewItem {
  name: string;
  size?: number;
  mimeType?: string;
  previewUrl?: string;
}

function parseAttachmentPrefix(content: string): {
  parsedNames: string[];
  body: string;
} {
  const match = content.match(/^\[Pièces jointes\s*:\s*([^\]]+)\](?:\n\n([\s\S]*))?$/);
  if (!match) {
    return { parsedNames: [], body: content };
  }
  const names = match[1]
    .split(",")
    .map((item) => item.trim())
    .filter(Boolean);
  return {
    parsedNames: names,
    body: (match[2] || "").trim(),
  };
}

export function MessageContent({
  content,
  attachmentItems,
}: {
  content: string;
  attachmentItems?: AttachmentPreviewItem[];
}) {
  const { parsedNames, body } = parseAttachmentPrefix(content);
  const hasExplicitItems = Array.isArray(attachmentItems) && attachmentItems.length > 0;
  const displayItems: AttachmentPreviewItem[] = hasExplicitItems
    ? attachmentItems
    : parsedNames.map((name) => ({ name }));

  const blocks = body ? body.split(/(```[\s\S]*?```)/g) : [];

  return (
    <div className="message-content">
      {displayItems.length > 0 && (
        <div className="msg-attachments">
          {displayItems.map((item, idx) =>
            item.previewUrl ? (
              <div className="msg-attach-image-wrap" key={`${item.name}_${idx}`}>
                <img
                  src={item.previewUrl}
                  alt={item.name}
                  className="msg-attach-image"
                />
                <span className="msg-attach-caption">{item.name}</span>
              </div>
            ) : (
              <div className="msg-attach-badge" key={`${item.name}_${idx}`}>
                <FileText size={13} />
                <span>{item.name}</span>
              </div>
            ),
          )}
        </div>
      )}

      {blocks.map((block, blockIdx) => {
        if (block.startsWith("```") && block.endsWith("```")) {
          return <CodeBlock key={`code_${blockIdx}`} raw={block} />;
        }

        const lines = block.split("\n");
        return (
          <React.Fragment key={`blk_${blockIdx}`}>
            {lines.map((line, lineIdx) => {
              const trimmed = line.trim();
              if (!trimmed) {
                return <div key={`sp_${lineIdx}`} className="msg-spacer" />;
              }
              if (/^#{1,3}\s+/.test(trimmed)) {
                const headingText = trimmed.replace(/^#{1,3}\s+/, "");
                return (
                  <div key={`hd_${lineIdx}`} className="msg-heading">
                    {renderInline(headingText, `h_${blockIdx}_${lineIdx}`)}
                  </div>
                );
              }
              if (/^[-*•]\s+/.test(trimmed)) {
                const itemText = trimmed.replace(/^[-*•]\s+/, "");
                return (
                  <div key={`li_${lineIdx}`} className="msg-bullet">
                    <span className="msg-bullet-dot">•</span>
                    <span>{renderInline(itemText, `l_${blockIdx}_${lineIdx}`)}</span>
                  </div>
                );
              }
              return (
                <div key={`p_${lineIdx}`} className="msg-line">
                  {renderInline(line, `p_${blockIdx}_${lineIdx}`)}
                </div>
              );
            })}
          </React.Fragment>
        );
      })}
    </div>
  );
}
