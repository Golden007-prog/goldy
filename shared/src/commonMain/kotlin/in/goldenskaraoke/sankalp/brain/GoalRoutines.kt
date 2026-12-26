package `in`.goldenskaraoke.sankalp.brain

/** Each activity has a short spoken request and a specific next action shown in its reminder. */
internal fun goalRoutines(): List<EverydayScenarios.Routine> = buildList {
    fun group(goal: String, route: String, activities: String) {
        for (line in activities.trimIndent().lines()) {
            val parts = line.split('|')
            require(parts.size == 3)
            val (trigger, title, instruction) = parts
            add(EverydayScenarios.Routine(size, goal, route, title, instruction, trigger))
        }
    }

    group("Read More Books", "life:books", """
        read one chapter|Chapter time|Resume at your bookmark. Finish one chapter and log the pages you read.
        read ten pages|Ten pages|Find your next unread page. Set a bookmark ten pages ahead and stop there.
        try a new book|First pages|Read the opening of a book you have been considering. Decide whether to keep it on your shelf.
        read a short story|Short story|Choose a story you can finish in one sitting. Notice the moment that changes the ending.
        read aloud|Read aloud|Read one page aloud, then repeat a difficult paragraph more slowly.
        revisit my highlights|Highlight review|Revisit three passages you marked. Keep the one you would still recommend today.
        explain a hard sentence|Sentence practice|Find a sentence that slowed you down. Ask for an explanation and restate it in your own words.
        make a reading note|Reading journal|Write down the page number, a question and one sentence about what surprised you.
        recall the last chapter|Chapter recall|Before opening the book, recall three ideas. Check them against the last chapter.
        compare two authors|Compare viewpoints|Find two authors on the same topic. Identify one claim where they disagree.
        read a biography|Biography break|Choose a turning point in a life story. Note what decision the person faced.
        study a football biography|Football reading|Read about one match from a player's perspective. Write down a choice they made without the ball.
        read a science book|Science reading|Choose one diagram. Cover the caption and try explaining what the diagram shows.
        read about a court case|Case reading|Read a case summary. Separate the facts, the question and the decision in your notebook.
        read a finance chapter|Finance reading|Read one worked example and list the assumptions the author used.
        read poetry|Poetry break|Read a poem twice, once for sound and once for meaning. Mark one image you remember.
        learn new words|Vocabulary notes|Choose three unfamiliar words from the page. Use context to guess each meaning before checking it.
        read in my language|Home language reading|Choose a story in a language you speak at home. Retell one scene aloud.
        read a translation|Translation comparison|Find the same short passage in two languages. Compare the tone of the two versions.
        listen to an audiobook|Listening chapter|Continue your audiobook from the last timestamp. Save the next listening point before stopping.
        plan my reading week|Weekly reading plan|Choose one book and three available reading windows. Set a small target for each.
        update my reading progress|Bookmark check|Compare your bookmark with the page on your shelf. Log only the pages already finished.
        sort my bookshelf|Shelf reset|Move the book you want to continue within reach. Put finished books in a separate pile.
        return my library books|Library return|Check due dates, gather borrowed books and put the next return trip on your calendar.
        visit the library|Library visit|Take your reading list and library card. Look for one title outside your usual genre.
        pick my next book|Next title|Read the descriptions of two books from your list. Pick one and add it to Books.
        prepare for book club|Book club prep|Choose a passage to discuss and write a question with more than one possible answer.
        read with family|Shared reading|Invite someone at home to take turns reading a short story. Ask which scene they liked.
        finish a book review|Book review|Write who might enjoy the book, a key strength and one limitation without giving away the ending.
        use a book idea|From page to practice|Choose one idea from the last chapter. Add a small experiment to your Focus list.
    """)

    group("Hit the Gym", "life:gym", """
        do my gym session|Gym session|Check the next workout in Gym. Choose the time you have and log the session only when finished.
        resume my workout|Return after a break|Continue the split you left unfinished. Keep the weekly progress you already earned.
        do a short workout|Short session|Choose the short version of your usual routine. Leave time to change before your next commitment.
        plan a full body session|Full body plan|Choose familiar movements for your upper and lower body. Write down the order before starting.
        review my upper body routine|Upper body review|Look at your previous upper body log. Choose one movement to discuss with your trainer.
        plan leg day|Lower body plan|Check the date of your next match before choosing when to train your legs.
        practice football footwork|Football footwork|Find a clear practice space. Pick one familiar footwork drill and put the equipment away afterwards.
        review match footage|Match review|Watch a short passage of play. Pause before a pass and identify two available teammates.
        prepare my football kit|Match kit|Check boots, socks, shin guards and a water bottle against the venue checklist.
        plan for match day|Match calendar|Add the match date in Gym. Leave time for travel and the team meeting.
        track my walking route|Walking route|Pick a familiar route and note the starting point. Record the duration when you return.
        plan an indoor session|Indoor alternative|Check the weather and choose an indoor backup for the outdoor session you planned.
        do my warmup|Warmup check|Make room for your usual warmup before the main session. Keep your coach's instructions handy.
        finish my cooldown|Cooldown time|Finish your familiar cooldown and record how the session felt before leaving.
        set a rest day|Rest day|Check this week's sessions. Leave today open for rest and choose the next available training day.
        check my water bottle|Water bottle|Wash and refill your bottle. Update hydration with what you actually drank.
        pack my gym bag|Gym bag|Set aside clothes, shoes, a towel and your membership card for the next session.
        check my gym membership|Gym access|Check your membership expiry and gym opening hours before making the trip.
        record my workout|Workout log|Open Gym. Mark the session complete only if you trained and check the next split.
        review my gym week|Weekly training review|Compare completed days with your weekly target. Keep one flexible slot for a busy day.
        plan gym around an exam|Exam week|Add the exam date. Find a session window that leaves your revision time free.
        plan gym around travel|Travel week|Add the travel date and check which equipment will be available at your destination.
        plan gym around a wedding|Wedding week|Block the celebration date. Choose an earlier free morning or a different training day.
        plan gym around my shift|Shift planning|Add the shift date. Compare the gym's opening hours with your commute and sleep schedule.
        check my training space|Space check|Clear the floor and check your usual equipment before setting up a home session.
        review my training notes|Training notes|Read your last two session notes. Take one specific question to your trainer.
        arrange a gym buddy session|Training partner|Check your partner's availability. Agree on a meeting place and time before booking.
        plan my pool visit|Swimming day|Check lane availability, pack goggles and confirm the public swimming hours.
        prepare my cycling gear|Cycling kit|Gather your helmet, lights and repair kit. Review your route before setting off.
        reschedule a missed workout|Flexible restart|Choose a free day for the unfinished session. Leave completed days as they are.
    """)

    group("Save More Money", "life:money", """
        check an offer|Offer review|Open your saved offers. Compare the current total with the target you set for the item.
        review a price drop|Price drop check|Check the exact model and seller. Compare delivery charges with your saved price.
        compare two shops|Shop comparison|Ask for the complete price at a local shop. Compare it with the delivered online price.
        check a discount|Discount check|Find the usual selling price. Compare it with the advertised sale price before deciding.
        check an offer expiry|Expiry check|Look up when your saved offer ends. Decide whether you still need the item.
        wait before buying|Cooling-off check|Revisit the item you put aside yesterday. Remove it from your list if the need has passed.
        log my savings|Savings entry|Open Save Money and record the amount you actually set aside today.
        review my monthly goal|Monthly progress|Compare this month's recorded savings with your target. Choose one expense to review.
        check my weekly spending|Weekly spending|Sort the week's receipts into essentials and optional extras. Notice the category that changed most.
        review subscriptions|Subscription audit|List recurring services you used this month and flag the ones you rarely opened.
        check a free trial|Trial reminder|Check the trial end date and renewal terms. Decide for yourself whether to keep it.
        review my phone plan|Phone plan|Compare recent mobile data usage with your allowance. Check which extras you actually use.
        plan grocery shopping|Grocery list|Look through the fridge before writing the list. Cross out ingredients already at home.
        compare pack sizes|Pack comparison|Compare the cost for the same weight of two packs and consider how much you will use.
        plan meals at home|Meal planning|Build two meals around ingredients you already have and list only the missing items.
        pack a work lunch|Lunch prep|Set aside tomorrow's lunch from food already prepared. Log a saving only if you skip a usual expense.
        review coffee spending|Coffee habit|Compare your usual café receipt with the cost of making a drink at home.
        compare travel passes|Commute comparison|Check how many trips you actually took last month before reviewing the pass price.
        check delivery fees|Delivery costs|Compare collection and delivery totals for the same basket, including travel time.
        plan a gift budget|Gift budget|List upcoming occasions. Set a spending limit for each gift before browsing.
        plan festival spending|Festival list|Separate food, travel and gifts. Pick one part of the celebration you can share with others.
        review a repair quote|Repair quote|Ask what parts and labour are included. Compare the quote with the cost of a replacement.
        check a return window|Return window|Find the return deadline and check which accessories and packaging you need to keep.
        check my receipts|Receipt check|Match purchased quantities against your receipt. Set aside any discrepancy to discuss with the shop.
        compare refurbished options|Refurbished options|Compare condition, included accessories, warranty and return terms with a new unit.
        review a trip budget|Trip expenses|List transport, lodging and meals. Leave space for costs you have not confirmed.
        check my wish list|Wish list reset|Mark each item as needed soon, useful later or no longer wanted. Keep only current priorities.
        review my home supplies|Home supplies|Count household essentials before stocking up. Compare storage space with the size of the offer.
        compare course costs|Learning costs|Compare a free introductory lesson with the paid course outline before deciding what you need.
        plan a no spend day|No-spend plan|Choose an activity that uses what you already own. Keep essentials separate from optional spending.
    """)

    group("Learn a New Skill", "life:skills", """
        watch an AI lesson|AI lesson|Open the AI and Machine Learning track. Watch a short lesson and write down one question.
        practice machine learning|Machine learning practice|Choose a small example from the crash course. Predict what a model will do before checking the result.
        review neural networks|Neural network notes|Watch one part of the neural networks series. Sketch how an input moves through the example.
        study language models|Language model practice|Open the language model course. Compare how two sentences are divided into tokens.
        check a model result|Model evaluation|Compare a predicted result with the actual label. Describe one reason the two could differ.
        practice data analysis|Data practice|Pick a small public table. Identify a missing value and explain how it affects the question.
        practice a science method|Research design|State a testable question. Name the factor you would change and what you would measure.
        read a research paper|Paper review|Read an abstract and inspect one figure. Find the sentence that describes the study's main limitation.
        practice scientific writing|Science writing|Summarize a finding in three sentences. Separate the result from your interpretation.
        study a legal argument|Legal reasoning|Choose a public case summary and list the argument each side made.
        practice a moot court opening|Moot court practice|Draft a short opening for a fictional case. Read it aloud and time the delivery.
        study the constitution|Law reading|Open the Constitution resource in Skills. Pick one article and restate it in everyday language.
        learn finance basics|Finance lesson|Open the personal finance track and make a glossary for three terms from the lesson.
        study a balance sheet|Statement practice|Use a sample balance sheet. Mark where the author groups assets, liabilities and equity.
        practice a budgeting sheet|Spreadsheet exercise|Create a small sample budget with categories, planned amounts and an actual spending column.
        study football tactics|Tactical analysis|Watch a short passage of a match. Draw the positions just before the team wins the ball.
        practice coaching feedback|Coaching feedback|Choose a recorded play and describe one observable action to a teammate without judging the result.
        learn video editing|Editing basics|Open the editing course. Import your own short clip and make a clean cut between two shots.
        practice colour grading|Colour practice|Choose two shots from your own footage and match their brightness before adjusting colour.
        practice subtitles|Subtitle practice|Add captions to a short clip. Watch it muted to catch missing words and awkward timing.
        learn Kotlin|Kotlin lesson|Open the Kotlin tour. Write one small function and try it with an empty input.
        build an app screen|App design practice|Open the app development course. Build a screen with a labelled button and test its action.
        study algorithms|Algorithm walkthrough|Choose an introductory computer science example. Trace the values by hand before running it.
        practice public speaking|Speaking practice|Record a one-minute explanation. Listen for one sentence you could make clearer.
        learn a new phrase|Language practice|Choose a phrase from the travel phrasebook. Practice saying it slowly and then at a natural pace.
        practice an interview|Interview rehearsal|Choose one role-specific question. Explain a real example with the situation, your action and the outcome.
        prepare a portfolio sample|Portfolio practice|Select one finished exercise and write a caption explaining the problem it solves.
        teach back a lesson|Teach it back|Close your notes and explain today's lesson to an imaginary beginner. Revisit the first part you missed.
        review skill progress|Skill review|Open your chosen learning track. Mark finished lessons and choose the next unfinished exercise.
        plan a learning project|Learning project|Choose a small project you could show someone. Define the first deliverable and add it to Focus.
    """)

    group("Stop Procrastinating", "life:focus", """
        plan my workday|Daily work list|Open Focus. Add the tasks due today and choose the one that needs your first uninterrupted block.
        start a focus block|Focus block|Choose one open task and put the other work aside. Set a timer for the time you have.
        start a tiny task|Two-minute start|Choose the smallest useful action on your list. Work on just that action for two minutes.
        do a breathing break|Breathing pause|Open the breathing guide in Focus. Follow it at a comfortable pace and stop whenever you like.
        clear my desk|Desk reset|Keep only the items for the next task on your desk. Put the rest out of sight.
        sort my task list|Task review|Read each open task. Remove obsolete items and turn vague goals into concrete next actions.
        finish my oldest task|Oldest task|Review the oldest unfinished item. Finish it or decide what is preventing progress.
        choose one priority|Priority check|Pick the task that will make the biggest difference today. Write down what finished will look like.
        prepare for a meeting|Meeting prep|Write the decision you need from the meeting and gather the information needed to reach it.
        capture meeting actions|Meeting follow-up|Add each action you accepted to Focus. Include the next deadline in your own notes.
        review my inbox|Inbox block|Sort new messages into replies, tasks and reference material. Start with the time-sensitive reply.
        plan my study break|Study break|Mark your current place and step away from the screen. Choose a time to return before leaving.
        restart after a break|Back to work|Read your last note and resume at the marked step. Keep unrelated tabs closed.
        turn a goal into steps|Break down a goal|Choose a large goal and list three smaller outcomes. Put only the first action on today's list.
        unblock a task|Find the blocker|Write the question that is holding you up. Identify a person or resource that could answer it.
        finish a draft|Draft finish|Complete the missing section before editing. Mark any uncertain facts for a separate review.
        proofread my work|Final read|Read the draft aloud once. Check names and dates separately from spelling.
        organize my files|File cleanup|Choose one project folder. Give its files clear names and check which version is current.
        practice exam questions|Exam sprint|Choose a short set of practice questions. Work without notes, then mark the questions to revisit.
        review my mistakes|Mistake review|Pick one missed question. Explain the original mistake before trying it again without the answer.
        plan my shift|Shift checklist|Check the start time, travel and handover notes. Pick one task to complete before leaving.
        plan my commute tasks|Commute plan|Choose one offline item to read as a passenger. Save it before leaving home.
        batch my errands|Errand planning|Group errands by location. Check opening hours before choosing a route.
        set aside phone distractions|Distraction check|Decide which alerts can wait during the next block. Change those settings yourself if useful.
        review a deadline|Deadline review|Check the next due date. Reserve a review window before the final handoff.
        work on a hard task|Hard task first|Open the work you have been avoiding. Complete the first paragraph, sketch or example.
        review today's work|Daily review|Check off work you finished. Carry forward only tasks that still matter.
        close my workday|Workday shutdown|Save your current work and leave a short note naming tomorrow's starting point.
        plan tomorrow's tasks|Tomorrow's shortlist|Choose up to three tasks for tomorrow. Give each one a clear first step.
        review my week|Weekly reset|Look through the week's finished tasks and remaining commitments. Choose one change for next week.
    """)

    group("Call Family More", "family", """
        call my mother|Call Mum|Open Family and choose your mother's contact. Ask what made her smile this week.
        call my father|Call Dad|Check whether your father is free. Ask what he has been working on lately.
        call my grandparents|Grandparent catch-up|Choose a good time to talk. Ask about a place they remember from childhood.
        call my sister|Sister catch-up|Find your sister in Family and ask how her current project is going.
        call my brother|Brother catch-up|Choose your brother's contact. Ask if there is anything he wants to plan together.
        call my cousin|Cousin catch-up|Pick a cousin you have not spoken with recently and ask for a family update.
        call my aunt|Aunt catch-up|Choose your aunt in Family. Ask about a recipe or tradition she enjoys.
        call my uncle|Uncle catch-up|Choose your uncle in Family. Ask about a hobby you could try together.
        plan a family video call|Video call planning|Check time zones and suggest two windows for a video call. Confirm the time with everyone yourself.
        check in after a trip|Arrival check|Choose the person who was travelling. Ask whether they arrived and have everything they need.
        plan a family visit|Visit planning|Check a possible travel date and ask your host whether that weekend works for them.
        remember a birthday|Birthday call|Check the birthday date in your calendar. Pick a personal memory to mention when you call.
        remember an anniversary|Anniversary wishes|Prepare a short anniversary wish that mentions a moment the couple shared with you.
        draft a WhatsApp greeting|WhatsApp greeting|Open Family and choose a recipient. Draft a personal greeting, then review it before sending yourself.
        draft a good morning wish|Morning message|Write a short morning wish using the person's preferred language. Check the name before sharing.
        draft a good night wish|Evening message|Write a gentle good night note that does not ask for an immediate reply.
        draft festival greetings|Festival wishes|Choose one family tradition to mention. Check the greeting and recipients before sharing.
        prepare a thank you message|A personal thank you|Name one thing a relative did for you. Write why it mattered before opening a draft.
        congratulate a relative|Celebrate a milestone|Choose the relative who reached a milestone. Mention the effort you noticed along the way.
        check in before an exam|Exam encouragement|Ask a family member preparing for an exam if they would like encouragement or quiet time.
        follow up after an interview|Interview follow-up|Offer time to talk after the interview. Let the other person decide what to share.
        share a family memory|Memory exchange|Choose a photo you have permission to share and write the story behind it for one relative.
        record a family story|Story time|Ask a relative about a family tradition. Ask permission before recording or sharing their story.
        plan a family meal|Family meal|Ask who is available for a meal. Check preferences before settling on a menu.
        offer help with errands|Practical help|Ask whether someone needs help with a specific errand. Agree on a time before setting out.
        arrange a weekend call|Weekend call|Open Family and choose someone in a different city. Check their local time before calling.
        reply to a missed family call|Return a call|Check your recent calls. Choose the family member whose call you missed and confirm before calling back.
        review family birthdays|Birthday calendar|Check upcoming birthdays with your family and add missing dates to your own calendar.
        update a family contact|Contact review|Review a saved name and phone number. Confirm changed details with the person before updating them.
        plan my family week|Weekly family plan|Look at your family list. Pick two people to reach out to on different days this week.
    """)

    group("Post More Online", "post", """
        draft a social post|First draft|Open Post and write the idea in one sentence. Add an example from your own experience.
        review my post queue|Queue review|Open the scheduled drafts. Check their order, target platforms and planned times.
        plan my content week|Weekly themes|Choose one theme for the week and draft three different angles in your queue.
        draft a LinkedIn update|Professional update|Describe a project challenge and one lesson learned. Remove private company details before review.
        draft a short update|Short update|Choose one point from a longer draft and rewrite it as a concise standalone update.
        prepare an Instagram caption|Photo caption|Write a caption that explains the context of your own photo. Check the names and location details.
        outline a short video|Short video outline|Draft the opening question, a demonstration and the final takeaway for a short video.
        plan a carousel|Carousel outline|Write a cover line, one idea for each slide and a short closing question.
        draft a tutorial|How-to draft|Write down the starting point, the steps you took and the result a reader can check.
        prepare a progress post|Progress update|Compare an earlier attempt with your current work. Explain one thing that changed.
        draft a book recommendation|Book recommendation|Write who would enjoy the book and why. Check the title and avoid revealing the ending.
        share a learning milestone|Learning milestone|Choose an exercise you finished. Explain the skill you used and what you want to practice next.
        draft a match reflection|Match reflection|Describe a tactical choice you noticed in a match. Check the result before including it.
        draft a science explainer|Science explainer|Start with a question, explain the evidence in plain language and include a source for review.
        review a post for privacy|Privacy review|Check for addresses, personal messages, identifying details and names you need permission to include.
        check sources for a post|Source check|Open the original source for each factual claim. Correct any figures or dates that changed.
        add image descriptions|Image accessibility|Describe what matters in each image so someone who cannot see it can follow the post.
        review video captions|Caption review|Watch the clip without sound. Correct names and timing in the captions before posting.
        check image permissions|Permission check|Confirm you own or may use each image. Ask anyone pictured before sharing it publicly.
        compare platform drafts|Platform review|Check the short and long drafts side by side. Keep the meaning consistent across platforms.
        review a translated caption|Language review|Read the translated caption aloud. Check names, tone and local expressions before sharing.
        choose a posting time|Timing review|Check when your intended audience is awake. Choose a queue time you can review in person.
        review a scheduled draft|Final draft check|Open the next draft. Confirm the audience and timing, then decide whether to publish it yourself.
        reschedule a post|Queue adjustment|Find the draft that conflicts with another event. Choose a new review window.
        reply to comments|Comment review|Read new comments and choose a sincere question to answer. Review your reply yourself.
        collect audience questions|Question list|Gather repeated questions without copying personal details. Turn one into a future post idea.
        review my post results|Results review|Compare two recent posts against your own goal. Note which topic prompted a useful conversation.
        refresh an older post|Update a draft|Find an older idea that still matters. Check what has changed and draft an updated version.
        prepare a project announcement|Project announcement|Describe what is ready, who can use it and where to learn more. Test the link before publishing.
        plan a follow up post|Follow-up idea|Pick an unresolved question from your last update. Draft the next example you want to show.
    """)
}
