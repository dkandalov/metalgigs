package metalgigs.scrape.venues

import metalgigs.*
import metalgigs.scrape.*
import org.http4k.core.HttpHandler
import org.http4k.core.Response
import org.http4k.core.Status.Companion.OK
import strikt.api.expectThat
import strikt.assertions.containsExactly
import strikt.assertions.hasSize
import strikt.assertions.isEmpty
import strikt.assertions.isEqualTo
import strikt.assertions.isTrue
import kotlin.test.Test
import kotlin.test.assertFailsWith

// Why a source fails loudly: docs/adr/0002-a-source-fails-rather-than-publishing-something-plausible.md
// Why the copy is scoped this way: docs/adr/0007-a-description-is-the-gigs-own-copy.md
// Why this reading surface and paging: docs/adr/0008-a-venue-is-read-from-the-surface-its-own-page-reads-from.md
class WindmillBrixtonGigsSourceTest {

    @Test
    fun `extracts gig events from Windmill Brixton's listings page, following pagination`() {
        val events = assertScrapesGigs(
            source = WindmillBrixtonGigsSource(cachedClient(), JoinedActs.keptWhole),
            size = 27,
            first = Gig(
                GigId(windmillBrixton.id, GigUrl("https://www.windmillbrixton.co.uk/events/2026-08-14-house-arrest-george-jr-and-the-9-slash-11s-rampressure-skunkworm-the-windmill")),
                GigTitle("House Arrest, George Jr & the 9/11s, Rampressure, Skunkworm"),
                GigDate(2026, 8, 14),
                PosterUrl("https://musicglue-images-prod.global.ssl.fastly.net/windmill-brixton/event/2026-08-14-house-arrest-george-jr-and-the-9-slash-11s-rampressure-skunkworm-the-windmill?u=aHR0cHM6Ly9tdXNpY2dsdWUtdXNlci1hcHAtcC01LXAuczMuYW1hem9uYXdzLmNvbS9vcmlnaW5hbHMvMzE1MDZlNzEtNTRiZC00YmQzLTk3Y2YtZmE3ZWIxNTUwYzFm&v=2"),
                GigDescription(""),
                Lineup.none,
                status = null,
            ),
            last = Gig(
                GigId(windmillBrixton.id, GigUrl("https://www.windmillbrixton.co.uk/events/2026-11-19-grommet-the-windmill")),
                GigTitle("Grommet"),
                GigDate(2026, 11, 19),
                PosterUrl("https://musicglue-images-prod.global.ssl.fastly.net/windmill-brixton/event/2026-11-19-grommet-the-windmill?u=aHR0cHM6Ly9tdXNpY2dsdWUtdXNlci1hcHAtcC00LXAuczMuYW1hem9uYXdzLmNvbS9vcmlnaW5hbHMvYmJmYjAwYzItMDk2Ny00NmM4LWJiZjYtNmEyZDBhZDU3MTY4&v=2"),
                GigDescription(""),
                Lineup.none,
                status = null,
            ),
        )

        // 24 on the first page, 3 on the second - the last page still carries a "Next" link, so a
        // size assertion alone wouldn't catch following it back into the page just read
        expectThat(events.map { it.id.url }.distinct()).hasSize(27)
        // the two untitled (halo) shows are consecutive nights, and the cards only say "Mon, Sep 14"
        // and "Tue, Sep 15" - the year comes from the event path
        expectThat(events.filter { it.title == GigTitle("untitled (halo)") }.map { it.date })
            .containsExactly(GigDate(2026, 9, 14), GigDate(2026, 9, 15))
    }

    // the entry, ticket and sharing furniture is verbatim from a real listing, where between them
    // they ran longer than the gig's own copy
    @Test
    fun `scopes Windmill Brixton page text to the promoter's own copy`() {
        val html = """
            <nav><a>Listings</a><a>Visitor Info</a></nav>
            <article class="Event EventDetail">
                <p class="EventDetailPromoterPresents">The Windmill presents:</p>
                <h1 class="EventDetailTitle-title">Doom Night</h1>
                <div class="EventDetailEntry">
                    <span class="EventDetailPrice-price">£5</span>
                    <p class="EventDetailEntry-requirements">Entry Requirements: 18+</p>
                </div>
                <div class="EventTickets">
                    <div class="EventTicket"><span>General Admission (e-ticket)</span>
                        <span class="Price">£5.00</span><span class="ServiceCharge">+ £1 s/c</span>
                    </div>
                </div>
                <div class="EventDetailDescription">
                    <p>Doom metal night, with <a href="https://instagram.com/x">Kings Of Thrash</a> in support.</p>
                </div>
                <div class="EventDetailSharing"><a><span>Share</span></a><a><span>Tweet</span></a></div>
            </article>
            <div class="MailingList"><p>By signing up you agree to receive news and offers from Windmill Brixton.</p></div>
        """.trimIndent()

        val pageText = WindmillBrixtonGigsSource(noHttp, JoinedActs.keptWhole).eventPageContent(gigPageOf(html))!!

        expectThat(pageText.contains("Doom metal night, with Kings Of Thrash in support.")).isTrue()
        expectThat(pageText.contains("Entry Requirements")).isEqualTo(false)
        expectThat(pageText.contains("General Admission")).isEqualTo(false)
        expectThat(pageText.contains("s/c")).isEqualTo(false)
        expectThat(pageText.contains("Tweet")).isEqualTo(false)
        expectThat(pageText.contains("Visitor Info")).isEqualTo(false)
        expectThat(pageText.contains("news and offers")).isEqualTo(false)
    }

    // the main block is verbatim from the url a rewritten bill left behind on 2026-11-22, which
    // answered 200 with the nav, mailing-list form and socials around it
    @Test
    fun `reads the page Windmill Brixton serves for a dropped url as not found`() {
        val source = WindmillBrixtonGigsSource(noHttp, JoinedActs.keptWhole)
        val dropped = """
            <nav><a>Listings</a><a>Visitor Info</a></nav>
            <main class="Main content"> <div class="EmptySection NotFound"> Not Found </div> </main>
            <div class="Card MailingList"><div class="Card-title">Mailing List</div></div>
        """.trimIndent()
        val served = """
            <nav><a>Listings</a><a>Visitor Info</a></nav>
            <main class="Main content">
                <article class="Event EventDetail"><h1 class="EventDetailTitle-title">Doom Night</h1></article>
            </main>
            <div class="Card MailingList"><div class="Card-title">Mailing List</div></div>
        """.trimIndent()

        expectThat(source.saysNotFound(gigPageOf(dropped))).isEqualTo(true)
        expectThat(source.saysNotFound(gigPageOf(served))).isEqualTo(false)
    }

    @Test
    fun `skips a named Windmill Brixton gig whose event page carries no description`() {
        val source = WindmillBrixtonGigsSource(
            servingDescriptionlessPagesFor("2026-09-11-drive-your-plow-running-standard-the-windmill"),
            JoinedActs.keptWhole,
        )

        expectThat(source.latestGigs()).isEmpty()
    }

    @Test
    fun `fails the whole Windmill Brixton listing when an unnamed gig's event page carries no description`() {
        val source = WindmillBrixtonGigsSource(
            servingDescriptionlessPagesFor("2026-09-12-some-other-band-the-windmill"),
            JoinedActs.keptWhole,
        )

        assertFailsWith<IllegalStateException> { source.latestGigs() }
    }

    @Test
    fun `skips a named Windmill Brixton gig the venue published without a title`() {
        val source = WindmillBrixtonGigsSource(servingAnUntitledCardFor("2026-09-30-the-windmill"), JoinedActs.keptWhole)

        expectThat(source.latestGigs()).isEmpty()
    }

    @Test
    fun `fails the whole Windmill Brixton listing when an unnamed gig has no title`() {
        val source = WindmillBrixtonGigsSource(servingAnUntitledCardFor("2026-09-12-some-other-band-the-windmill"), JoinedActs.keptWhole)

        assertFailsWith<IllegalArgumentException> { source.latestGigs() }
    }

    // Music Glue prints the title span whether or not the event it lists has been named, so the
    // selector matches and the text it finds is the space inside it
    private fun servingAnUntitledCardFor(slug: String): HttpHandler = { _ ->
        Response(OK).body(
            """
                <a class="EventLink" href="https://www.windmillbrixton.co.uk/events/$slug">
                    <span class="title name"> </span>
                    <div class="Image-wrap"><img src="https://musicglue-images-prod.global.ssl.fastly.net/x?mode=fit&width=600"></div>
                </a>
            """
        )
    }

    private fun servingDescriptionlessPagesFor(slug: String): HttpHandler = { request ->
        val body = if (request.uri.path.startsWith("/events/")) {
            """
                <article class="Event EventDetail">
                    <h1 class="EventDetailTitle-title">Drive Your Plow, Running Standard</h1>
                    <div class="EventDetailEntry"><span class="EventDetailPrice-price">£8</span></div>
                </article>
            """
        } else {
            """
                <a class="EventLink" href="https://www.windmillbrixton.co.uk/events/$slug">
                    <span class="title name">Drive Your Plow, Running Standard</span>
                    <div class="Image-wrap"><img src="https://musicglue-images-prod.global.ssl.fastly.net/x?mode=fit&width=600"></div>
                </a>
            """
        }
        Response(OK).body(body)
    }

    @Test
    fun `takes a gig's lineup from a heading that bills its acts`() {
        val gigs = WindmillBrixtonGigsSource(cachedClient(), JoinedActs.keptWhole).latestGigs()

        expectThat(gigs.first { it.title == GigTitle("My New Band Believe, Sorrel, Exit Stencil") }.lineup).isEqualTo(Lineup(listOf("My New Band Believe", "Sorrel", "Exit Stencil")))
    }
}
