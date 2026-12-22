# RADAR PRO AI Worker

The Worker keeps API keys on the server. Never put Groq or OvozAI keys in the Android app or GitHub source.

## Deploy from Cloudflare dashboard

1. Open https://dash.cloudflare.com/ and sign in.
2. Go to **Workers & Pages** → **Create** → **Create Worker**.
3. Name it `radar-pro-ai`, then deploy the starter Worker.
4. Open the Worker → **Edit code**. Replace all starter code with the complete contents of `worker.js`, then **Deploy**.
5. Open **Settings** → **Variables and Secrets**.
6. Add a secret named `GROQ_API_KEY` and paste the Groq API key. Save.
7. For natural Uzbek AI speech, add a second secret named `OVOZAI_API_KEY` from https://app.ovozai.uz. This API gives 1,800 starter credits; speech generation uses credits and is not unlimited. Without it, the app falls back to the phone's installed Uzbek TTS voice.
8. Optional: add a text variable `GROQ_MODEL` with value `openai/gpt-oss-120b`.
9. Copy the Worker URL, such as `https://radar-pro-ai.<your-subdomain>.workers.dev`.
10. In RADAR PRO, tap ⚙ and enter the Worker URL. Save.
11. Test `https://<your-worker-host>/health`. It should return JSON with `"ok": true`.

The GitHub Actions secret `RADAR_PRO_GROQ_KEY` does not automatically become a Cloudflare Worker secret. Add the key directly in Cloudflare. Do not send API keys in chat or screenshots.

## Endpoints

- `GET /health` — service status.
- `POST /` — Uzbek AI conversation. Body: `{"message":"Салом","history":[]}`.
- `POST /tts` — optional neural Uzbek speech. Body: `{"text":"...","voice":"male"}`.

## Notes

- Groq free/developer usage has limits and may change.
- OvozAI is credit-based; check the balance and pricing in its dashboard before regular use.
- Camera locations come from OpenStreetMap/Overpass and are not an official or complete enforcement database.
- MapLibre uses OpenFreeMap vector tiles. The 3D buildings appear only where OpenStreetMap building-height data exists.
- Configure Cloudflare rate limiting before public distribution; an exposed public endpoint can consume your API quota.
