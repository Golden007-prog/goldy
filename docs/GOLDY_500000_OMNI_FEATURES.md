# Goldy 5.0.0 offline input catalog

The original source advertised 524,288 feature IDs. It generated them by combining courtesy prefixes, context suffixes and repeated seed actions. The replacement keeps the ID range and assigns each ID to an executable calculator input. Its 32 tools operate on two positive whole numbers. These are calculation presets, not 524,288 separate capabilities.

## Finding a calculation

In Voice studio, choose **Calculators** to pick a tool, type a quantity and choose a rate. The live result and an example voice command appear together. You can also search by command or by an ID such as `OMNI-000001`. Type an unlisted rate to run a custom calculation. Custom calculations and phone shortcuts do not increase the index size.

Each tool has 16 rate settings. The first column shows the inclusive range of cluster numbers. The rate column gives the first rate, increment and last rate. Each cluster accepts the 1,024 quantities from 1 through 1,024. Examples below come from shared tests and include custom rates.

| Clusters | Tool | Rate range | Example command | Checked result fragment |
| --- | --- | --- | --- | --- |
| 001–016 | App download time | 5 to 80 by 5 mbps | `download 50 mb at 10 mbps` | 40s |
| 017–032 | Dictation time | 60 to 210 by 10 wpm | `dictate 225 words at 150 wpm` | 1m 30s |
| 033–048 | Tax included in a price | 1 to 31 by 2 percent | `extract tax from 1180 rupees at 18 percent` | ₹1000 · included tax ₹180 |
| 049–064 | Pixel width to print size | 60 to 510 by 30 dpi | `print 300 pixels at 150 dpi` | 5.08 cm |
| 065–080 | Home screen layout | 2 to 17 by 1 columns | `arrange 12 apps in 5 columns` | 3 rows · 2 left |
| 081–096 | Audio storage | 32 to 272 by 16 kbps | `store audio 10 minutes at 128 kbps` | 9.6 MB |
| 097–112 | Interval timer length | 2 to 17 by 1 rounds | `repeat 45 seconds for 4 rounds` | 3m |
| 113–128 | Call budget | 10 to 160 by 10 paise per minute | `budget calls 125 minutes at 10 paise per minute` | ₹12.5 |
| 129–144 | Text message segments | 20 to 170 by 10 per message | `segment 161 characters at 160 per message` | 2 messages · 1 left |
| 145–160 | Data allowance | 2 to 32 by 2 days | `spread 15 gb over 30 days` | 500 MB |
| 161–176 | Notes per notebook | 5 to 80 by 5 per notebook | `file 21 notes at 10 per notebook` | 3 notebooks · 1 left |
| 177–192 | Screen density | 50 to 200 by 10 percent | `scale 44 dp at 125 percent` | 55 dp |
| 193–208 | Voice sample size | 8 to 68 by 4 khz | `record mono 12 seconds at 16 khz` | 384 kB |
| 209–224 | Security check schedule | 4 to 64 by 4 weeks | `review access every 7 days for 4 weeks` | 4 checks |
| 225–240 | Reading schedule | 5 to 80 by 5 pages per day | `finish 100 pages at 25 pages per day` | 4 days |
| 241–256 | Photo storage | 1 to 16 by 1 mb each | `store 120 photos at 3 mb each` | 360 MB |
| 257–272 | Enlarge label text | 25 to 400 by 25 percent | `magnify 10 mm by 50 percent` | 15 mm |
| 273–288 | Unit price comparison | 50 to 800 by 50 grams | `compare 200 rupees for 250 grams` | ₹80 per 100 g |
| 289–304 | Workout rest time | 2 to 17 by 1 sets | `rest 20 seconds between 5 sets` | 1m 20s |
| 305–320 | Water bottle refills | 100 to 1600 by 100 ml bottles | `fill 850 ml with 200 ml bottles` | 4 full bottles + 50 ml |
| 321–336 | Focus blocks | 5 to 80 by 5 minute blocks | `focus 65 minutes in 25 minute blocks` | 2 full blocks + 15 min |
| 337–352 | Exam pacing | 15 to 240 by 15 minutes | `pace 60 questions in 90 minutes` | 90 seconds |
| 353–368 | Lesson playback time | 50 to 200 by 10 percent speed | `watch 90 minutes at 150 percent speed` | 1h |
| 369–384 | Family event budget | 100 to 1600 by 100 rupees each | `host 12 guests at 500 rupees each` | ₹6000 |
| 385–400 | Publishing schedule | 1 to 16 by 1 per week | `schedule 12 posts at 5 per week` | 2 full weeks + 2 posts |
| 401–416 | Commute pass break-even | 5 to 80 by 5 rupees per ride | `compare pass 120 rupees against 20 rupees per ride` | 7 rides |
| 417–432 | Fuel needed | 6 to 36 by 2 km per litre | `drive 90 km at 15 km per litre` | 6 litres |
| 433–448 | Read-aloud speed | 1 to 16 by 1 minutes | `narrate 360 words in 3 minutes` | 120 words per minute |
| 449–464 | Switch scanning time | 300 to 1800 by 100 ms each | `scan 5 targets at 500 ms each` | 2.5 seconds |
| 465–480 | Recipe portions | 2 to 17 by 1 people | `portion 500 grams for 4 people` | 125 g |
| 481–496 | Break planning | 1 to 16 by 1 hours | `pause every 15 minutes over 2 hours` | 7 breaks |
| 497–512 | Backup power estimate | 5 to 80 by 5 watts | `power 90 wh at 30 watts` | 3h |

## Verification and limits

For a zero-based tool number, rate slot and one-based quantity, the zero-based index is `(tool * 16 + slot) * 1024 + quantity - 1`. To check for collisions, `OfflinePlanExecutionTest` regenerates each command, parses it and requires that the inverse return its original index. It runs both the calculator and shared local router for every entry and checks that neither the phone executor nor Life storage is called. Distinct inputs may yield identical answers. This check does not simulate the user's microphone, speech recognition or all 232 dialects.

The 512 rows in Supabase are still the original phrase catalog, last checked read-only on 26 December 2026. No production data was replaced. An old phrase ID and a local calculation ID with the same number have different meanings. Do not use a server phrase ID to execute a local calculation without first checking the catalog version.

See [audit results](SUBAGENT_1000_AUDIT_REPORT.md) for cross-registry duplicates and [the run history](CODEX_MORNING_ITERATION_LOG.md) for device coverage.
