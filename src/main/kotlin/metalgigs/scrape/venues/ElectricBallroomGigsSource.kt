package metalgigs.scrape.venues

import metalgigs.*
import metalgigs.scrape.*
import org.http4k.core.HttpHandler
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import java.time.LocalDate
import java.time.Month

val electricBallroom = Venue(VenueId("electric-ballroom"), "Electric Ballroom")

class ElectricBallroomGigsSource(private val client: HttpHandler, private val today: LocalDate) : GigsSource {
    override val venue = electricBallroom
    override fun latestGigs() = gigsListed().withLineupsOnDiceAt("Electric Ballroom", client)

    private fun gigsListed(): List<Gig> {
        var currentYear = today.year
        var previousMonth: Month? = null

        return Jsoup.parse(fetchPage(client, url), url)
            .select(".grid-block.card")
            .mapNotNull { item ->
                val (day, monthName) = datePattern.find(item.select(".event-date").text())!!.destructured
                val month = Month.valueOf(monthName.uppercase())
                if (previousMonth == null) currentYear = yearOfFirstListed(month, today) else if (month < previousMonth) currentYear++
                previousMonth = month

                if (item.select(".buy-share-event a.button").attr("abs:href").startsWith(bongosBingo)) return@mapNotNull null

                val gigUrl = gigUrlFrom(item.select(".event-name a").attr("abs:href"), "https://electricballroom.co.uk/")
                gigOrSkipped(gigUrl, skippableGigs) {
                    Gig(
                        GigId(venue.id, gigUrl),
                        GigTitle(item.select(".event-name a").text()),
                        GigDate(currentYear, month, day.toInt()),
                        posterUrlFrom(gigUrl, backgroundImageUrlPattern.find(item.select(".grid-image").attr("style"))?.groupValues?.get(1)),
                        fetchDescription(client, gigUrl, ::eventPageContent),
                        Lineup.none,
                        status = null,
                    )
                }
            }
    }

    private val url = "https://electricballroom.co.uk/whats-on/"

    private val skippableGigs = setOf(
        // published with no image: the card's style reads url('') and the event page has none either,
        // the only one of the 91 cards listed on 2026-11-17
        GigUrl("https://electricballroom.co.uk/the-chats-6/"),
    )

    // Bongo's Bingo is a touring club night rather than a gig, and its promoter sells the tickets -
    // the only cards linking here, three of the 106 events listed on 2026-08-28
    private val bongosBingo = "https://bongosbingo.co.uk/"

    // dates have no year, e.g. "Thursday 13th August"; ordinal suffix is discarded
    private val datePattern = Regex("""(\d{1,2})\w*\s+(\w+)""")
    private val backgroundImageUrlPattern = Regex("""url\('([^']+)'\)""")

    // Why the copy is scoped this way: docs/adr/0007-a-description-is-the-gigs-own-copy.md
    private val agePolicy = Regex("""please note this show is|strictly \d+\+|proof of age|photo id""", RegexOption.IGNORE_CASE)

    internal fun eventPageContent(page: Document) =
        page.selectOrNull(".article-content") { block ->
            block.clone()
                .apply { select("p").filter { agePolicy.containsMatchIn(it.text()) }.forEach { it.remove() } }
                .text()
        }
}
