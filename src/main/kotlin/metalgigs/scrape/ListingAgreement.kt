package metalgigs.scrape

import metalgigs.Gig
import metalgigs.GigDate

// Why the page is checked against the listing: docs/adr/0005-a-gig-is-identified-by-the-url-it-lives-at.md
internal data class ListingDisagreement(val unlisted: List<Gig>, val hidden: List<Gig>)

internal fun disagreementWith(listing: List<Gig>, held: List<Gig>, shown: List<Gig>, today: GigDate): ListingDisagreement {
    val listed = listing.map { it.id }.toSet()
    val heldIds = held.map { it.id }.toSet()
    return ListingDisagreement(
        unlisted = shown.filter { it.date > today && it.id !in listed },
        hidden = listing.filter { it.date >= today && it.id !in heldIds },
    )
}
