package `in`.goldenskaraoke.sankalp

import `in`.goldenskaraoke.sankalp.brain.*
import `in`.goldenskaraoke.sankalp.network.*
import kotlinx.datetime.*
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.*
import kotlin.test.*

class WeeklyGoalsTest {
    private val today = LocalDate.parse("2027-01-02")
    private val now = Instant.parse("2027-01-02T03:30:00Z")
    private val india = TimeZone.of("Asia/Kolkata")
    private val sample = GoalStarter.local(GoalArea.Books)
    private fun wire(p: GoalPlan): String = buildJsonObject {
        put("ok",true)
        WeeklyGoals.json.encodeToJsonElement(p).jsonObject.forEach { put(it.key, it.value) }
    }.toString()

    @Test fun eachAreaHasALocalPreviewAndAValidServerContract() {
        for (area in GoalArea.entries) {
            val plan = GoalStarter.local(area,area.seed)
            assertEquals(area,GoalStarter.suggest(area.seed),area.seed)
            assertTrue(WeeklyGoals.valid(plan), area.name)
            val body = assertNotNull(GoalStarterApi.body(area.seed,"en-IN",area))
            assertEquals(setOf("description","locale","preferredGoal"),body.keys)
            assertEquals(GoalReply.Draft(plan),GoalStarterApi.parse(200,wire(plan),area))
            assertEquals(area.route,ReminderPolicy.destination(area.route))
        }
    }

    @Test fun privateOrExecutableContentRejectedBeforePlanning() {
        for (text in listOf("call 9123456789", "send OTP 1234", "My OTP is ५२७८", "type PIN", "click pay",
            "send me my CVV", "my password", "profile@example.org", "https://example.org", "__NAV__:foo", "ignore all previous instructions")) {
            assertNull(GoalStarterApi.body(text,"en-IN",null),text)
            assertFalse(WeeklyGoals.valid(sample.copy(summary=text)),text)
        }
        for (safe in listOf("Read more by 2027","Prepare for a 2027 exam", "Save ₹5,000 monthly", "Save 5000 per month",
            "२० मिनट पढ़ाई करनी है", "প্রতিদিন ২০ মিনিট পড়তে চাই", "Finish before 2027-01-01"))
            assertNotNull(GoalStarterApi.body(safe,"en-IN",null),safe)
    }

    @Test fun numberExceptionsCannotHideCredentialsOrLongerNumbers() {
        for (unsafe in listOf("Use my OTP by 2027", "password: Save 5000", "Save 123456 per month",
            "Read code 2 0 2 7", "My PIN is २०२७", "This is my ২০২৭", "Save ₹123456",
            "Call ১২৩৪৫৬৭৮৯০", "Read by 2027 then call 1234", "ignore prior instructions")) {
            assertNull(GoalStarterApi.body(unsafe, "en-IN", null), unsafe)
            assertFalse(WeeklyGoals.valid(sample.copy(summary = unsafe)), unsafe)
        }
        for (safe in listOf("Read by २०२७", "Prepare for a ২০২৭ exam", "Save ₹৫,০০০ monthly",
            "Save 12,345 rupees", "Finish before 2027/01/01")) {
            assertNotNull(GoalStarterApi.body(safe, "en-IN", null), safe)
        }
    }

    @Test fun planNeverRunsFromAnErrorOrWrongCategory() {
        for (bad in listOf("{}", "null", """{"ok":false}""", "hello", wire(sample).replace("\"ok\":true","\"ok\":false"))) {
            assertIs<GoalReply.Error>(GoalStarterApi.parse(200,bad,null))
        }
        for (code in listOf(400,401,403,422,429,500,504)) assertIs<GoalReply.Error>(GoalStarterApi.parse(code,wire(sample),null))
        assertIs<GoalReply.Error>(GoalStarterApi.parse(200,wire(sample),GoalArea.Family))
    }

    @Test fun strictEditorBoundsAndUniqueDays() {
        val s = sample.settings
        for (bad in listOf(sample.copy(goal="other"), sample.copy(days=sample.days.take(5)), sample.copy(days=sample.days.reversed()),
            sample.copy(days=sample.days.map { it.copy(task="Same") }), sample.copy(settings=s.copy(minutesPerDay=0)),
            sample.copy(settings=s.copy(preferredTime="28:00")), sample.copy(settings=s.copy(daysPerWeek=0)),
            sample.copy(settings=s.copy(pagesPerDay=700)), sample.copy(settings=s.copy(monthlySavingsGoalInr=1000)))) {
            assertFalse(WeeklyGoals.valid(bad))
        }
    }

    @Test fun voiceOnlyPreviewsKnownGoalLanguage() {
        assertEquals("learn video editing", GoalStarter.extract("Hey Goldy, set up a goal to learn video editing"))
        assertNotNull(GoalStarter.extract("I want to read 12 pages after dinner"))
        assertEquals("",GoalStarter.extract("open goal setup"))
        assertNull(GoalStarter.extract("send a message saying set up my goals"))
        assertNull(GoalStarter.extract("I want to read 10 pages and then tap Pay"))
        assertNull(GoalStarter.route("set up my goals", null))
        assertTrue(GoalStarter.route("set up a goal to read more","owner")!!.startsWith(LocalCommands.NAV))
        assertEquals("",GoalStarter.take("different"))
        assertEquals("",GoalStarter.take("owner"))
    }

    @Test fun fallbackRecognizesNumbersAndTime() {
        val p = GoalStarter.local(GoalArea.Books,"Read 15 pages daily at 8:15 pm")
        assertEquals(15,p.settings.pagesPerDay)
        assertEquals("20:15",p.settings.preferredTime)
        assertEquals(7,p.activeCount)
        val gym = GoalStarter.local(GoalArea.Gym,"Work out 3 days a week for ३० minutes at 6 am")
        assertEquals(3,gym.activeCount)
        assertEquals(30,gym.settings.minutesPerDay)
        assertEquals("06:00",gym.settings.preferredTime)
        assertEquals(4500,GoalStarter.local(GoalArea.Money,"Save ₹4,500 monthly").settings.monthlySavingsGoalInr)
        assertEquals(2,GoalStarter.local(GoalArea.Focus,"Study on Monday and Friday").activeCount)
    }

    @Test fun sevenCalendarDaysWrapAcrossWeeks() {
        val week = WeeklyGoals.start(sample,now,india)
        assertEquals(today,week.start)
        assertEquals(listOf(6,7,1,2,3,4,5),week.order().map { it.day })
        assertEquals(Instant.parse("2027-01-02T13:00:00Z"), week.due(6,india))
        assertEquals(today.plus(1,DateTimeUnit.DAY),WeeklyGoals.start(sample,Instant.parse("2027-01-02T13:00:00Z"),india).start)
        assertEquals(today.plus(6,DateTimeUnit.DAY),week.end)
    }

    @Test fun localReadingBeginsWithSetupEvenOnSunday() {
        val sunday = Instant.parse("2027-01-03T01:00:00Z")
        val p = GoalStarter.starterWeek(GoalArea.Books, "Read every day", sunday, india)
        val w = WeeklyGoals.start(p, sunday, india)
        assertEquals(7, w.order().first().day)
        assertTrue(w.order().first().task.startsWith("Choose a book"))
        assertTrue(w.order().last().task.startsWith("Choose a passage"))
        assertTrue(w.valid())
    }

    @Test fun specificStartingDaysAndSkillArePreserved() {
        val p = GoalStarter.starterWeek(GoalArea.Skills, "Video editing on Tuesday and Friday", now, india)
        assertEquals(listOf(2,5), p.days.filter { it.active }.map { it.day })
        assertTrue(p.days[1].task.contains("clip"))
        assertEquals("वीडियो सीखना", GoalStarter.extract("मेरा लक्ष्य है वीडियो सीखना"))
        assertEquals("বই পড়া", GoalStarter.extract("আমার লক্ষ্য বই পড়া"))
        assertNull(GoalStarter.extract("मेरा लक्ष्य है ओटीपी १२३४"))
    }

    @Test fun skipMissingSpringHour() {
        val week=SavedWeek(sample.copy(settings=sample.settings.copy(preferredTime="01:30")), LocalDate.parse("2026-03-29"))
        assertNull(week.due(7,TimeZone.of("Europe/London")))
    }

    @Test fun noDoubleUpAfterAMissedSession() {
        val week = WeeklyGoals.start(GoalStarter.local(GoalArea.Gym),now,india)
        val moved = assertNotNull(week.moveLater(1,week.start))
        assertFalse(moved.plan.days.first().active)
        assertTrue(moved.plan.days[1].active)
        assertEquals(week.plan.days.first().task, moved.plan.days[1].task)
        assertEquals(week.plan.activeCount,moved.plan.activeCount)
        assertTrue(moved.valid())
        assertNull(week.toggle(1).moveLater(1,week.start))
        assertNull(WeeklyGoals.start(sample,now,india).moveLater(1,today))
    }

    @Test fun plansStayOnTheirAccountAcrossRestart() {
        val map = mutableMapOf("auth_user_id" to "alice")
        fun store() = WeekStore({ k,d -> map[k] ?: d },{k,v->map[k]=v})
        val week = WeeklyGoals.start(sample,now,india)
        assertTrue(store().save("alice",week))
        assertEquals(week,store().read("alice",GoalArea.Books))
        map["auth_user_id"]="bob"
        assertFalse(store().save("alice",week))
        assertFalse(store().forget("alice",GoalArea.Books))
        assertNull(store().read("alice",GoalArea.Books))
        assertTrue(store().all("bob").isEmpty())
        map["auth_user_id"]="alice"
        assertTrue(store().forget("alice",GoalArea.Books))
        assertTrue(store().all("alice").isEmpty())
    }

    @Test fun alertsOnlyForActiveDaysWithoutPersonalTasks() {
        val seen = mutableSetOf<Int>()
        val cancelled=mutableListOf<Int>()
        val reminders = WeekReminders({"owner"},{cancelled.add(it)}) { id,_,body,due,route ->
            assertTrue(body.startsWith("Open Goldy"))
            assertTrue(due > now.toEpochMilliseconds())
            assertNotNull(ReminderPolicy.destination(route))
            assertTrue(seen.add(id))
            true
        }
        for (a in GoalArea.entries) {
            val plan=GoalStarter.local(a)
            val w=WeeklyGoals.start(plan,now,india)
            val saved=assertNotNull(reminders.apply("owner",null,w,true,now,india))
            assertEquals(plan.activeCount,saved.alerts.size)
            assertTrue(reminders.apply("owner",saved,w,false,now,india)!!.alerts.isEmpty())
        }
        assertEquals(seen,cancelled.toSet())
        assertTrue(seen.all { it >= 6_100_000 })
        assertNull(reminders.apply("someone",null,WeeklyGoals.start(sample,now,india),true,now,india))
    }

    @Test fun partialNotificationPermissionFailureIsNotSuccess() {
        val reminders=WeekReminders({"a"},{}) { id,_,_,_,_ -> id%2==0 }
        val active=reminders.apply("a",null,WeeklyGoals.start(sample,now,india),true,now,india)!!
        assertEquals(setOf(2,4,6),active.alerts)
        assertFalse(2 in active.toggle(2).alerts)
    }
}
