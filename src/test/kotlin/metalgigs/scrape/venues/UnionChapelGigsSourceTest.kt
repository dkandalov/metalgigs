package metalgigs.scrape.venues

import metalgigs.*
import metalgigs.scrape.*
import metalgigs.scrape.venues.UnionChapelGigsSource.ListedEvent
import strikt.api.expectThat
import strikt.assertions.hasSize
import strikt.assertions.isEqualTo
import kotlin.test.Test

// Why the copy is scoped this way: docs/adr/0007-a-description-is-the-gigs-own-copy.md
class UnionChapelGigsSourceTest {

    @Test
    fun `extracts gig events from Union Chapel's what's on page`() {
        val events = assertScrapesGigs(
            source = UnionChapelGigsSource(cachedClient(), JoinedActs.keptWhole),
            size = 105,
            first = Gig(
                GigId(unionChapel.id, GigUrl("https://unionchapel.org.uk/venue/whats-on/gong-bath-meditation-with-cathy-eastburn")),
                GigTitle("Gong Bath Meditation with Cathy Eastburn"),
                GigDate(2027, 1, 6),
                PosterUrl("https://unionchapel.pazaz.studio/assets/9902bfb5-0b45-4f76-88c6-8444d13f03da?format=webp&withoutEnlargement=true&width=782&height=782&quality=80"),
                GigDescription(""),
                Lineup.none,
                status = null,
            ),
            last = Gig(
                GigId(unionChapel.id, GigUrl("https://unionchapel.org.uk/venue/whats-on/union-chapel-guided-tour-december-2027")),
                GigTitle("Union Chapel Guided Tour | December 2027"),
                GigDate(2027, 12, 1),
                PosterUrl("https://unionchapel.pazaz.studio/assets/7e4e0970-a9e1-4677-83bc-2300b260d5d4?format=webp&withoutEnlargement=true&width=782&height=782&quality=80"),
                GigDescription(""),
                Lineup.none,
                status = null,
            ),
        )

        // the page renders 36 cards and pages the rest client-side, so the count is what says the
        // whole listing was read rather than its first page
        expectThat(events.map { it.id.url }.distinct()).hasSize(105)
    }

    // the shape Nuxt serialises its data in: one flat array, an object's values being the indexes
    // their text sits at - 3 here being the null a gig with no strapline or picture points to
    @Test
    fun `reads the events a listing embeds for the pages it renders client-side`() {
        val page = gigPageOf(
            """
            <script type="application/json" id="__NUXT_DATA__">
            [{"data":1},[2,8],
             {"id":4,"name":5,"slug":6,"strapline":3,"start_date":7,"end_date":7,"image_thumbnail":10},null,
             2595,"Doom Night","doom-night","2027-01-08",
             {"id":9,"name":11,"slug":12,"start_date":13,"image_thumbnail":3},2596,"0e11eede-b73b",
             "Sludge Night","sludge-night","2027-02-17",
             {"name":15,"slug":16},"Venue","venue"]
            </script>
            """.trimIndent()
        )

        expectThat(UnionChapelGigsSource(noHttp, JoinedActs.keptWhole).eventsListed(page)).isEqualTo(
            listOf(
                ListedEvent("Doom Night", "doom-night", "2027-01-08", imageId = "0e11eede-b73b"),
                ListedEvent("Sludge Night", "sludge-night", "2027-02-17", imageId = null),
            )
        )
    }

    // the sections from "Margins Early Dinners Info" on are verbatim from Stephen Lynch's page
    @Test
    fun `scopes Union Chapel page text to the gig's own copy and when it is on`() {
        val html = """
            <nav><a>Whats On</a></nav>
            <div id="info"><div class="grid">
                <div>
                    <div class="prose-content text-sm">
                        <h2 class="h4">AEG Presents:</h2>
                        <h2 class="h1">Doom Night</h2>
                        <h3 class="h4">To book tickets, set ticket reminder, or add to waitlist click BOOK NOW button above</h3>
                        <h3 class="h4">Scroll down for info on reserving a pre-show meal with Margins Cafe.</h3>
                        <p>Doom metal night!</p>
                        <h3 class="h4">Margins Early Dinners Info</h3>
                        <p>The Margins Cafe serves delicious, freshly prepared food at gigs and events.</p>
                        <p><strong>More Information:</strong></p>
                        <p>Alcohol consumption will be limited to the bar area only.</p>
                    </div>
                </div>
                <aside>
                    <a>Book Now</a>
                    <h2>Event Information</h2>
                    <div><h3><svg></svg> When</h3><div class="prose-content text-sm"><p>Doors 7pm</p></div></div>
                    <div><h3><svg></svg> Accessibility</h3><div class="prose-content text-sm"><p>For Accessibility, please click here.</p></div></div>
                </aside>
            </div></div>
            <footer><a>Instagram</a></footer>
        """.trimIndent()

        val pageText = UnionChapelGigsSource(noHttp, JoinedActs.keptWhole).eventPageContent(gigPageOf(html))!!

        expectThat(pageText).isEqualTo("AEG Presents: Doom Night Doom metal night! Doors 7pm")
    }

    @Test
    fun `reads a page whose promoter wrote nothing as saying only when it is on`() {
        val html = """<div id="info"><div><div></div><aside><div><h3>When</h3><div class="prose-content"><p>Doors 7pm</p></div></div></aside></div></div>"""

        expectThat(UnionChapelGigsSource(noHttp, JoinedActs.keptWhole).eventPageContent(gigPageOf(html))).isEqualTo("Doors 7pm")
    }

    // ROME's bill, where the promoter typed it as two subheadings under the gig's name, and
    // Darlingside's page, where the ticketing notes are subheadings of the same kind
    @Test
    fun `takes the acts billed in the subheadings under a gig's name as its lineup`() {
        val twoSubheadings = copyOf("""<h2 class="h1">ROME</h2><h3 class="h3">plus very special guests</h3><h3 class="h3">OF THE WAND &amp; THE MOON</h3><p>&nbsp;</p><h4 class="h4">To book tickets</h4><p>ROME will be rewilding the sacred.</p>""")
        val amongTicketingNotes = copyOf("""<h2 class="h4">Kili Presents</h2><h2 class="h1">Darlingside</h2><h3 class="h4">with support from&nbsp;Rose Cousins</h3><h3 class="h4">To book tickets, set ticket reminder, or add to waitlist click BOOK NOW button above</h3><h3 class="h4">Scroll down for info on reserving a pre-show meal with Margins Cafe.</h3><p>Copy.</p>""")

        expectThat(UnionChapelGigsSource(noHttp, JoinedActs.keptWhole).billedLineup(twoSubheadings)).isEqualTo(Lineup(listOf("OF THE WAND & THE MOON")))
        expectThat(UnionChapelGigsSource(noHttp, JoinedActs.keptWhole).billedLineup(amongTicketingNotes)).isEqualTo(Lineup(listOf("Rose Cousins")))
    }

    @Test
    fun `names no lineup where nothing is billed under a gig's name`() {
        val unnamed = copyOf("""<h2 class="h1">Jake Bugg</h2><h3 class="h4">+ special guests</h3><p>Copy.</p>""")
        val straightToCopy = copyOf("""<h2 class="h1">Darren Kiely</h2><p>Copy.</p><h3 class="h4">plus support from Someone</h3>""")
        val beforeAVenueNote = copyOf("""<h2 class="h1">BRIGHDE CHAIMBEUL</h2><h3 class="h4">+ Special Guests</h3><h3 class="h4">Please scroll down&nbsp;for information on Margins Early Dinners before this event.</h3><p>Copy.</p>""")

        expectThat(UnionChapelGigsSource(noHttp, JoinedActs.keptWhole).billedLineup(unnamed)).isEqualTo(Lineup.none)
        expectThat(UnionChapelGigsSource(noHttp, JoinedActs.keptWhole).billedLineup(straightToCopy)).isEqualTo(Lineup.none)
        expectThat(UnionChapelGigsSource(noHttp, JoinedActs.keptWhole).billedLineup(beforeAVenueNote)).isEqualTo(Lineup.none)
    }

    private fun copyOf(html: String) = gigPageOf("""<div id="info"><div><div><div class="prose-content text-sm">$html</div></div><aside></aside></div></div>""")
}
