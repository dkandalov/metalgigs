package metalgigs.scrape.venues

import dev.forkhandles.result4k.Success
import metalgigs.*
import metalgigs.scrape.*
import org.http4k.ai.llm.chat.Chat
import org.http4k.ai.llm.chat.ChatResponse
import org.http4k.ai.llm.model.Content
import org.http4k.ai.llm.model.Message
import org.http4k.ai.model.ModelName
import org.http4k.ai.model.ResponseId
import org.http4k.core.HttpHandler
import org.http4k.core.Response
import org.http4k.core.Status.Companion.OK
import strikt.api.expectThat
import strikt.assertions.containsExactly
import strikt.assertions.isEqualTo
import strikt.assertions.isNull
import strikt.assertions.isTrue
import java.time.YearMonth
import java.util.Base64
import kotlin.test.Test
import kotlin.test.assertFailsWith

// Why the flyer is the listing: docs/adr/0011-the-devs-month-flyer-is-a-source-read-by-a-local-model.md
// Why titles are tidied as read: docs/adr/0006-a-title-is-tidied-as-the-listing-is-read.md
class DevGigSourceTest {

    // Verbatim what gemma4:26b replies to the September 2026 flyer, karaoke nights and all. What this
    // asserts is that the flyer is the post the caption picked out and that its gigs are built as
    // nights at The Dev's own page - not how well a model reads a picture.
    private val septemberFlyerReply = """
        2026-09-06 | IRK/Why Patterns?/ The Defamation Process
        2026-09-09 | Subalternos(BRA)/Scandal
        2026-09-13 | RrroooaaarrR Rock/ Metal Karaoke
        2026-09-14 | We Only Come Out At Night (Fundraiser): Servers of Hysteria/ Hot Wife/ Hamish The Brave
        2026-09-15 | RETRIBUTION ALIVE presents: Technologist/Maxdmyz/Updownc/Maziac/ Low Road
        2026-09-20 | Mur (ISL) + Support TBA
        2026-09-21 | Wailing Banshee/White Lightning
        2026-09-22 | Underbelly Promotions presents: Liquified/Lobotomica/Disembowler/Malauriu
        2026-09-27 | RrroooaaarrR Rock/ Metal Karaoke
        2026-09-29 | The Day of Locusts/Stour/Dungeon
    """.trimIndent()

    @Test
    fun `reads a month of gigs off the flyer the account captions as its what's-on`() {
        val gigs = assertScrapesGigs(
            source = DevGigSource(clientWithStubbedFlyerImage(), fakeChat(septemberFlyerReply), JoinedActs.keptWhole),
            size = 8,
            first = Gig(
                GigId(theDev.id, GigUrl("https://www.facebook.com/thedevnw1#gig-2026-09-06")),
                GigTitle("IRK / Why Patterns? / The Defamation Process"),
                GigDate(2026, 9, 6),
                PosterUrl(septemberFlyerImageUrl),
                GigDescription(""),
                Lineup.none,
                status = null,
            ),
            last = Gig(
                GigId(theDev.id, GigUrl("https://www.facebook.com/thedevnw1#gig-2026-09-29")),
                GigTitle("The Day of Locusts / Stour / Dungeon"),
                GigDate(2026, 9, 29),
                PosterUrl(septemberFlyerImageUrl),
                GigDescription(""),
                Lineup.none,
                status = null,
            ),
        )

        // the flyer is the whole listing, so every gig on it shares the one picture
        expectThat(gigs.map { it.posterUrl }.distinct()).containsExactly(PosterUrl(septemberFlyerImageUrl))
        // and every one of them lives at the venue's page rather than at the post the flyer was
        // read off, which is what stops next month's flyer relisting them all under new urls
        expectThat(gigs.count { it.id.url.value.startsWith("https://www.facebook.com/thedevnw1#") }).isEqualTo(gigs.size)
        // and it is all the text there is, so a gig's title is also its description
        expectThat(gigs.map { it.description.value }).isEqualTo(gigs.map { it.title.value })
    }

    @Test
    fun `ignores blank lines and stray text around the model's gig lines`() {
        val reply = "Here's what I found:\n\n2026-09-14 | Doom Night\n\nThat's everything."

        expectThat(gigsFrom(reply).map { it.title }).containsExactly(GigTitle("Doom Night"))
    }

    // The Dev prints its other nights on the same flyer as its band shows, and nothing but the title
    // tells the two apart.
    @Test
    fun `excludes the nights that aren't gigs, keeping the ones around them`() {
        val reply = "2026-09-06 | Doom Night\n2026-09-13 | RrroooaaarrR Rock / Metal Karaoke\n" +
            "2026-09-20 | Thrash Fest\n2026-09-29 | \"Gravity's Marathon\" Book Launch / Fundraiser\n" +
            "2026-09-30 | BACK TO THE BEGINNING Official Listening Party\n" +
            "2026-09-24 | XMAS EVE - open til Midnight\n2026-09-25 | XMAS DAY - **CLOSED**"

        expectThat(gigsFrom(reply).map { it.title }).containsExactly(GigTitle("Doom Night"), GigTitle("Thrash Fest"))
    }

    // "Fundraiser" is not what marks one out: August's was three bands, and the flyer says so only in
    // the rest of the title.
    @Test
    fun `keeps a fundraiser that is a band night`() {
        val reply = "2026-09-14 | We Only Come Out At Night (Fundraiser): Servers of Hysteria / Hot Wife"

        expectThat(gigsFrom(reply).map { it.title })
            .containsExactly(GigTitle("We Only Come Out At Night (Fundraiser): Servers of Hysteria / Hot Wife"))
    }

    // The reposted September flyer put a DJ set after the 25th's bands, on its own row, and a bill
    // can end with a DJ too: the 20th's "+ DJ Arno Von Detritus" is the last act of a band night.
    @Test
    fun `excludes a DJ set on its own row but keeps a bill with a DJ on it`() {
        val reply = "2026-09-20 | Triple Six Promotions presents: Give Me Your Teeth / Professional 101 + DJ Arno Von Detritus\n" +
            "2026-09-25 | Satarial (PL) / Nyctopia / Innersphere (CZ)\n2026-09-25 | Digital Bath with DJ Primo"

        expectThat(gigsFrom(reply).map { it.date }).containsExactly(GigDate(2026, 9, 20), GigDate(2026, 9, 25))
        expectThat(gigsFrom(reply).map { it.title }).containsExactly(
            GigTitle("Triple Six Promotions presents: Give Me Your Teeth / Professional 101 + DJ Arno Von Detritus"),
            GigTitle("Satarial (PL) / Nyctopia / Innersphere (CZ)"),
        )
    }

    // The model spaces a bill's slashes differently from run to run, and the title is the gig's
    // description as well, so the spacing it settles on is what decides whether the night reads as
    // changed tomorrow.
    @Test
    fun `settles on one spacing for the slashes a bill is written with`() {
        val reply = "2026-09-22 | Liquified/Lobotomica/ Disembowler /Malauriu"

        val gig = gigsFrom(reply).single()

        expectThat(gig.title).isEqualTo(GigTitle("Liquified / Lobotomica / Disembowler / Malauriu"))
        expectThat(gig.description).isEqualTo(GigDescription("Liquified / Lobotomica / Disembowler / Malauriu"))
    }

    // The flyer is read by a model on every scrape and it reads the same bill differently between
    // runs - a promoter's name prefixed, a colon added, a support act misread - which minted a gig
    // per reading while the title was in the url. Five nights stood in the log twice by 2026-09-17.
    @Test
    fun `gives a night's gig one url however the model reads its bill`() {
        val oneReading = gigsFrom("2026-09-18 | Broken Jaw / Dog of Man").single()
        val another = gigsFrom("2026-09-18 | Broken Jaw / My Broken Integrity").single()

        expectThat(oneReading.id).isEqualTo(another.id)
        expectThat(another.id.url).isEqualTo(GigUrl("https://www.facebook.com/thedevnw1#gig-2026-09-18"))
    }

    // October 2026's flyer prints the 30th's bill over two lines, the second opening with "+", and the
    // model read each as a row of its own - two gigs at the one url, which withheld the whole listing.
    @Test
    fun `makes one gig of the rows a night is read as`() {
        val reply = "2026-09-30 | Night of the Living Dev Part 1: A.W.A.P./Midwich Cuckoos + TBA\n" +
            "2026-09-30 | DEAD AGAIN: A night in tribute to Type O Negative (DJ)"

        expectThat(gigsFrom(reply).map { it.title }).containsExactly(
            GigTitle("Night of the Living Dev Part 1: A.W.A.P. / Midwich Cuckoos + TBA + DEAD AGAIN: A night in tribute to Type O Negative (DJ)"),
        )
    }

    // December 2026's flyer printed heat three's bands on a line under the night's name, which a
    // reading of the whole flyer left off and a question about that one night recovered
    @Test
    fun `adds the line printed under a night's row`() {
        val reply = "2026-09-04 | London Metal 2 The Masses HEAT THREE\n2026-09-05 | Famyne/Godless Suns"
        val lineUnder = mapOf("Friday 4" to "Doctor Black/Furnival Brothers Band/Saibot/Oath")

        expectThat(gigsFrom(reply, lineUnder).map { it.title }).containsExactly(
            GigTitle("London Metal 2 The Masses HEAT THREE - Doctor Black / Furnival Brothers Band / Saibot / Oath"),
            GigTitle("Famyne / Godless Suns"),
        )
    }

    // what the model answered for nights with nothing under them in December 2026: the next night as
    // the flyer prints it, and the footer the flyer ends on
    @Test
    fun `adds no line that is the next night or the flyer's footer`() {
        val reply = "2026-09-12 | Postmortem (Slayer Tribute)/ Wall\n2026-09-13 | WINTER FROST FEST\n2026-09-30 | NEW YEAR'S EVE PARTY"
        val lineUnder = mapOf(
            "Saturday 12" to "SUN 13TH- WINTER FROST FEST -4PM",
            "Sunday 13" to "WINTER FROST FEST",
            "Wednesday 30" to "All events are FREE ENTRY",
        )

        expectThat(gigsFrom(reply, lineUnder).map { it.title }).containsExactly(
            GigTitle("Postmortem (Slayer Tribute) / Wall"),
            GigTitle("WINTER FROST FEST"),
            GigTitle("NEW YEAR'S EVE PARTY"),
        )
    }

    @Test
    fun `fails the venue's listing when no gigs can be read off the flyer`() {
        val error = assertFailsWith<IllegalStateException> { gigsFrom("I couldn't make out any dates on this poster.") }

        expectThat(error.message!!.contains("The Dev")).isTrue()
        expectThat(error.message!!.contains("2026-09")).isTrue()
    }

    @Test
    fun `drops a gig the model dated outside the month the caption names`() {
        val reply = "2026-09-06 | Doom Night\n2026-10-06 | Misread Night"

        expectThat(gigsFrom(reply).map { it.title }).containsExactly(GigTitle("Doom Night"))
    }

    // the flyer found in the recorded profile is September 2026's, so these replies are what a model
    // reading it might say, and a date outside that month is one it misread
    private fun gigsFrom(reply: String) = DevGigSource(clientWithStubbedFlyerImage(), fakeChat(reply), JoinedActs.keptWhole).latestGigs()

    // The reading is the reply to the flyer alone; a question about one night names it ("the row for
    // Friday 4") and is answered with what is printed under it, NONE where nothing is.
    private fun gigsFrom(reply: String, lineUnder: Map<String, String>): List<Gig> {
        val chat = Chat { request ->
            val question = (request.messages.last() as Message.User).contents.filterIsInstance<Content.Text>().joinToString { it.text }
            val answer = if (request.messages.size == 1) reply
            else lineUnder.entries.firstOrNull { (night, _) -> question.contains("row for $night,") }?.value ?: "NONE"
            Success(ChatResponse(Message.Assistant(listOf(Content.Text(answer))), ChatResponse.Metadata(ResponseId.of("fake-response-id"), ModelName.of("fake-model"))))
        }
        return DevGigSource(clientWithStubbedFlyerImage(), chat, JoinedActs.keptWhole).latestGigs()
    }

    @Test
    fun `reads the month off a what's-on caption, however the account punctuates it`() {
        expectThat(monthOfWhatsOnCaption("What's On AUGUST 2026! ALL EVENTS ARE FREE ENTRY!")).isEqualTo(YearMonth.of(2026, 8))
        expectThat(monthOfWhatsOnCaption("what’s on in September 2026")).isEqualTo(YearMonth.of(2026, 9))
        expectThat(monthOfWhatsOnCaption("Whats on December 2027 at The Dev")).isEqualTo(YearMonth.of(2027, 12))
    }

    // A band's own tour poster is what this has to refuse: The Dev reposts them, and they carry a
    // dated list in the same typography as the flyer - for nights at other venues.
    @Test
    fun `refuses a caption that isn't a month's what's-on`() {
        expectThat(monthOfWhatsOnCaption("SONGS OF PRAISE TOUR - New album Songs of Praise (out 22 Aug) is getting a proper send-off")).isNull()
        expectThat(monthOfWhatsOnCaption("@lobotomica_band tearing up @thedevcamden last night")).isNull()
        expectThat(monthOfWhatsOnCaption("What's on tonight: Wailing Banshee")).isNull()
    }

    private val septemberFlyerImageUrl =
        "https://scontent-lhr6-1.cdninstagram.com/v/t51.82787-15/793351264_18487194793099389_5079663409803739685_n.jpg?stp=dst-jpg_e35_s640x640_tt6&_nc_cat=103&ccb=7-5&_nc_sid=18de74&efg=eyJlZmdfdGFnIjoiRkVFRC5iZXN0X2ltYWdlX3VybGdlbi5DMyJ9&_nc_ohc=4sts_gwzz7MQ7kNvwGclIpC&_nc_oc=Adp3rbpGxgZX1UvY1gRyNVX6aI7JyM36uqadiGoddteDk0YqZzfL1_7UxsGxWzWtBLI&_nc_zt=23&_nc_ht=scontent-lhr6-1.cdninstagram.com&_nc_gid=6NXnXscNxLaivHZSw70jgg&_nc_ss=73689&oh=00_AQJofo0cfxYHf6H9erv2hnBD266PW3IHXvGLGgIIUPNWOA&oe=6A9E7D74"

    // The flyer's bytes are stubbed rather than recorded, which keeps half a megabyte of jpeg out of
    // the fixtures - and couldn't be recorded anyway, the traffic cache writing a response through
    // bodyString(), which a jpeg does not survive. They have to be a real picture even so: no model
    // reads them here, but ImageMagick enlarges them on the way to one, and any other bytes fail it.
    // an 8x8 black jpeg, which is all ImageMagick needs to succeed at enlarging one
    private val smallestJpeg =
        "/9j/4AAQSkZJRgABAQAAAQABAAD/2wBDACgcHiMeGSgjISMtKygwPGRBPDc3PHtYXUlkkYCZlo+AjIqgtObDoKrarYqMyP/L" +
            "2u71////m8H////6/+b9//j/wAALCAAIAAgBAREA/8QAFAABAAAAAAAAAAAAAAAAAAAABf/EABQQAQAAAAAAAAAAAAAAAAAA" +
            "AAD/2gAIAQEAAD8AFf/Z"

    private fun clientWithStubbedFlyerImage(): HttpHandler {
        val recorded = cachedClient()
        return { request ->
            if (request.uri.host.endsWith("cdninstagram.com")) {
                Response(OK).header("Content-Type", "image/jpeg").body(Base64.getDecoder().decode(smallestJpeg).inputStream())
            }
            else recorded(request)
        }
    }

    private fun fakeChat(reply: String) = Chat { _ ->
        Success(
            ChatResponse(
                Message.Assistant(listOf(Content.Text(reply))),
                ChatResponse.Metadata(ResponseId.of("fake-response-id"), ModelName.of("fake-model")),
            ),
        )
    }

    // the two addresses the log holds for November's flyer on 2026-11-10 and 2026-11-12: one picture,
    // moved between hosts and signed afresh
    private val flyer = "https://scontent-lhr6-1.cdninstagram.com/v/t51.82787-15/886800599_18500900023099389_7049084367723231161_n.jpg?stp=dst-jpg_e35_s640x640_tt6&_nc_cat=102&ccb=7-5&oh=00_one&oe=6A000001"
    private val flyerSignedAfresh = "https://scontent-lhr11-1.cdninstagram.com/v/t51.82787-15/886800599_18500900023099389_7049084367723231161_n.jpg?stp=dst-jpg_e35_s640x640_tt6&_nc_cat=102&_nc_map=x&oh=00_two&oe=6A000002"
    private val nextFlyer = "https://scontent-lhr6-1.cdninstagram.com/v/t51.82787-15/901122334_18500900023099390_1111111111111111111_n.jpg?oh=00_three&oe=6A000003"

    @Test
    fun `a gig read off the flyer the log already holds is left as logged`() {
        val logged = devGig("Juramento / Asylum", flyer)

        expectThat(keepingFlyerReadings(scraped = listOf(devGig("Juramento / Asylum", flyerSignedAfresh)), logged = listOf(logged))).containsExactly(logged)
    }

    // the flyer is the same picture, so what changed is the reading rather than the night
    @Test
    fun `a second reading of the same flyer doesn't reword a gig`() {
        val logged = devGig("Juramento / Asylum", flyer)

        expectThat(keepingFlyerReadings(scraped = listOf(devGig("Juramento: Asylum", flyerSignedAfresh)), logged = listOf(logged))).containsExactly(logged)
    }

    @Test
    fun `a gig read off a flyer the log doesn't hold is taken as read`() {
        val logged = devGig("Juramento / Asylum", flyer)
        val reposted = devGig("Juramento / Asylum / The Anchors", nextFlyer)
        val unlogged = devGig("Hot Wife", flyerSignedAfresh, night = 22)

        expectThat(keepingFlyerReadings(scraped = listOf(reposted, unlogged), logged = listOf(logged))).containsExactly(reposted, unlogged)
    }

    @Test
    fun `another venue's gig is taken as listed whatever its poster is called`() {
        val elsewhere = VenueId("black-heart")
        val logged = devGig("Juramento / Asylum", flyer).let { it.copy(id = it.id.copy(venueId = elsewhere)) }
        val listed = devGig("Juramento / Asylum - SOLD OUT", flyerSignedAfresh).let { it.copy(id = it.id.copy(venueId = elsewhere)) }

        expectThat(keepingFlyerReadings(scraped = listOf(listed), logged = listOf(logged))).containsExactly(listed)
    }

    private fun devGig(title: String, poster: String, night: Int = 21) = Gig(
        GigId(theDev.id, GigUrl("https://www.facebook.com/thedevnw1#gig-2026-11-$night")),
        GigTitle(title),
        GigDate(2026, 11, night),
        PosterUrl(poster),
        GigDescription(title),
        Lineup.none,
        status = null,
    )

    @Test
    fun `takes a gig's lineup from a heading that bills its acts`() {
        val gigs = DevGigSource(clientWithStubbedFlyerImage(), fakeChat(septemberFlyerReply), JoinedActs.keptWhole).latestGigs()

        expectThat(gigs.first { it.title == GigTitle("IRK / Why Patterns? / The Defamation Process") }.lineup).isEqualTo(Lineup(listOf("IRK", "Why Patterns?", "The Defamation Process")))
    }
}
