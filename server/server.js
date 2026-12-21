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

app.get("/health", (_req, res) => res.json({ ok: true }));

app.post("/chat", async (req, res) => {
  const { provider, message } = req.body ?? {};
  if (!["openai", "gemini"].includes(provider))
    return res.status(400).json({ error: "provider must be openai or gemini" });
  if (typeof message !== "string" || !message.trim() || message.length > 8000)
    return res.status(400).json({ error: "message must be 1-8000 characters" });

  try {
    let answer = "";
    if (provider === "openai") {
      if (!process.env.OPENAI_API_KEY)
        return res.status(503).json({ error: "OpenAI is not configured on the server" });
      const response = await fetch("https://api.openai.com/v1/responses", {
        method: "POST",
        headers: {
          "Authorization": `Bearer ${process.env.OPENAI_API_KEY}`,
          "Content-Type": "application/json"
        },
        body: JSON.stringify({
          model: process.env.OPENAI_MODEL || "gpt-6.2-astra",
          instructions,
          input: message
        })
      });
      const data = await response.json();
      if (!response.ok)
        return res.status(response.status).json({ error: data?.error?.message || "OpenAI request failed" });
      answer = (data.output || []).flatMap(item => item.content || [])
        .filter(part => part.type === "output_text").map(part => part.text).join("\n");
    } else {
      if (!process.env.GEMINI_API_KEY)
        return res.status(503).json({ error: "Gemini is not configured on the server" });
      // generateContent remains supported; use a configurable model name.
      const model = process.env.GEMINI_MODEL || "gemini-2.5-flash";
      const url = `https://generativelanguage.googleapis.com/v1beta/models/${model}:generateContent`;
      const response = await fetch(url, {
        method: "POST",
        headers: {
          "x-goog-api-key": process.env.GEMINI_API_KEY,
          "Content-Type": "application/json"
        },
        body: JSON.stringify({
          systemInstruction: { parts: [{ text: instructions }] },
          contents: [{ role: "user", parts: [{ text: message }] }]
        })
      });
      const data = await response.json();
      if (!response.ok)
        return res.status(response.status).json({ error: data?.error?.message || "Gemini request failed" });
      answer = data.candidates?.[0]?.content?.parts?.map(part => part.text || "").join("") || "";
    }
    return res.json({ answer: answer || "I couldn't generate a response. Please try again." });
  } catch {
    return res.status(500).json({ error: "AI service unavailable. Check the backend connection." });
  }
});

app.listen(Number(process.env.PORT || 3000), "0.0.0.0",
  () => console.log(`Smart AI Agent server listening on ${process.env.PORT || 3000}`));
