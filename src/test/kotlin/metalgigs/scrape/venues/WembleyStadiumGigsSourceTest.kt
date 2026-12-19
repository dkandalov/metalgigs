package metalgigs.scrape.venues

import metalgigs.*
import metalgigs.scrape.*
import strikt.api.expectThat
import strikt.assertions.isEqualTo
import strikt.assertions.isTrue
import kotlin.test.Test

// Why one page is the whole listing: docs/adr/0008-a-venue-is-read-from-the-surface-its-own-page-reads-from.md
// Why the copy is scoped this way: docs/adr/0007-a-description-is-the-gigs-own-copy.md
class WembleyStadiumGigsSourceTest {

    // the listing arrives as one page with nothing to page through, so the count is what would
    // notice it being cut short; 15 cards on 2026-12-19, three of them football
    @Test
    fun `extracts concerts from Wembley Stadium's events page`() {
        val events = assertScrapesGigs(
            source = WembleyStadiumGigsSource(cachedClient()),
            size = 12,
            first = Gig(
                GigId(wembleyStadium.id, GigUrl("https://www.wembleystadium.com/events/2027/Sam-Fender#2027-06-18")),
                GigTitle("Sam Fender"),
                GigDate(2027, 6, 18),
                PosterUrl("https://www.wembleystadium.com/-/media/Project/WembleyStadium/events/2023/Sam-Fender/SF_Wembley_800x450-sold-out.jpg"),
                GigDescription(""),
                Lineup.none,
                status = null,
            ),
            last = Gig(
                GigId(wembleyStadium.id, GigUrl("https://www.wembleystadium.com/events/2027/Foo-Fighters#2027-09-11")),
                GigTitle("Foo Fighters"),
                GigDate(2027, 9, 11),
                PosterUrl("https://www.wembleystadium.com/-/media/Project/WembleyStadium/events/2023/Foo-fighters/FF27_Wembley_800x450_1.jpg"),
                GigDescription(""),
                Lineup.none,
                status = null,
            ),
        )

        expectThat(events.map { it.id }.toSet().size).isEqualTo(12)
        expectThat(events.none { it.title.value.contains("England") || it.title.value.contains("Carabao") }).isTrue()
        expectThat(events.single { it.title == GigTitle("Slipknot") }.date).isEqualTo(GigDate(2027, 7, 3))
    }

    // the ticketing paragraphs are verbatim from Foo Fighters' page on 2026-12-19
    @Test
    fun `scopes Wembley Stadium page text to the synopsis and its support acts`() {
        val html = """
            <div data-fa-article-intro class="fa-article-intro">
              <h1 class="article-title">Doom Band</h1>
              <p class="synopsis">Doom Band bring their tour to Wembley Stadium.</p>
            </div>
            <div class="col-sm-12 col-md-8 col-md-offset-2 article__container">
              <div>
                <p><strong>Official ticket sellers</strong></p>
                <p>Ticketmaster &amp; Wembley Stadium</p>
                <p><strong>Special guests</strong></p>
                <p>Saturday 5 June: Sludge Act / Drone Act</p>
                <p><strong>On sale dates</strong></p>
                <p>Tickets go on general sale from 10am GMT Friday 20 November.</p>
                <p><strong>Merchandise</strong></p>
                <p>Official merchandise will be available both inside and outside Wembley Stadium.</p>
              </div>
            </div>
        """.trimIndent()

        val pageText = WembleyStadiumGigsSource(noHttp).eventPageContent(gigPageOf(html))!!

        expectThat(pageText).isEqualTo("Doom Band bring their tour to Wembley Stadium. Saturday 5 June: Sludge Act / Drone Act")
    }
}
