# Goldy 5.5.0 · Android build 17 voice evaluation

**Hold for review.** The stricter command-window rule closes a reproducible decision error. A high score can no longer compensate for an individual window below the normal acceptance floor. The synthetic mixture tests still found accepted overlaps. The change does not demonstrate improved room accuracy.

The same [JVM harness](../tools/SpeakerReplay.java) ran against the production signal and speaker classes from 5.4.1 build 16 and the candidate on this Debian host. It uses FFmpeg 7.1.5, Flite 2.2-7, ONNX Runtime 1.23.2, JDK 17 and the existing model. See [reproduction and scope](GOLDY_CLOUD.md). The second set holds out synthesis parameters and command phrases. It does not hold out human identities. Five settings use four underlying synthetic sources. The first pass uses five original settings. The second uses rate factors 0.945, 1.045, 1.055, 0.96 and 0.96 for slt, rms, awb, kal and kal16 respectively. Enrollment always uses a different passage. No recordings were retained.

## Accepted trials

Counts show decisions out of attempts. Acceptance of a different speaker or mixed recording is undesirable. The two sample rates of the same kal speaker are shown separately. Each speech condition uses four commands per setting. Each isolated wake uses ten correlated frame offsets. Do not combine these figures with unit-test totals.

| Condition | Development 16 | Development 17 | Held-out 16 | Held-out 17 |
| --- | --- | --- | --- | --- |
| Profile enrollment | 5/5 | 5/5 | 5/5 | 5/5 |
| Two distinct wake setup utterances | 5/5 | 5/5 | 5/5 | 5/5 |
| Stop setup | 5/5 | 5/5 | 5/5 | 5/5 |
| Stop given setup | 5/5 | 5/5 | 5/5 | 5/5 |
| Clean command | 19/20 | 19/20 | 12/20 | 12/20 |
| Quiet, 20% amplitude | 14/20 | 14/20 | 12/20 | 12/20 |
| 80 ms reflection | 17/20 | 16/20 | 8/20 | 7/20 |
| Slower and lower pitch | 1/20 | 1/20 | 5/20 | 4/20 |
| Faster and higher pitch | 7/20 | 6/20 | 4/20 | 4/20 |
| Slower tempo | 17/20 | 17/20 | 13/20 | 12/20 |
| Faster tempo | 18/20 | 18/20 | 11/20 | 11/20 |
| Fan tone | 18/20 | 18/20 | 12/20 | 12/20 |
| Other synthetic speaker | 0/18 | 0/18 | 0/18 | 0/18 |
| Changed speaker after wake | 0/18 | 0/18 | 0/18 | 0/18 |
| Two speakers, unit gains | 4/18 | 4/18 | 1/18 | 1/18 |
| Second speaker at half gain | 6/18 | 6/18 | 4/18 | 4/18 |
| Same voice at another sample rate | 2/2 | 2/2 | 0/2 | 0/2 |
| Isolated wake given setup | 45/50 | 45/50 | 50/50 | 50/50 |
| Isolated wake including setup failures | 45/50 | 45/50 | 50/50 | 50/50 |
| Streaming wake | 50/50 | 50/50 | 50/50 | 50/50 |
| Early at two quiet frames, of streamed accepts | 50/50 | 50/50 | 50/50 | 50/50 |
| Other speaker as wake | 0/180 | 0/180 | 0/180 | 0/180 |
| Noise as wake | 0/5 | 0/5 | 0/5 | 0/5 |
| Stop as wake | 0/5 | 0/5 | 0/5 | 0/5 |
| Wrong words as wake | 0/20 | 0/20 | 0/20 | 0/20 |
| Wake with appended speech | 0/5 | 0/5 | 0/5 | 0/5 |

The command decisions rejected 6/20 quieter development clips and 8/20 quieter held-out clips under both builds. No age-labelled voices were available. The candidate rejected one additional echo, one additional lower-pitch and one additional slower-tempo example on the held-out settings. We retained the strict per-window floor to prevent a weak segment borrowing a strong match. We did not adjust it against these results. No measured improvement in mixture rejection or wake acceptance is claimed. A trial with an extra 10 ms overlap-analysis offset had no development benefit and was not included.

## Host measurements

Milliseconds from monotonic time, p50 / p95 / maximum for each warmed stage. The session row has one cold measurement per process. Command time covers the complete decision, including rejects. Phrase timing includes unsuccessful comparisons. The timings exclude recognition services, queueing, audio playback, model download and device UI. A small number of correlated samples and changing Cloud load make single-run speed differences inconclusive.

| Condition | Development 16 | Development 17 | Held-out 16 | Held-out 17 |
| --- | --- | --- | --- | --- |
| Cold session creation | 767.89 | 536.36 | 285.49 | 299.66 |
| Clean command gate | 52.61 / 239.15 / 283.89 | 47.06 / 193.25 / 252.64 | 47.54 / 188.25 / 202.26 | 38.77 / 179.55 / 182.43 |
| Phrase comparison | 1.01 / 2.78 / 17.68 | 0.88 / 1.53 / 3.81 | 0.96 / 2.60 / 4.50 | 0.89 / 1.90 / 9.51 |
| Short speaker check | 34.12 / 62.62 / 135.76 | 32.59 / 38.25 / 43.24 | 36.56 / 53.00 / 104.05 | 30.85 / 39.78 / 46.55 |

The queue tests use injected times. No runtime p95 for queueing, network transcription, the first audible reply or a physical phone was measured. The paired early wake can reuse the exact local pattern decision for the returned buffer. It still rechecks the active pattern, consent and speaker. The listener retains the 420 ms echo guard. Two quiet frames count as a 200 ms simulated pause, not end-to-end response time.

## Reproducibility

The ordered synthesized inputs matched between builds. The seed for the background probe is 81173 plus the voice index.

- Development SHA-256 `c6458badf51d05b286722b3d0e8fee6d1cc116aec8553eab0f5a8448a9fd6a43`
- Held-out SHA-256 `adec18de6500e772e09bd500c8914ec6f1146dd01b419c4d2c1b1074feaa12b8`
