package metalgigs.scrape.venues

import com.ubertob.kondor.json.jsonnode.JsonNodeArray
import com.ubertob.kondor.json.jsonnode.JsonNodeNumber
import com.ubertob.kondor.json.jsonnode.JsonNodeObject
import com.ubertob.kondor.json.jsonnode.JsonNodeString
import com.ubertob.kondor.json.jsonnode.parseJsonNode
import metalgigs.*
import metalgigs.scrape.*
import org.http4k.core.HttpHandler
import org.jsoup.Jsoup
import org.jsoup.nodes.Document

val unionChapel = Venue(VenueId("union-chapel"), "Union Chapel")

class UnionChapelGigsSource(private val client: HttpHandler, private val joinedActs: JoinedActs) : GigsSource {
    override val venue = unionChapel
    override fun latestGigs() = gigsListed().withLineupsOnDiceAt("Union Chapel", client)

    private fun gigsListed() =
        eventsListed(Jsoup.parse(fetchPage(client, url), url)).map { event ->
            val gigUrl = GigUrl("$url/${event.slug}")
            val eventPage = Jsoup.parse(fetchPage(client, gigUrl.value), gigUrl.value)
            Gig(
                GigId(venue.id, gigUrl),
                titleFrom(event.name),
                GigDate(event.startDate),
                posterUrlFrom(gigUrl, event.imageId?.let(::cardImageUrl)),
                descriptionFrom(eventPageContent(eventPage), gigUrl),
                billedLineup(eventPage),
                status = null,
            )
        }

    private val url = "https://unionchapel.org.uk/venue/whats-on"

    // Why the poster is asked for this way: docs/adr/0009-a-poster-is-taken-at-the-size-the-source-already-has.md
    private fun cardImageUrl(imageId: String) =
        "https://unionchapel.pazaz.studio/assets/$imageId?format=webp&withoutEnlargement=true&width=782&height=782&quality=80"

    // Why the page's embedded data is read: docs/adr/0008-a-venue-is-read-from-the-surface-its-own-page-reads-from.md
    internal fun eventsListed(page: Document): List<ListedEvent> {
        val data = page.selectFirst("script#__NUXT_DATA__")?.data()
            ?: error("No __NUXT_DATA__ on $url - the listing no longer embeds its events")
        val values = (parseJsonNode(data).orThrow() as JsonNodeArray).elements.toList()
        fun JsonNodeObject.text(field: String) =
            ((_fieldMap[field] as? JsonNodeNumber)?.let { values[it.num.toInt()] } as? JsonNodeString)?.text
        fun JsonNodeObject.required(field: String) =
            text(field) ?: error("An event in the data on $url has no $field - its shape has changed")

        val events = values.filterIsInstance<JsonNodeObject>()
            .filter { "slug" in it._fieldMap && "start_date" in it._fieldMap }
            .map { ListedEvent(it.required("name"), it.required("slug"), it.required("start_date"), it.text("image_thumbnail")) }
        check(events.isNotEmpty()) { "No events in the data on $url - its shape has changed" }
        return events
    }

    internal data class ListedEvent(val name: String, val slug: String, val startDate: String, val imageId: String?)

    // Why the copy is scoped this way: docs/adr/0007-a-description-is-the-gigs-own-copy.md
    private val venueSections = Regex(
        """^(book for a pre-show dinner|margins early dinners info|please note that margins|more information|for accessibility|the venue is seating only)""",
        RegexOption.IGNORE_CASE,
    )
    private val ticketingNotes = Regex(
        """book now button above|set ticket reminder|scroll down\W+for info""",
        RegexOption.IGNORE_CASE,
    )

    // A promoter types the bill as subheadings under the gig's name, one for "plus very special
    // guests" and the next for who they are, so the run of them is read as one line.
    internal fun billedLineup(page: Document): Lineup {
        val underTheName = page.select("$copyColumn > .prose-content").firstOrNull()?.children().orEmpty()
            .dropWhile { !it.`is`("h2.h1") }.drop(1)
            .takeWhile { it.tagName() == "h3" }
            .filterNot { ticketingNotes.containsMatchIn(it.text()) }
        return lineupBilledBy(underTheName.joinToString(" ") { it.text() }, joinedActs)
    }

    internal fun eventPageContent(page: Document) =
        page.selectOrNull(copyColumn) { column ->
            val ownCopy = column.select("> .prose-content").flatMap { it.children() }
                .takeWhile { !venueSections.containsMatchIn(it.text().trim()) }
                .filterNot { ticketingNotes.containsMatchIn(it.text()) }
                .joinToString(" ") { it.text() }
            "$ownCopy ${page.select("""#info aside h3:matchesOwn(^\s*When\s*$) + .prose-content""").text()}".trim()
        }

    // The aside beside it holds blocks of the same class, so the column is named by where it sits.
    private val copyColumn = "#info > div > div"
}
