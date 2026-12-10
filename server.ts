import "dotenv/config";
import crypto from "node:crypto";
import path from "node:path";
import { fileURLToPath } from "node:url";
import express from "express";
import type { NextFunction, Request, Response } from "express";
import { GoogleGenAI, ThinkingLevel } from "@google/genai";

const __dirname = path.dirname(fileURLToPath(import.meta.url));
const PORT = 3000;
const API_PREFIX = process.env.API_PREFIX || "/api";
const APP_NAME = process.env.APP_NAME || "JARVIS";

const SYSTEM_PROMPT = `
Tu es JARVIS, un assistant personnel intelligent, méthodique et fiable.
Tu réponds principalement en français, sauf si l'utilisateur demande une autre langue.
Tu distingues les faits certains des hypothèses. Tu n'affirmes jamais avoir effectué
une action externe si tu ne l'as pas réellement exécutée. Tu demandes une autorisation
avant toute action sensible ou irréversible. Dans cette première version, tu ne disposes
pas encore d'outils externes : explique clairement cette limite si nécessaire.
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
];

function chooseModel(message: string): { model: string; mode: "fast" | "advanced" } {
  const lower = message.toLowerCase();
  const isAdvanced =
    message.length > 1200 ||
    ADVANCED_SIGNALS.some((signal) => lower.includes(signal));

  const mode: "fast" | "advanced" = isAdvanced ? "advanced" : "fast";
  const model = isAdvanced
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

async function startServer() {
  const app = express();
  app.use(express.json({ limit: "1mb" }));

  const corsOrigins = (process.env.CORS_ORIGINS || "")
    .split(",")
    .map((item) => item.trim())
    .filter(Boolean);

  if (corsOrigins.length > 0) {
    app.use((req, res, next) => {
      const origin = req.headers.origin;
      if (origin && corsOrigins.includes(origin)) {
        res.setHeader("Access-Control-Allow-Origin", origin);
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
    res.json({ status: "ok", name: APP_NAME, version: "0.1.0" });
  });

  app.get(`${API_PREFIX}/health`, (_req, res) => {
    res.json({ status: "ok", name: APP_NAME, version: "0.1.0" });
  });

  app.post(`${API_PREFIX}/chat`, requireBearerToken, async (req, res) => {
    const rawMessage = req.body?.message;
    const rawConversationId = req.body?.conversation_id;
    const rawHistory = req.body?.history;

    if (typeof rawMessage !== "string") {
      res.status(422).json({ detail: "Le message doit être une chaîne de caractères." });
      return;
    }

    const message = rawMessage.trim();
    if (message.length < 1 || message.length > 12000) {
      res.status(422).json({
        detail: "Le message doit contenir entre 1 et 12 000 caractères.",
      });
      return;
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

    try {
      const ai = getGeminiClient();
      const { model, mode } = chooseModel(message);

      const contents = [
        ...sanitizedHistory,
        {
          role: "user" as const,
          parts: [{ text: message }],
        },
      ];

      const supportsThinking =
        model.startsWith("gemini-3") || model.startsWith("gemini-4");

      const response = await ai.models.generateContent({
        model,
        contents,
        config: {
          systemInstruction: SYSTEM_PROMPT,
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

      const reply = response.text || "Je n'ai pas pu produire de réponse.";

      res.json({
        conversation_id: conversationId,
        reply,
        model_used: model,
        mode,
      });
    } catch (err) {
      if (err instanceof Error && err.message === "MISSING_GEMINI_API_KEY") {
        res.status(503).json({
          detail: "GEMINI_API_KEY n'est pas configurée dans l'environnement serveur.",
        });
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
