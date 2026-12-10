import React, { useEffect, useMemo, useRef, useState } from "react";
import { onAuthStateChanged } from "firebase/auth";
import {
  Activity,
  Bot,
  Check,
  Command,
  Copy,
  ExternalLink,
  FileDown,
  FileText,
  Globe,
  LogOut,
  Menu,
  MessageSquare,
  Mic,
  MicOff,
  Paperclip,
  Pencil,
  Plus,
  Printer,
  RotateCcw,
  Search,
  Send,
  Settings2,
  ShieldCheck,
  Sparkles,
  Square,
  Trash2,
  Volume2,
  VolumeX,
  X,
  Zap,
} from "lucide-react";
import { auth, logOut, signInWithGoogle } from "./firebase";
import { MemoryPanel } from "./components/MemoryPanel";
import { MessageContent } from "./components/MessageContent";
import { OfflineIndicator, PWAInstallButton } from "./components/PWAControls";
import { streamMessage } from "./services/api";
import {
  createConversationId,
  deleteConversationFromFirestore,
  ensureUserProfile,
  loadConversationMessages,
  renameConversationInFirestore,
  replaceAssistantMessageInFirestore,
  saveExchangeToFirestore,
  saveUserMemoryNote,
  subscribeConversations,
} from "./services/chatStore";
import {
  exportConversationAsMarkdown,
  exportConversationAsPdf,
  stripMarkdownForSpeech,
} from "./utils/exportChat";

const prompts = [
  "Aide-moi à organiser ma journée.",
  "Explique-moi un concept difficile simplement.",
  "Aide-moi à planifier un projet en plusieurs étapes.",
];

const MAX_ATTACHMENTS = 5;
const MAX_SINGLE_FILE_BYTES = 10 * 1024 * 1024;
const MAX_TOTAL_ATTACHMENTS_BYTES = 20 * 1024 * 1024;

function formatBytes(bytes) {
  if (bytes < 1024) return `${bytes} o`;
  if (bytes < 1024 * 1024) return `${Math.round(bytes / 1024)} Ko`;
  return `${(bytes / (1024 * 1024)).toFixed(1)} Mo`;
}

function readFileAsDataParts(file) {
  return new Promise((resolve, reject) => {
    const reader = new FileReader();
    reader.onload = () => {
      const dataUrl = typeof reader.result === "string" ? reader.result : "";
      const commaIdx = dataUrl.indexOf(",");
      resolve({
        dataUrl,
        base64: commaIdx >= 0 ? dataUrl.slice(commaIdx + 1) : dataUrl,
      });
    };
    reader.onerror = () => reject(new Error(`Impossible de lire "${file.name}".`));
    reader.readAsDataURL(file);
  });
}

export default function App() {
  const [authReady, setAuthReady] = useState(false);
  const [user, setUser] = useState(null);
  const [photoBroken, setPhotoBroken] = useState(false);
  const [authBusy, setAuthBusy] = useState(false);
  const [authError, setAuthError] = useState("");
  const [activeView, setActiveView] = useState("chat");
  const [memoryNote, setMemoryNote] = useState("");
  const [selectedMode, setSelectedMode] = useState(() => {
    const saved = localStorage.getItem("jarvis_mode");
    return saved === "advanced" ? "advanced" : "fast";
  });
  const [autoSpeak, setAutoSpeak] = useState(() => {
    return localStorage.getItem("jarvis_autospeak") === "1";
  });
  const [attachments, setAttachments] = useState([]);
  const [conversations, setConversations] = useState([]);
  const [convSearch, setConvSearch] = useState("");
  const [editingConvId, setEditingConvId] = useState(null);
  const [editingConvTitle, setEditingConvTitle] = useState("");
  const [messages, setMessages] = useState([]);
  const [input, setInput] = useState("");
  const [conversationId, setConversationId] = useState(null);
  const [loadingMessages, setLoadingMessages] = useState(false);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");
  const [fatalError, setFatalError] = useState(null);
  const [sidebarOpen, setSidebarOpen] = useState(false);
  const [copiedId, setCopiedId] = useState(null);
  const [speakingId, setSpeakingId] = useState(null);
  const [isListening, setIsListening] = useState(false);

  const endRef = useRef(null);
  const fileInputRef = useRef(null);
  const abortControllerRef = useRef(null);
  const recognitionRef = useRef(null);
  const voiceBaseInputRef = useRef("");

  if (fatalError) {
    throw fatalError;
  }

  useEffect(() => {
    localStorage.setItem("jarvis_mode", selectedMode);
  }, [selectedMode]);

  useEffect(() => {
    localStorage.setItem("jarvis_autospeak", autoSpeak ? "1" : "0");
  }, [autoSpeak]);

  useEffect(() => {
    endRef.current?.scrollIntoView({ behavior: "smooth" });
  }, [messages, busy]);

  useEffect(() => {
    return () => {
      abortControllerRef.current?.abort();
      try {
        recognitionRef.current?.stop();
      } catch {
        // ignore
      }
      if (typeof window !== "undefined" && "speechSynthesis" in window) {
        window.speechSynthesis.cancel();
      }
    };
  }, []);

  useEffect(() => {
    let unsubscribeConvs = null;

    const unsubscribeAuth = onAuthStateChanged(auth, async (firebaseUser) => {
      if (unsubscribeConvs) {
        unsubscribeConvs();
        unsubscribeConvs = null;
      }

      setUser(firebaseUser);
      setPhotoBroken(false);
      setAuthReady(true);

      if (!firebaseUser) {
        setConversations([]);
        setMessages([]);
        setConversationId(null);
        setAttachments([]);
        setMemoryNote("");
        setActiveView("chat");
        return;
      }

      try {
        const profile = await ensureUserProfile(firebaseUser);
        setMemoryNote(profile.memoryNote || "");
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

  const filteredConversations = useMemo(() => {
    const q = convSearch.trim().toLowerCase();
    if (!q) return conversations;
    return conversations.filter((conv) =>
      conv.title.toLowerCase().includes(q),
    );
  }, [conversations, convSearch]);

  const activeConversationTitle = useMemo(() => {
    if (!conversationId) return "Nouvelle conversation";
    return (
      conversations.find((c) => c.id === conversationId)?.title ||
      "Conversation JARVIS"
    );
  }, [conversationId, conversations]);

  function stopSpeaking() {
    if (typeof window !== "undefined" && "speechSynthesis" in window) {
      window.speechSynthesis.cancel();
    }
    setSpeakingId(null);
  }

  function speakText(id, rawText) {
    if (typeof window === "undefined" || !("speechSynthesis" in window)) {
      setError("La lecture vocale n'est pas prise en charge par ce navigateur.");
      return;
    }

    if (speakingId === id) {
      stopSpeaking();
      return;
    }

    const clean = stripMarkdownForSpeech(rawText);
    if (!clean) return;

    window.speechSynthesis.cancel();
    const utterance = new SpeechSynthesisUtterance(clean);
    utterance.lang = "fr-FR";
    const voices = window.speechSynthesis.getVoices();
    const frVoice = voices.find((v) => v.lang.toLowerCase().startsWith("fr"));
    if (frVoice) utterance.voice = frVoice;
    utterance.onend = () => setSpeakingId((cur) => (cur === id ? null : cur));
    utterance.onerror = () => setSpeakingId((cur) => (cur === id ? null : cur));
    setSpeakingId(id);
    window.speechSynthesis.speak(utterance);
  }

  function toggleListening() {
    if (typeof window === "undefined") return;
    const SpeechRec =
      window.SpeechRecognition || window.webkitSpeechRecognition;

    if (!SpeechRec) {
      setError("La dictée vocale n'est pas disponible sur ce navigateur.");
      return;
    }

    if (isListening) {
      try {
        recognitionRef.current?.stop();
      } catch {
        // ignore
      }
      setIsListening(false);
      return;
    }

    setError("");
    const recognition = new SpeechRec();
    recognition.lang = "fr-FR";
    recognition.interimResults = true;
    recognition.continuous = false;
    voiceBaseInputRef.current = input.trim();

    recognition.onresult = (event) => {
      let transcript = "";
      for (let i = 0; i < event.results.length; i++) {
        transcript += event.results[i][0].transcript;
      }
      const base = voiceBaseInputRef.current;
      const joined = base ? `${base} ${transcript.trim()}` : transcript.trim();
      setInput(joined);
    };

    recognition.onerror = (event) => {
      if (event.error !== "aborted" && event.error !== "no-speech") {
        setError("Impossible d'accéder au microphone.");
      }
      setIsListening(false);
    };

    recognition.onend = () => {
      setIsListening(false);
    };

    recognitionRef.current = recognition;
    setIsListening(true);
    try {
      recognition.start();
    } catch {
      setIsListening(false);
    }
  }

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
    stopSpeaking();
    abortControllerRef.current?.abort();
    await logOut();
  }

  function newConversation() {
    if (busy) return;
    stopSpeaking();
    setMessages([]);
    setConversationId(null);
    setAttachments([]);
    setError("");
    setActiveView("chat");
    setSidebarOpen(false);
  }

  function chooseMode(mode) {
    setSelectedMode(mode);
    setError("");
  }

  async function handleSaveMemory(nextNote) {
    if (!user) return;
    const saved = await saveUserMemoryNote(user.uid, nextNote);
    setMemoryNote(saved);
  }

  async function handleFileSelect(e) {
    const fileList = Array.from(e.target.files || []);
    e.target.value = "";
    if (fileList.length === 0) return;

    setError("");

    if (attachments.length + fileList.length > MAX_ATTACHMENTS) {
      setError(`Maximum ${MAX_ATTACHMENTS} fichiers joints par message.`);
      return;
    }

    let runningBytes = attachments.reduce((sum, item) => sum + item.size, 0);
    const prepared = [];

    try {
      for (const file of fileList) {
        if (file.size === 0) {
          setError(`Le fichier "${file.name}" est vide.`);
          return;
        }
        if (file.size > MAX_SINGLE_FILE_BYTES) {
          setError(`Le fichier "${file.name}" dépasse 10 Mo.`);
          return;
        }
        runningBytes += file.size;
        if (runningBytes > MAX_TOTAL_ATTACHMENTS_BYTES) {
          setError("La taille totale des fichiers joints dépasse 20 Mo.");
          return;
        }
        const { dataUrl, base64 } = await readFileAsDataParts(file);
        const isImage = (file.type || "").startsWith("image/");
        prepared.push({
          id: `${file.name}_${file.size}_${Date.now()}_${Math.random().toString(36).slice(2, 7)}`,
          name: file.name,
          mimeType: file.type || "application/octet-stream",
          size: file.size,
          dataBase64: base64,
          previewUrl: isImage ? dataUrl : "",
        });
      }

      setAttachments((prev) => [...prev, ...prepared]);
      if (selectedMode !== "advanced") {
        setSelectedMode("advanced");
      }
    } catch (err) {
      setError(
        err instanceof Error
          ? err.message
          : "Erreur lors de la lecture du fichier.",
      );
    }
  }

  function removeAttachment(id) {
    setAttachments((prev) => prev.filter((item) => item.id !== id));
  }

  async function selectConversation(convId) {
    if (!user || busy) return;
    stopSpeaking();
    setError("");
    setActiveView("chat");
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

  function startRenamingConversation(e, conv) {
    e.stopPropagation();
    setEditingConvId(conv.id);
    setEditingConvTitle(conv.title);
  }

  async function commitRenameConversation(convId) {
    if (!user) return;
    const trimmed = editingConvTitle.trim();
    setEditingConvId(null);
    if (!trimmed) return;
    const current = conversations.find((c) => c.id === convId);
    if (current && current.title === trimmed) return;

    try {
      await renameConversationInFirestore(user.uid, convId, trimmed);
    } catch (err) {
      setError(
        err instanceof Error
          ? err.message
          : "Impossible de renommer la conversation.",
      );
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

  async function handleCopyMessage(msgKey, text) {
    try {
      await navigator.clipboard.writeText(text);
      setCopiedId(msgKey);
      setTimeout(() => {
        setCopiedId((cur) => (cur === msgKey ? null : cur));
      }, 1800);
    } catch {
      setError("Impossible de copier dans le presse-papiers.");
    }
  }

  function stopGeneration() {
    abortControllerRef.current?.abort();
  }

  async function submit(text = input) {
    const clean = text.trim();
    const activeAttachments = attachments;
    if ((!clean && activeAttachments.length === 0) || busy || !user) return;

    if (isListening) {
      try {
        recognitionRef.current?.stop();
      } catch {
        // ignore
      }
      setIsListening(false);
    }

    stopSpeaking();
    setActiveView("chat");

    const effectiveMode =
      activeAttachments.length > 0 ? "advanced" : selectedMode;
    const isNewConversation = !conversationId;
    const activeConvId = conversationId || createConversationId();
    const priorMessages = messages;
    const historyForModel = priorMessages.slice(-12).map((item) => ({
      role: item.role,
      content: item.content,
    }));

    const attachmentNames = activeAttachments.map((a) => a.name);
    const attachmentItems = activeAttachments.map((a) => ({
      name: a.name,
      size: a.size,
      mimeType: a.mimeType,
      previewUrl: a.previewUrl || "",
    }));
    const apiAttachments = activeAttachments.map((a) => ({
      name: a.name,
      mimeType: a.mimeType,
      dataBase64: a.dataBase64,
    }));

    const displayUserContent =
      attachmentNames.length > 0
        ? `[Pièces jointes : ${attachmentNames.join(", ")}]${clean ? `\n\n${clean}` : ""}`
        : clean;

    const tempUserId = `temp_user_${Date.now()}`;
    const tempAssistantId = `streaming_${Date.now()}`;
    let latestStreamedText = "";

    setInput("");
    setAttachments([]);
    setError("");
    setMessages((prev) => [
      ...prev,
      {
        id: tempUserId,
        role: "user",
        content: displayUserContent,
        attachmentItems,
        rawPrompt: clean,
        rawAttachments: apiAttachments,
      },
      {
        id: tempAssistantId,
        role: "assistant",
        content: "",
        mode: effectiveMode,
        streaming: true,
      },
    ]);
    setBusy(true);

    const controller = new AbortController();
    abortControllerRef.current = controller;

    try {
      const token = await user.getIdToken();
      const result = await streamMessage({
        message: clean,
        conversationId: activeConvId,
        history: historyForModel,
        mode: effectiveMode,
        attachments: apiAttachments,
        memoryNote,
        token,
        signal: controller.signal,
        onDelta: (accumulated) => {
          latestStreamedText = accumulated;
          setMessages((prev) =>
            prev.map((m) =>
              m.id === tempAssistantId ? { ...m, content: accumulated } : m,
            ),
          );
        },
      });

      const returnedSources = Array.isArray(result.sources)
        ? result.sources
        : [];
      const finalReply = (result.reply || latestStreamedText || "").trim();
      const persistedReply =
        returnedSources.length > 0
          ? `${finalReply}\n\nSources :\n${returnedSources.map((s) => `- ${s.title} : ${s.uri}`).join("\n")}`
          : finalReply;

      setConversationId(activeConvId);

      const savedIds = await saveExchangeToFirestore({
        uid: user.uid,
        conversationId: activeConvId,
        isNewConversation,
        titleSource: clean || attachmentNames[0] || "Analyse de fichiers",
        userContent: displayUserContent,
        assistantContent: persistedReply,
        mode: result.mode,
        modelUsed: result.model_used,
        previousMessageCount: isNewConversation ? 0 : priorMessages.length,
      });

      setMessages((prev) =>
        prev.map((m) => {
          if (m.id === tempUserId) {
            return { ...m, id: savedIds.userMessageId };
          }
          if (m.id === tempAssistantId) {
            return {
              ...m,
              id: savedIds.assistantMessageId,
              content: finalReply,
              mode: result.mode,
              sources: returnedSources,
              streaming: false,
            };
          }
          return m;
        }),
      );

      if (autoSpeak && finalReply) {
        speakText(savedIds.assistantMessageId, finalReply);
      }
    } catch (err) {
      if (err instanceof Error && err.name === "AbortError") {
        const partial = latestStreamedText.trim();
        if (partial) {
          setConversationId(activeConvId);
          try {
            const savedIds = await saveExchangeToFirestore({
              uid: user.uid,
              conversationId: activeConvId,
              isNewConversation,
              titleSource: clean || attachmentNames[0] || "Analyse de fichiers",
              userContent: displayUserContent,
              assistantContent: partial,
              mode: effectiveMode,
              modelUsed: "gemini-4-hydrogen",
              previousMessageCount: isNewConversation ? 0 : priorMessages.length,
            });
            setMessages((prev) =>
              prev.map((m) => {
                if (m.id === tempUserId) return { ...m, id: savedIds.userMessageId };
                if (m.id === tempAssistantId) {
                  return {
                    ...m,
                    id: savedIds.assistantMessageId,
                    content: partial,
                    streaming: false,
                  };
                }
                return m;
              }),
            );
          } catch {
            setMessages((prev) =>
              prev.map((m) =>
                m.id === tempAssistantId ? { ...m, streaming: false } : m,
              ),
            );
          }
        } else {
          setMessages((prev) => prev.filter((m) => m.id !== tempAssistantId));
        }
        return;
      }

      setMessages((prev) => prev.filter((m) => m.id !== tempAssistantId));
      const messageText = err instanceof Error ? err.message : String(err);
      if (messageText.startsWith("{") && messageText.includes("operationType")) {
        setFatalError(err instanceof Error ? err : new Error(messageText));
      } else {
        setError(messageText);
      }
    } finally {
      abortControllerRef.current = null;
      setBusy(false);
    }
  }

  async function regenerateResponse(assistantIndex) {
    if (busy || !user) return;
    const targetAssistant = messages[assistantIndex];
    if (!targetAssistant || targetAssistant.role !== "assistant") return;

    let userIndex = -1;
    for (let i = assistantIndex - 1; i >= 0; i--) {
      if (messages[i].role === "user") {
        userIndex = i;
        break;
      }
    }
    if (userIndex < 0) return;

    stopSpeaking();
    const userMsg = messages[userIndex];
    const promptText =
      typeof userMsg.rawPrompt === "string"
        ? userMsg.rawPrompt
        : userMsg.content.replace(/^\[Pièces jointes\s*:\s*[^\]]+\]\s*/i, "");
    const rawAttachments = Array.isArray(userMsg.rawAttachments)
      ? userMsg.rawAttachments
      : [];
    const effectiveMode =
      rawAttachments.length > 0 ? "advanced" : selectedMode;

    const historyBeforeUser = messages.slice(0, userIndex).map((item) => ({
      role: item.role,
      content: item.content,
    }));

    const activeConvId = conversationId || createConversationId();
    const tempStreamId = `streaming_regen_${Date.now()}`;
    const originalAssistant = targetAssistant;
    let latestStreamedText = "";

    setError("");
    setMessages((prev) =>
      prev.map((m, idx) =>
        idx === assistantIndex
          ? {
              ...m,
              id: tempStreamId,
              content: "",
              sources: [],
              mode: effectiveMode,
              streaming: true,
            }
          : m,
      ),
    );
    setBusy(true);

    const controller = new AbortController();
    abortControllerRef.current = controller;

    try {
      const token = await user.getIdToken();
      const result = await streamMessage({
        message: promptText,
        conversationId: activeConvId,
        history: historyBeforeUser.slice(-12),
        mode: effectiveMode,
        attachments: rawAttachments,
        memoryNote,
        token,
        signal: controller.signal,
        onDelta: (accumulated) => {
          latestStreamedText = accumulated;
          setMessages((prev) =>
            prev.map((m) =>
              m.id === tempStreamId ? { ...m, content: accumulated } : m,
            ),
          );
        },
      });

      const returnedSources = Array.isArray(result.sources)
        ? result.sources
        : [];
      const finalReply = (result.reply || latestStreamedText || "").trim();
      const persistedReply =
        returnedSources.length > 0
          ? `${finalReply}\n\nSources :\n${returnedSources.map((s) => `- ${s.title} : ${s.uri}`).join("\n")}`
          : finalReply;

      let nextMessageId = originalAssistant.id || tempStreamId;
      if (conversationId) {
        nextMessageId = await replaceAssistantMessageInFirestore({
          uid: user.uid,
          conversationId,
          oldMessageId:
            typeof originalAssistant.id === "string" &&
            !originalAssistant.id.startsWith("streaming_") &&
            !originalAssistant.id.startsWith("temp_")
              ? originalAssistant.id
              : undefined,
          assistantContent: persistedReply,
          mode: result.mode,
          modelUsed: result.model_used,
          messageCount: messages.length,
        });
      }

      setMessages((prev) =>
        prev.map((m) =>
          m.id === tempStreamId
            ? {
                ...m,
                id: nextMessageId,
                content: finalReply,
                mode: result.mode,
                sources: returnedSources,
                streaming: false,
              }
            : m,
        ),
      );

      if (autoSpeak && finalReply) {
        speakText(nextMessageId, finalReply);
      }
    } catch (err) {
      if (err instanceof Error && err.name === "AbortError") {
        setMessages((prev) =>
          prev.map((m) =>
            m.id === tempStreamId
              ? {
                  ...originalAssistant,
                  content: latestStreamedText.trim() || originalAssistant.content,
                  streaming: false,
                }
              : m,
          ),
        );
        return;
      }

      setMessages((prev) =>
        prev.map((m) => (m.id === tempStreamId ? originalAssistant : m)),
      );
      setError(err instanceof Error ? err.message : String(err));
    } finally {
      abortControllerRef.current = null;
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
            Créé par Bénédiction Charigufi · Tes échanges sont isolés par utilisateur.
          </small>
        </div>
      </main>
    );
  }

  const userDisplayName =
    user.displayName?.trim() ||
    (user.email ? user.email.split("@")[0] : "Utilisateur");
  const userInitial = userDisplayName[0]?.toUpperCase() || "U";
  const userPhotoUrl = !photoBroken && user.photoURL ? user.photoURL : "";
  const renderUserAvatar = () =>
    userPhotoUrl ? (
      <img
        className="avatar-img"
        src={userPhotoUrl}
        alt={userDisplayName}
        referrerPolicy="no-referrer"
        onError={() => setPhotoBroken(true)}
      />
    ) : (
      userInitial
    );

  return (
    <div className="app-shell">
      <OfflineIndicator />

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

        <button className="new-chat" onClick={newConversation} disabled={busy}>
          <Plus size={17} /> Nouvelle conversation
        </button>

        <div className="nav-label">MODE D'EXÉCUTION</div>
        <div className="mode-selector" role="group" aria-label="Choix du mode">
          <button
            type="button"
            className={`mode-btn ${selectedMode === "fast" ? "active" : ""}`}
            onClick={() => chooseMode("fast")}
          >
            <Zap size={15} />
            <div>
              <strong>Mode Rapide</strong>
              <span>Réponses directes</span>
            </div>
          </button>
          <button
            type="button"
            className={`mode-btn ${selectedMode === "advanced" ? "active" : ""}`}
            onClick={() => chooseMode("advanced")}
          >
            <Globe size={15} />
            <div>
              <strong>Mode Avancé</strong>
              <span>PDF, Word, ZIP &amp; Web / Réseaux</span>
            </div>
          </button>
        </div>

        <div className="nav-label">ESPACE DE TRAVAIL</div>
        <button
          type="button"
          className={`nav-item nav-btn ${activeView === "chat" ? "active" : ""}`}
          onClick={() => {
            setActiveView("chat");
            setSidebarOpen(false);
          }}
        >
          <Command size={17} /> Assistant{" "}
          {activeView === "chat" && <span className="nav-dot" />}
        </button>
        <button
          type="button"
          className={`nav-item nav-btn ${activeView === "memory" ? "active" : ""}`}
          onClick={() => {
            setActiveView("memory");
            setSidebarOpen(false);
          }}
        >
          <Sparkles size={17} /> Mémoire{" "}
          {memoryNote.trim() ? (
            <span className="memory-badge">ACTIF</span>
          ) : (
            <span className="soon">PERSO</span>
          )}
        </button>
        <div className="nav-item disabled">
          <Activity size={17} /> Missions <span className="soon">BIENTÔT</span>
        </div>
        <div className="nav-item disabled">
          <Settings2 size={17} /> Agents <span className="soon">BIENTÔT</span>
        </div>

        <div className="nav-label">HISTORIQUE</div>
        <div className="conv-search">
          <Search size={13} />
          <input
            type="text"
            value={convSearch}
            onChange={(e) => setConvSearch(e.target.value)}
            placeholder="Rechercher…"
            aria-label="Rechercher une conversation"
          />
          {convSearch && (
            <button
              type="button"
              onClick={() => setConvSearch("")}
              aria-label="Effacer la recherche"
            >
              <X size={12} />
            </button>
          )}
        </div>
        <div className="conv-list">
          {filteredConversations.length === 0 ? (
            <div className="conv-empty">
              {convSearch
                ? "Aucun résultat trouvé"
                : "Aucune conversation enregistrée"}
            </div>
          ) : (
            filteredConversations.map((conv) => (
              <div
                key={conv.id}
                role="button"
                tabIndex={0}
                className={`conv-item ${conversationId === conv.id && activeView === "chat" ? "active" : ""}`}
                onClick={() => {
                  if (editingConvId !== conv.id) {
                    void selectConversation(conv.id);
                  }
                }}
                onKeyDown={(e) => {
                  if (
                    editingConvId !== conv.id &&
                    (e.key === "Enter" || e.key === " ")
                  ) {
                    e.preventDefault();
                    void selectConversation(conv.id);
                  }
                }}
              >
                <MessageSquare size={14} />
                {editingConvId === conv.id ? (
                  <input
                    className="conv-rename-input"
                    value={editingConvTitle}
                    autoFocus
                    maxLength={120}
                    onClick={(e) => e.stopPropagation()}
                    onChange={(e) => setEditingConvTitle(e.target.value)}
                    onBlur={() => void commitRenameConversation(conv.id)}
                    onKeyDown={(e) => {
                      e.stopPropagation();
                      if (e.key === "Enter") {
                        void commitRenameConversation(conv.id);
                      } else if (e.key === "Escape") {
                        setEditingConvId(null);
                      }
                    }}
                  />
                ) : (
                  <span className="conv-title">{conv.title}</span>
                )}
                <div className="conv-actions">
                  <button
                    type="button"
                    className="conv-action-btn"
                    aria-label="Renommer la conversation"
                    onClick={(e) => startRenamingConversation(e, conv)}
                  >
                    <Pencil size={12} />
                  </button>
                  <button
                    type="button"
                    className="conv-delete"
                    aria-label="Supprimer la conversation"
                    onClick={(e) => void removeConversation(e, conv.id)}
                  >
                    <Trash2 size={13} />
                  </button>
                </div>
              </div>
            ))
          )}
        </div>

        <div className="sidebar-bottom">
          <PWAInstallButton />
          <div className="secure-note">
            <div className="sidebar-avatar">
              {renderUserAvatar()}
            </div>
            <span>
              {userDisplayName}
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
            JARVIS <span>/</span>{" "}
            {activeView === "memory" ? "Mémoire" : "Assistant"}
          </div>

          <div className="topbar-actions">
            {activeView === "chat" && messages.length > 0 && (
              <>
                <button
                  type="button"
                  className="topbar-tool-btn"
                  onClick={() =>
                    exportConversationAsMarkdown({
                      title: activeConversationTitle,
                      userName: userDisplayName,
                      messages,
                    })
                  }
                  title="Exporter en Markdown (.md)"
                  aria-label="Exporter en Markdown"
                >
                  <FileDown size={13} />
                  <span>.MD</span>
                </button>
                <button
                  type="button"
                  className="topbar-tool-btn"
                  onClick={() =>
                    exportConversationAsPdf({
                      title: activeConversationTitle,
                      userName: userDisplayName,
                      messages,
                    })
                  }
                  title="Exporter / Imprimer en PDF"
                  aria-label="Exporter en PDF"
                >
                  <Printer size={13} />
                  <span>PDF</span>
                </button>
              </>
            )}

            <button
              type="button"
              className={`topbar-tool-btn ${autoSpeak ? "active" : ""}`}
              onClick={() => {
                if (autoSpeak) stopSpeaking();
                setAutoSpeak((v) => !v);
              }}
              title={
                autoSpeak
                  ? "Lecture vocale automatique activée"
                  : "Activer la lecture vocale automatique"
              }
              aria-label="Lecture vocale automatique"
            >
              {autoSpeak ? <Volume2 size={13} /> : <VolumeX size={13} />}
            </button>

            <button
              type="button"
              className={`topbar-mode ${selectedMode}`}
              onClick={() =>
                chooseMode(selectedMode === "advanced" ? "fast" : "advanced")
              }
              title="Changer de mode"
            >
              {selectedMode === "advanced" ? (
                <>
                  <Globe size={12} /> MODE AVANCÉ
                </>
              ) : (
                <>
                  <Zap size={12} /> MODE RAPIDE
                </>
              )}
            </button>
          </div>
        </header>

        {activeView === "memory" ? (
          <section className="chat-area">
            <MemoryPanel
              memoryNote={memoryNote}
              onSave={handleSaveMemory}
              onBackToChat={() => setActiveView("chat")}
            />
          </section>
        ) : (
          <>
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
                  <div className="eyebrow">PERSONAL AI SYSTEM · V0.2</div>
                  <h1>
                    Bonjour. Je suis <span>JARVIS</span>.
                  </h1>
                  <p className="welcome-copy">
                    Ton assistant personnel est prêt. Choisis le Mode Rapide ou le Mode
                    Avancé pour analyser des fichiers (PDF, Word, ZIP) et rechercher sur
                    le web et les réseaux sociaux.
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
                  {messages.map((m, i) => {
                    const msgKey = m.id || `msg_${i}`;
                    const isAssistant = m.role === "assistant";
                    const isLastAssistant =
                      isAssistant && i === messages.length - 1;

                    return (
                      <article className={`message ${m.role}`} key={msgKey}>
                        <div className="avatar">
                          {isAssistant ? <Bot size={17} /> : renderUserAvatar()}
                        </div>
                        <div className="message-body">
                          <div className="message-name">
                            {isAssistant ? "JARVIS" : userDisplayName}
                          </div>
                          <div className="message-bubble">
                            {m.streaming && !m.content ? (
                              <div className="typing">
                                <i /><i /><i /> Analyse en cours…
                              </div>
                            ) : (
                              <MessageContent
                                content={m.content}
                                attachmentItems={m.attachmentItems}
                              />
                            )}
                            {Array.isArray(m.sources) && m.sources.length > 0 && (
                              <div className="source-links">
                                {m.sources.map((src, idx) => (
                                  <a
                                    key={`${src.uri}_${idx}`}
                                    href={src.uri}
                                    target="_blank"
                                    rel="noopener noreferrer"
                                  >
                                    <ExternalLink size={11} />
                                    <span>{src.title}</span>
                                  </a>
                                ))}
                              </div>
                            )}
                            {isAssistant && !m.streaming && (
                              <div className="message-footer">
                                {m.mode && (
                                  <div className="model-tag">
                                    MODE {m.mode === "advanced" ? "AVANCÉ" : "RAPIDE"}
                                  </div>
                                )}
                                <div className="msg-actions">
                                  <button
                                    type="button"
                                    className="msg-action-btn"
                                    onClick={() => void handleCopyMessage(msgKey, m.content)}
                                    title="Copier le message"
                                  >
                                    {copiedId === msgKey ? (
                                      <>
                                        <Check size={12} /> Copié
                                      </>
                                    ) : (
                                      <>
                                        <Copy size={12} /> Copier
                                      </>
                                    )}
                                  </button>
                                  <button
                                    type="button"
                                    className={`msg-action-btn ${speakingId === msgKey ? "active" : ""}`}
                                    onClick={() => speakText(msgKey, m.content)}
                                    title={
                                      speakingId === msgKey
                                        ? "Arrêter la lecture"
                                        : "Écouter ce message"
                                    }
                                  >
                                    {speakingId === msgKey ? (
                                      <>
                                        <VolumeX size={12} /> Stop
                                      </>
                                    ) : (
                                      <>
                                        <Volume2 size={12} /> Écouter
                                      </>
                                    )}
                                  </button>
                                  {isLastAssistant && !busy && (
                                    <button
                                      type="button"
                                      className="msg-action-btn"
                                      onClick={() => void regenerateResponse(i)}
                                      title="Régénérer la réponse"
                                    >
                                      <RotateCcw size={12} /> Régénérer
                                    </button>
                                  )}
                                </div>
                              </div>
                            )}
                          </div>
                        </div>
                      </article>
                    );
                  })}
                  <div ref={endRef} />
                </div>
              )}
            </section>

            <footer className="composer-wrap">
              {error && <div className="error-banner">{error}</div>}
              <div className="composer-disclaimer">
                Créé par <strong>Bénédiction Charigufi</strong> · JARVIS est une IA et peut se tromper.
              </div>
              {attachments.length > 0 && (
                <div className="attachment-bar">
                  {attachments.map((file) => (
                    <div className="attachment-chip" key={file.id}>
                      {file.previewUrl ? (
                        <img
                          src={file.previewUrl}
                          alt={file.name}
                          className="attachment-thumb"
                        />
                      ) : (
                        <FileText size={13} />
                      )}
                      <span className="attachment-name">{file.name}</span>
                      <span className="attachment-size">{formatBytes(file.size)}</span>
                      <button
                        type="button"
                        aria-label={`Retirer ${file.name}`}
                        onClick={() => removeAttachment(file.id)}
                      >
                        <X size={12} />
                      </button>
                    </div>
                  ))}
                </div>
              )}
              <form
                className="composer"
                onSubmit={(e) => {
                  e.preventDefault();
                  void submit();
                }}
              >
                <input
                  ref={fileInputRef}
                  type="file"
                  multiple
                  hidden
                  accept=".pdf,.doc,.docx,.zip,.txt,.md,.csv,.json,.xml,.html,.log,.png,.jpg,.jpeg,.webp,application/pdf,application/zip,application/msword,application/vnd.openxmlformats-officedocument.wordprocessingml.document,text/*,image/*"
                  onChange={handleFileSelect}
                />
                <button
                  className="attach-btn"
                  type="button"
                  disabled={busy}
                  onClick={() => fileInputRef.current?.click()}
                  aria-label="Joindre des fichiers (PDF, Word, ZIP, TXT...)"
                  title="Joindre des fichiers (PDF, Word, ZIP, TXT, images...)"
                >
                  <Paperclip size={18} />
                </button>
                <button
                  className={`mic-btn ${isListening ? "listening" : ""}`}
                  type="button"
                  disabled={busy}
                  onClick={toggleListening}
                  aria-label={isListening ? "Arrêter la dictée" : "Dicter un message"}
                  title={isListening ? "Arrêter la dictée vocale" : "Dicter au microphone"}
                >
                  {isListening ? <MicOff size={17} /> : <Mic size={17} />}
                </button>
                <textarea
                  value={input}
                  onChange={(e) => setInput(e.target.value)}
                  onKeyDown={(e) => {
                    if (e.key === "Enter" && !e.shiftKey) {
                      e.preventDefault();
                      void submit();
                    }
                  }}
                  placeholder={
                    isListening
                      ? "Parle maintenant…"
                      : selectedMode === "advanced"
                        ? "Pose une question (web, réseaux sociaux) ou joins PDF, Word, ZIP…"
                        : "Écris ou dicte un message à JARVIS…"
                  }
                  rows={1}
                />
                {busy ? (
                  <button
                    className="stop-btn"
                    type="button"
                    onClick={stopGeneration}
                    aria-label="Arrêter la génération"
                    title="Arrêter la réponse"
                  >
                    <Square size={15} />
                  </button>
                ) : (
                  <button
                    className="send-btn"
                    type="submit"
                    disabled={!input.trim() && attachments.length === 0}
                    aria-label="Envoyer"
                  >
                    <Send size={18} />
                  </button>
                )}
              </form>
              <div className="composer-hint">
                <span>
                  <ShieldCheck size={13} /> Tes échanges sont synchronisés dans Firestore.
                </span>
                <span>Entrée pour envoyer · Maj + Entrée pour un saut de ligne</span>
              </div>
            </footer>
          </>
        )}
      </main>
    </div>
  );
}
