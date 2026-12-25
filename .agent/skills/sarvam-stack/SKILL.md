---
name: sarvam-stack
description: Authoritative 2026 Sarvam AI API endpoints, models, language codes, speakers, and gotchas for GoldenSankalp 8x.
---

# Sarvam AI 11-Product Stack (Verified 2026-12-25)

Base URL: `https://api.sarvam.ai` | Auth header: `api-subscription-key: <KEY>`

| # | Product | Endpoint | Model / Key Gotchas |
|---|---------|----------|---------------------|
| 1 | Sarvam Prism | `POST /v2/systemone` | `sarvam-prism` (`clef` provisioned). Text only; no `images`, `temperature`, `max_tokens`, `stream`. Per-question 32,768 tok cap. `output_tokens=0`. `score` is 0-based float. |
| 2 | Sarvam 105B | `POST /v2/chat/completions` | `sarvam-105b` (set `max_tokens >= 2048`, `reasoning_effort: "none"|"low"`) & `sarvam-105b-conversations` (no `reasoning_effort`). |
| 3 | Token Factory | `POST /v2/chat/completions`, `POST /v2/embeddings` | `gemma4`, `qwen38-27b` (`reasoning_effort: "none"` for JSON, no `developer` role), `deepseekv4.1-flash-1214`, `deepseekv4.1-flash-1017-interactive`, `glm5.3-flash`, `embeddinggemma-2` (requires task prefix). |
| 4 | Saaras STT | `POST /speech-to-text`, `WS /speech-to-text-realtime/ws` | `saaras:v4`. Modes: `transcribe|translate|verbatim|translit|codemix`. Supports `timestamp_granularity=word` and 50 `keyterms`. 23 langs. |
| 5 | Bulbul TTS | `POST /text-to-speech`, `POST /text-to-speech/stream` | `bulbul:v4-flash` (222 persona IDs, rejects v3 names) or `bulbul:v3` (`shubh`, `priya`). Field `language_code` + `text` (<=2500 chars). 11 TTS langs. |
| 6 | Dictate | `POST /v2/dictate` | `dictate-v1`. Multipart form parts hold JSON strings (`style`, `vocabulary`, `context`, `output_rules`). Odia uses `or-IN`. |
| 7 | Mayura / Translate | `POST /translate`, `POST /transliterate`, `POST /text-lid` | `mayura:v1` (11 langs, max 1000 chars, supports `auto`), `sarvam-translate:v1` (22 langs, explicit source lang, max 2000 chars). No `enable_preprocessing`. |
| 8 | Document AI | `POST /doc-ai/v1/job/parse` | `sarvam-vision-v1`. Multipart field `language` (not `language_code`), `output_format: "md"` (not `"markdown"`). Poll `/status` then `/download-url`. |
| 9 | Voice Agents | `Saaras -> 105B-conversations -> Bulbul` + `pg_cron` | Conversational turn loop with barge-in latency metrics + scheduled IST wakeup & family check-in reminders. |
| 10 | Content Studio | `POST /voices/clone`, `POST /dubbing/jobs`, `POST /voices/watermark/detect` | Clone: `ref_audio` <=15s, `text` <=1000 chars. Dubbing: `src_lang`, `target_langs`, `editor_flow: false`. Watermark check free (5 req/min). |
| 11 | Cowork | `POST /v2/responses` | Stateless autonomous agent runtime (`max_output_tokens`, flat `tools` array) with Prism verification. |
