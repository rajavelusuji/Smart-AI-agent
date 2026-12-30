import test from "node:test";
import assert from "node:assert/strict";
import { createApp, sanitizeHistory } from "./server.js";

async function withServer(appOptions, fn) {
  const app = createApp({ rateLimitMax: 100, ...appOptions });
  const server = await new Promise((resolve) => {
    const s = app.listen(0, "127.0.0.1", () => resolve(s));
  });
  const { port } = server.address();
  const baseUrl = `http://127.0.0.1:${port}`;
  try {
    await fn(baseUrl);
  } finally {
    await new Promise((resolve, reject) =>
      server.close((err) => (err ? reject(err) : resolve()))
    );
  }
}

test("sanitizeHistory drops invalid entries, caps at 6, and truncates long content", () => {
  const input = [
    null,
    { role: "system", content: "ignored" },
    { role: "user", content: "   " },
    { role: "user", content: "1" },
    { role: "assistant", content: "2" },
    { role: "user", content: "3" },
    { role: "assistant", content: "4" },
    { role: "user", content: "5" },
    { role: "assistant", content: "6" },
    { role: "user", content: `  ${"a".repeat(2500)}  ` },
  ];
  const out = sanitizeHistory(input);
  assert.equal(out.length, 6);
  assert.equal(out[0].content, "2");
  assert.equal(out[5].role, "user");
  assert.equal(out[5].content.length, 2000);
  assert.deepEqual(sanitizeHistory("not-an-array"), []);
});

test("GET /health returns provider availability without exposing keys", async () => {
  await withServer(
    { env: { OPENAI_API_KEY: "sk-test", GEMINI_API_KEY: "" } },
    async (baseUrl) => {
      const res = await fetch(`${baseUrl}/health`);
      assert.equal(res.status, 200);
      const body = await res.json();
      assert.deepEqual(body, { ok: true, providers: { openai: true, gemini: false } });
      assert.equal(JSON.stringify(body).includes("sk-test"), false);
    }
  );
});

test("POST /chat validates provider, message, and malformed JSON", async () => {
  await withServer({ env: {} }, async (baseUrl) => {
    const badProvider = await fetch(`${baseUrl}/chat`, {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ provider: "unknown", message: "hello" }),
    });
    assert.equal(badProvider.status, 400);

    const emptyMsg = await fetch(`${baseUrl}/chat`, {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ provider: "openai", message: "   " }),
    });
    assert.equal(emptyMsg.status, 400);

    const longMsg = await fetch(`${baseUrl}/chat`, {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ provider: "openai", message: "x".repeat(8001) }),
    });
    assert.equal(longMsg.status, 400);

    const badJson = await fetch(`${baseUrl}/chat`, {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: "{bad json",
    });
    assert.equal(badJson.status, 400);
    const badJsonBody = await badJson.json();
    assert.match(badJsonBody.error, /Invalid JSON/i);

    const notFound = await fetch(`${baseUrl}/does-not-exist`);
    assert.equal(notFound.status, 404);
    const notFoundBody = await notFound.json();
    assert.equal(notFoundBody.error, "Route not found");
  });
});

test("POST /chat returns 503 when provider API keys are missing", async () => {
  await withServer({ env: {} }, async (baseUrl) => {
    const openai = await fetch(`${baseUrl}/chat`, {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ provider: "openai", message: "hi" }),
    });
    assert.equal(openai.status, 503);

    const gemini = await fetch(`${baseUrl}/chat`, {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ provider: "gemini", message: "வணக்கம்" }),
    });
    assert.equal(gemini.status, 503);
  });
});

test("POST /chat calls OpenAI Responses API with sanitized history", async () => {
  let captured;
  const mockFetch = async (url, init) => {
    captured = { url, init, body: JSON.parse(init.body) };
    return new Response(
      JSON.stringify({
        output: [
          {
            content: [{ type: "output_text", text: "வணக்கம்! எப்படி உதவலாம்?" }],
          },
        ],
      }),
      { status: 200, headers: { "Content-Type": "application/json" } }
    );
  };

  await withServer(
    {
      env: { OPENAI_API_KEY: "sk-mock", OPENAI_MODEL: "gpt-6.2-astra" },
      fetchImpl: mockFetch,
    },
    async (baseUrl) => {
      const res = await fetch(`${baseUrl}/chat`, {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({
          provider: "openai",
          message: "hi",
          history: [
            { role: "user", content: "earlier" },
            { role: "assistant", content: "reply" },
          ],
        }),
      });
      assert.equal(res.status, 200);
      assert.deepEqual(await res.json(), { answer: "வணக்கம்! எப்படி உதவலாம்?" });
      assert.equal(captured.url, "https://api.openai.com/v1/responses");
      assert.equal(captured.init.headers.Authorization, "Bearer sk-mock");
      assert.equal(captured.body.model, "gpt-6.2-astra");
      assert.equal(captured.body.input.length, 3);
    }
  );
});

test("POST /chat calls Gemini generateContent with URL-encoded model and role mapping", async () => {
  let captured;
  const mockFetch = async (url, init) => {
    captured = { url, init, body: JSON.parse(init.body) };
    return new Response(
      JSON.stringify({
        candidates: [{ content: { parts: [{ text: "Hello from Gemini!" }] } }],
      }),
      { status: 200, headers: { "Content-Type": "application/json" } }
    );
  };

  await withServer(
    {
      env: { GEMINI_API_KEY: "gem-mock", GEMINI_MODEL: "gemini-2.5-flash" },
      fetchImpl: mockFetch,
    },
    async (baseUrl) => {
      const res = await fetch(`${baseUrl}/chat`, {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({
          provider: "gemini",
          message: "how are you?",
          history: [
            { role: "user", content: "hi" },
            { role: "assistant", content: "hello" },
          ],
        }),
      });
      assert.equal(res.status, 200);
      assert.deepEqual(await res.json(), { answer: "Hello from Gemini!" });
      assert.equal(
        captured.url,
        "https://generativelanguage.googleapis.com/v1beta/models/gemini-2.5-flash:generateContent"
      );
      assert.equal(captured.init.headers["x-goog-api-key"], "gem-mock");
      assert.equal(captured.body.contents[1].role, "model");
      assert.equal(captured.body.contents[2].parts[0].text, "how are you?");
    }
  );
});

test("POST /chat maps upstream errors and timeouts cleanly", async () => {
  const errorFetch = async () =>
    new Response(JSON.stringify({ error: { message: "Rate limit exceeded" } }), {
      status: 429,
      headers: { "Content-Type": "application/json" },
    });

  await withServer(
    { env: { OPENAI_API_KEY: "sk-mock" }, fetchImpl: errorFetch },
    async (baseUrl) => {
      const res = await fetch(`${baseUrl}/chat`, {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ provider: "openai", message: "test" }),
      });
      assert.equal(res.status, 429);
      assert.deepEqual(await res.json(), { error: "Rate limit exceeded" });
    }
  );

  const timeoutFetch = async () => {
    const err = new Error("Request timed out");
    err.name = "TimeoutError";
    throw err;
  };

  await withServer(
    { env: { GEMINI_API_KEY: "gem-mock" }, fetchImpl: timeoutFetch },
    async (baseUrl) => {
      const res = await fetch(`${baseUrl}/chat`, {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ provider: "gemini", message: "test" }),
      });
      assert.equal(res.status, 504);
      assert.match((await res.json()).error, /timed out/i);
    }
  );
});
