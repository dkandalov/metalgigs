package metalgigs.scrape.venues

import metalgigs.*
import metalgigs.scrape.*
import org.http4k.core.HttpHandler
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import java.time.LocalDate
import java.time.Month
import java.time.format.TextStyle
import java.util.Locale

val theLexington = Venue(VenueId("the-lexington"), "The Lexington")

class TheLexingtonGigsSource(private val client: HttpHandler, private val joinedActs: JoinedActs, private val today: LocalDate) : GigsSource {
    override val venue = theLexington

    override fun latestGigs() = gigsListed().withLineupsOnDiceAt("The Lexington", client)

    private fun gigsListed(): List<Gig> {
        var currentYear = today.year
        var previousMonth: Month? = null

        return Jsoup.parse(fetchPage(client, url), url)
            .select("article.event-card")
            .mapNotNull { card ->
                // counted over club nights too, they being listed in the same date order - the
                // fewer rows the count is read from, the further a month can be skipped
                val (weekday, day, monthName) = datePattern.find(card.select(".event-date").text())!!.destructured
                val month = Month.valueOf(monthName.uppercase())
                if (previousMonth == null) currentYear = yearOfFirstListed(month, today) else if (month < previousMonth) currentYear++
                previousMonth = month

                // Why a night that isn't a gig is dropped: docs/adr/0007-a-description-is-the-gigs-own-copy.md
                if (card.selectFirst(".event-label:not(.club)") == null) return@mapNotNull null

                val gigUrl = gigUrlFrom(card.select(".event-title a").attr("abs:href"), eventsPath)
                val listedAs = GigTitle(card.select(".event-title").text())
                Gig(
                    GigId(venue.id, gigUrl),
                    listedAs,
                    dateOn(currentYear, month, day.toInt(), weekday, gigUrl),
                    posterUrlFrom(gigUrl, card.select(".event-img img").attr("abs:src")),
                    fetchDescription(client, gigUrl, ::eventPageContent),
                    lineupHeadedBy(listedAs, joinedActs, commaLists = true),
                    status = null,
                )
            }
    }

    // "all" rather than the "gigs" the venue's own menu links to, its filtered listings being lossy
    // (ADR 7): what a card is comes off the card instead.
    private val url = "https://thelexington.co.uk/events.php?type=all"
    private val eventsPath = "https://thelexington.co.uk/event.php?id="

    // e.g. "Sun 6th September · 7pm" - no year anywhere on the listing
    private val datePattern = Regex("""(\w+)\s+(\d{1,2})(?:st|nd|rd|th)\s+(\w+)""")

    // Why the year is counted forward, and checked against the weekday: docs/adr/0010-a-date-is-read-per-venue-and-a-missing-year-is-inferred.md
    private fun dateOn(year: Int, month: Month, day: Int, weekday: String, gigUrl: GigUrl): GigDate {
        val date = LocalDate.of(year, month, day)
        val actual = date.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.ENGLISH)
        check(actual == weekday) {
            "$gigUrl is listed on a $weekday and $date is a $actual - the year counted across the listing " +
                "no longer lands on the day the card prints, the listing having stopped being in date order"
        }
        return GigDate(date)
    }

    // e.g. "live", "play live", "Mary Middlefield plays live"
    private val playsLiveOnly = Regex("""^(?:live|(?:[\w'’&.\-]+ ){0,5}plays? live)[.,!]*$""", RegexOption.IGNORE_CASE)

    // Why the copy is scoped this way: docs/adr/0007-a-description-is-the-gigs-own-copy.md
    internal fun eventPageContent(page: Document) =
        page.selectOrNull(".event-details") { details ->
            val copy = details.select(".event-desc").text().takeUnless { playsLiveOnly.matches(it.trim()) }.orEmpty()
            (details.select(".stage-row").eachText() + copy).filter { it.isNotBlank() }.joinToString(" ")
        }
}
