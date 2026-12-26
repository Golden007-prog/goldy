package `in`.goldenskaraoke.sankalp.brain

import `in`.goldenskaraoke.sankalp.platform.encodeUrlParam
import kotlinx.datetime.Instant
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DiscoveryRoutesTest {
    private val day = LocalDate.parse("2027-01-02")
    private val clock = Instant.parse("2027-01-01T00:00:00Z")
    private val sources = setOf(
        "www.google.com", "www.youtube.com", "en.wikipedia.org", "en.wikibooks.org",
        "books.google.com", "openlibrary.org", "scholar.google.com", "commons.wikimedia.org",
        "news.google.com", "open.spotify.com", "github.com", "stackoverflow.com"
    )

    @Test fun everyTopicHasItsOwnNameAndDirectRoute() {
        val topics = DiscoveryRoutes.topics
        assertEquals(840, topics.size)
        assertEquals(840, topics.map { it.name.lowercase() }.distinct().size)
        val subjects = topics.groupBy { it.subject }
        assertEquals(42, subjects.size)
        assertTrue(subjects.values.all { it.size == 20 })
        for ((id,topic) in topics.withIndex()) {
            assertEquals(id, topic.id)
            assertEquals(topic, DiscoveryRoutes.fromRoute(assertNotNull(DiscoveryRoutes.route("study " + topic.name)))?.topic)
        }
    }

    @Test fun allCompatibleRequestsProduceUniqueHandoffsNotCountingCalendarVariants() {
        val targets = mutableSetOf<String>()
        val hosts = mutableSetOf<String>()
        val apps = mutableSetOf<String>()
        var links = 0
        for (topic in DiscoveryRoutes.topics) {
            for (purpose in DiscoveryPurpose.entries) {
                if (!purpose.supports(topic)) continue
                val input = purpose.query(topic)
                assertTrue(input.contains(topic.name))
                val form = purpose.form
                if (form != null) {
                    val plan = assertNotNull(AppShortcuts.plan(
                        form, input, purpose.subject(topic), day = day, start = "15:00", now = clock, zone = TimeZone.UTC
                    ), topic.name + " / " + purpose.id)
                    assertNull(plan.url)
                    assertNull(purpose.link(topic))
                    assertTrue(targets.add(listOf(form.name, plan.input, plan.subject).joinToString("|")), topic.name)
                    apps.add(form.app)
                } else {
                    val url = assertNotNull(purpose.link(topic), topic.name + " / " + purpose.id).url
                    val host = url.removePrefix("https://").substringBefore('/')
                    assertTrue(url.startsWith("https://") && host in sources, url)
                    assertFalse(url.contains("dir_action") || "@" in url || " " in url)
                    assertTrue(url.endsWith(encodeUrlParam(input)), url)
                    assertTrue(targets.add(url), url)
                    hosts.add(host)
                    links++
                }
            }
        }
        assertEquals(sources, hosts)
        assertEquals(8, apps.size)
        assertEquals(840 * 8, targets.size - links)
        assertEquals(DiscoveryRoutes.count, targets.size)
        assertTrue(targets.size >= 20_000)
        println("Validated " + links + " public searches and " + (targets.size - links) + " editable app requests.")
    }

    @Test fun everySupportedVoiceRequestRoundTripsWithoutAliasesOrActionCollisions() {
        val routes = mutableSetOf<String>()
        val commands = mutableSetOf<String>()
        for (topic in DiscoveryRoutes.topics) for (purpose in DiscoveryPurpose.entries) {
            val pair = DiscoveryRoutes.Selection(topic, purpose)
            if (!purpose.supports(topic)) {
                assertNull(DiscoveryRoutes.route(pair.command))
                assertNull(DiscoveryRoutes.fromRoute(pair.route))
                assertNull(purpose.link(topic))
                continue
            }
            assertTrue(routes.add(pair.route))
            assertTrue(commands.add(pair.command.lowercase()))
            assertEquals(pair.route, DiscoveryRoutes.route(pair.command), pair.command)
            assertEquals(pair, DiscoveryRoutes.fromRoute(pair.route))
            val nav = LocalCommands.handle("Hey Goldy, " + pair.command + ".",
                life = { error("A resource request cannot change a goal") }) { error("Unexpected device action") }
            assertEquals(pair.route, nav?.removePrefix(LocalCommands.NAV)?.substringBefore('|'), pair.command)
            assertNull(GoalCoach.parse(pair.command))
            assertNull(PracticeRequests.recognize(pair.command))
        }
        assertEquals(DiscoveryRoutes.count, routes.size)
    }

    @Test fun everyTopicOffersAnActionInEachVisibleSection() {
        for (topic in DiscoveryRoutes.topics) for (section in DiscoverySection.entries) {
            assertTrue(DiscoveryPurpose.entries.any { it.section == section && it.supports(topic) }, topic.name)
        }
    }

    @Test fun naturalCommandsUseOnlyTheExactSelectedTopic() {
        assertEquals(DiscoveryRoutes.LIBRARY, DiscoveryRoutes.route("Open study library!"))
        assertEquals("discover:0:questions", DiscoveryRoutes.route("Find practice questions on fractions."))
        val video = assertNotNull(DiscoveryRoutes.route("find a video on photosynthesis"))
        val selection = assertNotNull(DiscoveryRoutes.fromRoute(video))
        assertEquals("Photosynthesis", selection.topic.name)
        assertEquals(DiscoveryPurpose.Video, selection.purpose)
        assertEquals("YouTube", selection.purpose?.app)
        assertTrue(DiscoveryRoutes.route("find a video on cutting on action") != null)
    }

    @Test fun unsafeOrUnsupportedRequestsNeverReachTheEditor() {
        for (raw in listOf("find a map on fractions", "find a video on fractions and pay", "study physics checkout",
            "send a whatsapp to read poetry", "find a video on https://bad.invalid", "type study fractions",
            "find a video on fractions and then open camera", "study ১২৩৪", "study fractions, pin", "study x", "x".repeat(1024))) {
            assertNull(DiscoveryRoutes.route(raw), raw)
        }
        for (route in listOf("discover:-1", "discover:840", "discover:+0", "discover:00", "discover:0:",
            "discover:0:map", "discover:0:video:extra", "discover:0:unknown", "other:0:video")) {
            assertNull(DiscoveryRoutes.fromRoute(route), route)
        }
    }

    @Test fun practicalDestinationsAreFilteredBySubject() {
        fun available(name: String) = DiscoveryRoutes.topics.first { it.name == name }.let { topic ->
            DiscoveryPurpose.entries.filter { it.supports(topic) }.toSet()
        }
        assertTrue(DiscoveryPurpose.Place in available("Sundarbans"))
        assertFalse(DiscoveryPurpose.Place in available("Time zones"))
        assertTrue(DiscoveryPurpose.Code in available("Python lists"))
        assertFalse(DiscoveryPurpose.Code in available("Pencil shading"))
        assertTrue(DiscoveryPurpose.Material in available("Watercolour painting"))
        assertFalse(DiscoveryPurpose.Material in available("Separation of powers"))
        assertTrue(DiscoveryPurpose.Worked in available("Quadratic equations"))
    }

    @Test fun punctuationAndCaseDoNotBreakSubjectSearch() {
        assertEquals("Newton's laws of motion", DiscoveryRoutes.search("Newtons laws", null).first().name)
        assertTrue(DiscoveryRoutes.search("Python", DiscoveryGroup.Arts).isEmpty())
        assertTrue(DiscoveryRoutes.search("paragraph", DiscoveryGroup.Words).isNotEmpty())
        assertEquals("CSS grid", DiscoveryRoutes.search("css grid", null).first().name)
    }
}
