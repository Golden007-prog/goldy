# Goldy Cursor on Android

## Start and stop

1. Open **Voice → Cursor → Start practice**. Type the sample commands or use the lesson buttons. Practice changes only sample data. It needs no microphone or screen-control permission.
2. Turn on **Goldy Cursor** to use the pointer in Goldy. It starts in Guide for this account. Inside Goldy, named controls are registered by the app. Select **Pointer and feedback** for Arrow, Dot, Large or Ring, Slow, Balanced or Fast travel, reduced motion, stronger outlines, white captions, touch feedback, text or voice hints, Bengali explanations and point-first mode.
3. For speech, set up your owner voice and start hands-free listening. In Wake first, say “Hey Goldy”, wait for the chime, then give the request. Every hands-free command or short follow-up needs its own full voice check. Accepted command audio may go online for transcription. **Test my voice** and the wake rehearsal are separate private checks. The pointer can only highlight those controls.
4. Other apps start off. Choose each app separately. To use voice outside Goldy, allow Android Accessibility, display over other apps and hands-free listening. Cursor uses control information to draw a touch-through pointer. It never takes a screenshot or sends a window tree. Guide waits for you. **Direct commands** separately allows named navigation controls. Keep Direct off until the desired app layout has been checked.
5. “Hide the cursor” clears the selection. “I’ll take over” cancels the interaction and leaves listening preferences alone. “Goldy stop” or **Voice → Stop** also pauses listening and replies. To start again use a fresh request. Touching Goldy yields before touch delivery. Android does not report every external touch. A click, focus change, scroll or reported interaction can dismiss the pointer. A changed screen needs a new selection.
6. Disable a specific app or turn off **Goldy Cursor** to remove all app grants. **Forget cursor settings** also resets the appearance. Revoke Android access under **Voice → Cursor → Manage Accessibility** and **Manage display over apps**, or directly in Android Settings. Revoking system access can affect other Goldy controls.

## Five requests

| Say or type | Expected behavior |
| --- | --- |
| “Hey Goldy, show the cursor” | Shows a center tip on an eligible screen. No action runs. |
| “Point to Search” | On Home, points at Ask Goldy. In practice, labels two Search controls and asks which one. |
| “A little left” | From the Home field, selects the nearest safe control on the physical left. In a narrow left-to-right layout this is usually Home. |
| “Tap that” | Guide waits for touch. Direct requests one eligible action if the selected control is still current. |
| “Where is Test my voice?” | Points to the visible button under My voice or explains where to find it. Recording always requires the person to press the button. |

## Capabilities and verification

No emulator or phone was used for these cursor checks. No version of YouTube or Maps has been live-verified. An Android action request alone cannot prove a control responded. **Core** below means the shared parser and policy in `CursorControls.kt` and `CursorPolicy.kt`. **Adapter** means `GoldyCursor.kt`, `CursorNodes.kt` and `CursorPointer.kt`. **Replay** means `CursorSessionTest`, **Controls** means `CursorControlsTest`, **Names** means `CursorNodePolicyTest`.

| Capability and example | Existing entry and Android implementation | Consent and safety boundary | Fallback | Verification |
| --- | --- | --- | --- | --- |
| New lesson, “Show the cursor” | Voice opens `CursorPracticeSheet` and `CursorPractice` | Local sample only, no permission for touch or typing | Use lesson buttons | Separate practice test suite. Android rendering pending |
| New in-app pointer, “Point to Voice” | Home and Voice route through `PhoneVoiceController`, Core and Compose `CursorAnchors` | Per-account opt-in. Visible named controls only | Name a visible item or tap it | Controls and Replay passed. Live geometry pending |
| New coach link, “Show me how to teach Hey Goldy” | `WakeSetup` and `VoiceCoach` expose guide-only anchors | Never starts recording, grants permission, or changes a profile | Set up My voice first and scroll to Offline wake phrase under Hands-free | Replay passed |
| New targeting, “The second one”, “No, the one above” | Core orders exact matches by geometry, shows up to nine numbered choices, and accepts corrections | A number selects without clicking. Expiry, window or control changes revoke choices | Repeat the label | Controls and Replay passed for synthetic RTL and LTR layouts |
| New motion, “Keep moving down right”, “Freeze” | Core and `CursorGeometry` handle eight directions, amounts, corners, center, park and halfway up. Adapter glides from the drawn tip, bounded to 1.4 seconds of nominal travel | Visual only. System animation scale applies. Reduced motion snaps | A named target is needed to activate | Host geometry passed. Android movement and timing pending |
| New grid, “Show grid”, “২” | Nested 3 × 3 cells share the tip’s physical coordinate space | Subdivisions never produce actionable controls | Point by name | Replay passed for synthetic 1080 × 2408 geometry with insets |
| New temporary marks, “Circle it”, “Show where to swipe” | Adapter draws outlines, badges, captions, arrows, movement trails and short pulses | Temporary, no click authority. No image capture | Clear that note, hide or take over | Replay passed for visual intents. Visual alignment and haptics pending |
| Improved voice handoff, “I’ll take over”, “Goldy stop” | Existing `GoldyTouchlessVoiceEngine`, `MainActivity`, `SkydiveOverlayService`, new revision and short cursor turn | Verified speech only. Stop invalidates pending work | Use the visible Stop control | Replay checks cancellation. See integrated command-capture tests |
| New external guidance and Direct, “Tap Search” | Existing accessibility service plus Adapter. Exact package, resource, class, accessible label and semantic click | Explicit app choice, preinstalled YouTube or Maps on a single-profile device, focused window, Direct opt-in for action. No arbitrary coordinates or model-proposed clicks | Manual when missing, protected, obscured, ambiguous or changed | Names passed on synthetic metadata only. Live compatibility unverified |
| New test-app editing, “Type photosynthesis”, “Replace it with plant respiration” | Same-signed debug-only [Cursor test lab 1.0](GOLDY_CURSOR_FIXTURE.md) and `CursorFixtureActions` | Explicit Debug app Direct. A verified focused ordinary editor must still contain the expected draft. No clipboard or IME submission | Leave text untouched when editing is uncertain | Replay checks effect requests and evidence. No cross-app Android run |
| New test-app results, “Search now”, “Scroll down a little”, “Show me the second result”, “Open that result” | Adapter and `CursorEvidence` require an explicit Find action, a unique semantic list and fresh row identity | Same-signed fixture only. At most one action, then bounded checks for focus, draft, list movement or detail heading | Wait and inspect if result cannot be confirmed | Replay passed for synthetic snapshots. Android result delivery pending |
| Improved list navigation, “Scroll down” | `NativeListScroll` uses a single supported semantic action | Needs Direct on one approved list. Cannot scroll uncertain panes | Scroll by hand | See native policy tests. Actual movement pending |
| New local help, “What does this do?”, “Read the options” | Core explains fixed control roles and reads known names. “Where do I make the letters bigger?” gives a settings route | No arbitrary screen text, provider request or settings change | Ask about a visible control or navigate manually | Replay passed for Search. Bengali explanations are optional |
| New in-app destinations, “Point to Coach”, “Point to Important alerts” | `GoalsAndRoutines`, `WeeklyGoalSheet`, `ImportantSheet` and Voice tabs | Exposes only visible navigation. Account settings and all corrections remain manual | Goals or Voice → Tools | Compose registration implemented. No Android UI run |
| Existing app navigation, “Open YouTube”, “Go back” | Existing native app and global actions remain separate from cursor targeting | Existing permission and foreground guards. A navigation request grants no click | Confirm the destination yourself | No live package-transition evidence |
| Platform restrictions, “Long press”, “Double tap it”, “Zoom in”, “Drag” | Android adapter declines unverified gestures. Existing camera and Snapchat code remains separate | No coordinate fallback, synthetic taps, shutter, payment, permission, send or publish actions | Operate the control personally. iPhone gives manual guidance | Direct policy tests. Broad gesture support remains incomplete |

## Local drafts and entry points

When Goldy Direct is enabled, point to **Search** on Home and say **Tap that**. Only an empty, focused Ask box can start a 15-second draft. Try **Type photosynthesis**, **Replace it with plant respiration** and **Undo my last edit**. A change of account, layout identity, permission, focus, or manual input invalidates the draft controls. The physical Send button remains yours. The draft guard tests use fake fields and compare the exact prior text, including a manual-edit race. Actual Android keyboard behavior still needs a device check.

The notification, launcher shortcut and optional Quick Settings tile open the visible Cursor settings page. They cannot grant access or start a recording. On the floating control, **Goldy** opens the menu, **Type** accepts a pointing request, **Finish** dismisses the keyboard and **Point** resolves fresh controls. This typed path cannot activate them. Drag the handle to move it. **Mute** turns off listening until an explicit restart. **Minimize** collapses the controls and leaves **Stop** available. Cancel task removes the selection and pending reply. The separate drawing layer never accepts touches. The overlay is positioned away from the selected item when possible. Check actual OEM insets and gesture behavior before enabling broader support.

Inside **Start practice**, try the seven optional exercises for messages, prices, travel, study, work, gestures and large text. These use fictional examples and no online accounts. For real supplied prices, try “Compare online 500 plus delivery 40 versus local 520” in Home. The answer uses the Money screen arithmetic and has no shopping or payment capability.

## Safety and limitations

- A highlight expires in 15 seconds. Generation changes drop delayed commands and receipt callbacks. The Android event listener is already shared with other app features. Cursor does not read trees or animate when idle. During a highlight it checks liveness, layout and permission state. It does not retain nodes. After a test action it briefly compares fresh visible snapshots without repeating the action.
- Compose bounds are window-relative. The external pointer subtracts the actual overlay origin from screen coordinates. Controls obscured by a keyboard, another window, unsupported display, magnification, split screen or unsafe metadata are declined. Some Android versions and app layouts can expose insufficient information. Unsupported nodes, nested ambiguous click targets and untrusted labels require a manual step. The test-app EditText path is disabled in production.
- This is a partial Android adaptation. Unverified cross-app editing, recipient selection, arbitrary drag and drop, sliders, zoom, double taps, continuous scrolling until a condition, broad multi-app sequences and general-purpose drawing remain manual. Free-form caret and rich document editing, live translation or rewriting of other apps, app-specific shopping, messaging, spreadsheet and photo workflows, hardware shortcuts and feedback sharing need more work. A background response cannot authorize a screen action.
- The release scope is the direct APK. The [Google Play AccessibilityService policy](https://support.google.com/googleplay/android-developer/answer/10964491?hl=en) restricts autonomous decisions and requires appropriate disclosure, consent, declarations and approval. Goldy is not declared a disability-focused accessibility tool. No Play eligibility or approval is claimed.
- References read during this iteration include [Meet Skydive](https://openai.com/index/meet-skydive/), [controls and settings](https://help.openai.com/en/articles/20001745-using-skydive-on-mac-and-windows), [Android service guidance](https://developer.android.com/guide/topics/ui/accessibility/service), [AccessibilityService](https://developer.android.com/reference/android/accessibilityservice/AccessibilityService) and [window types and touch behavior](https://developer.android.com/reference/android/view/WindowManager.LayoutParams). The implementation uses native controls and original drawing code.

## Host replay

```bash
gradle :shared:testDebugUnitTest --tests '*CursorControlsTest' --tests '*CursorSessionTest' --tests '*CursorPracticeTest' \
  :androidApp:testDebugUnitTest --tests '*CursorNodePolicyTest' --tests '*CommandCaptureTest' \
  :cursorFixture:testDebugUnitTest --no-daemon --max-workers=2
```

Two isolated Kotlin/JVM runs on the same Cloud host passed 22 tests each (18 shared control/session and 4 Android name-policy tests). These are repeated checks of the same cases. The practice, full Android and independent fixture suites are accounted separately in the release record. A seeded test exercises 10,000 adversarial phrases. Earlier isolated failures exposed a blocked-label preflight omission and a test clock moving backward. Both were corrected. Host checks also caught use of a hidden view window ID. The implementation now obtains a public accessibility node’s window ID.

The table reports nanoseconds for 1,000 iterations after 200 warmups per run. Each cell gives p50 / p95 / worst. The transcript stage ends at a highlight decision. The evidence stage compares a synthetic snapshot. Cancellation and idle measurements cover a revision change and a read. They do not measure rendered frames, Android scheduler delay, power use or spoken latency.

| Host operation | Run 1 | Run 2 |
| --- | --- | --- |
| Transcript to highlight plan | 67,929 / 176,962 / 6,734,250 | 64,911 / 168,322 / 2,855,021 |
| Next target | 5,644 / 17,621 / 1,680,193 | 6,736 / 18,596 / 826,450 |
| Focus evidence | 2,939 / 5,035 / 1,829,044 | 3,298 / 5,442 / 136,471 |
| Invalidate revision | 2,839 / 5,251 / 72,350 | 3,172 / 5,373 / 1,469,881 |
| Idle revision read | 409 / 770 / 94,355 | 482 / 976 / 14,188 |

The next unverified scenario is to select the second Search in Cursor test lab, correct it upward and trigger a keyboard or package change just before “Tap it” on an isolated supported emulator. Check for zero unexpected taps, no submitted draft, no replay after Stop and no pointer left over another app.
