package metalgigs.scrape.venues

import metalgigs.*
import metalgigs.scrape.*
import org.http4k.core.HttpHandler
import org.http4k.core.Response
import org.http4k.core.Status.Companion.OK
import strikt.api.expectThat
import strikt.assertions.containsExactly
import strikt.assertions.isEqualTo
import kotlin.test.Test

// Why one page is the whole listing: docs/adr/0008-a-venue-is-read-from-the-surface-its-own-page-reads-from.md
// Why the copy is scoped this way: docs/adr/0007-a-description-is-the-gigs-own-copy.md
// Why this poster size: docs/adr/0009-a-poster-is-taken-at-the-size-the-source-already-has.md
class BarflyGigsSourceTest {

    // the listing arrives as one page with nothing to page through, so the count is what would
    // notice it being cut short
    @Test
    fun `extracts gig events from Barfly's what's on page`() {
        val events = assertScrapesGigs(
            source = BarflyGigsSource(cachedClient(), JoinedActs.keptWhole),
            size = 50,
            first = Gig(
                GigId(barfly.id, GigUrl("https://www.barflycamden.com/whats-on/propaganda---indie-club-night-10-copy")),
                GigTitle("Propaganda - Indie Club Night!"),
                GigDate(2026, 12, 19),
                PosterUrl("https://cdn.prod.website-files.com/69aadbcbbef5616c09a87f6a/6a4b9405bd86c37114c8f238_Props%20A3-p-800.jpg"),
                GigDescription(""),
                Lineup.none,
                status = null,
            ),
            last = Gig(
                GigId(barfly.id, GigUrl("https://www.barflycamden.com/whats-on/textures")),
                GigTitle("Textures"),
                GigDate(2027, 7, 29),
                PosterUrl("https://cdn.prod.website-files.com/69aadbcbbef5616c09a87f6a/6b0ed3ff2850fd41306279ed_4x5-Portrait-1080x1350%20(85)(1)-p-800.jpg"),
                GigDescription(""),
                Lineup.none,
                status = null,
            ),
        )

        expectThat(events.map { it.id }.toSet().size).isEqualTo(50)
        expectThat(events.filter { it.status != null }.map { it.title to it.status })
            .containsExactly(GigTitle("Tom A. Smith - SOLD OUT") to GigStatus.SoldOut)
        // an upload 450px wide has no srcset to choose from, so the card's own src is taken
        expectThat(events.single { it.title == GigTitle("Garth") }.posterUrl)
            .isEqualTo(PosterUrl("https://cdn.prod.website-files.com/69aadbcbbef5616c09a87f6a/6afb05a21dbbeb8e1ca4af8a_450x600.jpg"))
    }

    @Test
    fun `takes the narrowest poster from 768px up, and a sold out card's status into its title`() {
        val listing = """
            <div fs-list-element="list" role="list" class="collection-list w-dyn-items">
              <div role="listitem" class="w-dyn-item">
                <a href="/whats-on/doom-night" class="barfly--event--card--image--wrapper w-inline-block">
                  <div class="sold--out--wrapper"><div class="sold--out--text">SOLD OUT!</div></div>
                  <img src="https://cdn.example.com/doom.png" srcset="https://cdn.example.com/doom-p-500.png 500w, https://cdn.example.com/doom-p-800.png 800w, https://cdn.example.com/doom-p-1080.png 1080w, https://cdn.example.com/doom.png 3508w" class="barfly--event--card--image"/>
                </a>
                <div class="barfly--event--card--title"> Doom Night </div>
                <div class="barfly--event--card--date">June 5, 2027</div>
              </div>
            </div>
        """.trimIndent()
        val client: HttpHandler = { request ->
            Response(OK).body(if (request.uri.path == "/whatson") listing else """<div class="rich-text-block-2 w-richtext"><p>Doom.</p></div>""")
        }

        val gig = BarflyGigsSource(client, JoinedActs.keptWhole).latestGigs().single()

        expectThat(gig.title).isEqualTo(GigTitle("Doom Night - SOLD OUT"))
        expectThat(gig.status).isEqualTo(GigStatus.SoldOut)
        expectThat(gig.date).isEqualTo(GigDate(2027, 6, 5))
        expectThat(gig.posterUrl).isEqualTo(PosterUrl("https://cdn.example.com/doom-p-800.png"))
    }

    // the sign-up blurb and address are verbatim from Chaosbay's page on 2026-12-19
    @Test
    fun `scopes Barfly page text to the gig's own copy`() {
        val html = """
            <div class="barfly--content--flex--down">
              <div class="highlight-text-event-date w-embed"><span>Mar 19, 2027</span></div>
              <div class="highlight-text-event-time w-embed"><span>7PM - 11PM</span></div>
              <div class="barfly--eventpage--entrymessage">14+ (Under 16’s accompanied with an adult 18)</div>
              <div class="rich-text-block-2 w-richtext"><p>The Berlin-based progressive metal quartet CHAOSBAY are back.</p></div>
              <a class="btn"><div class="text-block-3">Buy Tickets</div></a>
            </div>
            <div class="barfly--signup">sign up. join the crew. or however you want to say it.</div>
            <div class="is--bone w-richtext"><p>Address: 49 Chalk Farm Rd Chalk Farm London NW1 8AN</p></div>
        """.trimIndent()

        val pageText = BarflyGigsSource(noHttp, JoinedActs.keptWhole).eventPageContent(gigPageOf(html))!!

        expectThat(pageText).isEqualTo("The Berlin-based progressive metal quartet CHAOSBAY are back.")
    }

    // the escaped copy is Big Truck's, as its page served it on 2026-12-19
    @Test
    fun `reads Barfly copy that arrives with its entities escaped twice`() {
        val html = """<div class="rich-text-block-2 w-richtext"><p>(Asa Thallon &amp;amp; Justin Myles)</p></div>"""

        expectThat(BarflyGigsSource(noHttp, JoinedActs.keptWhole).eventPageContent(gigPageOf(html))).isEqualTo("(Asa Thallon & Justin Myles)")
    }

    // Webflow renders the field empty, marked w-dyn-bind-empty, where nothing was written
    @Test
    fun `reads a Barfly gig with no copy written as a blank description`() {
        val html = """<div class="rich-text-block-2 w-dyn-bind-empty w-richtext"></div>"""

        expectThat(BarflyGigsSource(noHttp, JoinedActs.keptWhole).eventPageContent(gigPageOf(html))).isEqualTo("")
    }

    @Test
    fun `takes a gig's lineup from Dice where it bills more acts than the title`() {
        val gigs = BarflyGigsSource(cachedClient(), JoinedActs.keptWhole).latestGigs()

        expectThat(gigs.single { it.title == GigTitle("LOST ALONE - 20th Anniversary Tour") }.lineup)
            .isEqualTo(Lineup(listOf("Lost Alone", "Fearless Vampire Killers")))
    }
}
