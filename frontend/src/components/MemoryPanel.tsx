import React, { useEffect, useState } from "react";
import { Check, Sparkles, Trash2 } from "lucide-react";

const MEMORY_SUGGESTIONS = [
  "Réponds toujours de façon structurée, directe et concrète.",
  "Je préfère des explications simples avec des exemples pratiques.",
  "Tutoie-moi et va droit au but sans longs préambules.",
  "Lorsque je demande du code, privilégie TypeScript et des bonnes pratiques modernes.",
];

export function MemoryPanel({
  memoryNote,
  onSave,
  onBackToChat,
}: {
  memoryNote: string;
  onSave: (nextNote: string) => Promise<void>;
  onBackToChat: () => void;
}) {
  const [draft, setDraft] = useState(memoryNote);
  const [saving, setSaving] = useState(false);
  const [savedNotice, setSavedNotice] = useState(false);
  const [error, setError] = useState("");

  useEffect(() => {
    setDraft(memoryNote);
  }, [memoryNote]);

  async function handleSave() {
    setSaving(true);
    setError("");
    setSavedNotice(false);
    try {
      await onSave(draft);
      setSavedNotice(true);
      setTimeout(() => setSavedNotice(false), 2500);
    } catch (err) {
      setError(
        err instanceof Error
          ? err.message
          : "Impossible d'enregistrer la mémoire.",
      );
    } finally {
      setSaving(false);
    }
  }

  function appendSuggestion(text: string) {
    setSavedNotice(false);
    setDraft((prev) => {
      const clean = prev.trim();
      if (clean.includes(text)) return prev;
      const next = clean ? `${clean}\n- ${text}` : `- ${text}`;
      return next.slice(0, 2000);
    });
  }

  return (
    <div className="memory-panel">
      <div className="memory-head">
        <div className="eyebrow">MÉMOIRE PERSONNELLE · JARVIS</div>
        <h2>Consignes permanentes &amp; préférences</h2>
        <p>
          Ce que tu écris ici est enregistré dans ton profil Firestore et transmis
          automatiquement à JARVIS dans toutes tes conversations.
        </p>
      </div>

      {error && <div className="error-banner">{error}</div>}

      <div className="memory-card">
        <label htmlFor="memory-textarea">
          Tes préférences (métier, ton souhaité, langue, projets en cours…)
        </label>
        <textarea
          id="memory-textarea"
          value={draft}
          maxLength={2000}
          rows={8}
          onChange={(e) => {
            setSavedNotice(false);
            setDraft(e.target.value);
          }}
          placeholder="Ex. : Je suis développeur mobile Android. Explique les concepts clairement avec des exemples concrets et tutoie-moi."
        />
        <div className="memory-meta">
          <span>{draft.length} / 2000 caractères</span>
          {draft.trim() && (
            <button
              type="button"
              className="memory-clear-btn"
              onClick={() => {
                setSavedNotice(false);
                setDraft("");
              }}
            >
              <Trash2 size={12} /> Effacer le brouillon
            </button>
          )}
        </div>

        <div className="memory-suggestions-label">AJOUTER RAPIDEMENT :</div>
        <div className="memory-suggestions">
          {MEMORY_SUGGESTIONS.map((s) => (
            <button
              key={s}
              type="button"
              className="memory-chip"
              onClick={() => appendSuggestion(s)}
            >
              <Sparkles size={12} />
              <span>{s}</span>
            </button>
          ))}
        </div>

        <div className="memory-actions">
          <button
            type="button"
            className="secondary-btn"
            onClick={onBackToChat}
          >
            Retour au chat
          </button>
          <button
            type="button"
            className="primary-btn memory-save-btn"
            disabled={saving}
            onClick={handleSave}
          >
            {savedNotice ? (
              <>
                <Check size={15} /> Enregistré
              </>
            ) : saving ? (
              "Enregistrement…"
            ) : (
              "Enregistrer la mémoire"
            )}
          </button>
        </div>
      </div>
    </div>
  );
}
