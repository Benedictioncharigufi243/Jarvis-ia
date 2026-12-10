const configuredUrl = (import.meta.env.VITE_API_URL || "").trim();
const isLocalhostUrl = /^https?:\/\/(127\.0\.0\.1|localhost)(:\d+)?/i.test(configuredUrl);
const API_URL = configuredUrl && !isLocalhostUrl ? configuredUrl.replace(/\/+$/, "") : "/api";

export async function sendMessage({ message, conversationId, history = [], token }) {
  const response = await fetch(`${API_URL}/chat`, {
    method: "POST",
    headers: {
      "Content-Type": "application/json",
      "Authorization": `Bearer ${token}`,
    },
    body: JSON.stringify({
      message,
      conversation_id: conversationId || null,
      history,
    }),
  });
  const data = await response.json().catch(() => ({}));
  if (!response.ok) throw new Error(data.detail || `Erreur HTTP ${response.status}`);
  return data;
}
