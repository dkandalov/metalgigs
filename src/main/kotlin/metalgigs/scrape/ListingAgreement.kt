package metalgigs.scrape

import metalgigs.Gig
import metalgigs.GigDate
import metalgigs.GigDescription

// Why the page is checked against the listing: docs/adr/0005-a-gig-is-identified-by-the-url-it-lives-at.md
internal data class ListingDisagreement(
    val unlisted: List<Gig>,
    val hidden: List<Gig>,
    val shownTwice: List<Pair<Gig, Gig>> = emptyList(),
)

internal fun disagreementWith(listing: List<Gig>, held: List<Gig>, shown: List<Gig>, today: GigDate): ListingDisagreement {
    val listed = listing.map { it.id }.toSet()
    val heldIds = held.map { it.id }.toSet()
    return ListingDisagreement(
        unlisted = shown.filter { it.date > today && it.id !in listed },
        hidden = listing.filter { it.date >= today && it.id !in heldIds },
        shownTwice = shown.filter { it.date >= today }.groupBy { it.date }.values.flatMap(::pairsSharingTheirCopy),
    )
}

private fun pairsSharingTheirCopy(night: List<Gig>): List<Pair<Gig, Gig>> =
    night.flatMapIndexed { index, one -> night.drop(index + 1).map { one to it } }
        .filter { (one, other) -> one.posterUrl != other.posterUrl && copyShared(one.description, other.description) >= LEAST_COPY_SHARED }

private fun copyShared(one: GigDescription, other: GigDescription): Double {
    val (shorter, longer) = listOf(runsIn(one), runsIn(other)).sortedBy { it.size }
    return if (shorter.size < FEWEST_RUNS_TO_COMPARE) 0.0 else shorter.count { it in longer }.toDouble() / shorter.size
}

private fun runsIn(copy: GigDescription) =
    copy.value.lowercase().split(Regex("[^\\p{L}\\p{N}]+")).filter { it.isNotBlank() }.windowed(WORDS_IN_A_RUN).toSet()

// Why 0.9 of the shorter copy's runs: docs/adr/0004-thresholds-are-measured-against-the-log-and-dated.md
private const val LEAST_COPY_SHARED = 0.9
private const val WORDS_IN_A_RUN = 5
private const val FEWEST_RUNS_TO_COMPARE = 10
