package metalgigs.scrape.venues

import metalgigs.*
import metalgigs.scrape.*
import strikt.api.expectThat
import strikt.assertions.hasSize
import strikt.assertions.isEqualTo
import kotlin.test.Test

// Why this reading surface and paging: docs/adr/0008-a-venue-is-read-from-the-surface-its-own-page-reads-from.md
// Why the date is read this way: docs/adr/0010-a-date-is-read-per-venue-and-a-missing-year-is-inferred.md
// Why the copy is scoped this way: docs/adr/0007-a-description-is-the-gigs-own-copy.md
// Why a title is composed from the bill: docs/adr/0006-a-title-is-tidied-as-the-listing-is-read.md
class TheO2VenueGigsSourceTest {

    @Test
    fun `extracts gig events from indigo at The O2, paging past the listing's first batch`() {
        val events = assertScrapesGigs(
            source = IndigoAtTheO2GigsSource(cachedClient(), JoinedActs.keptWhole),
            size = 53,
            first = Gig(
                GigId(indigoAtTheO2.id, GigUrl("https://www.theo2.co.uk/events/detail/timaya")),
                GigTitle("TIMAYA"),
                GigDate(2026, 8, 22),
                PosterUrl("https://www.theo2.co.uk/assets/img/1080X1080-a8eecfe5d3.png"),
                GigDescription(""),
                Lineup.none,
                status = null,
            ),
            last = Gig(
                GigId(indigoAtTheO2.id, GigUrl("https://www.theo2.co.uk/events/detail/bat-50th-anniversary-concert")),
                GigTitle("Fuel Injected Magic! 50th Anniversary Concert"),
                GigDate(2027, 10, 30),
                PosterUrl("https://www.theo2.co.uk/assets/img/Steve-Steinmans-Fuel-Injected-Magic-50th-square-Post3er-jpg-48832cc6ba.jpg"),
                GigDescription(""),
                Lineup.none,
                status = null,
            ),
        )

        // the venue's own page renders 24 and says nothing about the rest, so a size well past that
        // is what stands between the paging breaking and a listing quietly losing two thirds of itself
        expectThat(events.map { it.id.url }.distinct()).hasSize(53)
        expectThat(events.filter { it.date.year == 2027 }).hasSize(11)
    }

    @Test
    fun `extracts gig events from The O2 Arena, paging past the listing's first batch`() {
        val events = assertScrapesGigs(
            source = TheO2ArenaGigsSource(cachedClient(), JoinedActs.keptWhole),
            size = 86,
            first = Gig(
                GigId(theO2Arena.id, GigUrl("https://www.theo2.co.uk/events/detail/ariana-grande-2026")),
                GigTitle("Ariana Grande"),
                GigDate(2026, 8, 19),
                PosterUrl("https://www.theo2.co.uk/assets/img/Static_TM-ArtistImage_2426x1365_ArianaGrande_2026_Photo-copy-square-b4f4051fe8.jpg"),
                GigDescription(""),
                Lineup.none,
                status = null,
            ),
            last = Gig(
                GigId(theO2Arena.id, GigUrl("https://www.theo2.co.uk/events/detail/dungeons-dragons-fan-expo-london-2027")),
                GigTitle("Dungeons & Dragons Fan Expo: London 2027 | Rescheduled"),
                GigDate(2027, 9, 5),
                PosterUrl("https://www.theo2.co.uk/assets/img/DD_1080-x-1080-Press-shot-32a180fd24.jpg"),
                GigDescription(""),
                Lineup.none,
                status = null,
            ),
        )

        expectThat(events.map { it.id.url }.distinct()).hasSize(86)
        // the arena writes "June" and "July" in full where every other month is three letters, so
        // both spellings have to be read - indigo's listing happens to carry neither
        expectThat(events.map { it.date }.filter { it.monthValue in 6..7 }).hasSize(2)
    }

    // The second card on the listing is a run of dates, "23 Aug - 19 Dec 2026", and the year is
    // written only on the end of it.
    @Test
    fun `takes a The O2 start date from a range that writes its year only once`() {
        val html = """
            <div class="date divider-date">
              <span class="m-date__rangeFirst"><span class="m-date__day">28 </span><span class="m-date__month">Dec </span></span>
              <span class="m-date__separator"> - </span>
              <span class="m-date__rangeLast"><span class="m-date__day">3 </span><span class="m-date__month">Jan </span><span class="m-date__year"> 2027</span></span>
            </div>
        """.trimIndent()

        val date = TheO2VenueGigsSource(noHttp, JoinedActs.keptWhole, theO2VenueId = 2, venue = indigoAtTheO2).startDateOf(gigPageOf(html).select(".date").first()!!)

        expectThat(date).isEqualTo(GigDate(2026, 12, 28))
    }

    @Test
    fun `takes a The O2 start date from a single day that writes its own year`() {
        val html = """
            <div class="date divider-date">
              <span class="m-date__singleDate"><span class="m-date__day">22 </span><span class="m-date__month">Aug </span><span class="m-date__year"> 2026</span></span>
            </div>
        """.trimIndent()

        val date = TheO2VenueGigsSource(noHttp, JoinedActs.keptWhole, theO2VenueId = 2, venue = indigoAtTheO2).startDateOf(gigPageOf(html).select(".date").first()!!)

        expectThat(date).isEqualTo(GigDate(2026, 8, 22))
    }

    // the sign-up block and terms are verbatim from a real event page, where the whole page's text
    // carries the site nav and both of these into every gig
    @Test
    fun `scopes The O2's page text to the promoter's copy`() {
        val html = """
            <nav><a>Events</a><a>Visit us</a></nav>
            <div class="content_item textarea">
              <h2>Event Details</h2>
              <div class="event_description expandable"><p>German heavy metal pioneers ACCEPT celebrate their 50th anniversary.</p></div>
            </div>
            <div class="edp-signup"><h2>Sign up for updates and pre-sales</h2><p>We recommend signing up for alerts.</p></div>
            <div class="terms_conditions holder"><h3>Terms of entry</h3><p>Unless otherwise stated, all indigo shows are 3+.</p></div>
        """.trimIndent()

        val pageText = TheO2VenueGigsSource(noHttp, JoinedActs.keptWhole, theO2VenueId = 2, venue = indigoAtTheO2).eventPageContent(gigPageOf(html))!!

        expectThat(pageText).isEqualTo("German heavy metal pioneers ACCEPT celebrate their 50th anniversary.")
    }

    // Don Toliver's rescheduled night, as its page stood on 2026-12-15: the heading with nothing under it.
    @Test
    fun `reads a The O2 page whose promoter wrote nothing as saying nothing`() {
        val html = """
            <ul class="eventDetailList content_item textarea"><li class="item sidebar_event_date">15 Dec 2026</li></ul>
            <div class="content_item textarea">
              <h2>Event Details</h2>
            </div>
            <div class="faq content_item"><div class="dl" data-options="faq_accessible"></div></div>
        """.trimIndent()

        expectThat(source.eventPageContent(gigPageOf(html))).isEqualTo("")
    }

    @Test
    fun `finds no copy on a The O2 page without its details block`() {
        val html = """
            <ul class="eventDetailList content_item textarea"><li class="item sidebar_event_date">15 Dec 2026</li></ul>
            <div class="faq content_item"><div class="dl" data-options="faq_accessible"></div></div>
        """.trimIndent()

        expectThat(source.eventPageContent(gigPageOf(html))).isEqualTo(null)
    }

    @Test
    fun `titles a gig with the acts its tagline bills`() {
        expectThat(billedTitle("Papa Roach", "Plus special guests Landmvrks and Sleep Theory"))
            .isEqualTo(GigTitle("Papa Roach / Landmvrks and Sleep Theory"))
        expectThat(billedTitle("Just Jinger", "with special guest Jesse Clegg"))
            .isEqualTo(GigTitle("Just Jinger / Jesse Clegg"))
        expectThat(billedTitle("The Dualers", "Summer Never Ends Tour with special guest: DJ Ska N Mash"))
            .isEqualTo(GigTitle("The Dualers / DJ Ska N Mash"))
        expectThat(billedTitle("Change", "The Very Best of Change with Special Guests: Jazzie B (Soul II Soul) & Jaki Graham"))
            .isEqualTo(GigTitle("Change / Jazzie B (Soul II Soul) & Jaki Graham"))
    }

    // the page types "Plus" twice, which is how Five Finger Death Punch's tagline really reads
    @Test
    fun `reads a bill whose marker is typed twice`() {
        expectThat(billedTitle("Five Finger Death Punch", "Plus special guests Plus Lamb Of God and Bleed From Within"))
            .isEqualTo(GigTitle("Five Finger Death Punch / Lamb Of God and Bleed From Within"))
    }

    @Test
    fun `keeps the venue's title where the tagline names no act`() {
        listOf(
            "Plus special guests",
            "The After Party featuring Special Guests",
            "Starring ELLA VADAY",
            "The Magic of Michael Jackson",
            "50th Anniversary Greatest Hits Tour",
            "Live in Concert",
        ).forEach { expectThat(billedTitle("Headliner", it)).isEqualTo(null) }
    }

    @Test
    fun `keeps the venue's title where the page has no tagline`() {
        val page = gigPageOf("""<h1 class="title">Headliner</h1>""")

        expectThat(source.billedTitle(page, GigTitle("Headliner"))).isEqualTo(null)
    }

    @Test
    fun `takes the acts its tagline bills as a gig's lineup`() {
        val whetherTwoActs = JoinedActs { joined -> if (joined == "Lamb Of God and Bleed From Within") joined.split(" and ") else listOf(joined) }
        fun lineupOf(tagline: String) = TheO2VenueGigsSource(noHttp, whetherTwoActs, theO2VenueId = 1, venue = theO2Arena)
            .billedLineup(gigPageOf("""<h1 class="title has_tagline">Headliner</h1><h2 class="tagline ">$tagline</h2>"""))

        expectThat(lineupOf("Plus special guests Plus Lamb Of God and Bleed From Within")).isEqualTo(Lineup(listOf("Lamb Of God", "Bleed From Within")))
        expectThat(lineupOf("Plus Ben Harper and Donavon Frankenreiter / G.Love")).isEqualTo(Lineup(listOf("Ben Harper and Donavon Frankenreiter", "G.Love")))
        expectThat(lineupOf("Live in Concert")).isEqualTo(Lineup.none)
        expectThat(source.billedLineup(gigPageOf("""<h1 class="title">Headliner</h1>"""))).isEqualTo(Lineup.none)
    }

    private fun billedTitle(listedAs: String, tagline: String): GigTitle? {
        val page = gigPageOf("""<h1 class="title has_tagline">$listedAs</h1><h2 class="tagline ">$tagline</h2>""")
        return source.billedTitle(page, GigTitle(listedAs))
    }

    private val source = TheO2VenueGigsSource(noHttp, JoinedActs.keptWhole, theO2VenueId = 1, venue = theO2Arena)
}
