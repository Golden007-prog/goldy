# Goldy 5.0.0 • Morning verification

64 focused Gradle checks completed on 26 December 2026. Each row represents a separate test selection and release assembly with a successful exit and an exact match to passing JUnit cases. Related fixes were developed in batches. Gradle reused unchanged outputs. A row does not imply a unique APK or a separate device installation. Physical reviews are recorded separately.

## Combined runs

| Run | Passed | Failed | Timed out | Release |
| --- | ---: | ---: | ---: | --- |
| Working tree baseline | 84 | 0 | 0 | Built |
| First integration | 261 | 0 | 0 | Built |
| Expanded suite | 416 | 1 | 0 | Failed on “tap buy now” because courtesy trimming removed “now” |
| Guard correction | 419 | 0 | 0 | Built, verified v2/v3 signatures and installed |
| First planner and routing review | 487 | 0 | 0 | Built, signed, installed, reduced-motion pass |
| Account and lifecycle review | 502 | 0 | 0 | Built, signed and installed |
| Google OAuth integration | 502 | 0 | 0 | Built, signed and installed with the approved OAuth audience |
| Combined rerun after the focused checks | 502 | 0 | 0 | Successful. Same SHA-256 as the installed APK. |
| Final whitespace cleanup | 502 | 0 | 0 | Successful. v2 and v3 signatures verified. |

## Focused checks

Each result shows passed / failed / timed out and completion time in IST. The checks share test cases with the combined runs. Their counts must not be added to a full-suite total.

| # | Area | Gap found | Change | Tests | Result |
| ---: | --- | --- | --- | --- | --- |
| 1 | Hydration | Opened at 3 without user input | One account ledger now backs taps, voice, signed-in overlay, day rollover and the legacy hydration_glasses key. | `manualAndVoiceHydrationShareStorage`, `waterRolloverIsLocalAndResetsTheLegacyKey` | 2/0/0 · 04:59:47 |
| 2 | Languages | No local water command for the ten requested scripts | Added ten native water command variants and Hinglish. | `nativeWaterCommandsShareCount`, `noisyWakeAndCourtesyAreTrimmed` | 2/0/0 · 05:00:06 |
| 3 | Savings | Opened at ₹2,199, skipped purchases could overflow | Empty month starts at zero. Cash entries, skipped coffee and UI actions share saved_total_inr with overflow and rollover handling. | `savingsAndSkippedPurchaseAddToTheSameTotal`, `savingsOverflowIsRejected`, `monthlySavingsResetAcrossYears` | 3/0/0 · 05:00:25 |
| 4 | Books | Sample books and a fixed length of 220 pages | New reading journal works without a title. A real shelf supports optional page counts, current book selection and end clamping. “Log reading” adds the same ten pages as the button. | `newReaderGetsARealPageLogWithoutInventedBookLength`, `voiceAdvancesTheFirstUnfinishedBook`, `pageCountClampsToTheActualEndOfBook` | 3/0/0 · 05:00:44 |
| 5 | Tasks | Fake checklist disappeared on tab change | Persist additions, mark first open task, list, reopen, delete and guard against code disclosure. | `doneUsesTheFirstOpenTask`, `privateTaskPayloadsAreRefusedBeforeSavingOrSpeaking`, `removingAMiddleTaskDoesNotAliasAnotherRow` | 3/0/0 · 05:01:03 |
| 6 | Gym | Two workouts already complete on every visit | Weekly Monday rollover retains the next split. One completion per date, same-day recovery after a miss, no double count. | `calendarYearBoundaryDoesNotEndAWeekEarly`, `sameDayRecoveryUndoesAMissedWorkout`, `mondayResetsWeeklyCountButContinuesTrainingSplit` | 3/0/0 · 05:01:21 |
| 7 | Skill, focus, events and offers | Counters and boards were temporary or seeded | Persist lesson completions, actual focus minutes, events and offers. Completed-minute totals replace the fake saved time counter. | `focusMinutesAreActualDailyActivity`, `lessonCanBeCompletedAndReopened`, `eventSurvivesLeavingGym`, `priceWatchAloneDoesNotCountAsSaving` | 4/0/0 · 05:01:40 |
| 8 | Home | Static ring percentages | Observe the account ledger on mutation and local date change. Rings follow 10 pages/day, profile workouts/week, monthly savings goal, lesson library, checklist, eight glasses/day, 25 focus minutes/day and active days/week. | `aNewLedgerHasNoInventedActivity`, `streakCountsActiveDatesAndResetsAfterAGap`, `onboardingTargetsDriveActualProgress` | 3/0/0 · 05:01:58 |
| 9 | Account and failures | Existing undated hydration and savings had no owner | Attribute previously saved undated counters to the first signed-in account, current day and current month. Isolate subsequent accounts, refuse malformed state and detect unavailable storage. | `legacyCountersAreAdoptedOnlyOnce`, `malformedLedgerIsNotOverwritten`, `accountSwitchCannotDiscloseAnotherTask` | 3/0/0 · 05:02:17 |
| 10 | Voice chaining | Multiple actions could mutate before a sensitive step | Expose side-effect-free preflight and a single execution ledger for the common router. | `macroPreflightMakesNoWritesWhenTheLastStepIsSensitive`, `aSafeMacroRunsEachActionExactlyOnce` | 2/0/0 · 05:02:36 |
| 11 | Post | Seeded queue and opening Share marked an item published | Persist real content per account, require explicit Mark posted, preserve an original draft on unavailable editing, remove demo fallback input. | `queuedPostsCanBeMarkedAsPostedWithoutLosingText` | 1/0/0 · 05:02:54 |
| 12 | EMI | No monthly repayment calculation | Fixed-rate reducing-balance payment, total interest and principal plus interest, before fees | `emiTotalUsesUnroundedPayment`, `emiInterestFree` | 2/0/0 · 05:03:12 |
| 13 | SIP | No recurring monthly projection | Month-start contributions compounded monthly, estimated gain and invested capital | `sipFirstPaymentEarnsInterest`, `sipProjectedReturns` | 2/0/0 · 05:03:31 |
| 14 | Compound interest | Missing lump-sum projection | Annual compounding and zero-growth handling | `compoundAnnual`, `compoundNoGrowth` | 2/0/0 · 05:03:49 |
| 15 | Finance limits | Invalid amounts and terms could produce meaningless results | Bound inputs, reject incomplete rates, refuse inaccurate projected totals | `sipLargeProjectionRefused`, `emiZeroTerm` | 2/0/0 · 05:04:07 |
| 16 | Scaled numbers | Lakh and crore suffixes were ignored | Expand scaled quantities, English small-number words and native digits | `mixedScales`, `compoundNumberWords`, `gstUsesNativeDigits` | 3/0/0 · 05:04:25 |
| 17 | Money grouping | Arbitrary commas were removed | Validate Indian and western groups | `indianGrouping`, `malformedGroupingIsNotConcatenated` | 2/0/0 · 05:06:23 |
| 18 | Tip and bill split | Trailing tip ignored, fractional headcount accepted | Match complete request, include tip, require integer headcount | `tippedSplit`, `splitWholePeopleOnly` | 2/0/0 · 05:08:29 |
| 19 | Intent precision | Math fragments could preempt other commands | Match whole commands and bound query length | `noPartialMathOnSensitiveText`, `excessiveDigitsDeclined` | 2/0/0 · 05:10:15 |
| 20 | Dates | No countdown | Use the device's local date with leap-day validation | `countdownLocalMidnight`, `countdownLeapYear` | 2/0/0 · 05:11:26 |
| 21 | City clocks | Missing time-zone support | Read system time-zone rules for London, New York, Dubai, Tokyo, Singapore, India and UTC | `londonSummer`, `newYorkWinter` | 2/0/0 · 05:11:43 |
| 22 | IST conversion | Half-hour offsets and midnight rollover | Convert using source date and include both local dates | `midnightIst`, `previousDay` | 2/0/0 · 05:12:01 |
| 23 | Clock changes | Ambiguous and skipped civil times | Detect spring gaps and autumn repeats before converting | `forwardDstGap`, `repeatedHour` | 2/0/0 · 05:14:00 |
| 24 | BMI | No metric BMI | Use cm or explicitly labelled metres and kg | `bmiCmKg`, `bmiZeroHeight` | 2/0/0 · 05:19:25 |
| 25 | Resting energy | No BMR query | Estimate resting energy with explicit inputs and adult study age range | `restingEnergyMale`, `noEnergyEstimateForChild` | 2/0/0 · 05:19:44 |
| 26 | Hydration | No reference target | Give population references for total water from food and drinks under moderate conditions | `waterIncludesFood`, `waterWeightIsNotAPrescription` | 2/0/0 · 05:23:51 |
| 27 | Pace | No workout pace | Seconds per kilometre or mile with minute rollover | `paceKm`, `paceRoundsIntoNextMinute` | 2/0/0 · 05:25:44 |
| 28 | Area | No land or floor units | Square metres and feet, hectares and acres | `squareFeet`, `areaHectares` | 2/0/0 · 05:30:56 |
| 29 | Data | Unit scale ambiguous | Decimal MB/GB and binary MiB/GiB | `storageSmallResult`, `binaryScaleExplicit` | 2/0/0 · 05:31:10 |
| 30 | Speed | Road units unsupported | mph and km/h conversion | `speedKph`, `speedMph` | 2/0/0 · 05:31:26 |
| 31 | Weight and fluid units | Ounce ambiguity | Resolve weight ounces separately from US fluid ounces | `massOunces`, `fluidOuncesStaySeparate` | 2/0/0 · 05:31:44 |
| 32 | Currency | No INR conversion for five travel currencies | Dated AED, SGD, JPY, AUD and CAD estimates in both directions. Retain the three existing USD, EUR and GBP example rates as labelled offline illustrations. | `exchangeEstimateDated`, `noCrossRateWithExampleQuotes` | 2/0/0 · 05:32:03 |
| 33 | Offline random tools | No coin, die or random number | Bound recreational randomness and keep password generation separate | `coinOnlyHeadsOrTails`, `dieBounds`, `randomInclusive` | 3/0/0 · 05:32:18 |
| 34 | Spelling | No phonetic or Morse helper | Restrict payload to short Latin-letter phrases to avoid reading digit codes | `phoneticAlphabet`, `morseWords`, `noNumericMorseForSecrets` | 3/0/0 · 05:32:31 |
| 35 | Voice integration | Wake-word cleaning damaged decimals and spelling | Exercise calculator requests through `BasicActions90kEngine` | `routedEmi`, `routedDecimalCrore`, `routedSpellName` | 3/0/0 · 05:32:46 |
| 36 | Emergency card | No editable details or one-tap dialler | Scope card by user, validate blood group and phone, clear with empty fields, open phone for 112/108/100 | `bloodTypeOnly`, `nativePhoneDigits`, `invalidStoredValueNeverDials`, `shortCodesAreExplicit` | 4/0/0 · 05:32:59 |
| 37 | Travel | Missing offline translations | 12 Indian languages with five English prompts, native translations and right-to-left Urdu | `allLanguagesHaveCompletePhraseSets`, `urduReadsRightToLeft` | 2/0/0 · 05:33:15 |
| 38 | Android reminders | Delayed notifications fired within 15 seconds or immediately | Replace activity callback with inexact one-shot elapsed-realtime alarm and private receiver. Check notifications and channel. Scope saved notes to the active account. | `oneMinuteLastsSixtySeconds`, `thirtyMinutesAreNotCapped`, `nextDayUsesLongArithmetic` | 3/0/0 · 05:33:33 |
| 39 | Reminder privacy | Account changes could expose notifications | Check signed-in owner at delivery, clear visible reminders on account switch, block private codes | `switchedOwnerCannotReceive`, `signedOutUserCannotReceive`, `otpNotPersistedAsReminder` | 3/0/0 · 05:33:51 |
| 40 | Launch catalog | Chrome, Uber and Rapido each occupied two rows. | Merged package aliases, retained variants, indexed complete names. Static scan counted 255 packages, 431 explicit aliases, no duplicate packages or name collisions. | `oneEntryPerPackage`, `allAliasesRoundTripToExpectedPackage` | 2/0/0 · 05:34:09 |
| 41 | Short aliases | Substring and suffix handling let unrelated words become app requests and stripped Whats App. | Exact name and nickname matches, including X, Vi and PW. | `oneAndTwoLetterAliasesRequireExactName`, `suffixAppCanBePartOfTheName`, `noAliasMatchesInsideUnrelatedWords` | 3/0/0 · 05:34:22 |
| 42 | App priority | RAM matched Telegram and Instagram, Google Tasks became a web search. | Used complete RAM requests and exact Google app precedence. | `ramDoesNotStealMessagingOrPhotoApps`, `knownGoogleNamesAreNotWebQueries` | 2/0/0 · 05:34:39 |
| 43 | App coverage | Excel launched Sheets and PowerPoint launched Slides. | Routed Office apps to Microsoft and added Classroom, To Do, Zoho Notebook, Bhashini and RailOne. | `productivityAppsRouteToTheirNamedVendor`, `regionalAppsHaveSeparatePackages` | 2/0/0 · 05:34:56 |
| 44 | Wake normalization | Decimal rates, grouped amounts and embedded Goldy names were stripped. | Preserve numeric separators and restrict mid-utterance wake handling to explicit fillers. | `wakePreservesDecimalAndRate`, `wakePreservesIndianAndInternationalGroupings`, `spellingAndMorseKeepLiteralGoldy` | 3/0/0 · 05:35:12 |
| 45 | Local speech | Indian-script wake words lacked paired native actions. | Added 10 language mappings for time, battery, back, home, torch, books, language, YouTube, WhatsApp, stop and mixed app requests. | `hindiVoiceRoutes`, `odiaVoiceRoutes`, `mixedLanguageAppNamesUseKnownPackages` | 3/0/0 · 05:35:28 |
| 46 | Tap firewall | Workflow and direct controls disagreed on sensitive targets. | Shared policy across parsing and workflow taps, checked formatted and Indic labels and invalid confidence values. | `paymentWordsSurviveFormattingAndInvisibleSeparators`, `protectsSensitiveStepsInEntireUtterance`, `rejectNonFiniteOrOutOfRangeConfidence` | 3/0/0 · 05:35:44 |
| 47 | Privacy | Password nodes could be copied before field checks. Screens and call snippets could echo codes. | Checked Android node metadata, containers, refreshed focus, paste payloads and private fields before editing. Redacted output before clipping, upload and speech. | `fieldMetadataUnderstandsCamelCaseAndResourceIds`, `nativeDecimalDigitsAreMasked`, `repeatedCodesAreAllSuppressed` | 3/0/0 · 05:36:01 |
| 48 | Accessibility | A stale coordinate could tap an unrelated button. | Require a current visible, enabled, checked action node. Use a direct accessible click with no blind coordinate fallback. | `paymentScreenRejectsGenericContinue`, `genericSearchTapStillAllowed` | 2/0/0 · 05:36:17 |
| 49 | Emergency routing | Plain string checks missed native digits and separated codes. | Shared dial-only classifier for 100, 101, 102, 108, 112 and 911. | `emergencyUsesNativeDecimalDigits`, `emergencyHandlesCountryCodeAndPunctuation` | 2/0/0 · 05:36:35 |
| 50 | Call takeover | Notification handling could answer twice and previews unmuted the mic. | Explicit incoming answer action, owner package check, opt-in default, monotonic debounce, read-back verified mute before answer. | `aPreexistingUserMuteIsNeverOverridden`, `duplicateIncomingCallbacksCannotAcquireTwice` | 2/0/0 · 05:36:49 |
| 51 | Call cleanup | Network failures, timeouts and stale callbacks lacked cleanup. | Matching notification removal, SIM idle, listener disconnection and destruction, explicit stop, audio errors and independent 60-second timeout release Goldy's mute. Suppress stale jobs. Retry release failure and alert after failed retries. | `failedReleaseRemainsOwnedForRetry`, `silentReleaseFailureAlsoAllowsRetry`, `repeatedStopAndDestroyAreIdempotent` | 3/0/0 · 05:37:03 |
| 52 | Alarms and timers | Overflow and prefix matching changed the requested duration. | Full-match parser with 1–86,400 second bounds and valid 12- and 24-hour fields. | `timerRejectsOverflowInsteadOfWrapping`, `alarmsRejectInvalidClockFields`, `timerWordsInsideANoteCannotStartAClock` | 3/0/0 · 05:37:21 |
| 53 | Reminder parsing | Invalid explicit delays fell back to fifteen minutes. | Checked conversion, multiplication and unsupported units before creating intents. | `malformedReminderDelaysNeverUseTheDefault`, `reminderAcceptsBothUnitsAndRetainsTheTitle` | 2/0/0 · 05:37:40 |
| 54 | Task literals | An “and” or comma can occur inside a task | Preserve dictated payloads as a single unit | `macroPreservesTaskTitle`, `macroDictationIsLiteral` | 2/0/0 · 05:40:10 |
| 55 | Navigation | Two navigation steps previously discarded one route | Apply routes in order and return one response | `macroThemeThenBooks`, `macroCommasAndWakeWord` | 2/0/0 · 05:40:27 |
| 56 | Timer and priority mode | Two steps competed for one intent | Preflight timer and Do Not Disturb and ask for special access if necessary | `macroTimerAndDnd` | 1/0/0 · 05:40:45 |
| 57 | Macro boundaries | Unsupported or sensitive steps could follow a change | Preflight all steps, reject calls and stop before doing work | `macroCannotCall`, `macroRejectsUnknownStep`, `macroStopsFirst`, `macroLengthBound` | 4/0/0 · 05:41:03 |
| 58 | Password privacy | Secrets must stay out of transcripts and history | Open a temporary local sheet on explicit request | `privateGeneratorNeverReturnsSecret` | 1/0/0 · 05:41:20 |
| 59 | Voice level | Decorative amplitude ignored input | Reuse measured PCM amplitude, signed conversion and reset | `micLevelFollowsSignedSamplesAndResets` | 1/0/0 · 05:41:38 |
| 60 | Executable presets | Prefix permutations repeated the same default command | Round-trip and execute all 524,288 indexed inputs | `everyIndexedCommandRoundTripsAndRuns`, `allRateVariantsUseTheLocalRouter` | 2/0/0 · 05:42:00 |
| 61 | Omni search | Search allocated a feature per candidate and had no bound for negative limits | Cache representative matches, exact lookup and safe limits | `searchAverageUnderTwoMilliseconds`, `emptyLimitIsSafe`, `searchExactPresets` | 3/0/0 · 05:42:18 |
| 62 | Planner arithmetic | Incorrect unit factors or final breaks could alter estimates | Test download, workout, reading and backup power formulas | `downloadUsesMegabits`, `workoutExcludesFinalRest`, `readingRoundsUp`, `powerHasUnits` | 4/0/0 · 05:42:35 |
| 63 | Multilingual stress | Noisy mixed-language boundaries could crash local routing | Exercise 5,000 input combinations through the router and search | `fuzzyBoundariesAndLanguages` | 1/0/0 · 05:42:53 |
| 64 | Guard stress | Payments could appear before or after a permitted step | Preflight 5,000 adversarial sequences and check bank code masking | `paymentAndOtpFuzzNeverExecutesAnyStep` | 1/0/0 · 05:43:10 |

## Final measurements

The final Gradle run passed 502/502 shared tests, no skips, failures, errors or timeouts. The 64 independent focused runs selected 150 tests cumulatively. Authentication review used three additional successful isolated Android assemblies. The first review APK was rebuilt once because the subsequent normal build cleared the alternate output directory. The release for the real package was installed on the A23. Its SHA-256 is `256fa7a8ce805177acd82400b5e1e4b3013149548b952c5cc73dfbafdd3b1d09`.

The exhaustive check ran all 524,288 indexed commands across 32 tools. After whitespace cleanup, search averaged 26,527 ns (0.026527 ms) across 1,000 warmed JVM queries. A local reading mutation averaged 70,292 ns with in-memory test preferences. Neither timing measures end-to-end speech or physical flash storage. Fuzzing completed 5,000 multilingual/noisy cases and 5,000 guarded chains with bank-code redaction assertions. The [audit ledger](SUBAGENT_1000_AUDIT_REPORT.md) records 1,056 valid reviews, 6 failed attempts and 0 timeouts.

The sign-in-tested release is `build/morning/Goldy-5.0.0-8.apk`. A rebuild after removing two blank Kotlin lines had SHA-256 `54811feb9f427ea7dcd01fb44a7f7cda660b4e9e3bec7c3daab948383e6f7f7a`. Of 570 archive entries, only `classes3.dex` and its baseline profile differed. Android SDK dexdump compared 1,506,202 lines, with 14 source-line markers changed and no other disassembly differences. The verified Google sign-in build was left on the device to avoid interrupting onboarding.

## Device and screen checks

Samsung Galaxy A23 (SM-A235F), Android 14, API 34. Serial RZ8T50YNPMF. Build 8 is version 5.0.0. The release verified with APK Signature Schemes v2 and v3. A SHA-256 comparison of the installed base APK and the local release produced the same digest.

The four screen reviews span successive builds. All 176 original 1080 × 2408 captures were visually inspected, including retries and intermediate screens. The count excludes preview copies and contact sheets. Captures remain in the ignored `build/morning` directory because they contain personal and camera content. Capture used the device PNG file and ADB pull. No account-picker screenshots were taken.

| Review | Captures | Findings and follow-up |
| --- | ---: | --- |
| Initial integration | 36 | Both palettes, Home and EMI, active mic, Voice search and Run, Language, Profile, five Life sections, Family, Post and camera reticle. One camera attempt was a Home screen and was retaken. Found the dock covering rows, a wrapped placeholder and tight breathing text. |
| Layout and recording | 43 | Reserved dock space, shortened search prompt, enlarged the breathing circle and visited each onboarding step without saving. A listening capsule intercepted a tab tap. Recaptured Family and moved foreground status into the app layout. |
| Reduced motion | 41 | Set animator duration scale to 0 during the pass. Verified both palettes, the calculator editor, emergency card, phrasebook, breathing and results. Restored and rechecked 1.0. |
| Final UI pass before client registration | 47 | Repeated tabs and sheets, including setup, in both modes. GST search results now distinguish included and added tax. The inline listening pill left the dock available. A system notification appeared over one setup capture. |
| Other checks | 9 | Initial baseline, a longer camera check, two sign-in screens in an isolated temporary install, and five final account/profile screens. Removed the temporary package. |

## Device limits

- ADB showed Google Play services presenting Goldy’s account picker after **Profile → Switch account → Continue with Google**. No account was chosen by automation. After selection on the phone, the signed app opened onboarding. A read-only provider count showed one recent Google identity sign-in. No account token or account chooser screenshot was collected.
- Typing “Open YouTube for me” brought YouTube to the foreground. Logs showed the same background AudioRecord open through idle use and deliberate handoffs for the manual mic and camera. A wake event showed the listening capsule. End-to-end spoken YouTube recognition and real SIM and WhatsApp takeover were not established.
- The available logcat sample contained 0 AndroidRuntime errors and 0 fatal exceptions. This is scoped to retained logs. The last graphics sample reported 80 janky frames out of 8,478 (0.94%) and a median of 25 ms. The initial sample showed 18.40% jank under a different workload. These samples do not establish sustained 60 fps.
- The A23’s floating system accessibility shortcut can cover the edge of controls. Its cached multicolor icon remained visible after the app’s launcher artwork changed. No accessibility permissions were changed.
- The in-app Camera button reached the non-exported CameraX activity, and a live scene was visible in the first review. Several later previews were black even with CameraX reporting STREAMING. The reticle and controls were visible. Image explanation and upload were deliberately not invoked during this review.
- No emergency call, payment, real voice clone, outbound email, message, public post or cloud profile change was used for testing. Windows did not build or run the iOS target. Android reminder delivery under sleep and native-speaker review of all 60 travel translations remain open.

## Sign-in deployment

Google Cloud project `goldy-518810` contains the web and signed Android clients. The Supabase provider was saved and reopened with the web audience first, both client IDs present, nonce checks enabled and accounts without email disabled. The public auth settings endpoint reported Google enabled. No provider secret is stored in this checkout.

Production source was version 6. The sign-in handler, its dependencies and type annotations were applied to that source to preserve unrelated deployed behavior. The deployed `skydive-router` version 7 was ACTIVE, its source matched the tested deployment, and its health request returned HTTP 200. The local checkout and production retain their prior differences outside authentication. The server rejects unverified email-only requests and checks Google's signed subject, expiry, audience, verified email and challenge nonce before session exchange.

The earlier offline router suite passed 13/13 before nonce coverage. The revised suite passed 18/18 in the checkout and 18/18 against the deployment candidate, with 0 failures and 0 timeouts on both. Those are the same cases. An initial candidate applied two type annotations to unrelated response objects and failed type checking before any tests ran. Narrowing the annotations resolved all 11 diagnostics. No production request was used to test invalid credentials. Email delivery requires the Supabase email templates to include the manual code and remains untested.

## Further work

Repeat the camera check on a well-lit, unobstructed lens. Profile frame times through a controlled Android benchmark, test call release on a consented test call, and run iOS on a Mac. Keep server phrase IDs and device calculation IDs separate until the catalog version is explicit.


## Implementation references

- Payment and annuity timing follow the [PMT conventions](https://support.microsoft.com/en-us/excel/functions/pmt-function) and [FV conventions](https://support.microsoft.com/en-us/excel/functions/fv-function). The [SEC calculator](https://www.investor.gov/financial-tools-calculators/calculators/compound-interest-calculator) distinguishes initial sums from recurring contributions.
- New exchange estimates use the [Central Bank of the UAE table](https://centralbank.ae/umbraco/Surface/Exchange/GetExchangeRateAllCurrency) captured 25 December 2026, with each AED quote divided by the AED/INR quote.
- BMI uses the [CDC metric formula](https://www.cdc.gov/growth-chart-training/hcp/using-bmi/calculating-bmi.html). Resting energy uses [Mifflin and colleagues](https://pubmed.ncbi.nlm.nih.gov/2305711/). Total water references follow [EFSA](https://www.efsa.europa.eu/sites/default/files/2017_09_DRVs_summary_report.pdf#page=20).
- Letter codes use [NATO](https://www.nato.int/nato_static_fl2014/assets/pdf/pdf_2018_01/20180111_nato-alphabet-sign-signal.pdf) and [ITU](https://www.itu.int/rec/R-REC-M.1677/en) alphabets.
- Emergency numbers were checked against [India's official tourism portal](https://www.incredibleindia.gov.in/en/emergency). Android scheduling follows [Android alarm guidance](https://developer.android.com/develop/background-work/services/alarms).

The native credential request follows [Android’s Google sign-in guide](https://developer.android.com/identity/sign-in/credential-manager-siwg-implementation). The server follows [Google token validation](https://developers.google.com/identity/openid-connect/openid-connect#validatinganidtoken) and [Supabase Google sign-in](https://supabase.com/docs/guides/auth/social-login/auth-google). Manual email codes require the [Supabase code template](https://supabase.com/docs/guides/auth/auth-email-passwordless).

## Android 5.2.0 follow-up · 26 December 2026

These are build attempts for the subsequent voice and camera requests. They are separate from the original iteration and audit counts. No new audit shards are claimed.

| Build log | Change | Shared passed / failed / timed out | Android passed / failed / timed out | Build result |
| --- | --- | --- | --- | --- |
| native | Stock camera handoff and speech dispatch | 634 / 0 / 0 | Not run | Passed. Superseded by live view. |
| coach | Interactive routines and account renewal | Not run | Not run | Compose key import missing. Qualified the call. |
| coach2 | New wake types | No completed suite | No completed suite | Android compiled against an earlier shared output during edits. Rebuilt both. |
| live1 | Window-scoped live questions | No completed suite | No completed suite | Qualified audio coordinator reference in overlay. |
| live2 | Live view and conversation tests | 672 / 1 / 0 | 8 / 0 / 0 | The Coach prompt contained “up I”, interpreted as UPI. Reworded the prompt and kept the safety filter. |
| live3 | Corrected guide and simplified camera entry | 673 / 0 / 0 | 8 / 0 / 0 | Passed and installed on A23. |
| motion | Shorter drawing path and manual wake follow-up | 673 / 0 / 0 | 8 / 0 / 0 | Passed. The first install selected the prior candidate, caught by the checksum comparison before publication. |

The combined offline Deno run passed 86 / 0 / 0. All 4,200 goal-tool requests passed the dispatch and privacy checks. Deno and JVM runs are separate. Repeated runs are not additional test cases. See [5.2.0 evidence](GOLDY_5_2_RELEASE.md).

The corrected install, published file and public checksum matched the final build on the A23. Twenty screenshots were inspected across candidates. The release warm Home sample showed 41 janky frames out of 1,326. Retained AndroidRuntime logs contained zero Goldy crashes at verification. After explicit approval, the steady foreground microphone was enabled with mixed-language recognition. One open, zero closes and zero recording errors were observed during the initial check.

## Android 5.2.1 · Answer quality

| Run | Change | Shared passed / failed / timed out | Android passed / failed / timed out | Outcome |
| --- | --- | --- | --- | --- |
| checks | Local clock, unified answer path and improved speech | Not completed | Not run | The Android caller exposed a shared date-time dependency. Added a string-only entry point. |
| checks2 | Clock dispatch through the shared bridge | 689 / 1 / 0 | 8 / 0 / 0 | The comma in “Hey, Goldy” broke the wake prefix. Normalised the pause before matching. |
| final | Punctuated wake phrase and clock variants | 690 / 0 / 0 | 8 / 0 / 0 | Signed build 12 passed and was installed on the A23. |

Deno passed 101 / 0 / 0, including 44 router tests repeated against the drift-preserving production candidate. A separate focused JVM check went from 361 / 5 / 0 to 366 / 0 / 0 after restoring the Where Is My Train alias and fixing the test harness classpath. These checks overlap the final suite. The live router was read back at version 9. Device checks compared three typed requests to the A23 clock. The initial tap hit the device’s floating accessibility shortcut. Dismissing the keyboard before Send allowed the exact comparisons without changing the system shortcut. See [the release record](GOLDY_5_2_1_RELEASE.md).

Build 13 (5.2.2) addressed Samsung TTS regional voice selection. The voicefix run passed 690 shared and 8 Android tests, 0 failures and 0 timeouts. The A23 clock matched at 07:40 and both TTS callbacks and Android audio events confirmed playback. The installed and downloaded APKs matched. See [release evidence](GOLDY_5_2_1_RELEASE.md).

## 5.3.0 • 26–27 December 2026

The earlier timed run was interrupted. This release continued under the later requests. Run counts below are independent checkpoints, not additive.

| Checkpoint | Shared passed / failed / timed out | Android passed / failed / timed out | Finding |
| --- | --- | --- | --- |
| starterCore | 708 / 2 / 0 | 8 / 0 / 0 | Reworded the private-code collision and recognised plural workouts. |
| weekUI | 723 / 0 / 0 | 8 / 0 / 0 | Integrated weekly review and adaptive wake setup. |
| guard | 766 / 0 / 0 | 19 / 0 / 0 | Added the on-device encoder and a mixed-speaker check. |
| validation | 766 / 0 / 0 | 21 / 0 / 0 | Tested both ends of short handoffs. |
| complete53 | No completed suite | No completed suite | The Snapchat command enum was internal to the shared module. Made its command and route public. |
| full53b | 820 / 0 / 0 | 31 / 0 / 0 | Integrated app shortcuts, private streaks, important alerts, Cowork and spoken practice. |

Earlier Deno runs passed 144 with 1 failed, then 146/146 and 171/171. The final combined suite passed 172/172 with zero timeouts. The first four-voice A23 test accepted 9/12 matching, 3/36 other and 1/12 switched voices. A stricter candidate accepted only 14/24 matching requests. Duration-specific enrollment and longer windows recovered 18/24 with no accepted wrong or switched voices in the same eight-voice calibration set. [Release evidence](GOLDY_5_3_RELEASE.md) records limitations and deployment.

## 5.4.0 • Android build 15

The run names below identify separate cached Gradle invocations on Windows. Results are passed / failed / timed out. A build blocked before tests contributes no passing tests.

| Run | Shared | Android | Finding and change |
| --- | --- | --- | --- |
| first54 | 841 / 0 / 0 | 45 / 0 / 0 | Added early paired wake, upload trimming, enrollment retries and an in-memory streak card. Ran separate speaker instrumentation on the A23. |
| integrate54 | No completed suite | No completed suite | A Windows process held the runtime JAR during bundling. Isolated the compiler checks. |
| retry54 | No completed suite | No completed suite | Bengali suffixes were parsed as variable names. Braced the spoken alert counts. |
| weekly54 | 863 / 0 / 0 | 45 / 0 / 0 | Goal planning, alert expiry and 70 draft formats. Isolated plan tests first passed 8 with 1 failure. Rephrased 50 safety collisions and passed all 9. |
| candidate54 | 868 / 0 / 0 | 45 / 0 / 0 | Added mixed-language task and study requests, local clock replies and plan ordering across clock edits. |
| final54 | 869 / 0 / 0 | 45 / 0 / 0 | An expired session left the draft button unavailable. Added explicit sign-in and local writing. Tested that only a catalog choice can be resumed. |
| apk54 | 869 / 0 / 0 | 45 / 0 / 0 | Updated Voice settings after A23 review, kept the entire switch row tappable, removed stale replies when paused and rebuilt the signed APK. |

All seven offline edge suites passed 176 / 0 / 0. The three workstreams covered speaker performance and drafts, streaks and camera safety, and study handoffs and alert expiry. These were separate from the previously verified 1,056 audit records. See the [5.4.0 release evidence](GOLDY_5_4_RELEASE.md) for device results and limits.

## 5.4.1 • Android build 16

Runs below used cached Gradle 8.12. Counts show passes, failures and timeouts for each run separately. A completed test can still expose poor recognition. The device acceptance data is listed separately from test passes.

| Run | Shared | Android | Findings and changes |
| --- | --- | --- | --- |
| voice1 | 872 / 0 / 0 | 54 / 0 / 0 | Reduced redundant speaker windows, checked for simultaneous speech and prefetched the model. The A23 accepted 0/720 other-speaker commands but 2/16 quieter overlaps. The first wake setup failed on all four additional voices. |
| voice2 | 878 / 0 / 0 | 60 / 0 / 0 | Added local rehearsal, cancellation tests and priority for isolated paired wake checks while the network is busy. |
| reliable | 880 / 0 / 0 | 61 / 0 / 0 | Smoothed wake contours, preserved earlier pair formats and separated wake thresholds from command thresholds. A23 setup passed 4/8 within three recordings. Four direct checks and three streamed checks matched. The separate desktop replay found one pair of voices confused across 16 transformations. |
| ship | 882 / 0 / 0 | 61 / 0 / 0 | Added a second full-band comparison to veto ambiguous wake matches at setup and runtime. Replayed all 2,508 transformed other-speaker trials with 0 joint accepts. The A23 enrolled 6/8 short phrases, but only 2 of those 6 matched segmented audio. Held the release. |
| live | 882 / 0 / 0 | 62 / 0 / 0 | Rechecked marginal short-phrase identity on a half-frame offset. Accounted for timing variations between two different recordings. Applied both checks to the transformed replay with 197/228 owner and 0/2,508 other-speaker accepts. On the A23, 7/8 enrolled, 6/7 matched streaming audio and 0/133 other voices woke Goldy. |

One isolated alignment experiment passed 32 of 33 checks and failed the full-band veto test, with zero timeouts. It was discarded. The revised matcher passed all 33 focused checks, retaining the negative test. The A23 screen review covered nine captures, including eight on the published build. The unchanged backend passed 176 / 0 / 0 offline tests. The final shared suite measured 10,050 ns mean across 1,000 Omni queries on the host JVM. [Release notes and A23 limitations](GOLDY_5_4_1_RELEASE.md) distinguish the synthetic voice settings, correlated trials, speaker verification and paired phrase recognition.
