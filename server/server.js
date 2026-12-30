import express from "express";
import cors from "cors";
import dotenv from "dotenv";
import rateLimit from "express-rate-limit";
import { pathToFileURL } from "node:url";

dotenv.config();

const DEFAULT_INSTRUCTIONS =
  "You are Smart AI Agent, a friendly Tamil and English assistant. " +
  "Be concise and helpful. Never claim to have completed a phone or messaging action. " +
  "For external actions, ask the user to confirm in the Android app.";

const REQUEST_TIMEOUT_MS = 30_000;

export function sanitizeHistory(rawHistory) {
  if (!Array.isArray(rawHistory)) return [];
  return rawHistory
    .filter(
      (item) =>
        item &&
        (item.role === "user" || item.role === "assistant") &&
        typeof item.content === "string" &&
        item.content.trim().length > 0
    )
    .slice(-6)
    .map((item) => ({
      role: item.role,
      content: item.content.trim().slice(0, 2000),
    }));
}

function resolveTrustProxy(raw) {
  if (raw === undefined || raw === "") return 1;
  if (raw === "false" || raw === "0") return false;
  if (raw === "true") return true;
  const parsed = Number(raw);
  return Number.isInteger(parsed) && parsed >= 0 ? parsed : 1;
}

function buildCorsOptions(allowedOriginsRaw) {
  if (!allowedOriginsRaw || !allowedOriginsRaw.trim()) return {};
  const allowList = allowedOriginsRaw
    .split(",")
    .map((origin) => origin.trim())
    .filter(Boolean);
  return {
    origin(origin, callback) {
      if (!origin || allowList.includes(origin)) return callback(null, true);
      return callback(null, false);
    },
  };
}

export function createApp({
  env = process.env,
  fetchImpl = globalThis.fetch,
  instructions = DEFAULT_INSTRUCTIONS,
  rateLimitMax = 20,
  timeoutMs = REQUEST_TIMEOUT_MS,
} = {}) {
  const app = express();
  app.set("trust proxy", resolveTrustProxy(env.TRUST_PROXY));
  app.use(cors(buildCorsOptions(env.ALLOWED_ORIGINS)));
  app.use(express.json({ limit: "32kb" }));
  app.use(
    rateLimit({
      windowMs: 60_000,
      limit: rateLimitMax,
      standardHeaders: "draft-7",
      legacyHeaders: false,
      message: { error: "Too many requests. Please wait a minute and try again." },
    })
  );

  // Return clean JSON errors for malformed JSON bodies or oversized payloads.
  app.use((err, _req, res, next) => {
    if (err?.type === "entity.parse.failed") {
      return res.status(400).json({ error: "Invalid JSON request body." });
    }
    if (err?.type === "entity.too.large") {
      return res.status(413).json({ error: "Request body is too large." });
    }
    return next(err);
  });

  app.get("/health", (_req, res) =>
    res.json({
      ok: true,
      providers: {
        openai: Boolean(env.OPENAI_API_KEY),
        gemini: Boolean(env.GEMINI_API_KEY),
      },
    })
  );

  app.post("/chat", async (req, res) => {
    const { provider, message, history } = req.body ?? {};
    if (!["openai", "gemini"].includes(provider)) {
      return res.status(400).json({ error: "provider must be openai or gemini" });
    }
    if (typeof message !== "string" || !message.trim() || message.length > 8000) {
      return res.status(400).json({ error: "message must be 1-8000 characters" });
    }

    const trimmedMessage = message.trim();
    const safeHistory = sanitizeHistory(history);

    try {
      let answer = "";
      if (provider === "openai") {
        if (!env.OPENAI_API_KEY) {
          return res.status(503).json({
            error: "OpenAI is not configured on the server. Set OPENAI_API_KEY in server/.env.",
          });
        }
        const input =
          safeHistory.length > 0
            ? [
                ...safeHistory.map((h) => ({ role: h.role, content: h.content })),
                { role: "user", content: trimmedMessage },
              ]
            : trimmedMessage;

        const response = await fetchImpl("https://api.openai.com/v1/responses", {
          method: "POST",
          headers: {
            Authorization: `Bearer ${env.OPENAI_API_KEY}`,
            "Content-Type": "application/json",
          },
          body: JSON.stringify({
            model: env.OPENAI_MODEL || "gpt-6.2-astra",
            instructions,
            input,
          }),
          signal: AbortSignal.timeout(timeoutMs),
        });
        const data = await response.json();
        if (!response.ok) {
          return res.status(response.status).json({
            error: data?.error?.message || "OpenAI request failed",
          });
        }
        answer = (data.output || [])
          .flatMap((item) => item.content || [])
          .filter((part) => part.type === "output_text")
          .map((part) => part.text)
          .join("\n");
      } else {
        if (!env.GEMINI_API_KEY) {
          return res.status(503).json({
            error: "Gemini is not configured on the server. Set GEMINI_API_KEY in server/.env.",
          });
        }
        const model = env.GEMINI_MODEL || "gemini-2.5-flash";
        const url = `https://generativelanguage.googleapis.com/v1beta/models/${encodeURIComponent(model)}:generateContent`;
        const contents = [
          ...safeHistory.map((h) => ({
            role: h.role === "assistant" ? "model" : "user",
            parts: [{ text: h.content }],
          })),
          { role: "user", parts: [{ text: trimmedMessage }] },
        ];

        const response = await fetchImpl(url, {
          method: "POST",
          headers: {
            "x-goog-api-key": env.GEMINI_API_KEY,
            "Content-Type": "application/json",
          },
          body: JSON.stringify({
            systemInstruction: { parts: [{ text: instructions }] },
            contents,
          }),
          signal: AbortSignal.timeout(timeoutMs),
        });
        const data = await response.json();
        if (!response.ok) {
          return res.status(response.status).json({
            error: data?.error?.message || "Gemini request failed",
          });
        }
        answer =
          data.candidates?.[0]?.content?.parts?.map((part) => part.text || "").join("") || "";
      }

      return res.json({ answer: answer || "I couldn't generate a response. Please try again." });
    } catch (err) {
      console.error("Chat request error:", err?.name || "Error", err?.message || "");
      if (err?.name === "TimeoutError" || err?.name === "AbortError") {
        return res.status(504).json({ error: "AI provider timed out. Please try again." });
      }
      return res.status(500).json({ error: "AI service unavailable. Check the backend connection." });
    }
  });

  app.use((_req, res) => {
    res.status(404).json({ error: "Route not found" });
  });

  return app;
}

const isDirectRun =
  process.argv[1] && import.meta.url === pathToFileURL(process.argv[1]).href;

if (isDirectRun) {
  const port = Number(process.env.PORT || 3000);
  const app = createApp();
  const server = app.listen(port, "0.0.0.0", () => {
    console.log(`Smart AI Agent server listening on http://0.0.0.0:${port}`);
  });

  for (const signal of ["SIGINT", "SIGTERM"]) {
    process.on(signal, () => {
      server.close(() => process.exit(0));
    });
  }
}
