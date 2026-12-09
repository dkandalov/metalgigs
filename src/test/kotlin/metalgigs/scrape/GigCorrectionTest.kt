package metalgigs.scrape

import metalgigs.*
import org.http4k.core.HttpHandler
import org.http4k.core.Request
import org.http4k.core.Response
import org.http4k.core.Status.Companion.MOVED_PERMANENTLY
import org.http4k.core.Status.Companion.OK
import strikt.api.expectThat
import strikt.assertions.isEqualTo
import kotlin.test.Test

// Why a gig's url is its identity: docs/adr/0005-a-gig-is-identified-by-the-url-it-lives-at.md
// Why the thresholds are these numbers: docs/adr/0004-thresholds-are-measured-against-the-log-and-dated.md
class GigCorrectionTest {

    private val today = GigDate(2026, 9, 1)

    private val lolaAsListed = someGig(GigTitle("LOLA (AUS) | London"), "https://dice.fm/event/lola-aus-london-10th-sep", realText, date = GigDate(2026, 9, 10))
    private val lolaRelisted = someGig(GigTitle("LOLA (AUS) + Lucky Hit | London"), "https://dice.fm/event/eo6xmw-lola-aus-lucky-hit-london-10th-sep", realText, date = GigDate(2026, 9, 10))

    // Cart and Horses keeps event 534086 where it was and rewrites the slug from the title, so the
    // old url 301s to the new one: the venue names the gig's new home and nothing has to be guessed.
    @Test
    fun `takes a redirect as the gig's new url`() {
        val corrections = correctionsIn(
            scraped = listOf(lolaRelisted),
            previous = listOf(lolaAsListed),
            from = today,
            samePicture = pictureIsItsUrl,
            missingGigSays = { MissingGig.MovedTo(lolaRelisted.id.url) },
        )

        expectThat(corrections.replaced).isEqualTo(listOf(lolaAsListed.id to lolaRelisted.id))
    }

    // a venue that redirects a dropped gig to its "what's on" page, or to next year's festival, is
    // pointing away from the gig rather than at where it went
    @Test
    fun `takes a redirect to something the venue isn't listing as a gig as no answer about where it went`() {
        val unrelated = someGig(GigTitle("Doom Night with three bands"), "https://example.com/doom", realText, PosterUrl("https://example.com/doom.jpg"), GigDate(2026, 9, 10))

        val corrections = correctionsIn(
            scraped = listOf(unrelated),
            previous = listOf(lolaAsListed),
            from = today,
            samePicture = pictureIsItsUrl,
            missingGigSays = { MissingGig.MovedTo(GigUrl("https://dice.fm/venue/signature-brew-haggerston")) },
        )

        expectThat(corrections.replaced).isEqualTo(emptyList())
    }

    // Cart and Horses moved The Heretic Order from event 547967 to 602480 and back again, answering
    // 602480 with a 302 to its "what's on" page; read as no answer, the url it had left stood on the
    // page in place of the one it came back to, until the night itself
    @Test
    fun `pairs a url redirected to something not a gig with the gig that night it looks like`() {
        val corrections = correctionsIn(scraped = listOf(asEvent547967), previous = listOf(asEvent602480), from = today, samePicture = pictureIsItsUrl) {
            MissingGig.MovedTo(GigUrl("https://www.cartandhorses.london/news-offers-events/"))
        }

        expectThat(corrections).isEqualTo(Corrections(replaced = listOf(asEvent602480.id to asEvent547967.id), withdrawn = emptyList()))
    }

    // dice.fm deletes the old page rather than redirecting it, so the gig on that night whose title
    // is mostly the same words is what stands in for the venue saying so
    @Test
    fun `pairs a deleted url with the gig that night whose title it mostly shares`() {
        val corrections = correctionsIn(
            scraped = listOf(lolaRelisted),
            previous = listOf(lolaAsListed),
            from = today,
            samePicture = pictureIsItsUrl,
            missingGigSays = { MissingGig.Gone },
        )

        expectThat(corrections.replaced).isEqualTo(listOf(lolaAsListed.id to lolaRelisted.id))
    }

    // two Camden Fringe shows at Union Chapel on one night share "camden" and "fringe" and nothing
    // else, which is the closest two different gigs came in the log as of 2026-08-21
    @Test
    fun `pairs a deleted url with nothing when that night's gigs are other gigs`() {
        val dropped = someGig(GigTitle("Camden Fringe: Kari - a Modern Mythical Tale 28 AUG"), "https://example.com/kari", realText, PosterUrl("https://example.com/kari.jpg"), GigDate(2026, 9, 10))
        val another = someGig(GigTitle("Camden Fringe: Getting to Iona 28 AUG"), "https://example.com/iona", realText, PosterUrl("https://example.com/iona.jpg"), GigDate(2026, 9, 10))
        val asked = mutableListOf<GigUrl>()

        val corrections = correctionsIn(scraped = listOf(another), previous = listOf(dropped), from = today, samePicture = pictureIsItsUrl) {
            asked += it
            MissingGig.Gone
        }

        expectThat(corrections.replaced).isEqualTo(emptyList())
        expectThat(asked.toList()).isEqualTo(listOf(dropped.id.url))
    }

    // The Black Heart deleted KID BOOKIE's 29 November page and listed nothing else that night, and
    // the gig stood on the page as a dead link until its night had passed
    @Test
    fun `withdraws a deleted url that nothing listed that night stands in for`() {
        val cancelled = someGig(GigTitle("KID BOOKIE"), "https://www.ourblackheart.com/events/2026/11/29/kid-bookie", realText, date = GigDate(2026, 11, 29))
        val otherNight = someGig(GigTitle("THE DARKER MY HORIZON"), "https://www.ourblackheart.com/events/2026/11/28/the-darker-my-horizon", realText, date = GigDate(2026, 11, 28))

        val corrections = correctionsIn(scraped = listOf(otherNight), previous = listOf(cancelled, otherNight), from = today, samePicture = pictureIsItsUrl) { MissingGig.Gone }

        expectThat(corrections).isEqualTo(Corrections(replaced = emptyList(), withdrawn = listOf(cancelled.id)))
    }

    @Test
    fun `withdraws nothing on tonight's bill, while still pairing it`() {
        val tonight = someGig(GigTitle("KID BOOKIE"), "https://www.ourblackheart.com/events/2026/9/1/kid-bookie", realText, PosterUrl("https://example.com/kid-bookie.jpg"), today)
        val tonightAsListed = lolaAsListed.copy(date = today)
        val tonightRelisted = lolaRelisted.copy(date = today)

        val corrections = correctionsIn(scraped = listOf(tonightRelisted), previous = listOf(tonight, tonightAsListed), from = today, samePicture = pictureIsItsUrl) { MissingGig.Gone }

        expectThat(corrections).isEqualTo(Corrections(replaced = listOf(tonightAsListed.id to tonightRelisted.id), withdrawn = emptyList()))
    }

    @Test
    fun `withdraws nothing it pairs a deleted url with`() {
        val corrections = correctionsIn(scraped = listOf(lolaRelisted), previous = listOf(lolaAsListed), from = today, samePicture = pictureIsItsUrl) { MissingGig.Gone }

        expectThat(corrections.withdrawn).isEqualTo(emptyList())
    }

    @Test
    fun `withdraws nothing whose url is still served or redirected`() {
        val served = correctionsIn(scraped = emptyList(), previous = listOf(lolaAsListed), from = today, samePicture = pictureIsItsUrl) { MissingGig.Live }
        val redirected = correctionsIn(scraped = emptyList(), previous = listOf(lolaAsListed), from = today, samePicture = pictureIsItsUrl) {
            MissingGig.MovedTo(GigUrl("https://dice.fm/venue/signature-brew-haggerston"))
        }

        expectThat(served.withdrawn).isEqualTo(emptyList())
        expectThat(redirected.withdrawn).isEqualTo(emptyList())
    }

    // A redirect is the venue's own statement about where a gig went, so it stands whether or not
    // what it points at reads like the gig that moved. Retsu's bill at Helgi's gained two supports
    // and scored 0.2 against the url it had left, which dice.fm was answering with a 308 all along.
    @Test
    fun `pairs a moved gig with nothing like it listed that night`() {
        val moved = someGig(GigTitle("Primus"), "https://example.com/primus", realText, PosterUrl("https://example.com/primus.jpg"), GigDate(2026, 9, 10))
        val relisted = someGig(GigTitle("Kawehi"), "https://example.com/kawehi", realText, PosterUrl("https://example.com/kawehi.jpg"), GigDate(2026, 9, 10))

        val corrections = correctionsIn(scraped = listOf(relisted), previous = listOf(moved), from = today, samePicture = pictureIsItsUrl) { MissingGig.MovedTo(relisted.id.url) }

        expectThat(corrections.replaced).isEqualTo(listOf(moved.id to relisted.id))
    }

    // dice.fm moved Smash the Fash Bash from Blondies Bar to Blondies Brewery Taproom, renaming its
    // url after the venue and answering the old one with a 308 to the new
    @Test
    fun `pairs a moved gig with the gig another venue now lists at that url`() {
        val atTheBar = someGig(GigTitle("Smash the Fash Bash"), "https://dice.fm/event/k679ap-smash-the-fash-bash-12th-dec-blondies-london-tickets", realText, date = GigDate(2026, 12, 12))
        val atTheTaproom = someGig(GigTitle("Smash the Fash Bash"), "https://dice.fm/event/k679ap-smash-the-fash-bash-12th-dec-blondies-brewery-london-tickets", realText, date = GigDate(2026, 12, 12))
            .let { it.copy(id = GigId(VenueId("blondies-taproom"), it.id.url)) }

        val corrections = correctionsIn(scraped = emptyList(), previous = listOf(atTheBar), from = today, samePicture = pictureIsItsUrl, listedElsewhere = listOf(atTheTaproom)) {
            MissingGig.MovedTo(atTheTaproom.id.url)
        }

        expectThat(corrections.replaced).isEqualTo(listOf(atTheBar.id to atTheTaproom.id))
        expectThat(corrections.withdrawn).isEqualTo(emptyList())
    }

    // Dice re-uploaded LOLA (AUS)'s picture two days after the first, so a poster alone won't do; a
    // venue that rewrites more of a title than it keeps, as Cart and Horses did at 0.44, is why the
    // picture is asked about too
    @Test
    fun `asks about a gig that shares only its picture with that night's listing`() {
        val poster = PosterUrl("https://example.com/lesbian-bed-death.jpeg")
        val moved = someGig(GigTitle("LESBIAN BED DEATH + SUBATOMIC CHILDREN"), "https://example.com/534086-subatomic", realText, poster, GigDate(2026, 9, 10))
        val relisted = someGig(GigTitle("Some Other Billing Entirely"), "https://example.com/534086-better-dead", realText, poster, GigDate(2026, 9, 10))

        val corrections = correctionsIn(scraped = listOf(relisted), previous = listOf(moved), from = today, samePicture = pictureIsItsUrl) { MissingGig.Gone }

        expectThat(corrections.replaced).isEqualTo(listOf(moved.id to relisted.id))
    }

    // Union Chapel's matinee and evening sittings share a picture, a night and most of a title, and
    // are two gigs - what says so is that the venue is still serving both pages
    @Test
    fun `leaves a gig alone while its own page is still served`() {
        val matinee = someGig(GigTitle("Kate Rusby at Christmas: Matinee"), "https://example.com/matinee", realText, date = GigDate(2026, 9, 10))
        val evening = someGig(GigTitle("Kate Rusby at Christmas: Evening"), "https://example.com/evening", realText, date = GigDate(2026, 9, 10))

        val corrections = correctionsIn(scraped = listOf(evening), previous = listOf(matinee), from = today, samePicture = pictureIsItsUrl) { MissingGig.Live }

        expectThat(corrections.replaced).isEqualTo(emptyList())
    }

    // AMG's gig url is a ticket platform's page, not the venue's: O2 Forum Kentish Town's Beast In
    // Black moved from Gigantic to Ticketmaster when the latter's ticket was listed first, and
    // Gigantic kept serving the old page, so the night stood on the page twice under one title
    @Test
    fun `pairs a still-served url with the gig that night under the very same title`() {
        val onGigantic = someGig(GigTitle("Beast In Black: Resurrection Tour 2026"), "https://www.gigantic.com/beast-in-black-tickets/london-o2-forum-kentish-town/2026-10-26-19-00", realText, date = GigDate(2026, 10, 26))
        val onTicketmaster = someGig(GigTitle("Beast In Black: Resurrection Tour 2026"), "https://www.ticketmaster.co.uk/event/3E00634FC5C65A4D", realText, date = GigDate(2026, 10, 26))

        val corrections = correctionsIn(scraped = listOf(onTicketmaster), previous = listOf(onGigantic), from = today, samePicture = pictureIsItsUrl) { MissingGig.Live }

        expectThat(corrections.replaced).isEqualTo(listOf(onGigantic.id to onTicketmaster.id))
    }

    // a gig that has moved to another night has moved further than a rewritten title, and pairing it
    // by name alone would take one night's gig for another's
    @Test
    fun `pairs a deleted url only with a gig on its own night`() {
        val otherNight = someGig(GigTitle("LOLA (AUS) + Lucky Hit | London"), "https://dice.fm/event/eo6xmw-lola-11th-sep", realText, date = GigDate(2026, 9, 11))

        val corrections = correctionsIn(scraped = listOf(otherNight), previous = listOf(lolaAsListed), from = today, samePicture = pictureIsItsUrl) { MissingGig.Gone }

        expectThat(corrections.replaced).isEqualTo(emptyList())
    }

    // one request per gig a venue has stopped listing, so what is asked about is what the page could
    // still print: a night already played is neither rendered nor worth a request
    @Test
    fun `asks nothing about a gig that is still listed, or one whose night has passed`() {
        val played = someGig(GigTitle("LOLA (AUS) | London"), "https://dice.fm/event/lola-aus-london-1st-aug", realText, date = GigDate(2026, 8, 1))
        val asked = mutableListOf<GigUrl>()

        val corrections = correctionsIn(scraped = listOf(lolaRelisted), previous = listOf(played, lolaRelisted), from = today, samePicture = pictureIsItsUrl) {
            asked += it
            MissingGig.Gone
        }

        expectThat(asked.toList()).isEqualTo(emptyList())
        expectThat(corrections.replaced).isEqualTo(emptyList())
    }

    // the same night at the same venue, listed twice over: whichever reads as more of the same gig
    @Test
    fun `takes the likeliest of the gigs listed that night`() {
        val unrelated = someGig(GigTitle("Doom Night with three bands"), "https://example.com/doom", realText, date = GigDate(2026, 9, 10))

        val corrections = correctionsIn(scraped = listOf(unrelated, lolaRelisted), previous = listOf(lolaAsListed), from = today, samePicture = pictureIsItsUrl) { MissingGig.Gone }

        expectThat(corrections.replaced).isEqualTo(listOf(lolaAsListed.id to lolaRelisted.id))
    }
    // Cart and Horses answers with "/news-offers-events/534086-...", where dice.fm answers with the
    // whole url. Read as it stands, a relative one matches no gig the venue listed and the move goes
    // unnoticed - which is exactly what happened the first time this ran against the real site.
    @Test
    fun `resolves a relative redirect against the url it asked about`() {
        val moved = someGig(GigTitle("LESBIAN BED DEATH + SUBATOMIC CHILDREN"), "https://www.cartandhorses.london/news-offers-events/534086-subatomic-children/", realText, date = GigDate(2026, 9, 10))
        val relisted = someGig(GigTitle("LESBIAN BED DEATH + THE BETTER DEAD"), "https://www.cartandhorses.london/news-offers-events/534086-the-better-dead/", realText, date = GigDate(2026, 9, 10))
        val venue = FakeVenue("/news-offers-events/534086-the-better-dead/")

        val corrections = correctionsIn(scraped = listOf(relisted), previous = listOf(moved), from = today, samePicture = pictureIsItsUrl) { url -> missingGigSays(venue, url) { false } }

        expectThat(corrections.replaced).isEqualTo(listOf(moved.id to relisted.id))
    }

    // Windmill Brixton added Neuro Placid to a bill, which moved the gig, and went on answering the
    // url it had left with a 200 - around a page saying "Not Found" where the event had been
    @Test
    fun `pairs a url still served, but as a page its source reads as not found`() {
        val asListed = someGig(GigTitle("Hyperdense, Rampressure, Doubt Point"), "https://www.windmillbrixton.co.uk/events/2026-12-23-hyperdense-rampressure-doubt-point-the-windmill", realText, PosterUrl("https://example.com/three-bands.jpg"), GigDate(2026, 12, 23))
        val relisted = someGig(GigTitle("Hyperdense, Rampressure, Neuro Placid, Doubt Point"), "https://www.windmillbrixton.co.uk/events/2026-12-23-hyperdense-rampressure-neuro-placid-doubt-point-the-windmill", realText, PosterUrl("https://example.com/four-bands.jpg"), GigDate(2026, 12, 23))
        val venue: HttpHandler = { Response(OK).body("""<main><div class="NotFound">Not Found</div></main>""") }

        val corrections = correctionsIn(scraped = listOf(relisted), previous = listOf(asListed), from = today, samePicture = pictureIsItsUrl) { url ->
            missingGigSays(venue, url) { page -> page.select(".NotFound").isNotEmpty() }
        }

        expectThat(corrections.replaced).isEqualTo(listOf(asListed.id to relisted.id))
    }

    private val hereticOrder = GigTitle("THE HERETIC ORDER (UK) / DAVID HRADILEK BAND (CZ) / HALBERD (UK) / CALL OF FENRIR (UK)")
    private val asEvent547967 = someGig(hereticOrder, "https://www.cartandhorses.london/news-offers-events/547967-the-heretic-order-uk/", realText, PosterUrl("https://example.com/210526.jpg"), GigDate(2026, 12, 4))
    private val asEvent602480 = someGig(hereticOrder, "https://www.cartandhorses.london/news-offers-events/602480-the-heretic-order-uk/", realText, PosterUrl("https://example.com/161126.jpg"), GigDate(2026, 12, 4))

    // Cart and Horses published a December night again under a new event number, with a new poster,
    // and went on listing the old one - so neither url was ever missing and nothing was asked
    @Test
    fun `pairs a night listed twice under one title, keeping the copy the log saw last`() {
        val asked = mutableListOf<GigUrl>()

        val corrections = correctionsIn(scraped = listOf(asEvent602480, asEvent547967), previous = listOf(asEvent547967, asEvent602480), from = today, samePicture = pictureIsItsUrl) {
            asked += it
            MissingGig.Live
        }

        expectThat(corrections.replaced).isEqualTo(listOf(asEvent547967.id to asEvent602480.id))
        expectThat(asked.toList()).isEqualTo(emptyList())
    }

    @Test
    fun `keeps the copy the log has never seen over the one it holds`() {
        val corrections = correctionsIn(scraped = listOf(asEvent547967, asEvent602480), previous = listOf(asEvent547967), from = today, samePicture = pictureIsItsUrl) { MissingGig.Live }

        expectThat(corrections.replaced).isEqualTo(listOf(asEvent547967.id to asEvent602480.id))
    }

    // Blondies Brewery Taproom listed Smash The Fash Bash on dice.fm twice, the second time spelling
    // "the" in lower case, with its poster uploaded again
    @Test
    fun `pairs a night listed twice under one title spelt in another case`() {
        val first = someGig(GigTitle("Smash The Fash Bash"), "https://dice.fm/event/dky2a6-smash-the-fash-bash-12th-dec-blondies-brewery-london-tickets", realText, PosterUrl("https://example.com/b6755f24.jpg"), GigDate(2026, 12, 12))
        val second = someGig(GigTitle("Smash the Fash Bash"), "https://dice.fm/event/k679ap-smash-the-fash-bash-12th-dec-blondies-brewery-london-tickets", realText, PosterUrl("https://example.com/9d0e6366.jpg"), GigDate(2026, 12, 12))

        val corrections = correctionsIn(scraped = listOf(first, second), previous = listOf(first, second), from = today, samePicture = { _, _ -> false }) { MissingGig.Live }

        expectThat(corrections.replaced).isEqualTo(listOf(first.id to second.id))
    }

    @Test
    fun `leaves two sittings listed under their own titles alone`() {
        val matinee = someGig(GigTitle("Kate Rusby at Christmas: Matinee"), "https://example.com/matinee", realText, date = GigDate(2026, 12, 22))
        val evening = someGig(GigTitle("Kate Rusby at Christmas: Evening"), "https://example.com/evening", realText, date = GigDate(2026, 12, 22))

        val corrections = correctionsIn(scraped = listOf(matinee, evening), previous = listOf(matinee, evening), from = today, samePicture = pictureIsItsUrl) { MissingGig.Live }

        expectThat(corrections.replaced).isEqualTo(emptyList())
    }

    // Blondies lists its karaoke once a week under one title and one poster
    @Test
    fun `leaves a title listed on several nights alone`() {
        val thisWeek = someGig(GigTitle("Karaoke"), "https://example.com/karaoke-10th", realText, date = GigDate(2026, 9, 10))
        val nextWeek = someGig(GigTitle("Karaoke"), "https://example.com/karaoke-17th", realText, date = GigDate(2026, 9, 17))

        val corrections = correctionsIn(scraped = listOf(thisWeek, nextWeek), previous = listOf(thisWeek, nextWeek), from = today, samePicture = pictureIsItsUrl) { MissingGig.Live }

        expectThat(corrections.replaced).isEqualTo(emptyList())
    }

    private val asEvent603392 = someGig(GigTitle("RONNIE RISING · A TRIBUTE TO RONNIE JAMES DIO"), "https://www.cartandhorses.london/news-offers-events/603392-ronnie-rising-a-tribute-to-ronnie-james-dio/", realText, PosterUrl("https://example.com/191126-ronnie-poster.png"), GigDate(2027, 1, 15))
    private val asEvent605816 = someGig(GigTitle("RONNIE RISING - RAINBOW/ DIO/ SABBATH Tribute - Sweden"), "https://www.cartandhorses.london/news-offers-events/605816-ronnie-rising-rainbow-dio-sabbath-tribute-sweden/", realText, PosterUrl("https://example.com/271126-ronnie-poster.png"), GigDate(2027, 1, 15))

    // Cart and Horses published Ronnie Rising again under a new event number and a new title, the
    // same poster uploaded again beside it, and went on listing the old one
    @Test
    fun `pairs a night listed twice under a rewritten title and a picture uploaded again`() {
        val corrections = correctionsIn(scraped = listOf(asEvent603392, asEvent605816), previous = listOf(asEvent603392, asEvent605816), from = today, samePicture = { _, _ -> true }) { MissingGig.Live }

        expectThat(corrections.replaced).isEqualTo(listOf(asEvent603392.id to asEvent605816.id))
    }

    @Test
    fun `leaves two look-alike gigs on one night alone when their pictures differ`() {
        val corrections = correctionsIn(scraped = listOf(asEvent603392, asEvent605816), previous = listOf(asEvent603392, asEvent605816), from = today, samePicture = { _, _ -> false }) { MissingGig.Live }

        expectThat(corrections.replaced).isEqualTo(emptyList())
    }

    // Union Chapel's sittings share one poster url, where every relisting seen came with an upload of its own
    @Test
    fun `leaves two sittings sharing one poster alone`() {
        val matinee = someGig(GigTitle("Kate Rusby at Christmas: Matinee"), "https://example.com/matinee", realText, date = GigDate(2026, 12, 22))
        val evening = someGig(GigTitle("Kate Rusby at Christmas: Evening"), "https://example.com/evening", realText, date = GigDate(2026, 12, 22))

        val corrections = correctionsIn(scraped = listOf(matinee, evening), previous = listOf(matinee, evening), from = today, samePicture = { _, _ -> true }) { MissingGig.Live }

        expectThat(corrections.replaced).isEqualTo(emptyList())
    }

    @Test
    fun `asks about no picture of two gigs on one night whose titles are unlike`() {
        val doom = someGig(GigTitle("Doom Night with three bands"), "https://example.com/doom", realText, PosterUrl("https://example.com/doom.jpg"), GigDate(2027, 1, 15))
        val asked = mutableListOf<PosterUrl>()

        correctionsIn(scraped = listOf(asEvent603392, doom), previous = listOf(asEvent603392, doom), from = today, samePicture = { one, _ -> asked += one; true }) { MissingGig.Live }

        expectThat(asked.toList()).isEqualTo(emptyList())
    }

    // the venue lists both urls for as long as it likes, and the log holds the older as replaced -
    // which makes it look like a gig never seen before on every run that reads it
    @Test
    fun `drops a listed gig the log holds as replaced by another still listed`() {
        val listing = withoutReplacedCopies(listOf(asEvent547967, asEvent602480), mapOf(asEvent547967.id to asEvent602480.id))

        expectThat(listing).isEqualTo(listOf(asEvent602480))
    }

    @Test
    fun `drops a listed gig replaced by another that was itself replaced by one still listed`() {
        val unlisted = GigId(asEvent547967.id.venueId, GigUrl("https://www.cartandhorses.london/news-offers-events/600000-the-heretic-order-uk/"))

        val listing = withoutReplacedCopies(listOf(asEvent547967, asEvent602480), mapOf(asEvent547967.id to unlisted, unlisted to asEvent602480.id))

        expectThat(listing).isEqualTo(listOf(asEvent602480))
    }

    // AMG lists a Gigantic and a Ticketmaster ticket first in turn, so a url the log holds as
    // replaced comes back as the only one listed - and has to be read, to be paired the other way
    @Test
    fun `keeps a listed gig whose replacement the venue no longer lists`() {
        val onGigantic = someGig(GigTitle("Beast In Black: Resurrection Tour 2026"), "https://www.gigantic.com/beast-in-black-tickets/london-o2-forum-kentish-town/2026-10-26-19-00", realText, date = GigDate(2026, 10, 26))
        val onTicketmaster = someGig(GigTitle("Beast In Black: Resurrection Tour 2026"), "https://www.ticketmaster.co.uk/event/3E00634FC5C65A4D", realText, date = GigDate(2026, 10, 26))

        val listing = withoutReplacedCopies(listOf(onGigantic), mapOf(onGigantic.id to onTicketmaster.id))

        expectThat(listing).isEqualTo(listOf(onGigantic))
    }

    @Test
    fun `takes a served page its source does not read as not found to be live`() {
        val venue: HttpHandler = { Response(OK).body("""<main><h1>Kate Rusby at Christmas: Matinee</h1></main>""") }

        val says = missingGigSays(venue, GigUrl("https://example.com/matinee")) { page -> page.select(".NotFound").isNotEmpty() }

        expectThat(says).isEqualTo(MissingGig.Live)
    }
}

private val pictureIsItsUrl: (PosterUrl, PosterUrl) -> Boolean = { one, other -> one == other }

// answers every request with the redirect a venue would, so what is under test is how a Location is
// read rather than what any site does with one
private class FakeVenue(private val location: String) : HttpHandler {
    override fun invoke(request: Request) = Response(MOVED_PERMANENTLY).header("location", location)
}
