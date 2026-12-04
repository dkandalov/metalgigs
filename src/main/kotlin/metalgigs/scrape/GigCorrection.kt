package metalgigs.scrape

import metalgigs.Gig
import metalgigs.GigDate
import metalgigs.GigId
import metalgigs.GigUrl
import metalgigs.PosterUrl
import org.http4k.core.HttpHandler
import org.http4k.core.Method.GET
import org.http4k.core.Request
import org.http4k.core.Status.Companion.GONE
import org.http4k.core.Status.Companion.NOT_FOUND
import org.http4k.core.Uri
import org.http4k.core.relative
import org.jsoup.Jsoup
import org.jsoup.nodes.Document

// Why a moved gig is paired here: docs/adr/0005-a-gig-is-identified-by-the-url-it-lives-at.md
internal sealed interface MissingGig {
    data class MovedTo(val url: GigUrl) : MissingGig

    data object Gone : MissingGig

    data object Live : MissingGig
}

internal data class Corrections(
    val replaced: List<Pair<GigId, GigId>>,
    val withdrawn: List<GigId>,
)

internal fun correctionsIn(
    scraped: List<Gig>,
    previous: List<Gig>,
    from: GigDate,
    samePicture: (PosterUrl, PosterUrl) -> Boolean,
    listedElsewhere: List<Gig> = emptyList(),
    missingGigSays: (GigUrl) -> MissingGig,
): Corrections {
    val listed = scraped.map { it.id }.toSet()
    val listedTwice = listedTwiceIn(scraped, previous, from, samePicture)
    val kept = scraped.filterNot { gig -> listedTwice.any { (replaced, _) -> replaced == gig.id } }
    // A redirect can name a gig another venue now lists: dice.fm moved a Blondies night from the bar
    // to the taproom, renaming its url after the venue and redirecting the old one to it.
    val byUrl = (listedElsewhere + kept).associateBy { it.id.url }

    fun lookAlikeOnTheNightOf(missing: Gig) =
        kept.filter { it.date == missing.date && it.looksLike(missing) }.maxByOrNull { titleSimilarity(it, missing) }

    val answers = previous.filter { it.date >= from && it.id !in listed }.map { it to missingGigSays(it.id.url) }
    val replaced = answers.mapNotNull { (missing, says) ->
        when (says) {
            // a redirect to the venue's "what's on" page names no gig, which leaves it as unanswered as a deleted page
            is MissingGig.MovedTo -> byUrl[says.url] ?: lookAlikeOnTheNightOf(missing)
            MissingGig.Gone -> lookAlikeOnTheNightOf(missing)
            MissingGig.Live -> kept.firstOrNull { it.date == missing.date && it.title == missing.title }
        }?.let { replacement -> missing.id to replacement.id }
    }
    val withdrawn = answers
        .filter { (missing, says) -> missing.date > from && says == MissingGig.Gone && replaced.none { it.first == missing.id } }
        .map { (missing, _) -> missing.id }

    return Corrections(listedTwice + replaced, withdrawn)
}

internal fun missingGigSays(client: HttpHandler, url: GigUrl, saysNotFound: (Document) -> Boolean): MissingGig {
    val browserUserAgent =
        "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36"

    val response = client(Request(GET, url.value).header("User-Agent", browserUserAgent))
    return when {
        response.status.redirection -> response.header("location")
            ?.let { MissingGig.MovedTo(GigUrl(Uri.of(url.value).relative(it).toString())) } ?: MissingGig.Live
        response.status == NOT_FOUND || response.status == GONE -> MissingGig.Gone
        response.status.successful && saysNotFound(Jsoup.parse(response.bodyString(), url.value)) -> MissingGig.Gone
        else -> MissingGig.Live
    }
}

internal fun withoutReplacedCopies(listing: List<Gig>, replacements: Map<GigId, GigId>): List<Gig> {
    val listed = listing.map { it.id }.toSet()
    return listing.filterNot { gig -> generateSequence(replacements[gig.id]) { replacements[it] }.any { it in listed } }
}

private fun listedTwiceIn(
    scraped: List<Gig>,
    previous: List<Gig>,
    from: GigDate,
    samePicture: (PosterUrl, PosterUrl) -> Boolean,
): List<Pair<GigId, GigId>> {
    // previous comes in the order the log first saw each gig, the only thing saying which copy is the later.
    val seen = previous.withIndex().associate { (index, gig) -> gig.id to index }

    return scraped.filter { it.date >= from }
        .distinctBy { it.id }
        .groupBy { it.id.venueId to it.date }
        .values.flatMap { night -> groupsOf(night) { one, other -> one.title.value.equals(other.title.value, ignoreCase = true) || one.isReuploadOf(other, samePicture) } }
        .filter { it.size > 1 }
        .flatMap { copies ->
            val latest = copies.maxBy { seen[it.id] ?: Int.MAX_VALUE }
            (copies - latest).map { it.id to latest.id }
        }
}

private fun Gig.isReuploadOf(other: Gig, samePicture: (PosterUrl, PosterUrl) -> Boolean) =
    posterUrl != other.posterUrl && titleSimilarity(this, other) >= LEAST_SIMILAR_TITLE && samePicture(posterUrl, other.posterUrl)

private fun <T> groupsOf(items: List<T>, same: (T, T) -> Boolean): List<List<T>> =
    items.fold(emptyList()) { groups, item ->
        val (joined, apart) = groups.partition { group -> group.any { same(it, item) } }
        apart + listOf(joined.flatten() + item)
    }

private fun Gig.looksLike(missing: Gig) =
    titleSimilarity(this, missing) >= LEAST_SIMILAR_TITLE || posterUrl == missing.posterUrl

private fun titleSimilarity(one: Gig, other: Gig): Double {
    val words = wordsIn(one.title.value)
    val otherWords = wordsIn(other.title.value)
    return if (words.isEmpty() || otherWords.isEmpty()) 0.0
    else words.intersect(otherWords).size.toDouble() / words.union(otherWords).size
}

private fun wordsIn(title: String) =
    title.lowercase().split(Regex("[^\\p{L}\\p{N}]+")).filter { it.length > 2 }.toSet()

private const val LEAST_SIMILAR_TITLE = 0.4
