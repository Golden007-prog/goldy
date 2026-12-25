# Goldy Skydive v2.0 Design System (`DESIGN.md`)

**Stitch Project:** `projects/11678866716931177489`
**Target Surface:** Native Kotlin Multiplatform Mobile App — Android (`in.goldenskaraoke.sankalp`) & iOS (`in.goldenskaraoke.sankalp.ios`). Portal gateway only at `https://goldenskaraoke.in`.

## 1. Visual & Motion Identity (Grounded in Reference Images & Videos)

1. **Obsidian & Sapphire Atmospheric Glass** (`#06080F` -> `#091229` -> `#06080F`), smoked frosted glass (`rgba(14,19,32,0.76)`), and `1.dp` Aura gradient hairline rim (`#38BDF8` -> `#818CF8` -> `#FBBF24`).
2. **Alabaster / Pearl Reader Atmosphere** (`#F7F7FA` / `#F4F4F2` with `#0F172A` ink and `#FFFFFF` cards) for Zero-Touch PDF reading and daytime rhythm checks.
3. **Signature Motion System**:
   - Undulating 4-layer glowing sine-wave acoustic ribbons + breathing multi-halo 8-Ring Orb + rolling tabular integer `%` counter (`GoldyLivingOrbHero`).
   - Expanding `360ms` circular iris reveal transition on destination/atmosphere switches (`CircularIrisTransitionBox`).
   - Translucent `#222634` floating capsule bottom dock where the active tab expands with spring physics into a crisp `#FFFFFF` inner pill (`[Icon] Label`), paired beside a detached pulsing circular Mic FAB (`GoldyFloatingPillDock`).
   - Notched curved bottom action dock with semicircular top-center concave cutout cradling a status shield badge + animated `>>>` chevron shimmer (`GoldyNotchedActionDock`).
   - Rotating 4-petal geometric thinking bloom spinner (`FourPetalThinkingSpinner`) & sleek dark charcoal Bulbul audio playback waveform pill (`BulbulWaveformPill`).
4. **Minimal-Optimal System Overlay (`SkydiveOverlayService`)**:
   - **Dormant State**: Razor-thin `2.5dp` animated gradient `AmbientEdgeGlowBar` (`FLAG_NOT_FOCUSABLE | FLAG_NOT_TOUCHABLE` = 0% screen obstruction) + tiny `72dp × 10dp` micro-handle.
   - **Active State**: Gliding `26dp`-radius smoked-glass `GoldyAmbientCapsule` with live waveform bars, `6s` auto-fade, `350ms` cyan touch ripple, warm gold `PAYMENT_GUARD_STOP` ring, and `0ms` double-tap emergency stop.

## 2. Three Flagship Engines & 1,040 Ambient Background Workflows

- **Engine A — Zero-Touch PDF Sentence & Word Detector (`W-0001`..`W-0130`)**: Halos both target word and full surrounding sentence, explains contextually in mother tongue (`105B` + `Mayura`), whispers via `Bulbul v4-flash`.
- **Engine B — Cross-App Co-Pilot (`W-0521` BookMyShow, `W-0261` Swiggy Surge Guard, IRCTC, Namma Yatri, DigiLocker)**: Supervised Observe-Decide-Act loop with hard `PAYMENT_GUARD_STOP` before Pay/UPI/OTP.
- **Engine C — Bilingual Incoming-Call Screening & Busy Relay (`W-0750` & `W-0752`)**: `CallScreeningService` + 1-tap simulated call demo, `Sarvam LID` language detection, elder honorifics (`Apni/Aap/Neenga`), courteous AI disclosure, and zero-OTP scam firewall.
- **Complete 1,040-Workflow Registry (`public.workflow_registry` + `Catalog1040.kt`)**: 130 unique workflows × 8 equal tracks (`W-0001` to `W-1040`).

## 3. Contrast Floor & Accessibility

- `#F8FAFC` on `#06080F`: > 18:1.
- `#CBD5E1` on `#0E1320`: > 11.4:1.
- `#0F172A` on `#F7F7FA`: > 16.5:1.
- `#475569` on `#F7F7FA`: > 7.1:1.
- RTL bidi isolation for Urdu (`ur-IN`), Kashmiri (`ks-IN`), and Sindhi (`sd-IN`).
