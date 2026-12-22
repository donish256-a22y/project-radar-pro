const cors = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Methods": "POST, OPTIONS, GET",
  "Access-Control-Allow-Headers": "Content-Type",
  "Access-Control-Max-Age": "86400"
};

function json(data, status = 200) {
  return new Response(JSON.stringify(data), {
    status,
    headers: { ...cors, "Content-Type": "application/json; charset=utf-8", "Cache-Control": "no-store" }
  });
}

export default {
  async fetch(request, env) {
    if (request.method === "OPTIONS") return new Response(null, { status: 204, headers: cors });
    const url = new URL(request.url);
    if (request.method === "POST" && url.pathname === "/tts") {
      if (!env.OVOZAI_API_KEY) return json({ error: "Uzbek neural voice is not configured" }, 503);
      let ttsInput;
      try { ttsInput = await request.json(); } catch { return json({ error: "Invalid JSON" }, 400); }
      const speechText = String(ttsInput.text || "").trim().slice(0, 1200);
      if (speechText.length < 20) return json({ error: "Text is too short for speech synthesis" }, 400);
      try {
        const audioResponse = await fetch("https://api.ovozai.uz/v1/audio/speech", {
          method: "POST",
          headers: { "Authorization": "Bearer " + env.OVOZAI_API_KEY, "Content-Type": "application/json" },
          body: JSON.stringify({ input: speechText, voice: ttsInput.voice === "female" ? "female" : "male", response_format: "mp3" })
        });
        if (!audioResponse.ok) return json({ error: "Uzbek voice service returned HTTP " + audioResponse.status }, audioResponse.status);
        const bytes = new Uint8Array(await audioResponse.arrayBuffer());
        let binary = "";
        for (let i = 0; i < bytes.length; i += 0x8000) binary += String.fromCharCode(...bytes.subarray(i, i + 0x8000));
        return json({ audio: btoa(binary), mime: "audio/mpeg" });
      } catch {
        return json({ error: "Uzbek voice service is temporarily unavailable" }, 502);
      }
    }

    if (request.method === "GET" && url.pathname === "/health") {
      return json({ ok: true, service: "RADAR PRO AI", model: env.GROQ_MODEL || "openai/gpt-oss-120b" });
    }
    if (request.method !== "POST") return json({ error: "Method not allowed" }, 405);
    if (!env.GROQ_API_KEY) return json({ error: "Server AI key is not configured" }, 503);

    let input;
    try {
      const raw = await request.text();
      if (raw.length > 12000) return json({ error: "Request too large" }, 413);
      input = JSON.parse(raw);
    } catch {
      return json({ error: "Invalid JSON" }, 400);
    }

    const message = String(input.message || "").trim().slice(0, 3000);
    if (!message) return json({ error: "Message is empty" }, 400);

    const system = [
      "Сен RADAR PRO иловасининг ўзбек тилидаги овозли ёрдамчисисан.",
      "Фақат ўзбек тилида, табиий ва оддий суҳбат услубида, асосан кирилл ёзувида жавоб бер.",
      "Қисқа, аниқ ва мулойим гапир; кераксиз рўйхатлар тузма.",
      "Сен Ўзбекистон йўл ҳаракати хавфсизлиги бўйича умумий ёрдам берасан.",
      "Илова камералар базаси тўлиқ ёки расмий эканини даъво қилма; GPS ва камера маълумотлари хато бўлиши мумкинлигини эслат.",
      "Радар ҳақидаги огоҳлантиришни расмий тасдиқ деб кўрсатма. Ҳайдовчини йўл қоидаларига амал қилишга чақир.",
      "Сенда реал вақтда интернет қидируви, GPS ёки жонли харита маълумоти йўқ; уларни бор деб айтма."
    ].join("\n");

    try {
      const upstream = await fetch("https://api.groq.com/openai/v1/chat/completions", {
        method: "POST",
        headers: {
          "Authorization": "Bearer " + env.GROQ_API_KEY,
          "Content-Type": "application/json"
        },
        body: JSON.stringify({
          model: env.GROQ_MODEL || "openai/gpt-oss-120b",
          messages: [
            { role: "system", content: system },
            ...((Array.isArray(input.history) ? input.history : []).slice(-10).flatMap(turn => {
              const userText = String(turn?.user || "").slice(0, 2000);
              const assistantText = String(turn?.assistant || "").slice(0, 2000);
              return userText && assistantText
                ? [{ role: "user", content: userText }, { role: "assistant", content: assistantText }]
                : [];
            })),
            { role: "user", content: message }
          ],
          temperature: 0.6,
          max_completion_tokens: 500
        })
      });
      const data = await upstream.json();
      if (!upstream.ok) {
        return json({ error: data?.error?.message || "Groq request failed" }, upstream.status);
      }
      const reply = data?.choices?.[0]?.message?.content?.trim();
      if (!reply) return json({ error: "AI returned an empty answer" }, 502);
      return json({ reply });
    } catch {
      return json({ error: "AI provider is temporarily unavailable" }, 502);
    }
  }
};
