# GoldenSankalp 8x Design System (`DESIGN.md`)

**Stitch Project:** `projects/11678866716931177489`
**Target Surface:** `https://goldenskaraoke.in` (Next.js 15 PWA), Android Kotlin Overlay (`in.goldenskaraoke.sankalp`), iOS KMP/Swift (`in.goldenskaraoke.sankalp.ios`).

## 1. Six Locked Numbers

```css
:root {
  --bg: #0B0F19;
  --surface: #111827;
  --border: #1F2937;
  --muted: #94A3B8;
  --text: #F8FAFC;
  --accent: #3186FF;
  --r: 8px;
}
```

Supporting structural and semantic tokens:
- `--border-strong`: `#334155` (interactive outline, >= 3:1 contrast)
- `--hud-glass`: `rgba(17, 24, 39, 0.88)` (floating Skydive pill and translucent AR top bar only)
- `--ok`: `#10B981` (closed ring emerald, Prism `noul >= 0.90` safe auto-tap)
- `--warn`: `#F59E0B` (Golden Karaoke beat marker, Prism `0.65..0.89` teach mode)
- `--danger`: `#EF4444` (Track 03 surge-fee red ink, UPI collect scam shield, emergency stop)
- `--r-sm`: `4px`; full pill (`9999px`) reserved strictly for the collapsible Floating Skydive Pill and status tags.

## 2. Typography

- **Primary UI & Display:** `DM Sans` (`400` body, `600` subheads/labels, `700` headings).
- **Indic & RTL Script Stack:** `Noto Sans Devanagari`, `Noto Sans Bengali`, `Noto Sans Tamil`, `Noto Sans Telugu`, `Noto Sans Kannada`, `Noto Sans Malayalam`, `Noto Sans Gujarati`, `Noto Sans Gurmukhi`, `Noto Sans Oriya`, `Noto Nastaliq Urdu`.
- **Scale (1.25 ratio):** `13px / 16px / 20px / 25px / 31px / 39px`.
- **Indic Safeguard:** All Indic script blocks apply `letter-spacing: 0; line-height: 1.6;` so Devanagari matras, Bengali conjuncts (`yuktakshar`), and tall Tamil/Telugu glyphs never clip. Urdu (`ur-IN`), Kashmiri (`ks-IN`), and Sindhi (`sd-IN`) apply explicit `dir="rtl"` bidi isolation.

## 3. Spatial Grid & Rules

- Strict `8px` spacing scale (`8, 16, 24, 32, 48, 64px`; `4px` only inside icon+label pairs).
- One-pixel `var(--border)` separation; never combine drop shadows and borders on the same card.
- Vector icons via `lucide-react` exclusively — zero emoji icons.
- Sentence-case labels, active-voice buttons, zero ALL-CAPS eyebrow spam, zero `->` suffixes on actions.

## 4. Five Core Interconnected Screens

1. **8-Ring Daily Orbit & Skydive Studio (`/`)**: Compact left-aligned studio header, interactive 8-Ring SVG Orbit synced live via Supabase Realtime, 8 equal track cards (`Ring 01`–`Ring 08`), and the full-width HTML5 Canvas Skydive HUD with `getDisplayMedia` + mobile rear camera fallback + 6 Indian screen sandboxes + pHash 64-bit gate meter + Prism (`noul`/`choice`/`score`) strip.
2. **Translucent Floating Skydive Pill & Ink Callouts**: Click-through vector ink circles/arrows/notes color-coded by Prism safety state (`#3186FF` teach, `#10B981` safe auto-tap, `#EF4444` surge/scam alert), plus draggable 48dp pill with mic trigger, action speed selector, and 0ms Double-Tap/Double-Esc kill switch.
3. **Golden Karaoke Dual-Script Stage (`/stage`)**: Synchronized native Indic script + Roman phonetic transliteration + English gloss, live Saaras v4 mic fluency scorer, Bulbul v4-flash reference playback, and Instant Voice Cloning booth with watermark verification.
4. **Universal 8-Mode Camera AR HUD (`/camera`)**: Top-bezel translucent lens bar clearing the bottom 164dp native shutter zone while keeping the center viewfinder click-through; eye-contact selfie teleprompter sits directly beneath the top camera lens.
5. **Track 08 Blind A/B Model Arena (`/beta-lab`)**: Randomized left/right model comparison cards (`slot_seed`), live Postgres-backed Elo/win-rate table, Prism order-invariance & calibration panel, 1-tap weird-phrase flag, cURL bug repro copier, and anonymized JSONL export.

## 5. Accessibility & Contrast Floor

- Body text `--text` (`#F8FAFC`) on `--bg` (`#0B0F19`): > 18:1.
- Secondary text `--muted` (`#94A3B8`) on `--surface` (`#111827`): > 6.3:1.
- Interactive focus ring: `2px solid var(--accent)` with `2px` offset.
- Respects `prefers-reduced-motion`.
