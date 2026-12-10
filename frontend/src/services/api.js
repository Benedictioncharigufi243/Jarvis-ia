const configuredUrl = (import.meta.env.VITE_API_URL || "").trim();
const isLocalhostUrl = /^https?:\/\/(127\.0\.0\.1|localhost)(:\d+)?/i.test(configuredUrl);
function resolveApiBase(raw) {
  if (!raw || isLocalhostUrl) return "/api";
  const cleaned = raw.replace(/\/+$/, "");
  if (/^https?:\/\//i.test(cleaned)) {
    try {
      const parsed = new URL(cleaned);
      if (!parsed.pathname || parsed.pathname === "/") {
        return `${cleaned}/api`;
      }
    } catch {
      return "/api";
    }
  }
  return cleaned;
}
const API_URL = resolveApiBase(configuredUrl);

export async function sendMessage({
  message,
  conversationId,
  history = [],
  mode = "fast",
  attachments = [],
  memoryNote = "",
  token,
}) {
  const response = await fetch(`${API_URL}/chat`, {
    method: "POST",
    headers: {
      "Content-Type": "application/json",
      Authorization: `Bearer ${token}`,
    },
    body: JSON.stringify({
      message,
      conversation_id: conversationId || null,
      history,
      mode,
      attachments,
      memory_note: memoryNote || "",
    }),
  });
  const data = await response.json().catch(() => ({}));
  if (!response.ok) throw new Error(data.detail || `Erreur HTTP ${response.status}`);
  return data;
}

export async function streamMessage({
  message,
  conversationId,
  history = [],
  mode = "fast",
  attachments = [],
  memoryNote = "",
  token,
  signal,
  onMeta,
  onDelta,
}) {
  const response = await fetch(`${API_URL}/chat/stream`, {
    method: "POST",
    headers: {
      "Content-Type": "application/json",
      Authorization: `Bearer ${token}`,
    },
    signal,
    body: JSON.stringify({
      message,
      conversation_id: conversationId || null,
      history,
      mode,
      attachments,
      memory_note: memoryNote || "",
    }),
  });

  if (!response.ok) {
    const data = await response.json().catch(() => ({}));
    throw new Error(data.detail || `Erreur HTTP ${response.status}`);
  }

  if (!response.body) {
    return sendMessage({
      message,
      conversationId,
      history,
      mode,
      attachments,
      memoryNote,
      token,
    });
  }

  const reader = response.body.getReader();
  const decoder = new TextDecoder();
  let buffer = "";
  let accumulated = "";
  let donePayload = null;

  const processLine = (rawLine) => {
    const trimmed = rawLine.trim();
    if (!trimmed) return;
    let evt;
    try {
      evt = JSON.parse(trimmed);
    } catch {
      return;
    }

    if (evt.type === "meta") {
      onMeta?.(evt);
    } else if (evt.type === "delta" && typeof evt.text === "string") {
      accumulated += evt.text;
      onDelta?.(accumulated);
    } else if (evt.type === "done") {
      donePayload = evt;
    } else if (evt.type === "error") {
      throw new Error(evt.detail || "Erreur de streaming.");
    }
  };

  while (true) {
    const { done, value } = await reader.read();
    if (done) break;
    buffer += decoder.decode(value, { stream: true });
    let nlIdx;
    while ((nlIdx = buffer.indexOf("\n")) >= 0) {
      const line = buffer.slice(0, nlIdx);
      buffer = buffer.slice(nlIdx + 1);
      processLine(line);
    }
  }

  if (buffer.trim()) {
    processLine(buffer);
  }

  if (donePayload) {
    return donePayload;
  }

  return {
    conversation_id: conversationId,
    reply: accumulated.trim() || "Je n'ai pas pu produire de réponse.",
    model_used: "gemini-4-hydrogen",
    mode,
    sources: [],
    processed_files: [],
  };
}
