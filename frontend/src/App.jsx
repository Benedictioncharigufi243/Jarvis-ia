import { useEffect, useRef, useState } from "react";
import { Activity, Bot, Command, LockKeyhole, Menu, Plus, Send, Settings2, ShieldCheck, Sparkles, X } from "lucide-react";
import { sendMessage } from "./services/api";

const prompts = [
  "Aide-moi à organiser ma journée.",
  "Explique-moi un concept difficile simplement.",
  "Aide-moi à planifier un projet en plusieurs étapes."
];

export default function App() {
  const [token, setToken] = useState(() => localStorage.getItem("jarvis_token") || "");
  const [tokenInput, setTokenInput] = useState("");
  const [messages, setMessages] = useState([]);
  const [input, setInput] = useState("");
  const [conversationId, setConversationId] = useState(null);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");
  const [sidebarOpen, setSidebarOpen] = useState(false);
  const endRef = useRef(null);

  useEffect(() => endRef.current?.scrollIntoView({ behavior: "smooth" }), [messages, busy]);

  function unlock(e) {
    e.preventDefault();
    if (!tokenInput.trim()) return;
    localStorage.setItem("jarvis_token", tokenInput.trim());
    setToken(tokenInput.trim());
    setTokenInput("");
  }

  function newConversation() {
    setMessages([]); setConversationId(null); setError(""); setSidebarOpen(false);
  }

  async function submit(text = input) {
    const clean = text.trim();
    if (!clean || busy) return;
    setInput(""); setError("");
    setMessages(prev => [...prev, { role: "user", content: clean }]);
    setBusy(true);
    try {
      const result = await sendMessage({ message: clean, conversationId, token });
      setConversationId(result.conversation_id);
      setMessages(prev => [...prev, { role: "assistant", content: result.reply, mode: result.mode }]);
    } catch (err) {
      setError(err.message);
    } finally { setBusy(false); }
  }

  if (!token) return (
    <main className="lock-screen">
      <div className="lock-card">
        <div className="brand-mark"><Bot size={30}/></div>
        <div className="eyebrow">ACCÈS PRIVÉ · JARVIS</div>
        <h1>Initialisation de JARVIS</h1>
        <p>Entre le jeton défini dans <code>backend/.env</code>.</p>
        <form onSubmit={unlock}>
          <label htmlFor="access-token">Jeton d'accès</label>
          <input id="access-token" type="password" value={tokenInput} onChange={e => setTokenInput(e.target.value)} placeholder="Ton jeton JARVIS" autoComplete="current-password"/>
          <button className="primary-btn" type="submit"><LockKeyhole size={17}/> Accéder à JARVIS</button>
        </form>
        <small>Le jeton est conservé dans le stockage local de ce navigateur.</small>
      </div>
    </main>
  );

  return (
    <div className="app-shell">
      <aside className={`sidebar ${sidebarOpen ? "open" : ""}`}>
        <div className="sidebar-top">
          <div className="brand"><div className="brand-mark"><Bot size={23}/></div><div><strong>JARVIS</strong><span>PERSONAL INTELLIGENCE</span></div></div>
          <button className="icon-btn mobile-close" onClick={() => setSidebarOpen(false)} aria-label="Fermer"><X size={18}/></button>
        </div>
        <button className="new-chat" onClick={newConversation}><Plus size={17}/> Nouvelle conversation</button>
        <div className="nav-label">ESPACE DE TRAVAIL</div>
        <div className="nav-item active"><Command size={17}/> Assistant <span className="nav-dot"/></div>
        <div className="nav-item disabled"><Activity size={17}/> Missions <span className="soon">BIENTÔT</span></div>
        <div className="nav-item disabled"><Sparkles size={17}/> Mémoire <span className="soon">BIENTÔT</span></div>
        <div className="nav-item disabled"><Settings2 size={17}/> Agents <span className="soon">BIENTÔT</span></div>
        <div className="sidebar-bottom">
          <div className="secure-note"><ShieldCheck size={16}/><span>Session protégée<br/><b>Connexion privée</b></span></div>
          <button className="nav-item logout" onClick={() => { localStorage.removeItem("jarvis_token"); setToken(""); }}><LockKeyhole size={16}/> Verrouiller JARVIS</button>
        </div>
      </aside>
      {sidebarOpen && <button className="scrim" onClick={() => setSidebarOpen(false)} aria-label="Fermer le menu"/>}
      <main className="main-area">
        <header className="topbar">
          <button className="icon-btn menu-btn" onClick={() => setSidebarOpen(true)} aria-label="Ouvrir le menu"><Menu size={20}/></button>
          <div className="breadcrumb">JARVIS <span>/</span> Assistant</div>
          <div className="status"><i/> SYSTÈME OPÉRATIONNEL</div>
        </header>
        <section className="chat-area">
          {messages.length === 0 ? (
            <div className="welcome">
              <div className="orb-wrap"><div className="orb"><Bot size={39}/></div><div className="orb-ring ring-one"/><div className="orb-ring ring-two"/></div>
              <div className="eyebrow">PERSONAL AI SYSTEM · V0.1</div>
              <h1>Bonjour. Je suis <span>JARVIS</span>.</h1>
              <p className="welcome-copy">Ton assistant personnel est prêt. Que souhaites-tu accomplir aujourd'hui ?</p>
              <div className="suggestions">{prompts.map(p => <button key={p} onClick={() => submit(p)}>{p}<span>↗</span></button>)}</div>
            </div>
          ) : (
            <div className="message-list">
              {messages.map((m, i) => <article className={`message ${m.role}`} key={i}>
                <div className="avatar">{m.role === "assistant" ? <Bot size={17}/> : "B"}</div>
                <div className="message-body"><div className="message-name">{m.role === "assistant" ? "JARVIS" : "VOUS"}</div><div className="message-content">{m.content}</div>{m.mode && <div className="model-tag">MODE {m.mode === "advanced" ? "AVANCÉ" : "RAPIDE"}</div>}</div>
              </article>)}
              {busy && <article className="message assistant"><div className="avatar"><Bot size={17}/></div><div className="message-body"><div className="message-name">JARVIS</div><div className="typing"><i/><i/><i/> Analyse en cours…</div></div></article>}
              <div ref={endRef}/>
            </div>
          )}
        </section>
        <footer className="composer-wrap">
          {error && <div className="error-banner">{error}</div>}
          <form className="composer" onSubmit={e => { e.preventDefault(); submit(); }}>
            <textarea value={input} onChange={e => setInput(e.target.value)} onKeyDown={e => { if (e.key === "Enter" && !e.shiftKey) { e.preventDefault(); submit(); } }} placeholder="Écris un message à JARVIS…" rows="1"/>
            <button className="send-btn" type="submit" disabled={!input.trim() || busy} aria-label="Envoyer"><Send size={18}/></button>
          </form>
          <div className="composer-hint"><span><ShieldCheck size={13}/> Tes échanges sont transmis au backend sécurisé.</span><span>Entrée pour envoyer · Maj + Entrée pour un saut de ligne</span></div>
        </footer>
      </main>
    </div>
  );
}
