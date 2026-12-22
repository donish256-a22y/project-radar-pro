# RADAR PRO AI Worker

This Worker keeps the Groq API key on the server. Never put the Groq key in the Android app or GitHub source.

## Deploy from the Cloudflare dashboard (phone-friendly)

1. Open https://dash.cloudflare.com/ and sign in.
2. Go to **Workers & Pages** → **Create** → **Create Worker**.
3. Name it `radar-pro-ai`, then deploy the starter Worker.
4. Open the Worker → **Edit code**. Replace all starter code with the contents of `worker.js`, then **Deploy**.
5. Open **Settings** → **Variables and Secrets** → **Add**.
6. Add a secret named `GROQ_API_KEY` and paste your Groq key. Save and deploy if asked.\n7. Optional natural Uzbek AI voice: add another secret named `OVOZAI_API_KEY` from https://app.ovozai.uz. The OvozAI API includes 1,800 starter credits; speech costs credits, so it is not unlimited. Without this secret the app falls back to the phone's installed Uzbek TTS voice.\n8. Optional: add a text variable `GROQ_MODEL` with value `openai/gpt-oss-120b`.\n9. Copy the Worker URL, for example `https://radar-pro-ai.<your-subdomain>.workers.dev`.\n10. In RADAR PRO, tap ⚙ and enter that URL. Save.\n11. Test by opening `<Worker URL>/health`; it should return `{"ok":true,...}`.
7. Optional: add a text variable `GROQ_MODEL` with value `openai/gpt-oss-120b`.
8. Copy the Worker URL, for example `https://radar-pro-ai.<your-subdomain>.workers.dev`.
9. In RADAR PRO, tap ⚙ and enter that URL. Save.
10. Test by opening `<Worker URL>/health`; it should return `{"ok":true,...}`.

The GitHub Actions secret `RADAR_PRO_GROQ_KEY` does not automatically become a Cloudflare Worker secret. Add the same key directly in Cloudflare's secret settings. Do not send the key in chat.

## Notes

- Groq free/developer usage has limits and may change.
- This endpoint provides text answers. Speech recognition and Uzbek text-to-speech still depend on the Android speech services and installed voices.
- For production, configure Cloudflare rate limiting and restrict abuse; a public endpoint can otherwise consume your API quota.
