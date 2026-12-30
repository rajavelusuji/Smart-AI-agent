import express from "express";
import cors from "cors";
import dotenv from "dotenv";
import rateLimit from "express-rate-limit";

dotenv.config();
const app = express();
app.use(cors());
app.use(express.json({ limit: "32kb" }));
app.use(rateLimit({ windowMs: 60_000, limit: 20 }));

const instructions =
  "You are Smart AI Agent, a friendly Tamil and English assistant. " +
  "Be concise and helpful. Never claim to have completed a phone or messaging action. " +
  "For external actions, ask the user to confirm in the Android app.";

const REQUEST_TIMEOUT_MS = 30_000;

function sanitizeHistory(rawHistory) {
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

app.get("/health", (_req, res) =>
  res.json({
    ok: true,
    providers: {
      openai: Boolean(process.env.OPENAI_API_KEY),
      gemini: Boolean(process.env.GEMINI_API_KEY),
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
      if (!process.env.OPENAI_API_KEY) {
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

      const response = await fetch("https://api.openai.com/v1/responses", {
        method: "POST",
        headers: {
          Authorization: `Bearer ${process.env.OPENAI_API_KEY}`,
          "Content-Type": "application/json",
        },
        body: JSON.stringify({
          model: process.env.OPENAI_MODEL || "gpt-6.2-astra",
          instructions,
          input,
        }),
        signal: AbortSignal.timeout(REQUEST_TIMEOUT_MS),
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
      if (!process.env.GEMINI_API_KEY) {
        return res.status(503).json({
          error: "Gemini is not configured on the server. Set GEMINI_API_KEY in server/.env.",
        });
      }
      const model = process.env.GEMINI_MODEL || "gemini-2.5-flash";
      const url = `https://generativelanguage.googleapis.com/v1beta/models/${encodeURIComponent(model)}:generateContent`;
      const contents = [
        ...safeHistory.map((h) => ({
          role: h.role === "assistant" ? "model" : "user",
          parts: [{ text: h.content }],
        })),
        { role: "user", parts: [{ text: trimmedMessage }] },
      ];

      const response = await fetch(url, {
        method: "POST",
        headers: {
          "x-goog-api-key": process.env.GEMINI_API_KEY,
          "Content-Type": "application/json",
        },
        body: JSON.stringify({
          systemInstruction: { parts: [{ text: instructions }] },
          contents,
        }),
        signal: AbortSignal.timeout(REQUEST_TIMEOUT_MS),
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

const port = Number(process.env.PORT || 3000);
const server = app.listen(port, "0.0.0.0", () => {
  console.log(`Smart AI Agent server listening on http://0.0.0.0:${port}`);
});

for (const signal of ["SIGINT", "SIGTERM"]) {
  process.on(signal, () => {
    server.close(() => process.exit(0));
  });
}
