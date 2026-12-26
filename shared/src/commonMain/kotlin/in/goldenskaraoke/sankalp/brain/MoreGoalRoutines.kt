package `in`.goldenskaraoke.sankalp.brain

/** Append this block after the original seven groups. Ordinals also identify saved reminders and tools. */
internal fun moreGoalRoutines(start: Int): List<EverydayScenarios.Routine> = buildList(210) {
    require(start in 0..Int.MAX_VALUE - 209)

    fun group(goal: String, route: String, entries: String) {
        for (line in entries.trimIndent().lines()) {
            val (trigger, title, instruction) = line.split('|', limit = 3)
            add(EverydayScenarios.Routine(start + size, goal, route, title, instruction, trigger))
        }
    }

    group("Read More Books", "life:books", """
        adjust my reading type|Comfortable print|Keep a paragraph open. Increase the type size one step. Read it again and keep the size that makes the lines easiest to follow.
        find a reading spot|A seat for reading|Take the same page to two places at home. Look for reflections on the page. Leave your bookmark beside the more comfortable seat.
        prepare an offline chapter|Reading without a signal|Download a chapter you can access. Disconnect briefly and open a page near the end. Reconnect before packing your device.
        match my audio bookmark|Switch reading formats|Pause the narration at a chapter heading. Find the same words in print. Record the page beside the audio timestamp.
        choose a narration speed|Listening pace|Play a short passage at two speeds. After each version, describe what happened. Keep the pace that leaves the details clear.
        reserve a library title|Library hold|Look up a book that is out on loan. Check which branch can hold it. Note when you would need to collect it.
        find a large print edition|Large print search|Look up the title and author in a library catalogue. Filter for large print. Ask the librarian about a loan from another branch if needed.
        match my textbook edition|The right textbook|Compare the edition on the title page with your course list. Find the assigned chapter by name. Flag any mismatched exercises for class.
        lend a book|Book loan note|Choose a book a friend asked for. Agree on a return week. Put a note in the space it leaves on your shelf.
        plan a book swap|Book exchange|Choose a finished book you can part with. Describe its genre in a few words. Ask a reading partner what they would swap.
        map the main characters|Character connections|Put the main character in the middle of a page. Add three names around them. Label each connection with a relationship.
        trace a flashback|Story timeline|Mark where the story jumps back in time. Put the scenes in the order they happened. Find what the author held back.
        follow a story map|A journey in the book|Find two places from this chapter on the map. Trace the journey between them. Read the travel scene again with that distance in mind.
        follow a conversation in print|Who is speaking|Find a passage with several speakers. Mark each change of voice with an initial. Check your choices against the next spoken name.
        test a narrator|A narrator’s reliability|Pick a claim the narrator makes about a person. Find what that person actually does. Decide where the accounts agree.
        predict a story ending|A prediction to revisit|Pause before the final scene. Jot down your prediction and the clue behind it. Read on and circle the clue that mattered most.
        spot a recurring image|A repeated detail|Find an object that appears in two scenes. Describe the mood in each scene. Ask why the object might mean something different now.
        compare a film with its book|From page to screen|Pick one scene from a film you know. Read the original scene. Note one thought the film conveys without words.
        follow a footnote|Behind a footnote|Choose a numbered note. Read it alongside the sentence it belongs to. Decide whether it adds evidence or explains a term.
        use a book index|Find a topic fast|Look up a topic in the index. Visit two listed pages. Mark the page that explains the idea most fully.
        check a quotation|Quote in context|Find the quotation in your copy. Read the sentences before and after it. Record the page and correct any missing words.
        outline a chapter argument|How the argument works|Find the main claim in a chapter. List the reasons underneath it. Draw a line from each reason to its supporting example.
        find an exception in a book|Limits of a rule|Pick a rule the author proposes. Look for a case the author leaves out. Describe when the rule might need a change.
        study a table in a book|Reading a table|Read the row headings and units first. Compare two entries using the same unit. Check whether the paragraph describes that comparison.
        preview a textbook unit|Before the lesson|Read the section headings before class. Turn each into a question. Leave space under each question for the answer you find.
        solve a textbook example|Cover the solution|Hide the worked answer with a sheet of paper. Try the first step alone. Reveal one line at a time to find where your method differs.
        build a reading flashcard|One useful flashcard|Turn a key idea into a question. Put the shortest accurate answer on the back. Add a page reference for checking it later.
        compare two book editions|How a book changed|Find a chapter shared by an older and newer edition. Compare their examples. Identify one revision that changes the lesson.
        return to a stalled book|Find your place again|Read the last paragraph before your bookmark. Identify the unanswered question. Continue until the next scene break.
        decide whether to finish a book|Keep reading or set aside|Name what you hoped to learn. Check the remaining chapter titles for that topic. Choose a chapter to try or free the slot for another book.
    """)

    group("Hit the Gym", "life:gym", """
        choose a quiet gym hour|A less crowded visit|Ask the desk when your usual area is least busy. Compare those hours with your free time. Try one slot and note the wait.
        check access to the gym|An easier way in|Ask about a step-free entrance and nearby seating. Find the route from the drop-off point. Note whom to ask for help on arrival.
        prepare for a gym induction|First visit questions|Choose two unfamiliar machines. Ask an instructor to demonstrate their controls. Have the instructor watch you repeat the setup.
        remember my machine setup|Machine adjustments|Ask a trainer to check the seat and handle positions. Record the adjustment marks beside the machine name. Verify the model next visit.
        learn the gym floor plan|Find your way around|Locate the changing room and water point. Find the area for your usual workout. Trace a route that avoids crossing busy stations.
        plan my class arrival|Arrive before class|Check when the room opens. Count backwards for changing and travel. Put the resulting departure time on your calendar.
        check a class waiting list|Class availability|Look up your place on the list. Check when places are released. Keep a familiar alternative ready until your place is confirmed.
        compare group classes|Find a suitable class|Read the class descriptions. Ask which sessions welcome beginners and offer seated options. Choose one to observe before joining.
        plan around school pickup|A session before pickup|Mark the time you need to leave for school. Allow for changing and the journey. Move training to another gap if the full trip will not fit.
        plan a gym visit with a carer|Cover at home|Check when someone can cover your responsibilities. Agree on a return time. Choose a visit that fits inside that window.
        handle a busy gym station|Equipment in use|Check which station is occupied. Find a familiar alternative already approved by your coach. Leave that part for later if neither is free.
        prepare for a closed gym|Unexpected closure|Check the notice for a reopening date. Look for another branch covered by your membership. Keep the session pending if neither works.
        plan a session between lectures|Campus gym gap|Mark the end of one lecture and the start of the next. Subtract both walks and time to change. Choose a different day if the gap is tight.
        arrange visual class cues|Visual cues in class|Ask the instructor to demonstrate changes of pace. Choose a place with a clear view. Agree on a hand signal if you miss a cue.
        plan a flexible training week|Two possible windows|Identify two possible windows for the same session. Tell your training partner which is the backup. Release the spare slot once the session is done.
        measure my gym commute|Door to door|Record when you leave home and reach the gym. Repeat for the return trip. Use both durations when reserving your next slot.
        time my usual rest breaks|Rest between sets|Find the rest period in your coach's plan. Time one break from the end of a set. Note any difference to discuss after the session.
        track one exercise over time|A single exercise log|Choose one familiar exercise from your records. Compare the last three entries for the same setup. Mark any change in how it felt.
        review my missed sessions|Why sessions moved|Look at the last three days you meant to train. Mark the reason each plan changed. Move one recurring conflict out of next week's schedule.
        check my walking group|Walking together|Confirm the group's meeting point. Ask about pace and places to sit. Agree on a shorter return option before joining.
        find a shaded walking loop|A route with shade|Mark shaded stretches on a familiar route. Locate a place to rest along the way. Choose a turn back point that keeps the walk manageable.
        prepare for a seated class|Seated activity options|Ask the instructor which activities can be done seated. Check whether the venue supplies suitable chairs. Reserve the right space before attending.
        review my training shoes|Shoe wear check|Compare the soles of both shoes. Inspect the laces and seams for wear. Set aside any pair that needs attention before your next session.
        refresh my training clothes|Ready for the next visit|Separate damp kit from clean clothes. Follow the care labels. Put a dry set aside for the next training day.
        check my resistance bands|Equipment wear|Lay the bands flat in good light. Look for splits or thinning. Set damaged bands aside and tell the instructor.
        track my water refills|Bottle and glass sizes|Use your usual glass to measure one bottleful. Note how many glasses it holds. Count only the portion you actually finished in your log.
        plan a team practice|Team availability|Collect the times teammates can attend. Check the pitch booking against those times. Agree on a backup venue before confirming.
        prepare for a football trial|Trial day details|Read the organiser's arrival instructions. Find the correct entrance and reporting desk. Set aside any documents the organiser requested.
        review my passing choices|Passing decisions|Watch one possession from a match. Count the passing options before each touch. Ask your coach about one option you missed.
        close out a training block|End of a training block|Find the goal you agreed with your coach. Match it to evidence from your session notes. Bring one success and one unresolved question to your review.
    """)

    group("Save More Money", "life:money", """
        compare prices across apps|The same basket|Build the same basket on two shopping apps. Remove optional extras on each. Compare the final totals for the same delivery area.
        calculate a coupon threshold|Is the coupon worth it|Find the amount missing from the coupon minimum. Compare that gap with the actual discount. Skip extra items you would not otherwise need.
        check a bundle deal|Bundle or separate items|List the pieces of the bundle you would use. Add up their separate prices. Compare that total with the full bundle price.
        check a second item offer|The extra item|Read which item qualifies for the offer. Compare the cost of a single item with the pair. Decide who would actually use the spare.
        compare a local market trip|Market day costs|Price a small list at the market. Add the return fare. Compare that figure with the same list at the neighbourhood shop.
        set a price watch|A price worth waiting for|Choose a model and your maximum total cost. Save that target in Save Money. Pick a date to revisit it before you need the item.
        test a flash sale claim|Before the countdown ends|Ignore the countdown for a moment. Look for the same item outside the sale. Compare both totals with your original spending limit.
        check student discounts|Student concessions|Find the official student price. Check which courses or institutions qualify. Check whether the saving lasts until you finish studying.
        check senior concessions|Senior concessions|Find the provider's published eligibility rules. Check which days and services they cover. Note what proof to bring without sharing it here.
        compare used textbooks|Used textbook value|Match the required edition at two secondhand stalls. Check for missing pages or exercises already filled in. Compare the usable copies.
        weigh a rental against ownership|Rent or own|Estimate how many times you will use the item. Multiply the hire charge by that number. Compare the result with the purchase and upkeep costs.
        plan a tool loan|Borrow before shopping|Name the tool your task needs. Ask whether a friend or local lending group has one. Agree on collection and return before dropping it from your list.
        estimate printer running costs|Printing costs|Find the refill price and expected page count. Estimate the cost per sheet including paper. Compare it with a nearby print shop.
        compare appliance running costs|Beyond the sticker price|Find annual energy figures on two comparable labels. Multiply both by the same local unit rate. Compare the yearly difference with the price gap.
        check spare part availability|Replacement parts|Find the part that usually wears out. Ask two sellers about its price and supply. Flag any model with no clear replacement option.
        estimate clothing cost per wear|Value per wear|Count the occasions when you could use the garment. Add likely alterations to its price. Divide by those occasions before deciding.
        plan a school supply reuse day|School supplies to reuse|Collect last term's supplies. Test the pens and count unused notebook pages. List only the gaps against the new class requirements.
        compare transport for a group|One ride or several tickets|Count the travellers going both ways. Add individual fares for the group. Compare with a shared ride including waiting charges.
        check luggage charges|The full travel fare|List the bags you need to take. Check the allowance on each fare. Add any luggage charges before comparing routes.
        check a cancellation policy|Changing a booking|Find the last date for a free change. Compare the later change fee with the flexible fare difference. Mark when your plans will be certain.
        compare hostel meal plans|Meals you will use|Count the meals you expect to eat on campus. Exclude weekends away. Compare the cost per usable meal with the canteen menu.
        track food waste|What goes unused|List what was left unused this week. Estimate its cost from your shopping list. Reduce the quantity of one frequently wasted item next time.
        compare loose produce|Cost of usable produce|Weigh the amount you would normally use. Compare loose and prepacked prices for that amount. Include the portion likely to go unused.
        plan a shared bulk purchase|A shared household pack|Ask a neighbour how much they could use. Divide the pack by the agreed quantities. Check each share against smaller packs before committing.
        price a homemade celebration|Celebration at home|List decorations you can reuse. Estimate materials for the remaining pieces. Compare the total with a ready-made kit.
        check automatic add ons|Unexpected extras|Read each line of the basket summary. Identify extras you did not select yourself. Compare the total with and without those extras.
        track a promised refund|Refund follow-up|Note the amount and expected date from the seller. Check whether it arrived. If it is overdue, use the shop's official support channel.
        prepare a warranty request|Warranty coverage|Find the purchase date and the stated coverage period. Describe the fault in one line. Check whether the seller requires an inspection first.
        compare recharge durations|Cost per covered day|Find how long each pack stays active. Divide each price by its covered days. Check the cheaper daily option has the calls you need.
        review an annual membership|Cost per visit|Count visits from the last year. If you went, divide the annual fee by that count. Flag an unused membership for review.
    """)

    group("Learn a New Skill", "life:skills", """
        edit a cut on movement|Cut on motion|Choose two angles of the same action. Join them halfway through the movement. Watch the join slowly for a repeated or missing motion.
        clean up spoken audio|Clearer dialogue|Listen to your clip with headphones. Mark the moments when background sound covers a word. Reduce that sound and compare both versions.
        sync sound with a clip|Sound in sync|Find a visible clap in your footage. Match it with the sharp peak in your own recording. Play the ending to check that both still line up.
        reframe a vertical clip|A vertical edit|Make a vertical copy of a wide clip. Follow the subject through the scene. Adjust the crop where a face or useful detail leaves the frame.
        compare video export sizes|A smaller video file|Export the same short clip at two quality levels. Compare the file sizes. Watch fine detail on your phone before choosing a version.
        practice a voice over|Voice over timing|Mark three moments that need explanation in your footage. Draft one short line for each. Read along with the clip to find where you rush.
        draw a storyboard|Plan before filming|Divide paper into six boxes. Sketch one action per box. Ask a friend to describe the sequence without hearing your explanation.
        practice an AI prompt|A clearer request|Ask for an explanation of a familiar idea. Repeat the request with a specific audience and length. Compare which response fits that audience.
        fact check an AI answer|Check a generated claim|Choose a factual claim from a generated answer. Look for it in the original publication. Rewrite the claim to match the evidence you found.
        test an AI summary|What got left out|List three facts from a short public article. Compare them with an AI summary. Mark any omitted condition that changes the meaning.
        label sample data|Consistent labels|Define two labels for a set of public images. Sort ten examples. Set aside the ambiguous ones and refine the rule that caused confusion.
        separate training examples|A fair test set|Group similar examples from a practice dataset. Set one group aside before fitting a model. Check that copies of those examples stayed out of training.
        build a simple baseline|A starting score|Find the most common class in a practice dataset. Use it as the guess for every test item. Count correct guesses before trying a learned model.
        read a confusion matrix|Prediction errors|Locate the row for one actual class. Trace its incorrect predictions across the columns. Count which other class it is mistaken for most often.
        practice spreadsheet sorting|Keep rows together|Make a sample table of books and page counts. Sort the entire table by page count. Check that each title still has its original count.
        build a spreadsheet formula|Relative cell references|Enter quantities and prices in two columns. Multiply the first pair in a third column. Fill down and inspect the last formula.
        choose a chart scale|An honest chart|Plot the same small dataset with two vertical scales. Compare how large the change appears. Label the units and explain the scale you keep.
        practice a science estimate|Estimate before measuring|Estimate the length of a familiar object. Measure it using the same units. Calculate how far the estimate was from the measurement.
        diagram a science process|From cause to effect|Pick a familiar process such as evaporation. Draw arrows between the stages. Label each arrow with the change it represents.
        prepare a legal timeline|Facts in order|Read a fictional dispute. Put the dated events in order. Mark where two witnesses give different accounts of the same event.
        practice a witness question|Neutral questions|Draft a question about a fictional event. Remove wording that assumes an answer. Ask a study partner what facts the revised question leaves open.
        calculate a shop margin|Margin exercise|Choose a fictional selling price and cost. Subtract the cost from the price. Divide the difference by the selling price to find the margin.
        build a cash flow calendar|Timing of cash flows|Use a fictional shop's weekly figures. Mark the days money arrives and expenses fall due. Find the lowest running balance on the calendar.
        practice football commentary|Describe a passage of play|Mute a short match clip. Describe the ball movement in plain language. Replay it and mark one run you missed away from the ball.
        annotate a football formation|Shape without the ball|Pause a match when possession changes. Sketch how the defending lines move. Compare the gaps before and after the change.
        practice phone dictation|Hands-free writing practice|Open a blank practice note. Dictate two sentences with punctuation. Compare the result with what you said and correct one word.
        practice making text larger|Readable phone text|Find the text size control on your phone. Try a larger size and open a familiar message. Keep the size that fits the words comfortably.
        rehearse a video meeting|Join a meeting confidently|Use the preview in your meeting app. Locate the mute and camera controls. Practice leaving the preview without joining a real meeting.
        practice finding a file|Find a saved document|Save a sample document with a distinctive name. Close the document. Find it again by name and identify the folder it lives in.
        learn a keyboard shortcut|One useful shortcut|Pick an editing command you often use. Find its shortcut in the menu. Try it twice on a disposable practice document.
    """)

    group("Stop Procrastinating", "life:focus", """
        measure a scrolling habit|Time spent scrolling|Find yesterday's usage for the app you open most. Compare it with the time you intended to spend. Reserve part of the difference for a task.
        plan a phone free meal|A screen break at lunch|Choose where the phone will rest during lunch. Tell anyone expecting a reply when you will be back. Check whether you reached for it during the meal.
        replace a social media break|A different short break|Name what you usually open between tasks. Put a short alternative such as a puzzle within reach. Try it at your next break.
        clear my browser tabs|One window for work|Save useful articles to a reading list. Close unrelated tabs. Keep the reference and the document you need side by side.
        collect distracting ideas|Ideas for later|Keep a scrap of paper beside your work. Jot down distractions without switching tasks. Sort the notes after the work block.
        compare planned time with actual time|A better time estimate|Estimate how long a familiar chore will take. Record the actual start and finish. Use the difference to adjust your next estimate.
        find my best focus hour|When work feels easier|Try similar short exercises at two different times. Count interruptions in each. Reserve the calmer period for work that needs concentration.
        leave a gap between tasks|A realistic transition|Choose two appointments that sit close together. Count the time needed to pack up and travel. Move the flexible appointment if the gap is too small.
        agree on a quiet hour|Shared space agreement|Ask a housemate when they need the shared room. Agree on a quiet period. Choose a signal that means an interruption can wait.
        plan around a power cut|An offline work block|Find a task that needs no mains power. Put its materials together before the interruption. Save online work and mark where to resume.
        pair up for accountability|A work partner|Agree on one outcome each with a friend. Work separately until an agreed time. Compare what you actually finished without ranking each other.
        prepare for a study group|A useful study session|Collect one question from each participant. Put the shared difficulty first. Assign someone to record what the group resolves.
        divide a group assignment|Clear responsibilities|List the parts of the assignment. Agree on one owner for each part. Set a common time to combine the pieces.
        map my revision gaps|Exam topics to revisit|Copy the headings from the syllabus. Mark each as familiar, uncertain or new. Put the first uncertain topic into Focus with a practice question.
        plan spaced revision|Three revision visits|Choose a concept you studied recently. Mark a short recall session for tomorrow. Reserve two later dates to revisit your weakest answer.
        prepare for a viva|Oral exam practice|Choose a diagram from your course. Explain it without notes in one minute. Ask a study partner to challenge one assumption.
        recover a missed lecture|Catch up on class|Find the topic in the course outline. Borrow a classmate's notes with permission. List the examples you still need the teacher to explain.
        finish a scholarship application|Application checklist|Read the eligibility section. List the required documents in your own notes. Reserve a separate review slot before the closing date.
        prepare a job application|Match a role|Highlight three requirements in a job description. Match each with a real example from your work. Mark the example that needs clearer evidence.
        organize a football trial video|A clip shortlist|Read the trial requirements. Mark timestamps for three relevant moments in your own footage. Put the clearest example first for review.
        plan a science project display|Display board plan|Sketch spaces for the question, method and result. Place the clearest diagram in the middle. Check the headings from a few steps away.
        prepare a moot court bundle|A hearing folder|Number the documents for a practice hearing. Match each argument to a page. Try retrieving a cited page without breaking your explanation.
        assemble a finance project|A traceable calculation|List every figure in your sample report. Match each one to a source table. Flag any total you cannot reproduce.
        tackle an unfinished form|A form in stages|Read the whole form once. Mark the sections that need information from elsewhere. Complete the independent sections privately first.
        sort a pile of letters|Paperwork triage|Put dated notices in one pile and reference letters in another. Arrange notices by deadline. Add only the earliest action to Focus.
        prepare for an appointment|An appointment note|Write the one question you need answered. Gather the requested papers. Put the note with the papers before leaving.
        tidy a single drawer|One small space|Empty one drawer onto a clear surface. Group items by use. Return only what belongs there and put the rest in a sorting tray.
        cut down a recurring chore|Make a chore easier|List the steps in a chore you avoid. Find the step that takes the most setup. Store its supplies together before your next attempt.
        rehearse a difficult conversation|A clear opening line|Name the issue without assigning blame. Draft a specific request. Say it aloud and remove words that make it harder to hear.
        define a finish line|Enough for this version|List what the finished work must include. Move optional polish to a separate list. Check the essentials once before closing the draft.
    """)

    group("Call Family More", "family", """
        find a shared calling window|When both phones are free|Write down a relative's usual free hour in their local time. Convert it to your time. Check whether that window works on a weekday.
        plan a short tea call|A call over tea|Ask a relative when they usually have tea. Suggest spending the first few minutes of that break together by phone. Keep a small update ready.
        prepare a call after a long gap|Reconnect gently|Think of something the two of you enjoyed together. Draft an opening line about it. Offer a brief chat without asking why contact stopped.
        arrange a regular check in|A call you both want|Ask whether a regular call would be welcome. Agree on a day and a backup time. Add the next call to your own calendar.
        plan a call during hostel life|News from the hostel|Find a quiet corner outside study hours. Pick one highlight and one difficulty from campus life. Ask what has changed at home.
        prepare a first day follow up|After a first day|Check when the new job or class ends. Think of a question about the people they met. Let them choose whether to talk now or later.
        plan a call after an exam|After the exam|Check when the exam finishes. Ask how they would like to unwind. Leave discussion of marks to them.
        plan a match day chat|A fan in the family|Find out when the match ends. Ask which moment surprised them. Compare your favourite moments without giving away a result they missed.
        plan a moving day check in|A new place|Find a time after the move. Ask what they have managed to unpack. Offer one specific kind of help they can accept or decline.
        plan a quiet support call|Listening first|Ask whether a conversation would help today. Let the other person choose the topic. Ask before offering suggestions.
        practice listening on a call|Give someone room|Choose one open question. Let the answer finish before speaking. Repeat the main point in your own words and check you understood.
        remember an unfinished conversation|Pick up the thread|Recall one plan a relative mentioned last time. Ask what happened next. Make a short private note of any follow-up you promised.
        offer a homework call|Study together by phone|Ask which exercise is causing trouble. Let the student explain the part they understand. Work through one similar example together.
        practice a home language together|A phrase from home|Ask an elder for a phrase they use every day. Repeat it back slowly. Try using it naturally before ending the call.
        plan a family quiz call|Three family questions|Prepare three light questions about shared experiences. Invite each person to add a clue. Let the youngest participant choose the next topic.
        compare family recipes|Two ways to cook it|Ask two relatives how they prepare the same dish. Compare the order of the steps. Keep both versions with their permission.
        label a family album together|Who was there|Pick one old album page for a private conversation. Ask who is pictured and where it was taken. Mark uncertain details for a second check.
        draw a family tree together|Family connections|Choose one branch of the family. Ask a relative how the people are related. Sketch the connections privately and leave uncertain links blank.
        arrange a shared hobby call|A hobby to share|Choose a hobby you both enjoy. Agree on one small thing to bring to the call. Take turns showing what you made or learned.
        plan a reading call with a child|A story by phone|Agree on a short story with the child's caregiver. Arrange a suitable time. Pause halfway through the story to ask what might happen next.
        coordinate a family pickup|An agreed meeting point|Confirm the arrival time directly with the traveller. Agree on a recognisable meeting point. Choose what to do if the arrival is delayed.
        organize a family outing vote|An outing everyone can join|Shortlist two accessible places. Ask which travel times suit everyone. Count the preferences before settling on a plan.
        share family care duties|Who can help this week|List the practical tasks someone has asked for help with. Ask who can cover each task. Check for gaps without sharing personal details.
        arrange help with a phone|One phone skill together|Ask which everyday phone action feels difficult. Demonstrate it with a harmless example. Give the person time to try it independently.
        prepare a large print contact list|Names within easy reach|Choose a few trusted contacts together. Write the agreed names and numbers privately in large type. Check that the intended reader can find each name.
        set up a family call favourite|A shortcut for calls|Ask which relative should be easiest to reach. Find the verified contact together. Practice locating the favourite without placing a call.
        plan a low data conversation|A lighter way to talk|Ask whether a voice call or short text is easier today. Agree on the channel before connecting. Keep a text alternative if the line drops.
        prepare a family voice note|One short voice note|Pick a single update for a relative. Rehearse it in their preferred language. Listen to your own draft before deciding whether to share it.
        time a WhatsApp greeting|Greetings across time zones|Find the recipient’s local morning on your clock. Set a personal reminder for that window. Verify the intended chat before sending it yourself.
        draft a callback message|Busy now, free later|Find a realistic time when you can talk. Draft a short note offering that window. Check the recipient and time before sending it yourself.
    """)

    group("Post More Online", "post", """
        build a list of post ideas|Ideas from the day|Recall one problem, one discovery and one useful shortcut from today. Give each a working title. Keep the one you can illustrate yourself.
        define a reader for my post|One reader in mind|Describe the person who needs the information. List what they already know. Remove the explanation they can safely skip.
        test two opening lines|A stronger opening|Draft one opening as a question and another as a concrete example. Read both aloud. Keep the one that makes the subject clear sooner.
        trim a long caption|Room for the point|Underline the main idea in a caption. Remove repeated adjectives and background details. Check the shorter version still explains the image.
        prepare a comment policy|A clear discussion space|Name the discussion you want to encourage. Draft a short boundary against personal attacks. Decide which replies need a private review.
        draft an audience poll|A useful poll|Choose a decision your readers can help with. Draft options that do not overlap. Include a way to suggest something different.
        outline a post series|A series in three parts|Choose a topic too broad for one post. Divide it into a beginning, an example and a common mistake. Give each part a useful ending.
        build a thread from a talk|From talk to thread|Mark three claims from your own presentation. Pair each with an example. Arrange them so readers can follow without seeing the slides.
        prepare a newsletter opening|A reason to keep reading|Choose the most useful item in the issue. Draft a two-line introduction to it. Check that the first link leads to the promised item.
        draft an event recap|After an event|Identify the question the event addressed. Describe one demonstration you saw. Include a public resource for people who missed it.
        draft a local event notice|An event invitation|Confirm the public venue and the start time with the organiser. Add travel or access information. Include a way to check for changes.
        prepare a correction notice|Correcting the record|Find the exact statement that needs correction. Draft the corrected wording with its source. State when the update was made.
        draft an interview excerpt|An approved quotation|Choose a short passage from an interview you may publish. Verify the wording with the speaker. Add enough context to explain the question.
        prepare a guest introduction|Introduce a guest|Ask the guest for their preferred name and role. Pick one relevant project they approve. Read the introduction back to them for corrections.
        draft a community spotlight|A local contribution|Ask a volunteer which part of their work they would like described. Check the outcome with the group. Offer the volunteer a chance to review the draft.
        outline a student portfolio post|A piece of student work|Choose an assignment you may share. Explain the constraint you worked around. Include a small sample that shows your own contribution.
        draft a behind the scenes post|How the work gets done|Choose a stage people rarely see. Describe a tool you used at that stage. Explain one choice that changed the outcome.
        draft a comparison post|Side by side|Choose two approaches to the same task. Compare them using the same time and materials. Explain who might prefer each approach.
        prepare a short video cover|A readable cover|Choose a still from your own video. Place a short title away from the edges. Shrink the preview to phone size and check the title.
        mark chapters for a video|Video chapter list|Play the finished edit. Record the time each topic starts. Test the timestamps against the final version before adding them to the description.
        check a vertical video layout|Clear of the controls|Preview the clip in portrait view. Check where the platform places its controls. Move essential text away from those areas.
        prepare an audio description|Describe the action|Watch a silent section of your video. Identify an important action missing from the dialogue. Draft a description that fits in a natural pause.
        make a post easier to read|Plain language pass|Circle specialist terms in the draft. Replace each with an everyday word or a short example. Break up the longest paragraph.
        test a post on a small screen|Phone preview|View the draft at a larger text size. Look for clipped lines or overlapping labels. Adjust the layout and preview it again.
        label links in a post|Useful link labels|Read each link label without its paragraph. Replace vague labels with the destination or task. Check that repeated labels lead to the same place.
        check the order of a thread|Thread continuity|Read only the last line of each part and the first line of the next. Fix missing transitions. Verify the part numbers after editing.
        find duplicate queue entries|Avoid a repeated post|Sort upcoming drafts by platform. Compare their opening lines and links. Flag accidental duplicates for review before changing the queue.
        plan a break from posting|Time away|Mark the dates you will be offline. Identify scheduled drafts that invite urgent replies. Move those reviews to a day you can respond.
        archive a finished campaign|A reusable project folder|Gather the final copy, permitted artwork and public links. Group them by platform. Record one change you would make in a future campaign.
        review an inactive profile|A current profile|Read your public description as a first-time visitor. Check that it still describes your work. Replace an outdated link in a draft for review.
    """)
}
