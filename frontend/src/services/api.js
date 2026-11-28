const API_URL = import.meta.env.VITE_API_URL || "http://127.0.0.1:8000/api";

export async function sendMessage({ message, conversationId, token }) {
  const response = await fetch(`${API_URL}/chat`, {
    method: "POST",
    headers: { "Content-Type": "application/json", "Authorization": `Bearer ${token}` },
    body: JSON.stringify({ message, conversation_id: conversationId || null })
  });
  const data = await response.json().catch(() => ({}));
  if (!response.ok) throw new Error(data.detail || `Erreur HTTP ${response.status}`);
  return data;
}
