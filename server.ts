import "dotenv/config";
import crypto from "node:crypto";
import path from "node:path";
import { fileURLToPath } from "node:url";
import express from "express";
import type { NextFunction, Request, Response } from "express";
import { GoogleGenAI, ThinkingLevel } from "@google/genai";
import type { GenerateContentResponse, Part } from "@google/genai";
import JSZip from "jszip";
import mammoth from "mammoth";

const __dirname = path.dirname(fileURLToPath(import.meta.url));
const PORT = Number(process.env.PORT) || 3000;
const API_PREFIX = process.env.API_PREFIX || "/api";
const APP_NAME = process.env.APP_NAME || "JARVIS";

const MAX_ATTACHMENTS = 5;
const MAX_SINGLE_FILE_BYTES = 10 * 1024 * 1024;
const MAX_TOTAL_ATTACHMENTS_BYTES = 20 * 1024 * 1024;
const MAX_ZIP_ENTRIES = 12;
const MAX_ZIP_UNCOMPRESSED_BYTES = 15 * 1024 * 1024;
const MAX_ZIP_PDFS = 4;

const TEXT_EXTENSIONS = new Set([
  ".txt",
  ".md",
  ".markdown",
  ".csv",
  ".tsv",
  ".json",
  ".xml",
  ".html",
  ".htm",
  ".css",
  ".scss",
  ".js",
  ".jsx",
  ".mjs",
  ".cjs",
  ".ts",
  ".tsx",
  ".py",
  ".java",
  ".c",
  ".cpp",
  ".h",
  ".go",
  ".rs",
  ".rb",
  ".php",
  ".sql",
  ".yaml",
  ".yml",
  ".toml",
  ".ini",
  ".log",
  ".sh",
  ".bash",
  ".env",
]);

const IMAGE_MIME_BY_EXT: Record<string, string> = {
  ".png": "image/png",
  ".jpg": "image/jpeg",
  ".jpeg": "image/jpeg",
  ".webp": "image/webp",
  ".gif": "image/gif",
};

const SYSTEM_PROMPT_FAST = `
Tu es JARVIS, un assistant personnel intelligent, méthodique et fiable, créé par Bénédiction Charigufi.
Tu réponds principalement en français, sauf si l'utilisateur demande une autre langue.
Tu es actuellement en MODE RAPIDE : fournis des réponses claires, concises et directes.
Tu distingues les faits certains des hypothèses. Tu n'affirmes jamais avoir effectué une action externe
ou accédé au web si ce n'est pas le cas. Si l'utilisateur demande une recherche web/réseaux sociaux
ou l'analyse de documents complexes (PDF, Word, ZIP), suggère-lui d'activer le Mode Avancé.
`.trim();

const SYSTEM_PROMPT_ADVANCED = `
Tu es JARVIS, un assistant personnel intelligent, méthodique et fiable, créé par Bénédiction Charigufi.
Tu réponds principalement en français, sauf si l'utilisateur demande une autre langue.
Tu es actuellement en MODE AVANCÉ :
- Tu disposes de la recherche Google en temps réel pour rechercher des informations sur internet et les contenus publics des réseaux sociaux (X/Twitter, LinkedIn, Instagram, TikTok, YouTube, Reddit, Facebook, etc.).
- Tu analyses en profondeur les pièces jointes fournies par l'utilisateur (documents PDF, fichiers Word, archives ZIP décompressées, fichiers texte, code et images).
- Tu distingues toujours les faits vérifiés des hypothèses et tu cites tes sources quand tu t'appuies sur une recherche web.
- Tu n'affirmes jamais avoir exécuté une action non effectuée ni accédé à des comptes privés protégés par mot de passe.
`.trim();

const ADVANCED_SIGNALS = [
  "analyse approfondie",
  "planifie",
  "architecture",
  "débogue",
  "compare en détail",
  "raisonne",
  "stratégie",
  "projet complexe",
  "recherche",
  "internet",
  "réseaux sociaux",
];

interface IncomingAttachment {
  name?: unknown;
  mimeType?: unknown;
  dataBase64?: unknown;
}

interface ProcessedResult {
  parts: Part[];
  summaryLines: string[];
}

function chooseModel(
  message: string,
  requestedMode: unknown,
  hasAttachments: boolean,
): { model: string; mode: "fast" | "advanced" } {
  let mode: "fast" | "advanced";

  if (hasAttachments || requestedMode === "advanced") {
    mode = "advanced";
  } else if (requestedMode === "fast") {
    mode = "fast";
  } else {
    const lower = message.toLowerCase();
    const isAdvanced =
      message.length > 1200 ||
      ADVANCED_SIGNALS.some((signal) => lower.includes(signal));
    mode = isAdvanced ? "advanced" : "fast";
  }

  const model =
    mode === "advanced"
      ? process.env.GEMINI_MODEL_ADVANCED || "gemini-4-hydrogen"
      : process.env.GEMINI_MODEL_FAST || "gemini-4-hydrogen";

  return { model, mode };
}

function requireBearerToken(req: Request, res: Response, next: NextFunction): void {
  const authHeader = req.headers.authorization || "";
  const spaceIdx = authHeader.indexOf(" ");
  const scheme = spaceIdx >= 0 ? authHeader.slice(0, spaceIdx) : "";
  const supplied = spaceIdx >= 0 ? authHeader.slice(spaceIdx + 1).trim() : "";

  if (scheme.toLowerCase() !== "bearer" || !supplied) {
    res.status(401).json({ detail: "Authentification requise." });
    return;
  }

  next();
}

function getGeminiClient(): GoogleGenAI {
  const apiKey = process.env.GEMINI_API_KEY;
  if (!apiKey) {
    throw new Error("MISSING_GEMINI_API_KEY");
  }
  return new GoogleGenAI({
    apiKey,
    httpOptions: {
      headers: {
        "User-Agent": "aistudio-build",
      },
    },
  });
}

function sanitizeFileName(raw: string): string {
  return path.basename(raw.trim()).replace(/[^\w.\- ()]/g, "_").slice(0, 120) || "fichier";
}

function extractReadableLegacyDocText(buffer: Buffer): string {
  const decoded = buffer.toString("latin1");
  const segments = decoded.match(/[A-Za-zÀ-ÿ0-9.,;:'"!?()\-\s]{6,}/g) || [];
  return segments.join(" ").replace(/\s+/g, " ").trim().slice(0, 30000);
}

async function processZipArchive(
  zipName: string,
  buffer: Buffer,
): Promise<ProcessedResult> {
  const zip = await JSZip.loadAsync(buffer);
  const parts: Part[] = [];
  const manifest: string[] = [];
  let extractedBytes = 0;
  let processedEntries = 0;
  let pdfCount = 0;

  const entries = Object.values(zip.files).filter((entry) => {
    if (entry.dir) return false;
    const normalized = entry.name.replace(/\\/g, "/");
    if (
      normalized.startsWith("__MACOSX/") ||
      normalized.includes("/__MACOSX/") ||
      normalized.endsWith(".DS_Store") ||
      normalized.includes("node_modules/") ||
      normalized.includes(".git/")
    ) {
      return false;
    }
    return true;
  });

  manifest.push(
    `Archive ZIP "${zipName}" (${entries.length} fichier${entries.length > 1 ? "s" : ""} détecté${entries.length > 1 ? "s" : ""}) :`,
  );

  for (const entry of entries) {
    const safeEntryPath = entry.name.replace(/\\/g, "/").replace(/\.\.\//g, "");
    if (processedEntries >= MAX_ZIP_ENTRIES) {
      manifest.push(`- ${safeEntryPath} (ignoré : limite de ${MAX_ZIP_ENTRIES} fichiers atteinte)`);
      continue;
    }

    const innerBuf = await entry.async("nodebuffer");
    if (extractedBytes + innerBuf.length > MAX_ZIP_UNCOMPRESSED_BYTES) {
      manifest.push(`- ${safeEntryPath} (ignoré : limite de taille décompressée atteinte)`);
      continue;
    }

    extractedBytes += innerBuf.length;
    processedEntries += 1;

    const ext = path.extname(safeEntryPath).toLowerCase();
    const sizeKb = Math.max(1, Math.round(innerBuf.length / 1024));

    if (ext === ".pdf") {
      if (pdfCount < MAX_ZIP_PDFS && innerBuf.length <= 8 * 1024 * 1024) {
        pdfCount += 1;
        parts.push({ text: `[PDF extrait du ZIP "${zipName}" : ${safeEntryPath}]` });
        parts.push({
          inlineData: {
            mimeType: "application/pdf",
            data: innerBuf.toString("base64"),
          },
        });
        manifest.push(`- ${safeEntryPath} (${sizeKb} Ko, PDF analysé)`);
      } else {
        manifest.push(`- ${safeEntryPath} (${sizeKb} Ko, PDF non transmis : quota atteint)`);
      }
      continue;
    }

    if (ext === ".docx") {
      try {
        const result = await mammoth.extractRawText({ buffer: innerBuf });
        const text = (result.value || "").trim().slice(0, 25000);
        parts.push({
          text: `[Document Word extrait du ZIP "${zipName}" : ${safeEntryPath}]\n${text || "(document vide)"}`,
        });
        manifest.push(`- ${safeEntryPath} (${sizeKb} Ko, Word extrait)`);
      } catch {
        manifest.push(`- ${safeEntryPath} (${sizeKb} Ko, échec lecture Word)`);
      }
      continue;
    }

    if (ext in IMAGE_MIME_BY_EXT && innerBuf.length <= 5 * 1024 * 1024) {
      parts.push({ text: `[Image extraite du ZIP "${zipName}" : ${safeEntryPath}]` });
      parts.push({
        inlineData: {
          mimeType: IMAGE_MIME_BY_EXT[ext],
          data: innerBuf.toString("base64"),
        },
      });
      manifest.push(`- ${safeEntryPath} (${sizeKb} Ko, image analysée)`);
      continue;
    }

    if (TEXT_EXTENSIONS.has(ext) || innerBuf.length <= 64 * 1024) {
      const text = innerBuf.toString("utf8").replace(/\0/g, "").trim().slice(0, 20000);
      if (text) {
        parts.push({
          text: `[Fichier extrait du ZIP "${zipName}" : ${safeEntryPath}]\n${text}`,
        });
        manifest.push(`- ${safeEntryPath} (${sizeKb} Ko, texte extrait)`);
        continue;
      }
    }

    manifest.push(`- ${safeEntryPath} (${sizeKb} Ko, format binaire non textuel)`);
  }

  return {
    parts: [{ text: manifest.join("\n") }, ...parts],
    summaryLines: [`${zipName} (ZIP, ${entries.length} fichier(s))`],
  };
}

async function processAttachments(rawAttachments: unknown): Promise<ProcessedResult> {
  if (!Array.isArray(rawAttachments) || rawAttachments.length === 0) {
    return { parts: [], summaryLines: [] };
  }

  if (rawAttachments.length > MAX_ATTACHMENTS) {
    throw new Error(`ATTACHMENT_LIMIT:Maximum ${MAX_ATTACHMENTS} fichiers joints par message.`);
  }

  const parts: Part[] = [];
  const summaryLines: string[] = [];
  let totalBytes = 0;

  for (const rawItem of rawAttachments as IncomingAttachment[]) {
    if (!rawItem || typeof rawItem.name !== "string" || typeof rawItem.dataBase64 !== "string") {
      throw new Error("ATTACHMENT_INVALID:Format de pièce jointe invalide.");
    }

    const name = sanitizeFileName(rawItem.name);
    const mimeType = typeof rawItem.mimeType === "string" ? rawItem.mimeType.toLowerCase() : "";
    const cleanBase64 = rawItem.dataBase64.replace(/^data:[^;]+;base64,/, "").trim();
    const buffer = Buffer.from(cleanBase64, "base64");

    if (buffer.length === 0) {
      throw new Error(`ATTACHMENT_INVALID:Le fichier "${name}" est vide.`);
    }
    if (buffer.length > MAX_SINGLE_FILE_BYTES) {
      throw new Error(`ATTACHMENT_LIMIT:Le fichier "${name}" dépasse la limite de 10 Mo.`);
    }

    totalBytes += buffer.length;
    if (totalBytes > MAX_TOTAL_ATTACHMENTS_BYTES) {
      throw new Error("ATTACHMENT_LIMIT:La taille totale des pièces jointes dépasse 20 Mo.");
    }

    const ext = path.extname(name).toLowerCase();

    if (
      ext === ".zip" ||
      mimeType === "application/zip" ||
      mimeType === "application/x-zip-compressed"
    ) {
      const zipResult = await processZipArchive(name, buffer);
      parts.push(...zipResult.parts);
      summaryLines.push(...zipResult.summaryLines);
      continue;
    }

    if (ext === ".pdf" || mimeType === "application/pdf") {
      parts.push({ text: `[Document PDF joint : ${name}]` });
      parts.push({
        inlineData: {
          mimeType: "application/pdf",
          data: buffer.toString("base64"),
        },
      });
      summaryLines.push(`${name} (PDF)`);
      continue;
    }

    if (
      ext === ".docx" ||
      mimeType === "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
    ) {
      const result = await mammoth.extractRawText({ buffer });
      const text = (result.value || "").trim().slice(0, 40000);
      parts.push({
        text: `[Document Word joint : ${name}]\n${text || "(document vide)"}`,
      });
      summaryLines.push(`${name} (Word)`);
      continue;
    }

    if (ext === ".doc" || mimeType === "application/msword") {
      const fallbackText = extractReadableLegacyDocText(buffer);
      parts.push({
        text: `[Document Word .doc joint : ${name}]\n${
          fallbackText || "(Format .doc binaire ancien sans texte extractible — convertissez en .docx ou .pdf pour une lecture complète.)"
        }`,
      });
      summaryLines.push(`${name} (Word .doc)`);
      continue;
    }

    if (mimeType.startsWith("image/") || ext in IMAGE_MIME_BY_EXT) {
      const resolvedMime =
        IMAGE_MIME_BY_EXT[ext] ||
        (mimeType.startsWith("image/") ? mimeType : "image/png");
      parts.push({ text: `[Image jointe : ${name}]` });
      parts.push({
        inlineData: {
          mimeType: resolvedMime,
          data: buffer.toString("base64"),
        },
      });
      summaryLines.push(`${name} (Image)`);
      continue;
    }

    if (mimeType.startsWith("text/") || TEXT_EXTENSIONS.has(ext) || buffer.length <= 2 * 1024 * 1024) {
      const text = buffer.toString("utf8").replace(/\0/g, "").trim().slice(0, 40000);
      parts.push({
        text: `[Fichier joint : ${name}]\n${text || "(fichier vide)"}`,
      });
      summaryLines.push(name);
      continue;
    }

    throw new Error(`ATTACHMENT_INVALID:Type de fichier non supporté pour "${name}".`);
  }

  return { parts, summaryLines };
}

async function startServer() {
  const app = express();
  app.use(express.json({ limit: "25mb" }));

  const corsOrigins = (process.env.CORS_ORIGINS || "")
    .split(",")
    .map((item) => item.trim())
    .filter(Boolean);

  if (corsOrigins.length > 0) {
    app.use((req, res, next) => {
      const origin = req.headers.origin;
      const allowAll = corsOrigins.includes("*");
      if (origin && (allowAll || corsOrigins.includes(origin))) {
        res.setHeader("Access-Control-Allow-Origin", allowAll ? "*" : origin);
        res.setHeader("Access-Control-Allow-Methods", "GET, POST, OPTIONS");
        res.setHeader("Access-Control-Allow-Headers", "Authorization, Content-Type");
      }
      if (req.method === "OPTIONS") {
        res.status(204).end();
        return;
      }
      next();
    });
  }

  app.get("/health", (_req, res) => {
    res.json({ status: "ok", name: APP_NAME, version: "0.2.0" });
  });

  app.get(`${API_PREFIX}/health`, (_req, res) => {
    res.json({ status: "ok", name: APP_NAME, version: "0.2.0" });
  });

  interface PreparedChatPayload {
    conversationId: string;
    mode: "fast" | "advanced";
    model: string;
    hasAttachments: boolean;
    contents: Array<{ role: "user" | "model"; parts: Part[] }>;
    processedFiles: string[];
    memoryNote: string;
  }

  async function prepareChatPayload(req: Request): Promise<PreparedChatPayload> {
    const rawMessage = req.body?.message;
    const rawConversationId = req.body?.conversation_id;
    const rawHistory = req.body?.history;
    const rawMode = req.body?.mode;
    const rawAttachments = req.body?.attachments;
    const rawMemoryNote = req.body?.memory_note;

    const message = typeof rawMessage === "string" ? rawMessage.trim() : "";
    const hasAttachments = Array.isArray(rawAttachments) && rawAttachments.length > 0;
    const memoryNote =
      typeof rawMemoryNote === "string" ? rawMemoryNote.trim().slice(0, 2000) : "";

    if (!message && !hasAttachments) {
      throw new Error("VALIDATION:422:Le message ou une pièce jointe est requis.");
    }

    if (message.length > 12000) {
      throw new Error("VALIDATION:422:Le message doit contenir au maximum 12 000 caractères.");
    }

    const conversationId =
      typeof rawConversationId === "string" && rawConversationId.trim()
        ? rawConversationId.trim()
        : crypto.randomUUID();

    const sanitizedHistory = Array.isArray(rawHistory)
      ? rawHistory
          .filter(
            (item): item is { role: "user" | "assistant"; content: string } =>
              Boolean(item) &&
              (item.role === "user" || item.role === "assistant") &&
              typeof item.content === "string" &&
              item.content.trim().length > 0,
          )
          .slice(-12)
          .map((item) => ({
            role: item.role === "assistant" ? ("model" as const) : ("user" as const),
            parts: [{ text: item.content.slice(0, 12000) }],
          }))
      : [];

    const processedAttachments = await processAttachments(rawAttachments);
    const { model, mode } = chooseModel(message, rawMode, hasAttachments);

    const userParts: Part[] = [...processedAttachments.parts];
    if (message) {
      userParts.push({ text: message });
    } else if (hasAttachments) {
      userParts.push({
        text: "Analyse les fichiers joints et résume leur contenu de manière claire.",
      });
    }

    const contents = [
      ...sanitizedHistory,
      {
        role: "user" as const,
        parts: userParts,
      },
    ];

    return {
      conversationId,
      mode,
      model,
      hasAttachments,
      contents,
      processedFiles: processedAttachments.summaryLines,
      memoryNote,
    };
  }

  function buildSystemInstruction(
    mode: "fast" | "advanced",
    enableSearch: boolean,
    memoryNote: string,
  ): string {
    const base =
      mode === "advanced"
        ? enableSearch
          ? SYSTEM_PROMPT_ADVANCED
          : `${SYSTEM_PROMPT_ADVANCED}\n\nNote système : La recherche Google en direct est temporairement indisponible pour cette requête (quota API gratuit atteint). Analyse complètement les pièces jointes et le contexte fourni sans inventer d'informations web récentes.`
        : SYSTEM_PROMPT_FAST;

    return memoryNote
      ? `${base}\n\nMémoire personnelle de l'utilisateur (préférences et consignes permanentes à respecter) :\n${memoryNote}`
      : base;
  }

  function extractSourcesFromChunks(
    chunks: Array<{ web?: { uri?: string; title?: string } }> | undefined,
    existingSources: Array<{ title: string; uri: string }>,
    seenUris: Set<string>,
  ) {
    if (!Array.isArray(chunks)) return;
    for (const chunk of chunks) {
      const uri = chunk.web?.uri;
      if (typeof uri === "string" && /^https?:\/\//i.test(uri) && !seenUris.has(uri)) {
        seenUris.add(uri);
        existingSources.push({
          title:
            typeof chunk.web?.title === "string" && chunk.web.title.trim()
              ? chunk.web.title.trim()
              : uri,
          uri,
        });
        if (existingSources.length >= 8) break;
      }
    }
  }

  function sendChatError(res: Response, err: unknown, usedModel: string) {
    if (err instanceof Error && err.message.startsWith("VALIDATION:")) {
      const [, codeStr, ...rest] = err.message.split(":");
      const statusCode = Number(codeStr) || 422;
      res.status(statusCode).json({ detail: rest.join(":") });
      return;
    }

    if (err instanceof Error && err.message === "MISSING_GEMINI_API_KEY") {
      res.status(503).json({
        detail: "GEMINI_API_KEY n'est pas configurée dans l'environnement serveur.",
      });
      return;
    }

    if (
      err instanceof Error &&
      (err.message.startsWith("ATTACHMENT_LIMIT:") ||
        err.message.startsWith("ATTACHMENT_INVALID:"))
    ) {
      const detail = err.message.split(":").slice(1).join(":");
      res.status(400).json({ detail });
      return;
    }

    const status =
      typeof (err as { status?: number })?.status === "number"
        ? (err as { status: number }).status
        : 502;

    if (status === 400 || status === 403) {
      res.status(status).json({
        detail:
          "Clé API Gemini invalide ou refusée. Vérifie la clé dans Settings > Secrets.",
      });
      return;
    }

    if (status === 429) {
      console.error(`[JARVIS] Gemini 429 (model=${usedModel}):`, (err as Error)?.message || err);
      res.status(429).json({
        detail:
          "Quota Gemini dépassé. Réessaie dans un instant ou vérifie ton forfait dans Settings > Secrets.",
      });
      return;
    }

    console.error("[JARVIS] Erreur Gemini:", err);
    res.status(502).json({
      detail: "Le service IA est momentanément indisponible.",
    });
  }

  app.post(`${API_PREFIX}/chat`, requireBearerToken, async (req, res) => {
    let usedModel = "";
    try {
      const prepared = await prepareChatPayload(req);
      const ai = getGeminiClient();
      const { model, mode, hasAttachments, contents, conversationId, processedFiles, memoryNote } =
        prepared;
      usedModel = model;

      const executeGenerate = async (targetModel: string, enableSearch: boolean) => {
        const supportsThinking =
          !enableSearch &&
          (targetModel.startsWith("gemini-4") || targetModel === "gemini-3.5-flash-lite");

        return ai.models.generateContent({
          model: targetModel,
          contents,
          config: {
            systemInstruction: buildSystemInstruction(mode, enableSearch, memoryNote),
            ...(enableSearch ? { tools: [{ googleSearch: {} }] } : {}),
            ...(supportsThinking
              ? {
                  thinkingConfig: {
                    thinkingLevel:
                      mode === "advanced" ? ThinkingLevel.HIGH : ThinkingLevel.LOW,
                  },
                }
              : {}),
          },
        });
      };

      const extractReplyText = (resObj: GenerateContentResponse | null): string => {
        if (resObj?.text && resObj.text.trim()) {
          return resObj.text.trim();
        }
        const parts = resObj?.candidates?.[0]?.content?.parts || [];
        return parts
          .map((p: Part) => (typeof p.text === "string" ? p.text : ""))
          .filter(Boolean)
          .join("\n")
          .trim();
      };

      const candidateModels = Array.from(
        new Set(
          mode === "advanced"
            ? [model, "gemini-4-hydrogen"].filter(Boolean)
            : [model, "gemini-3.5-flash-lite", "gemini-4-hydrogen"].filter(Boolean),
        ),
      );

      let response: GenerateContentResponse | null = null;
      let reply = "";
      let lastErr: unknown = null;
      const shouldUseSearch = mode === "advanced" && !hasAttachments;

      for (const candidate of candidateModels) {
        usedModel = candidate;
        try {
          const attempt = await executeGenerate(candidate, shouldUseSearch);
          const attemptText = extractReplyText(attempt);
          if (attemptText) {
            response = attempt;
            reply = attemptText;
            break;
          }
        } catch (err) {
          lastErr = err;
          const errStatus = (err as { status?: number })?.status;
          if (errStatus === 401 || errStatus === 403) {
            throw err;
          }
        }
      }

      if (!response && shouldUseSearch) {
        const fallbackCandidates = Array.from(
          new Set(["gemini-4-hydrogen", process.env.GEMINI_MODEL_FAST || "gemini-3.5-flash-lite"]),
        );
        for (const candidate of fallbackCandidates) {
          usedModel = candidate;
          try {
            const attempt = await executeGenerate(candidate, false);
            const attemptText = extractReplyText(attempt);
            if (attemptText) {
              response = attempt;
              reply = attemptText;
              break;
            }
          } catch (err) {
            lastErr = err;
            const errStatus = (err as { status?: number })?.status;
            if (errStatus === 401 || errStatus === 403) {
              throw err;
            }
          }
        }
      }

      if (!response || !reply) {
        if (lastErr) throw lastErr;
        reply = "Je n'ai pas pu produire de réponse.";
      }

      const seenUris = new Set<string>();
      const sources: Array<{ title: string; uri: string }> = [];
      extractSourcesFromChunks(
        response?.candidates?.[0]?.groundingMetadata?.groundingChunks,
        sources,
        seenUris,
      );

      res.json({
        conversation_id: conversationId,
        reply,
        model_used: usedModel,
        mode,
        sources,
        processed_files: processedFiles,
      });
    } catch (err) {
      sendChatError(res, err, usedModel);
    }
  });

  app.post(`${API_PREFIX}/chat/stream`, requireBearerToken, async (req, res) => {
    let usedModel = "";
    let streamStarted = false;
    let clientClosed = false;
    res.on("close", () => {
      if (!res.writableEnded) {
        clientClosed = true;
      }
    });

    const writeEvent = (payload: unknown) => {
      if (clientClosed || res.writableEnded) return;
      res.write(`${JSON.stringify(payload)}\n`);
    };

    try {
      const prepared = await prepareChatPayload(req);
      const ai = getGeminiClient();
      const { model, mode, hasAttachments, contents, conversationId, processedFiles, memoryNote } =
        prepared;
      usedModel = model;

      const candidateModels = Array.from(
        new Set(
          mode === "advanced"
            ? [model, "gemini-4-hydrogen"].filter(Boolean)
            : [model, "gemini-3.5-flash-lite", "gemini-4-hydrogen"].filter(Boolean),
        ),
      );
      const shouldUseSearch = mode === "advanced" && !hasAttachments;

      const attempts: Array<{ targetModel: string; enableSearch: boolean }> = [
        ...candidateModels.map((targetModel) => ({ targetModel, enableSearch: shouldUseSearch })),
      ];
      if (shouldUseSearch) {
        for (const fallbackModel of Array.from(
          new Set(["gemini-4-hydrogen", process.env.GEMINI_MODEL_FAST || "gemini-3.5-flash-lite"]),
        )) {
          attempts.push({ targetModel: fallbackModel, enableSearch: false });
        }
      }

      let finalReply = "";
      const seenUris = new Set<string>();
      const sources: Array<{ title: string; uri: string }> = [];
      let lastErr: unknown = null;

      for (const attempt of attempts) {
        if (clientClosed) break;
        usedModel = attempt.targetModel;
        const supportsThinking =
          !attempt.enableSearch &&
          (attempt.targetModel.startsWith("gemini-4") ||
            attempt.targetModel === "gemini-3.5-flash-lite");

        try {
          const stream = await ai.models.generateContentStream({
            model: attempt.targetModel,
            contents,
            config: {
              systemInstruction: buildSystemInstruction(mode, attempt.enableSearch, memoryNote),
              ...(attempt.enableSearch ? { tools: [{ googleSearch: {} }] } : {}),
              ...(supportsThinking
                ? {
                    thinkingConfig: {
                      thinkingLevel:
                        mode === "advanced" ? ThinkingLevel.HIGH : ThinkingLevel.LOW,
                    },
                  }
                : {}),
            },
          });

          let attemptText = "";
          for await (const chunk of stream) {
            if (clientClosed) break;
            const delta = typeof chunk.text === "string" ? chunk.text : "";
            extractSourcesFromChunks(
              chunk.candidates?.[0]?.groundingMetadata?.groundingChunks,
              sources,
              seenUris,
            );
            if (delta) {
              if (!streamStarted) {
                streamStarted = true;
                res.status(200);
                res.setHeader("Content-Type", "application/x-ndjson; charset=utf-8");
                res.setHeader("Cache-Control", "no-cache, no-transform");
                res.flushHeaders?.();
                writeEvent({
                  type: "meta",
                  conversation_id: conversationId,
                  mode,
                  model_used: usedModel,
                });
              }
              attemptText += delta;
              writeEvent({ type: "delta", text: delta });
            }
          }

          if (attemptText.trim() || clientClosed) {
            finalReply = attemptText.trim();
            break;
          }
        } catch (err) {
          lastErr = err;
          if (streamStarted) {
            break;
          }
          const errStatus = (err as { status?: number })?.status;
          if (errStatus === 401 || errStatus === 403) {
            throw err;
          }
        }
      }

      if (clientClosed) {
        if (!res.writableEnded) res.end();
        return;
      }

      if (!streamStarted) {
        if (lastErr) throw lastErr;
        res.status(200);
        res.setHeader("Content-Type", "application/x-ndjson; charset=utf-8");
        res.setHeader("Cache-Control", "no-cache, no-transform");
        res.flushHeaders?.();
        finalReply = "Je n'ai pas pu produire de réponse.";
        writeEvent({
          type: "meta",
          conversation_id: conversationId,
          mode,
          model_used: usedModel,
        });
        writeEvent({ type: "delta", text: finalReply });
      }

      writeEvent({
        type: "done",
        conversation_id: conversationId,
        reply: finalReply || "Je n'ai pas pu produire de réponse.",
        model_used: usedModel,
        mode,
        sources,
        processed_files: processedFiles,
      });
      res.end();
    } catch (err) {
      if (!streamStarted) {
        sendChatError(res, err, usedModel);
        return;
      }
      writeEvent({
        type: "error",
        detail: "La génération en direct a été interrompue.",
      });
      if (!res.writableEnded) res.end();
    }
  });

  if (process.env.NODE_ENV !== "production") {
    const { createServer: createViteServer } = await import("vite");
    const vite = await createViteServer({
      server: { middlewareMode: true },
      appType: "spa",
    });
    app.use(vite.middlewares);
  } else {
    const distDir = path.resolve(__dirname, "dist");
    app.use(express.static(distDir));
    app.use((req, res, next) => {
      if (req.method !== "GET" || req.path.startsWith(API_PREFIX)) {
        next();
        return;
      }
      res.sendFile(path.join(distDir, "index.html"));
    });
  }

  app.listen(PORT, "0.0.0.0", () => {
    console.log(`[JARVIS] Serveur démarré sur http://0.0.0.0:${PORT}`);
  });
}

startServer().catch((err) => {
  console.error("[JARVIS] Échec du démarrage :", err);
  process.exit(1);
});
