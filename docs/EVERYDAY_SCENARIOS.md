# Seven goal reminders

Choose an activity, weekday and local time in Routines, or speak its example directly. A reminder is a one-time notification with a specific next step. Tapping the notification opens its native destination. Goldy leaves calls, messages, purchases and publishing to the user.

| Goal | Example | Destination |
|---|---|---|
| Read More Books | Remind me to read one chapter on Monday at 07:30 | Books |
| Hit the Gym | Remind me to resume my workout on Tuesday at 18:30 | Gym |
| Save More Money | Remind me to check an offer on Wednesday at 19:00 | Save Money |
| Learn a New Skill | Remind me to watch an AI lesson on Thursday at 17:45 | Skills |
| Stop Procrastinating | Remind me to plan my workday on Friday at 08:45 | Focus |
| Call Family More | Remind me to draft a WhatsApp greeting on Saturday at 10:00 | Family |
| Post More Online | Remind me to review my post queue on Sunday at 16:15 | Post |

English supports a spoken wake phrase, either order of time and activity, and both 12-hour and 24-hour times. The seven goals also have common Hinglish, Hindi and Bengali aliases. For example, “Mujhe somvar ko shaam 7 baje kitab padhna yaad dilana”, “मुझे सोमवार को शाम ७ बजे किताब पढ़ना याद दिलाना” and “আমাকে সোমবার সন্ধ্যা ৭টায় বই পড়তে মনে করিয়ে দাও” select the same Monday evening activity.

## What the count means

The index contains **423,360 scheduled choices**. There are 30 authored activities in each of seven goals, each offered on seven weekdays at 288 five-minute times. Each choice has a distinct activity and time combination. The 210 activities, their translated shortcuts and extra custom minutes are already represented or outside the grid. The calculator catalog is separate.

`EverydayScenariosTest.everyPresetResolvesToADistinctScheduledPayload` checks the generated voice request, parses it, resolves the time and exercises the enqueue path with an in-memory receiver for each index. It reconstructs the original index using the notification body and actual delay from a fixed Monday in UTC. A bitmap detects collisions without retaining hundreds of thousands of strings. The test records no device alarms. Check the latest Gradle XML for the run result.

## Timing and privacy

- The next strictly future occurrence is selected at scheduling time. An elapsed weekday slot moves to the following week. During a clock change the first available occurrence is used, skipping a missing local hour.
- Android receives the selected wall-clock instant. You can grant optional Alarms & reminders access for precise timing from Voice → Access. Without this, Android may defer the alarm under power restrictions. A timezone change after scheduling will not shift an already queued alarm. Future alerts in app-private storage are rescheduled after a normal reboot for the signed-in account. Android can suppress alarms after a force-stop.
- The selected account must be signed in, and Android notifications must be available. The receiver rechecks the owner. On iPhone, Goldy directs the user to Reminders.
- Gym guidance uses the account's log and dated events at setup time. Finished sessions, a completed weekly target and busy event dates turn training prompts into planning checks. A missed day keeps the next workout. The notification does not include event names or task details.
- Opening the catalog, searching, selecting a routine or computing a date never schedules a notification. A successful scheduling action requires an explicit request and acceptance by the local scheduler.
