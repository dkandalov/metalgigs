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

    private val night = GigDate(2027, 3, 20)
    private val billed = "FOREVANESCENCE The UK's number 1 and most authentic tribute to Evanescence. " +
        "SLEEP BROKEN Gather and worship as Sleep Broken bring the heavy, atmospheric world of Sleep Token to the stage."
    private val asTheTour = someGig(
        GigTitle("Fallen Rituals Tour"), "https://nambuccalondon.co.uk/js_events/fallen-rituals-tour/",
        "Fallen Rituals is the tour you always dreamed of. $billed", PosterUrl("https://example.com/portrait.jpeg"), night,
    )
    private val asTheNight = someGig(
        GigTitle("Fallen Rituals, Nambucca London, 20/3/27"), "https://nambuccalondon.co.uk/js_events/fallen-rituals-nambucca-london-20-3-27/",
        billed, PosterUrl("https://example.com/landscape.jpg"), night,
    )

    @Test
    fun `names a night on the page twice under two pictures and one description`() {
        expectThat(disagreementWith(listing = listOf(asTheTour, asTheNight), held = listOf(asTheTour, asTheNight), shown = listOf(asTheTour, asTheNight), today))
            .isEqualTo(ListingDisagreement(unlisted = emptyList(), hidden = emptyList(), shownTwice = listOf(asTheTour to asTheNight)))
    }

    @Test
    fun `says nothing of two sittings of a night under one picture`() {
        val matinee = asTheNight.copy(posterUrl = asTheTour.posterUrl)

        expectThat(disagreementWith(listing = listOf(asTheTour, matinee), held = listOf(asTheTour, matinee), shown = listOf(asTheTour, matinee), today).shownTwice)
            .isEqualTo(emptyList())
    }

    @Test
    fun `says nothing of two gigs on a night whose descriptions share only a line`() {
        val another = asTheNight.copy(description = GigDescription("SLEEP BROKEN Gather and worship as Sleep Broken headline a night of their own, with three supports still to be announced and doors at seven."))

        expectThat(disagreementWith(listing = listOf(asTheTour, another), held = listOf(asTheTour, another), shown = listOf(asTheTour, another), today).shownTwice)
            .isEqualTo(emptyList())
    }

    @Test
    fun `says nothing of two gigs on a night with too little written to compare`() {
        val one = asTheTour.copy(description = GigDescription(realText))
        val other = asTheNight.copy(description = GigDescription(realText))

        expectThat(disagreementWith(listing = listOf(one, other), held = listOf(one, other), shown = listOf(one, other), today).shownTwice)
            .isEqualTo(emptyList())
    }

    @Test
    fun `says nothing of one description on two different nights, or of a gig shown twice only in the log`() {
        val nextNight = asTheNight.copy(date = GigDate(2027, 3, 21))

        expectThat(disagreementWith(listing = listOf(asTheTour, nextNight), held = listOf(asTheTour, nextNight), shown = listOf(asTheTour, nextNight), today).shownTwice)
            .isEqualTo(emptyList())
        expectThat(disagreementWith(listing = listOf(asTheTour, asTheNight), held = listOf(asTheTour, asTheNight), shown = listOf(asTheTour), today).shownTwice)
            .isEqualTo(emptyList())
    }

    @Test
    fun `names tonight's gig the venue lists that the log doesn't hold`() {
        val tonight = asEvent547967.copy(date = today)

        expectThat(disagreementWith(listing = listOf(tonight), held = emptyList(), shown = emptyList(), today))
            .isEqualTo(ListingDisagreement(unlisted = emptyList(), hidden = listOf(tonight)))
    }
}
