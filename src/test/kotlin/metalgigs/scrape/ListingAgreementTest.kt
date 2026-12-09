package metalgigs.scrape

import metalgigs.*
import strikt.api.expectThat
import strikt.assertions.isEqualTo
import kotlin.test.Test

// Why the page is checked against the listing: docs/adr/0005-a-gig-is-identified-by-the-url-it-lives-at.md
class ListingAgreementTest {

    private val today = GigDate(2026, 12, 2)

    private val hereticOrder = GigTitle("THE HERETIC ORDER (UK) / DAVID HRADILEK BAND (CZ) / HALBERD (UK) / CALL OF FENRIR (UK)")
    private val asEvent547967 = someGig(hereticOrder, "https://www.cartandhorses.london/news-offers-events/547967-the-heretic-order-uk/", realText, date = GigDate(2026, 12, 4))
    private val asEvent602480 = someGig(hereticOrder, "https://www.cartandhorses.london/news-offers-events/602480-the-heretic-order-uk/", realText, date = GigDate(2026, 12, 4))

    @Test
    fun `agrees where the log holds what the venue lists`() {
        expectThat(disagreementWith(listing = listOf(asEvent547967), held = listOf(asEvent547967), shown = listOf(asEvent547967), today))
            .isEqualTo(ListingDisagreement(unlisted = emptyList(), hidden = emptyList()))
    }

    @Test
    fun `names a gig the log holds that the venue no longer lists, and one it lists that the log doesn't hold`() {
        expectThat(disagreementWith(listing = listOf(asEvent547967), held = listOf(asEvent602480), shown = listOf(asEvent602480), today))
            .isEqualTo(ListingDisagreement(unlisted = listOf(asEvent602480), hidden = listOf(asEvent547967)))
    }

    @Test
    fun `says nothing of tonight's gig the venue has stopped listing`() {
        val tonight = asEvent602480.copy(date = today)

        expectThat(disagreementWith(listing = emptyList(), held = listOf(tonight), shown = listOf(tonight), today))
            .isEqualTo(ListingDisagreement(unlisted = emptyList(), hidden = emptyList()))
    }

    @Test
    fun `says nothing of nights already played`() {
        val played = asEvent602480.copy(date = GigDate(2026, 11, 30))
        val stillListed = asEvent547967.copy(date = GigDate(2026, 11, 30))

        expectThat(disagreementWith(listing = listOf(stillListed), held = listOf(played), shown = listOf(played), today))
            .isEqualTo(ListingDisagreement(unlisted = emptyList(), hidden = emptyList()))
    }

    // AMG skips a gig whose ticket sales have closed, which is no reason to say so every run
    @Test
    fun `says nothing of a held gig the venue no longer lists that isn't on the page`() {
        expectThat(disagreementWith(listing = emptyList(), held = listOf(asEvent602480), shown = emptyList(), today))
            .isEqualTo(ListingDisagreement(unlisted = emptyList(), hidden = emptyList()))
    }

    @Test
    fun `names tonight's gig the venue lists that the log doesn't hold`() {
        val tonight = asEvent547967.copy(date = today)

        expectThat(disagreementWith(listing = listOf(tonight), held = emptyList(), shown = emptyList(), today))
            .isEqualTo(ListingDisagreement(unlisted = emptyList(), hidden = listOf(tonight)))
    }
}
