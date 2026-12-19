package metalgigs.scrape.venues

import metalgigs.*
import metalgigs.scrape.*
import org.http4k.core.HttpHandler
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import org.jsoup.nodes.Element
import org.jsoup.parser.Parser
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

val barfly = Venue(VenueId("barfly"), "Barfly")

// The LIVE and CLUB labels don't tell gigs apart - a goth tribute act is filed as CLUB and three
// cards carry neither - so every card is taken and left to the classifier, as at Troxy.
// Why its own page rather than Dice: docs/adr/0008-a-venue-is-read-from-the-surface-its-own-page-reads-from.md
class BarflyGigsSource(private val client: HttpHandler, private val joinedActs: JoinedActs) : GigsSource {
    override val venue = barfly

    override fun latestGigs() = gigsListed().withLineupsOnDiceAt("Barfly Camden", client)

    private fun gigsListed(): List<Gig> {
        val cards = Jsoup.parse(fetchPage(client, url), url).select("[fs-list-element=list] > .w-dyn-item")
        check(cards.isNotEmpty()) { "No event cards on $url - the listing selector no longer matches it" }

        return cards.map { card ->
            val gigUrl = gigUrlFrom(card.select("a.barfly--event--card--image--wrapper").attr("abs:href"), eventsPath)
            val listedAs = titleFrom(card.select(".barfly--event--card--title").text())

            Gig(
                GigId(venue.id, gigUrl),
                titleWithStatus(listedAs, card),
                dateOf(card),
                posterUrlFrom(gigUrl, posterOn(card)),
                fetchDescription(client, gigUrl, ::eventPageContent),
                lineupHeadedBy(listedAs, joinedActs),
                statusOf(card),
            )
        }
    }

    private val url = "https://www.barflycamden.com/whatson"
    private val eventsPath = "https://www.barflycamden.com/whats-on/"

    // Why the marker is written into the title: docs/adr/0006-a-title-is-tidied-as-the-listing-is-read.md
    private fun titleWithStatus(listedAs: GigTitle, card: Element) =
        if (statusOf(card) == GigStatus.SoldOut) titleFrom("${listedAs.value}$soldOutSuffix") else listedAs

    // A sold-out card carries an overlay over its image, one of the 50 on 2026-12-19; none said
    // cancelled, so what a cancellation looks like is not known and not guessed at.
    private fun statusOf(card: Element) =
        if (card.select(".sold--out--wrapper:not(.w-condition-invisible)").isNotEmpty()) GigStatus.SoldOut else null

    // "March 17, 2027", the month always written in full.
    // Why the card's date is the one read: docs/adr/0010-a-date-is-read-per-venue-and-a-missing-year-is-inferred.md
    private fun dateOf(card: Element): GigDate {
        val written = card.select(".barfly--event--card--date").text()
        check(written.isNotBlank()) { "No date on a $venue card - the listing's date selector no longer matches it" }
        return GigDate(LocalDate.parse(written, monthDayYear))
    }

    private val monthDayYear = DateTimeFormatter.ofPattern("MMMM d, uuuu", Locale.ENGLISH)

    // Why this size: docs/adr/0009-a-poster-is-taken-at-the-size-the-source-already-has.md
    private fun posterOn(card: Element): String? {
        val image = card.select("img.barfly--event--card--image")
        val sizes = image.attr("srcset").split(",").mapNotNull { entry ->
            val (src, width) = entry.trim().split(Regex("""\s+""")).takeIf { it.size == 2 } ?: return@mapNotNull null
            width.removeSuffix("w").toIntOrNull()?.let { it to src }
        }
        return sizes.filter { (width, _) -> width >= smallestPoster }.minByOrNull { it.first }?.second
            ?: image.attr("abs:src").ifBlank { null }
    }

    private val smallestPoster = 768

    // The one CMS rich-text field, empty where none was written (The Family Rain's on 2026-12-19),
    // and sometimes escaped twice: "Asa Thallon &amp; Justin Myles" on Big Truck's page that day.
    // Why the copy is scoped this way: docs/adr/0007-a-description-is-the-gigs-own-copy.md
    internal fun eventPageContent(page: Document) =
        page.select(".rich-text-block-2").textOrNull()?.let { Parser.unescapeEntities(it, false) }
}
