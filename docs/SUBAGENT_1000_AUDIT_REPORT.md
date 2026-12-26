# Goldy 5.0.0 audit record

**1,056 distinct completed reviews** out of 1,056 planned, with 6 failed attempts and 0 timeouts. The [validated JSON lines](subagent_shards_v5.jsonl) are the source of the completed count. Prior runs with only previews or missing records are excluded. The earlier local report was preserved in the ignored build workspace before this replacement.

## How reviews ran

Each CLI assignment used a separate ephemeral read-only Codex process, six at a time, with a 150-second limit and one retry. The reviewer received the domain, seed command, audit angle, a safety or ordinary-use focus, exact baseline duplicates and ranked source excerpts from the other registries. The final wave used 32 cross-cutting lenses. These are scoped static reviews. Findings and translated examples can be wrong and require triage. No review is evidence of a successful physical interaction.

A successful exit, completed turn, distinct receipt, exact field set, matching wave and shard, nonempty findings, three distinct example strings and an Indic script example were required. The verifier also rejects duplicate findings. Script checks do not certify fluency. Domain IDs are one-based, shard indices start at zero and wave 33 covers the cross-cutting checks.

Both attempts at wave 3 slot 20 and wave 32 slot 4 failed validation. Two independent reviews assessed the revised tax and emergency code in those slots. Wave 8 slot 20 and wave 32 slot 20 passed on retry. The export contains 1,054 successful CLI reviews and the two independent replacements. The attempts ledger records failures separately from completed reviews. No historical timeouts, partial outputs or worker registrations are included.

| Wave | Scope | Passed | Failed attempts | Timed out |
| ---: | --- | ---: | ---: | ---: |
| 1 | App Launching & Deep Links (240+ Apps) | 32 | 0 | 0 |
| 2 | Voice Typing, Dictation & Field Editing | 32 | 0 | 0 |
| 3 | Instant Math, GST, Discounts & Bill Splits | 32 | 2 | 0 |
| 4 | Unit, Currency, Timezone & Size Conversions | 32 | 0 | 0 |
| 5 | System Navigation, Multi-Window & Gestures | 32 | 0 | 0 |
| 6 | Audio, Media, OTT, Podcasts & Ringer Modes | 32 | 0 | 0 |
| 7 | Alarms, Timers, Stopwatches & World Clock | 32 | 0 | 0 |
| 8 | Contacts, Speakerphone Dialing & Quick Call | 32 | 1 | 0 |
| 9 | WhatsApp, SMS & Multilingual Quick Replies | 32 | 0 | 0 |
| 10 | Quick Settings, Connectivity & Device Diagnostics | 32 | 0 | 0 |
| 11 | Clipboard, Quick Notes & Voice Scratchpad | 32 | 0 | 0 |
| 12 | In-App Voice Control, Theme & Tab Switching | 32 | 0 | 0 |
| 13 | Cloned-Voice SIM & WhatsApp Call Autopilot | 32 | 0 | 0 |
| 14 | OTP, UPI, Checkout & Scam Firewall | 32 | 0 | 0 |
| 15 | Kindle, PDF, Textbook & Web Sentence Explainer | 32 | 0 | 0 |
| 16 | Auto-Snap CameraX Product, Label & How-To Vision | 32 | 0 | 0 |
| 17 | Medicine Strip, Prescription & Health Label Reader | 32 | 0 | 0 |
| 18 | Smart Shopping, Fake-Discount & Offline Market Check | 32 | 0 | 0 |
| 19 | Forgiving Adaptive Gym & Event Schedule Shifter | 32 | 0 | 0 |
| 20 | Hydration, Breathing, Sleep & Recovery Micro-Coach | 32 | 0 | 0 |
| 21 | Deep Focus Blocks, Screen-Time Shield & Task Triage | 32 | 0 | 0 |
| 22 | Role-Model Next-Step Career & Exam Coaching | 32 | 0 | 0 |
| 23 | Free Skill Courses, Study Reminders & Flashcards | 32 | 0 | 0 |
| 24 | Family Circle Check-Ins & Vernacular Audio Postcards | 32 | 0 | 0 |
| 25 | Social Creator Buffer Queue (LinkedIn, X, IG, Shorts) | 32 | 0 | 0 |
| 26 | Indian Rail, Metro, Bus, Cab & Commute Helper | 32 | 0 | 0 |
| 27 | Travel, Weather, Local Places & Turn-by-Turn Maps | 32 | 0 | 0 |
| 28 | Blind & Low-Vision Zero-Touch Screen/Object Reader | 32 | 0 | 0 |
| 29 | Motor, Tremor & One-Handed Effortless Control | 32 | 0 | 0 |
| 30 | Hands-Busy Kitchen, Wet-Hands, Gym & Driving Mode | 32 | 0 | 0 |
| 31 | Elder Care, Calm Pacing & Simple Vernacular Guide | 32 | 0 | 0 |
| 32 | Emergency SOS 112 Safety Prep & Family Check-In | 32 | 3 | 0 |
| 33 | Cross-cutting reviews | 32 | 0 | 0 |
| | **Total** | **1056** | **6** | **0** |

## What overlapped

The old omnichannel generator had 128 seed pairs, 99 distinct literal default commands and 524,288 IDs. It cycled four seeds per domain and changed display text without changing execution. The old overlap test checked labels. A comparison of the source samples below uses lowercase, collapsed spaces and removal of the English wake prefix, trailing punctuation and “for me”. This is a lexical check on displayed examples. It cannot establish that all natural-language intents are semantically disjoint.

| Source samples | Shared | Normalized commands |
| --- | ---: | --- |
| Basic and Touchless | 0 | — |
| Basic and Bixby | 1 | call maa on speaker |
| Basic and Omni | 8 | call maa on speaker, navigate to nearest metro station, open youtube, search earbuds on amazon, set alarm for 6:30 am, turn on flashlight, what is my battery percentage, whatsapp rahul saying reaching in 10 mins |
| Touchless and Bixby | 0 | — |
| Touchless and Omni | 2 | goldy stop, i can't understand this sentence |
| Bixby and Omni | 1 | call maa on speaker |

## Changes tied to the review

- Phone examples and alternative phrasing are excluded from the count. Identical shortcut commands collapse to one result. Launch matching checks complete normalized aliases. Contact calls and clipboard deletion are excluded from one-tap Studio demos.
- Local calculations take precedence over device effects. A wake-prefixed dictation estimate must never type text. A publishing estimate must never create a calendar event. Invalid estimates return guidance.
- Included GST and add-on GST have separate operations. “GST” asks for clarification. The router preflights every step and blocks a mixed payment chain before any local mutation.
- The seven Life, Family and Post surfaces use account-scoped records. Repeated navigation no longer resets progress. User-owned microphone mute is preserved while Goldy's own call lease has stop, failure and timeout handlers.
- The runnable input index uses 32 calculators, each with 16 indexed rates and 1,024 quantities. The shared test parses every display command, recovers its exact index, checks the result and sends it through the local command router without phone side effects. This proves input uniqueness for the enumerated catalog. Equal numerical answers can occur.

## Recheck

Run `python -B tools/verify_goldy_audits.py` against the checkout. The [attempts ledger](subagent_attempts_v5.jsonl) omits provider session identifiers and includes a distinct receipt digest per success. The [iteration log](CODEX_MORNING_ITERATION_LOG.md) records build and device outcomes separately.
