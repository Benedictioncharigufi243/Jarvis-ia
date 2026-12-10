import { useEffect, useRef, useState } from "react";
import { onAuthStateChanged } from "firebase/auth";
import {
  Activity,
  Bot,
  Command,
  LogOut,
  Menu,
  MessageSquare,
  Plus,
  Send,
  Settings2,
  ShieldCheck,
  Sparkles,
  Trash2,
  X,
} from "lucide-react";
import { auth, logOut, signInWithGoogle } from "./firebase";
import { sendMessage } from "./services/api";
import {
  createConversationId,
  deleteConversationFromFirestore,
  ensureUserProfile,
  loadConversationMessages,
  saveExchangeToFirestore,
  subscribeConversations,
} from "./services/chatStore";

const prompts = [
  "Aide-moi à organiser ma journée.",
  "Explique-moi un concept difficile simplement.",
  "Aide-moi à planifier un projet en plusieurs étapes.",
];

export default function App() {
  const [authReady, setAuthReady] = useState(false);
  const [user, setUser] = useState(null);
  const [authBusy, setAuthBusy] = useState(false);
  const [authError, setAuthError] = useState("");
  const [conversations, setConversations] = useState([]);
  const [messages, setMessages] = useState([]);
  const [input, setInput] = useState("");
  const [conversationId, setConversationId] = useState(null);
  const [loadingMessages, setLoadingMessages] = useState(false);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");
  const [fatalError, setFatalError] = useState(null);
  const [sidebarOpen, setSidebarOpen] = useState(false);
  const endRef = useRef(null);

  if (fatalError) {
    throw fatalError;
  }

  useEffect(() => {
    endRef.current?.scrollIntoView({ behavior: "smooth" });
  }, [messages, busy]);

  useEffect(() => {
    let unsubscribeConvs = null;

    const unsubscribeAuth = onAuthStateChanged(auth, async (firebaseUser) => {
      if (unsubscribeConvs) {
        unsubscribeConvs();
        unsubscribeConvs = null;
      }

      setUser(firebaseUser);
      setAuthReady(true);

      if (!firebaseUser) {
        setConversations([]);
        setMessages([]);
        setConversationId(null);
        return;
      }

      try {
        await ensureUserProfile(firebaseUser);
        unsubscribeConvs = subscribeConversations(
          firebaseUser.uid,
          (items) => {
            setConversations(items);
          },
          (err) => {
            setFatalError(err);
          },
        );
      } catch (err) {
        setFatalError(err instanceof Error ? err : new Error(String(err)));
      }
    });

    return () => {
      unsubscribeAuth();
      if (unsubscribeConvs) {
        unsubscribeConvs();
      }
    };
  }, []);

  async function handleGoogleSignIn() {
    setAuthError("");
    setAuthBusy(true);
    try {
      await signInWithGoogle();
    } catch (err) {
      setAuthError(
        err instanceof Error
          ? err.message
          : "Impossible de se connecter avec Google.",
      );
    } finally {
      setAuthBusy(false);
    }
  }

  async function handleSignOut() {
    setError("");
    await logOut();
  }

  function newConversation() {
    setMessages([]);
    setConversationId(null);
    setError("");
    setSidebarOpen(false);
  }

  async function selectConversation(convId) {
    if (!user || busy) return;
    setError("");
    setLoadingMessages(true);
    setSidebarOpen(false);
    try {
      const loaded = await loadConversationMessages(user.uid, convId);
      setConversationId(convId);
      setMessages(loaded);
    } catch (err) {
      setFatalError(err instanceof Error ? err : new Error(String(err)));
    } finally {
      setLoadingMessages(false);
    }
  }

  async function removeConversation(e, convId) {
    e.stopPropagation();
    if (!user || busy) return;
    setError("");
    try {
      await deleteConversationFromFirestore(user.uid, convId);
      if (conversationId === convId) {
        newConversation();
      }
    } catch (err) {
      setFatalError(err instanceof Error ? err : new Error(String(err)));
    }
  }

  async function submit(text = input) {
    const clean = text.trim();
    if (!clean || busy || !user) return;

    const isNewConversation = !conversationId;
    const activeConvId = conversationId || createConversationId();
    const priorMessages = messages;
    const historyForModel = priorMessages.slice(-12).map((item) => ({
      role: item.role,
      content: item.content,
    }));

    setInput("");
    setError("");
    setMessages((prev) => [...prev, { role: "user", content: clean }]);
    setBusy(true);

    try {
      const token = await user.getIdToken();
      const result = await sendMessage({
        message: clean,
        conversationId: activeConvId,
        history: historyForModel,
        token,
      });

      setConversationId(activeConvId);
      setMessages((prev) => [
        ...prev,
        { role: "assistant", content: result.reply, mode: result.mode },
      ]);

      await saveExchangeToFirestore({
        uid: user.uid,
        conversationId: activeConvId,
        isNewConversation,
        titleSource: clean,
        userContent: clean,
        assistantContent: result.reply,
        mode: result.mode,
        modelUsed: result.model_used,
        previousMessageCount: isNewConversation ? 0 : priorMessages.length,
      });
    } catch (err) {
      const messageText = err instanceof Error ? err.message : String(err);
      if (messageText.startsWith("{") && messageText.includes("operationType")) {
        setFatalError(err instanceof Error ? err : new Error(messageText));
      } else {
        setError(messageText);
      }
    } finally {
      setBusy(false);
    }
  }

  if (!authReady) {
    return (
      <main className="lock-screen">
        <div className="lock-card">
          <div className="brand-mark"><Bot size={30} /></div>
          <div className="eyebrow">INITIALISATION · JARVIS</div>
          <h1>Connexion en cours…</h1>
          <p>Vérification de votre session sécurisée Firebase.</p>
        </div>
      </main>
    );
  }

  if (!user) {
    return (
      <main className="lock-screen">
        <div className="lock-card">
          <div className="brand-mark"><Bot size={30} /></div>
          <div className="eyebrow">ACCÈS PRIVÉ · JARVIS</div>
          <h1>Initialisation de JARVIS</h1>
          <p>
            Connecte-toi avec ton compte Google pour retrouver tes conversations
            synchronisées dans Firestore.
          </p>
          {authError && <div className="error-banner">{authError}</div>}
          <div className="auth-actions">
            <button
              className="primary-btn"
              type="button"
              disabled={authBusy}
              onClick={handleGoogleSignIn}
            >
              <ShieldCheck size={17} />{" "}
              {authBusy ? "Connexion…" : "Continuer avec Google"}
            </button>
          </div>
          <small>
            Tes échanges sont isolés par utilisateur et protégés par les règles de
            sécurité Firestore.
          </small>
        </div>
      </main>
    );
  }

  const userInitial =
    user.displayName?.[0]?.toUpperCase() ||
    user.email?.[0]?.toUpperCase() ||
    "U";

  return (
    <div className="app-shell">
      <aside className={`sidebar ${sidebarOpen ? "open" : ""}`}>
        <div className="sidebar-top">
          <div className="brand">
            <div className="brand-mark"><Bot size={23} /></div>
            <div>
              <strong>JARVIS</strong>
              <span>PERSONAL INTELLIGENCE</span>
            </div>
          </div>
          <button
            className="icon-btn mobile-close"
            onClick={() => setSidebarOpen(false)}
            aria-label="Fermer"
          >
            <X size={18} />
          </button>
        </div>

        <button className="new-chat" onClick={newConversation}>
          <Plus size={17} /> Nouvelle conversation
        </button>

        <div className="nav-label">ESPACE DE TRAVAIL</div>
        <div className="nav-item active">
          <Command size={17} /> Assistant <span className="nav-dot" />
        </div>
        <div className="nav-item disabled">
          <Activity size={17} /> Missions <span className="soon">BIENTÔT</span>
        </div>
        <div className="nav-item disabled">
          <Sparkles size={17} /> Mémoire <span className="soon">BIENTÔT</span>
        </div>
        <div className="nav-item disabled">
          <Settings2 size={17} /> Agents <span className="soon">BIENTÔT</span>
        </div>

        <div className="nav-label">HISTORIQUE</div>
        <div className="conv-list">
          {conversations.length === 0 ? (
            <div className="conv-empty">Aucune conversation enregistrée</div>
          ) : (
            conversations.map((conv) => (
              <div
                key={conv.id}
                role="button"
                tabIndex={0}
                className={`conv-item ${conversationId === conv.id ? "active" : ""}`}
                onClick={() => selectConversation(conv.id)}
                onKeyDown={(e) => {
                  if (e.key === "Enter" || e.key === " ") {
                    e.preventDefault();
                    selectConversation(conv.id);
                  }
                }}
              >
                <MessageSquare size={14} />
                <span className="conv-title">{conv.title}</span>
                <button
                  type="button"
                  className="conv-delete"
                  aria-label="Supprimer la conversation"
                  onClick={(e) => removeConversation(e, conv.id)}
                >
                  <Trash2 size={13} />
                </button>
              </div>
            ))
          )}
        </div>

        <div className="sidebar-bottom">
          <div className="secure-note">
            <ShieldCheck size={16} />
            <span>
              {user.displayName || "Compte connecté"}
              <br />
              <b>{user.email}</b>
            </span>
          </div>
          <button className="nav-item logout" onClick={handleSignOut}>
            <LogOut size={16} /> Déconnexion
          </button>
        </div>
      </aside>

      {sidebarOpen && (
        <button
          className="scrim"
          onClick={() => setSidebarOpen(false)}
          aria-label="Fermer le menu"
        />
      )}

      <main className="main-area">
        <header className="topbar">
          <button
            className="icon-btn menu-btn"
            onClick={() => setSidebarOpen(true)}
            aria-label="Ouvrir le menu"
          >
            <Menu size={20} />
          </button>
          <div className="breadcrumb">
            JARVIS <span>/</span> Assistant
          </div>
          <div className="status">
            <i /> SYSTÈME OPÉRATIONNEL
          </div>
        </header>

        <section className="chat-area">
          {loadingMessages ? (
            <div className="welcome">
              <div className="typing">Chargement de la conversation…</div>
            </div>
          ) : messages.length === 0 ? (
            <div className="welcome">
              <div className="orb-wrap">
                <div className="orb"><Bot size={39} /></div>
                <div className="orb-ring ring-one" />
                <div className="orb-ring ring-two" />
              </div>
              <div className="eyebrow">PERSONAL AI SYSTEM · V0.1</div>
              <h1>
                Bonjour. Je suis <span>JARVIS</span>.
              </h1>
              <p className="welcome-copy">
                Ton assistant personnel est prêt. Que souhaites-tu accomplir aujourd'hui ?
              </p>
              <div className="suggestions">
                {prompts.map((p) => (
                  <button key={p} onClick={() => submit(p)}>
                    {p}
                    <span>↗</span>
                  </button>
                ))}
              </div>
            </div>
          ) : (
            <div className="message-list">
              {messages.map((m, i) => (
                <article className={`message ${m.role}`} key={m.id || i}>
                  <div className="avatar">
                    {m.role === "assistant" ? <Bot size={17} /> : userInitial}
                  </div>
                  <div className="message-body">
                    <div className="message-name">
                      {m.role === "assistant" ? "JARVIS" : "VOUS"}
                    </div>
                    <div className="message-content">{m.content}</div>
                    {m.mode && (
                      <div className="model-tag">
                        MODE {m.mode === "advanced" ? "AVANCÉ" : "RAPIDE"}
                      </div>
                    )}
                  </div>
                </article>
              ))}
              {busy && (
                <article className="message assistant">
                  <div className="avatar"><Bot size={17} /></div>
                  <div className="message-body">
                    <div className="message-name">JARVIS</div>
                    <div className="typing">
                      <i /><i /><i /> Analyse en cours…
                    </div>
                  </div>
                </article>
              )}
              <div ref={endRef} />
            </div>
          )}
        </section>

        <footer className="composer-wrap">
          {error && <div className="error-banner">{error}</div>}
          <form
            className="composer"
            onSubmit={(e) => {
              e.preventDefault();
              submit();
            }}
          >
            <textarea
              value={input}
              onChange={(e) => setInput(e.target.value)}
              onKeyDown={(e) => {
                if (e.key === "Enter" && !e.shiftKey) {
                  e.preventDefault();
                  submit();
                }
              }}
              placeholder="Écris un message à JARVIS…"
              rows={1}
            />
            <button
              className="send-btn"
              type="submit"
              disabled={!input.trim() || busy}
              aria-label="Envoyer"
            >
              <Send size={18} />
            </button>
          </form>
          <div className="composer-hint">
            <span>
              <ShieldCheck size={13} /> Tes échanges sont synchronisés dans Firestore.
            </span>
            <span>Entrée pour envoyer · Maj + Entrée pour un saut de ligne</span>
          </div>
        </footer>
      </main>
    </div>
  );
}
