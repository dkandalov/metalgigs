package metalgigs.scrape.venues

import metalgigs.*
import metalgigs.scrape.*
import strikt.api.expectThat
import strikt.assertions.isEqualTo
import strikt.assertions.isTrue
import kotlin.test.Test

// Why the copy is scoped this way: docs/adr/0007-a-description-is-the-gigs-own-copy.md
class PaperDressVintageGigsSourceTest {

    @Test
    fun `extracts gig events from Paper Dress Vintage's by-night page`() {
        assertScrapesGigs(
            source = PaperDressVintageGigsSource(cachedClient(), JoinedActs.keptWhole),
            size = 46,
            first = Gig(
                GigId(paperDressVintage.id, GigUrl("https://paperdressvintage.co.uk/?p=18710")),
                GigTitle("That 70s Night ft. Vintage Voltage"),
                GigDate(2026, 8, 14),
                PosterUrl("http://paperdressvintage.co.uk/wp-content/uploads/2026/07/poster-aug-14th-pd1-scaled.jpg"),
                GigDescription(""),
                Lineup.none,
                status = null,
            ),
            last = Gig(
                GigId(paperDressVintage.id, GigUrl("https://paperdressvintage.co.uk/?p=18815")),
                GigTitle("Sam Scherdel"),
                GigDate(2026, 12, 10),
                PosterUrl("http://paperdressvintage.co.uk/wp-content/uploads/2026/07/Sam-Scherdel.jpg"),
                GigDescription(""),
                Lineup.none,
                status = null,
            ),
        )
    }

    @Test
    fun `scopes Paper Dress Vintage page text to the event content, excluding nav and footer`() {
        val html = """
            <nav><a>Home</a><a>Book a table</a></nav>
            <div class="event__content"><p>Doom metal night!</p></div>
            <footer><a>Contact</a><a>Opening hours</a></footer>
        """.trimIndent()

        val pageText = PaperDressVintageGigsSource(noHttp, JoinedActs.keptWhole).eventPageContent(gigPageOf(html))!!

        expectThat(pageText.contains("Doom metal night!")).isTrue()
        expectThat(pageText.contains("Opening hours")).isEqualTo(false)
    }

    @Test
    fun `takes a gig's lineup from a heading that bills its acts`() {
        val gigs = PaperDressVintageGigsSource(cachedClient(), JoinedActs.keptWhole).latestGigs()

        expectThat(gigs.first { it.title == GigTitle("The Wattles + Lusa Morena + BeeJar") }.lineup).isEqualTo(Lineup(listOf("The Wattles", "Lusa Morena", "BeeJar")))
    }
}
