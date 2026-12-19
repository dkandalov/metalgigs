package metalgigs.scrape.venues

import metalgigs.*
import metalgigs.scrape.*
import org.http4k.core.HttpHandler
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import org.jsoup.nodes.Element
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

val wembleyStadium = Venue(VenueId("wembley-stadium"), "Wembley Stadium")

// The listing carries football beside its concerts, each card filed under one of the two categories
// its own filter offers, so only the Concerts are taken.
// Why one page is the whole listing: docs/adr/0008-a-venue-is-read-from-the-surface-its-own-page-reads-from.md
class WembleyStadiumGigsSource(private val client: HttpHandler) : GigsSource {
    override val venue = wembleyStadium

    override fun latestGigs(): List<Gig> {
        val cards = Jsoup.parse(fetchPage(client, url), url).select(".fa-filter-content__item")
        check(cards.isNotEmpty()) { "No event cards on $url - the listing selector no longer matches it" }

        // a run of nights shares one event page, fetched once
        val descriptions = mutableMapOf<GigUrl, GigDescription>()

        return cards.filter { it.attr("data-events") == concertsCategory }.map { card ->
            val eventUrl = gigUrlFrom(card.select("a.fa-content-promo__block-link").attr("abs:href"), eventsPath)
            val date = dateOf(card)
            val gigUrl = gigUrlFrom("${eventUrl.value}#$date", eventsPath)

            Gig(
                GigId(venue.id, gigUrl),
                titleWithStatus(card),
                date,
                posterUrlFrom(gigUrl, card.select("source[media^=(min-width: 768px)]").attr("srcset").ifBlank { null }),
                descriptions.getOrPut(eventUrl) { fetchDescription(client, eventUrl, ::eventPageContent) },
                Lineup.none,
                statusOf(card),
            )
        }
    }

    private val url = "https://www.wembleystadium.com/events"
    private val eventsPath = "https://www.wembleystadium.com/events/"

    // the id the listing's own category filter gives "Concerts"; football's is the other one
    private val concertsCategory = "83AC3CBC-B9D4-4EFA-BCED-1AEFB3317C47"

    // Why the marker is written into the title: docs/adr/0006-a-title-is-tidied-as-the-listing-is-read.md
    private fun titleWithStatus(card: Element): GigTitle {
        val listedAs = card.select(".fa-content-promo__content h2").text()
        return titleFrom(if (statusOf(card) == GigStatus.SoldOut) "$listedAs$soldOutSuffix" else listedAs)
    }

    // Every card said data-soldout="False" on 2026-12-19, and none said cancelled, so what a
    // cancellation looks like is not known and not guessed at.
    private fun statusOf(card: Element) =
        if (card.attr("data-soldout").equals("True", ignoreCase = true)) GigStatus.SoldOut else null

    // "03 Jul 2027", one card per night; the time beside it is often "TBC".
    // Why the card's date is the one read: docs/adr/0010-a-date-is-read-per-venue-and-a-missing-year-is-inferred.md
    private fun dateOf(card: Element): GigDate {
        val written = card.select(".fa-content-promo__content .small-text").first()?.text()
        check(!written.isNullOrBlank()) { "No date on a $venue card - the listing's date selector no longer matches it" }
        return GigDate(LocalDate.parse(written, dayMonthYear))
    }

    private val dayMonthYear = DateTimeFormatter.ofPattern("dd MMM uuuu", Locale.ENGLISH)

    // The gig's own copy is the intro's synopsis. The article below it is the stadium's ticketing
    // template - sellers, on-sale dates, hospitality, access, bag policy - with a heading of its own
    // per section, among which a bill's support acts sit under "Special guests" or "Support acts".
    // Why the copy is scoped this way: docs/adr/0007-a-description-is-the-gigs-own-copy.md
    internal fun eventPageContent(page: Document) =
        page.selectOrNull(".fa-article-intro") { intro ->
            val supportActs = page.select(".article__container p")
                .filter { it.text().trim().lowercase() in supportHeadings }
                .mapNotNull { it.nextElementSibling()?.text() }
            (listOf(intro.select(".synopsis").text()) + supportActs).filter { it.isNotBlank() }.joinToString(" ")
        }

    private val supportHeadings = setOf("special guests", "support acts")
}
