// The order matches the two seven-goal blocks in ../goal-practice/routines.ts.
// The client chooses only a catalog identifier, never a free-form prompt or destination.
export type DocumentFormat = {
  readonly id: string;
  readonly title: string;
  readonly sections: readonly [string, string, string];
  readonly instruction: string;
};

const formats: readonly (readonly DocumentFormat[])[] = [
  // life:books
  [
    { id: "bookmark", title: "Reading bookmark", sections: ["Place","Memory cue","Return question"],
      instruction: "Write a bookmark for a fictional reading session. Describe where to pause without a page number, a detail to carry forward and the question to open with next time." },
    { id: "club", title: "Book club questions", sections: ["First impressions","Evidence","Debate"],
      instruction: "Write three distinct questions for a book club about this reading choice. Ask for a first reaction, a precise supporting detail and a defensible opposing view. Use no quotations." },
    { id: "discussion", title: "Discussion guide", sections: ["Opening round","Pair activity","Closing vote"],
      instruction: "Give a facilitator the exact opening invitation, a paired reading task and a closing vote with two contrasting options. Keep the book fictional." },
    { id: "margin", title: "Margin notes", sections: ["Observation","Interpretation","Doubt"],
      instruction: "Create an original detail from a fictional text related to the activity, a possible inference and a margin note challenging that inference." },
    { id: "glossary", title: "Vocabulary slip", sections: ["Term","Plain meaning","Fresh example"],
      instruction: "Pick one useful reading or library term linked to this activity. Give its meaning in everyday language and use it in a new sentence that clarifies the term." },
    { id: "librarian", title: "Library request", sections: ["Aim","Reading preference","Fallback"],
      instruction: "Write the exact words to ask a librarian for help with this activity. Include a preference about format or difficulty and an acceptable alternative if the first choice is unavailable." },
    { id: "reading_pair", title: "Reading partner invitation", sections: ["Invitation","Shared passage","Follow-up"],
      instruction: "Draft a low-pressure invitation to try this activity together. Suggest a type of passage to bring and a specific point each reader could compare afterward." },
    { id: "shelf_card", title: "Shelf recommendation", sections: ["Hook","Ideal reader","Caution"],
      instruction: "Write an honest shelf card for an imagined book fitting this reading goal. Give a spoiler-free hook, a likely reader and one reason a different reader might pass." },
    { id: "idea_map", title: "Idea map", sections: ["Main idea","Connection","Tension"],
      instruction: "Build a small reading map with a central idea, a second idea it connects to and a counterexample that tests the connection. Use only invented text." },
    { id: "retelling", title: "Retelling for a child", sections: ["Setting","Turning point","Ending"],
      instruction: "Use the activity as the setting for a tiny original story a child could retell. Include an everyday obstacle, a surprising choice and a clear ending." },
  ],
  // life:gym
  [
    { id: "kit", title: "Equipment checklist", sections: ["Essential item","Spare","Check before leaving"],
      instruction: "Prepare a packing list tailored to this activity. Name an essential item and its purpose, a simple spare and one practical check at the door. Avoid exercise instructions." },
    { id: "rest_day", title: "Rest day plan", sections: ["Postponement","Low-effort option","Restart cue"],
      instruction: "Write a guilt-free note for moving this activity to a rest day. Name what can wait, a non-exercise alternative and an everyday cue to reconsider the schedule." },
    { id: "buddy", title: "Training partner invite", sections: ["Invitation","Choice of windows","Easy opt-out"],
      instruction: "Write a natural invitation to a training partner for this activity. Offer two flexible time windows in words and a gracious way to decline." },
    { id: "access", title: "Venue access inquiry", sections: ["Access question","Accommodation","Alternative"],
      instruction: "Draft a question to venue staff about access for the activity, a concrete request for a practical adjustment and an alternative if unavailable." },
    { id: "commute", title: "Journey plan", sections: ["Departure cue","Route check","Late option"],
      instruction: "Write a travel note for reaching this session or errand. Include a departure cue, a transport fact to verify locally and what to drop if delayed. Invent no timetable." },
    { id: "crowd", title: "Busy venue plan", sections: ["Busy area","Backup space","Rejoin cue"],
      instruction: "Plan around a crowded training area. Identify a practical conflict, a different waiting or prep space and a cue to return. Do not prescribe an exercise." },
    { id: "coach_query", title: "Coach consultation", sections: ["Context","Clarifying question","Demonstration request"],
      instruction: "Give the exact short introduction, technique or equipment question and demonstration request for a coach. Do not answer for the coach or give physical prescriptions." },
    { id: "venue_note", title: "Venue comparison", sections: ["Indoor choice","Outdoor choice","Deciding constraint"],
      instruction: "Compare two possible settings for this activity or its preparation. Include an indoor setting, an outdoor or shared alternative and an access constraint that decides between them." },
    { id: "event_week", title: "Event week calendar", sections: ["Before the event","Busy day","Afterward"],
      instruction: "Rearrange the activity around a fictional school, work or family event. Describe the day before it, a deliberately lighter event day and a flexible slot afterward." },
    { id: "club_handoff", title: "Team handoff", sections: ["Bring","Coordinate","Confirm"],
      instruction: "Divide the preparation for this activity between two fictional teammates. Name something to bring, a shared detail to coordinate and an unresolved question for the group." },
  ],
  // life:money
  [
    { id: "cooling_off", title: "Cooling-off note", sections: ["Temptation","Real need","Revisit condition"],
      instruction: "Write a first-person note about pausing a possible expense linked to this activity. Distinguish an impulse from the underlying need and name the condition for revisiting it." },
    { id: "seller_questions", title: "Seller questions", sections: ["Included items","Extra costs","Returns"],
      instruction: "Ask a fictional provider three concrete questions about inclusions, additional costs and cancellation or return terms. Supply the questions only, never guessed answers." },
    { id: "reuse", title: "Reuse proposal", sections: ["Existing resource","Adaptation","Limitation"],
      instruction: "Suggest an item or resource already available in a fictional household, a way to adapt it for the stated need, and a limit where reuse would not help." },
    { id: "offer_audit", title: "Offer fine print", sections: ["Eligibility","Expiry","Exception"],
      instruction: "Draft a fine-print inspection note for a hypothetical offer. State how to verify eligibility, where to check its end date and a possible limitation to look for." },
    { id: "local_shop", title: "Local market worksheet", sections: ["Shop check","Online check","Travel cost"],
      instruction: "Write a note for comparing a nearby shop and a digital alternative for this activity. Include one fact to check at each and the travel or delivery trade-off. Do not invent amounts." },
    { id: "warranty", title: "Warranty inquiry", sections: ["Problem","Coverage question","Evidence needed"],
      instruction: "Draft a neutral inquiry about a hypothetical service problem relevant to the activity. Ask what the warranty covers and which evidence would be needed. Supply no real identifiers." },
    { id: "subscription", title: "Recurring cost review", sections: ["Recurring benefit","Unused feature","Renewal question"],
      instruction: "Describe an imaginary recurring expense associated with the activity, a benefit to check against usage, an overlooked feature and a question to resolve before renewal." },
    { id: "borrow", title: "Borrowing agreement", sections: ["Shared resource","Return condition","Damage plan"],
      instruction: "Draft an informal household agreement for sharing an item related to this goal. Cover what is lent, how to return it and how to handle wear. Avoid legal assurances." },
    { id: "waste", title: "Waste diary", sections: ["Waste source","Small change","Observation"],
      instruction: "Create a sample diary entry identifying avoidable waste related to this activity, a low-cost change and a visible sign to look for on the next review." },
    { id: "second_opinion", title: "Second opinion request", sections: ["Decision","Doubt","Independent question"],
      instruction: "Write a short message inviting a trusted person to challenge a spending assumption. State a fictional choice, the uncertainty and one question that does not suggest the answer." },
  ],
  // life:skills
  [
    { id: "brief", title: "Practice project brief", sections: ["Audience","Deliverable","Acceptance test"],
      instruction: "Design a tiny practical project for this skill. Name a fictional audience, a concrete artifact to make and a test someone else can apply." },
    { id: "demo", title: "Demo script", sections: ["Opening","Demonstration","Result"],
      instruction: "Write a short spoken demonstration script using the exact skill. Establish one problem, narrate a visible change and explain how a viewer can tell it worked." },
    { id: "mistake", title: "Mistake analysis", sections: ["Example error","Root cause","Correction"],
      instruction: "Construct a plausible beginner mistake for this activity, explain why it happens and show a corrected attempt with a specific change." },
    { id: "portfolio", title: "Portfolio caption", sections: ["Context","Method","Evidence"],
      instruction: "Draft a sample portfolio caption for an imaginary practice piece. Describe its intended audience, the method and the evidence a reviewer should inspect. Do not claim real achievements." },
    { id: "mentor_feedback", title: "Mentor feedback request", sections: ["Attempt","Uncertainty","Feedback question"],
      instruction: "Write the words of a learner asking a mentor for help with a fictional attempt. Identify the exact uncertainty and ask for narrowly focused feedback." },
    { id: "analogy", title: "Teaching analogy", sections: ["Familiar image","Mapping","Boundary"],
      instruction: "Give a fresh everyday analogy for the concept behind the activity. Map one familiar action to the actual technique and show precisely where the analogy breaks down." },
    { id: "test_case", title: "Test case", sections: ["Input","Expected outcome","Edge case"],
      instruction: "Create a safe fictional practice test. Describe a specific input, the expected observable result and a variant that can expose a misunderstanding." },
    { id: "storyboard", title: "Lesson storyboard", sections: ["Opening frame","Detail shot","Final frame"],
      instruction: "Design a three-shot storyboard for a silent lesson about this activity. Specify what is visible in each frame and how the last image shows progress." },
    { id: "rubric", title: "Peer review rubric", sections: ["Accuracy","Clarity","Usefulness"],
      instruction: "For a sample attempt at this activity, write three observable review criteria covering accuracy, clarity and usefulness. Frame them as checks an independent peer can apply." },
    { id: "experiment", title: "Learning experiment", sections: ["Prediction","Controlled change","Observation"],
      instruction: "Draft a small practice experiment. Predict how one change could improve an attempt, isolate that change and describe what to compare. Give no unsupported factual claims." },
  ],
  // life:focus
  [
    { id: "restart", title: "Restart note", sections: ["Stopping point","Open issue","First action"],
      instruction: "Write a fictional handoff from today to tomorrow about this work. Identify the paused task, one unresolved detail and the exact physical next action to resume." },
    { id: "boundary", title: "Quiet time request", sections: ["Request","Time window","Urgent exception"],
      instruction: "Draft a courteous message asking someone nearby for uninterrupted time during this activity. Offer a flexible window in words and one exception for an urgent interruption." },
    { id: "triage", title: "Priority note", sections: ["Must finish","Can wait","Can drop"],
      instruction: "Describe a plausible workload around this activity. Separate one indispensable deliverable, one safely deferrable item and one thing to remove altogether." },
    { id: "blocker", title: "Blocker report", sections: ["Obstacle","Consequence","Specific ask"],
      instruction: "Draft a concise update to a fictional collaborator. Name a concrete dependency blocking this work, its impact and exactly what help would resolve it." },
    { id: "workspace", title: "Workspace layout", sections: ["Keep nearby","Move away","Visual cue"],
      instruction: "Sketch a workspace in words for the activity. Place an essential object, move one distraction and set one physical cue for starting." },
    { id: "handover", title: "Work handover", sections: ["Context","Remaining work","Completion test"],
      instruction: "Write a handover note for a teammate temporarily taking over this task. Explain its purpose, where to begin and what would count as completion." },
    { id: "distraction", title: "Distraction diary", sections: ["Trigger","Detour","Replacement"],
      instruction: "Write a realistic fictional diary entry. Describe what pulls attention away during this specific task, the tempting detour and an immediate replacement response." },
    { id: "scope", title: "Scope agreement", sections: ["Deliverable","Exclusion","Review point"],
      instruction: "Draft a plain-language agreement for the smallest useful version of this task. State exactly what it includes, what stays outside it and when to reconsider scope." },
    { id: "check_in", title: "Accountability check-in", sections: ["Commitment","Evidence","Check-in question"],
      instruction: "Give a supportive check-in message for a study or work partner. Name a specific commitment, evidence of progress and a nonjudgmental question for later." },
    { id: "pre_mortem", title: "Delay forecast", sections: ["Likely delay","Warning sign","Prevention"],
      instruction: "Imagine the work slipping behind. Explain one likely cause tied to the activity, its earliest visible warning and an action that could prevent the delay." },
  ],
  // family
  [
    { id: "opener", title: "Conversation opener", sections: ["Greeting","Shared topic","Invitation"],
      instruction: "Write a gentle opening for the family interaction in this activity. Include a greeting, a specific everyday topic and an invitation to talk without pressure." },
    { id: "callback", title: "Callback note", sections: ["Acknowledgement","Flexible window","Alternative"],
      instruction: "Draft a warm callback note related to the activity. Suggest a flexible time window and offer a short text alternative if talking is inconvenient." },
    { id: "memory", title: "Family story prompts", sections: ["Setting","Small detail","Meaning"],
      instruction: "Give three open-ended questions for a family story related to this activity. Ask where it began, an often overlooked sensory detail and why it still matters." },
    { id: "gratitude", title: "Thank-you card", sections: ["Kind gesture","Difference it made","Closing"],
      instruction: "Draft a fictional thank-you card. Identify a small act of care linked to the situation, explain its effect and end with a personal but unnamed closing." },
    { id: "repair", title: "Reconnection letter", sections: ["Acknowledge distance","Offer","Leave space"],
      instruction: "Draft a brief note to reconnect after a gap. Acknowledge the time apart without blame, offer an everyday activity together and leave space to decline." },
    { id: "low_data", title: "Low-data voice note", sections: ["Opening","One update","Simple reply cue"],
      instruction: "Write a single short audio script suitable for a weak connection. Use a brief greeting, one concrete fictional update and one easy response cue." },
    { id: "listen", title: "Listening prompts", sections: ["Ask","Reflect","Check understanding"],
      instruction: "Prepare three lines of conversation for this family situation. Ask an open question, reflect a plausible feeling tentatively and check whether that interpretation is fair." },
    { id: "gathering", title: "Family gathering poll", sections: ["Invitation","Two choices","No-pressure close"],
      instruction: "Draft a small family poll relevant to this activity. State the shared purpose, offer two simple choices in words and include a graceful option to sit out." },
    { id: "consent", title: "Permission to share", sections: ["What to share","Audience","Easy refusal"],
      instruction: "Write a respectful request for permission to retell a fictional family anecdote related to this activity. Name the intended audience and make refusal easy." },
    { id: "care", title: "Practical help offer", sections: ["Offer","Choice","Boundary"],
      instruction: "Write a concrete, modest offer of practical help tied to the activity. Give two ways to accept it and a clear boundary that avoids promising more than is feasible." },
  ],
  // post
  [
    { id: "post_openings", title: "Opening lines", sections: ["Question","Contrast","Tiny scene"],
      instruction: "Write three original alternative opening lines for a post inspired by this activity. Use a genuine question, a surprising contrast and a vivid micro-scene." },
    { id: "carousel", title: "Carousel copy", sections: ["Cover","Example","Takeaway"],
      instruction: "Write publishable text for three fictional carousel panels. Create a short cover line, a worked example and a takeaway. Do not describe the design." },
    { id: "shot_list", title: "Video shot list", sections: ["Wide shot","Close-up","Closing shot"],
      instruction: "Write a three-shot plan for a short original video inspired by the activity. Specify framing and the visible action in every shot, excluding real people." },
    { id: "spoken_intro", title: "Voice-over script", sections: ["Hook","Explanation","Closing thought"],
      instruction: "Write a short, natural voice-over about this activity. Include a conversational hook, a specific illustrative example and a closing thought that works without visuals." },
    { id: "poll", title: "Audience poll", sections: ["Question","First option","Second option"],
      instruction: "Write one audience poll about a real trade-off in the activity, with exactly two plausible and distinct response choices of similar length." },
    { id: "alt_text", title: "Image description", sections: ["Subject","Arrangement","Relevant detail"],
      instruction: "Invent a plausible original still image about this activity. Write its accessible description in three short sentences naming the subject, arrangement and meaningful detail." },
    { id: "correction", title: "Correction notice", sections: ["Earlier claim","Correction","Implication"],
      instruction: "Draft a correction for a fictional misstatement related to the activity. Briefly identify the mistaken wording, replace it and explain why the difference matters." },
    { id: "comment_reply", title: "Comment response", sections: ["Acknowledge","Clarify","Invite discussion"],
      instruction: "Respond to a plausible skeptical comment about this activity. Acknowledge the concern, provide a concrete clarification and invite a thoughtful follow-up." },
    { id: "newsletter", title: "Newsletter introduction", sections: ["Subject line","Preview","Opening sentence"],
      instruction: "Write an original newsletter subject line, a complementary preview and the first sentence of the article for a reader interested in this activity." },
    { id: "series", title: "Series outline", sections: ["First episode","Second episode","Final episode"],
      instruction: "Design three connected posts inspired by this activity. Give each a distinct working title and a short promise. Let each installment answer a different audience question." },
  ],
];

export function documents(routineId: number): readonly DocumentFormat[] {
  return Number.isInteger(routineId) && routineId >= 0 && routineId < 420
    ? formats[Math.floor(routineId / 30) % formats.length] : [];
}

export function structuredDocument(text: string): boolean {
  const lines = text.split(/\n/).map((line) => line.trim()).filter(Boolean);
  return lines.length === 3 && new Set(lines).size === 3 &&
    lines.every((line) => /\p{L}/u.test(line)) && text.trim().split(/\s+/, 91).length <= 90;
}
