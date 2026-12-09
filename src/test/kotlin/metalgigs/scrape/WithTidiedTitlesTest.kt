package metalgigs.scrape

import metalgigs.*
import strikt.api.expectThat
import strikt.assertions.isEqualTo
import kotlin.test.Test

// Why titles are tidied as read: docs/adr/0006-a-title-is-tidied-as-the-listing-is-read.md
class WithTidiedTitlesTest {

    @Test
    fun `drops the city a venue ends its titles with`() {
        expectThat(titlesListedAs(listOf("Disco 2000 Summer Yard Party | London", "DUCK & DIVE FESTIVAL 2027 | LONDON")))
            .isEqualTo(listOf(GigTitle("Disco 2000 Summer Yard Party"), GigTitle("DUCK & DIVE FESTIVAL 2027")))
        // the city a listing appends goes, the one the gig is named after stays, both off one title
        expectThat(titlesListedAs(listOf("North & East London Fiesta Weekender | London")))
            .isEqualTo(listOf(GigTitle("North & East London Fiesta Weekender")))
        // the cancellation a source notes past the city is ours, not the venue's own last word
        expectThat(titlesListedAs(listOf("Tribute To Nothing | London - CANCELLED")))
            .isEqualTo(listOf(GigTitle("Tribute To Nothing - CANCELLED")))
    }

    // Electric Ballroom listed "𝐋𝐨𝐧𝐝𝐨𝐧 𝐌𝐞𝐭𝐚𝐥𝐅𝐞𝐬𝐭 𝟐𝟎𝟐𝟕" - letters from Unicode's Mathematical Bold block,
    // not a font - which no search, screen reader or other rule here reads as the words
    @Test
    fun `writes letters styled with unicode as plain ones`() {
        expectThat(titlesListedAs(listOf("𝐋𝐨𝐧𝐝𝐨𝐧 𝐌𝐞𝐭𝐚𝐥𝐅𝐞𝐬𝐭 𝟐𝟎𝟐𝟕", "𝘋𝘖𝘖𝘔 𝙉𝙄𝙂𝙃𝙏 | 𝗟𝗼𝗻𝗱𝗼𝗻")))
            .isEqualTo(listOf(GigTitle("London MetalFest 2027"), GigTitle("DOOM NIGHT")))
    }

    @Test
    fun `leaves a city the title says something with`() {
        val meantAsWritten = listOf("Anette Olzon In London", "North & East London Fiesta Weekender")
        expectThat(titlesListedAs(meantAsWritten)).isEqualTo(meantAsWritten.map(::GigTitle))
    }

    @Test
    fun `separates a bill's bands with a slash`() {
        expectThat(titlesListedAs(listOf("FOSSILIZATION + PHOBOCOSM", "The Fire Doors + The InCureables")))
            .isEqualTo(listOf(GigTitle("FOSSILIZATION / PHOBOCOSM"), GigTitle("The Fire Doors / The InCureables")))
        // the city and the bill off one title
        expectThat(titlesListedAs(listOf("LOLA (AUS) + Lucky Hit | London")))
            .isEqualTo(listOf(GigTitle("LOLA (AUS) / Lucky Hit")))
    }

    @Test
    fun `leaves the plus in a title that lists its bands with commas`() {
        val meantAsWritten = listOf("HEAVY HALLOWEEN ft. INHUMAN NATURE, PUPPY, AGNOSY + MORE")
        expectThat(titlesListedAs(meantAsWritten)).isEqualTo(meantAsWritten.map(::GigTitle))
    }

    @Test
    fun `leaves a plus written against a word`() {
        val meantAsWritten = listOf("+/-", "Rock+Roll Karaoke")
        expectThat(titlesListedAs(meantAsWritten)).isEqualTo(meantAsWritten.map(::GigTitle))
    }

    @Test
    fun `writes a sold out marker one way`() {
        expectThat(titlesListedAs(listOf("ARCH ENEMY | SOLD OUT", "Madra Salach – SOLD OUT!", "CHELSEA WOLFE - SOLD OUT")))
            .isEqualTo(listOf(GigTitle("ARCH ENEMY - SOLD OUT"), GigTitle("Madra Salach - SOLD OUT"), GigTitle("CHELSEA WOLFE - SOLD OUT")))
    }

    @Test
    fun `drops a free entry note off either end of a title`() {
        expectThat(
            titlesListedAs(
                listOf(
                    "HELGI'S 8th ANNIVERSARY PARTY - FREE ENTRY",
                    "IAN / MATADOR / CABIRIA [FREE ENTRY]",
                    // the city it carries mid-title stays, the note tied on after it goes
                    "Korn | London | After Tour Party // Free Entry",
                    "FREE ENTRY: APØLLØ “Code Name” Release party + THE SERENITY CLUB + VENETOR",
                )
            )
        ).isEqualTo(
            listOf(
                GigTitle("HELGI'S 8th ANNIVERSARY PARTY"),
                GigTitle("IAN / MATADOR / CABIRIA"),
                GigTitle("Korn | London | After Tour Party"),
                GigTitle("APØLLØ “Code Name” Release party / THE SERENITY CLUB / VENETOR"),
            )
        )
    }

    @Test
    fun `writes a cancellation one way`() {
        expectThat(
            titlesListedAs(
                listOf(
                    "SHE MUST BURN - [cancelled]",
                    "THE HOPE CONSPIRACY | CANCELLED",
                    // what a Dice status already writes, left as it is
                    "BLONDIES 11TH BIRTHDAY PARTY - CANCELLED",
                    // the city a listing appends, found past the cancellation once it is written this way
                    "Tribute To Nothing | London | CANCELLED",
                )
            )
        ).isEqualTo(
            listOf(
                GigTitle("SHE MUST BURN - CANCELLED"),
                GigTitle("THE HOPE CONSPIRACY - CANCELLED"),
                GigTitle("BLONDIES 11TH BIRTHDAY PARTY - CANCELLED"),
                GigTitle("Tribute To Nothing - CANCELLED"),
            )
        )
    }

    // A gig put back may still happen, so the word a venue chose is the one that stands.
    @Test
    fun `leaves a postponement saying it was postponed`() {
        val meantAsWritten = listOf("COSMIC VOID FESTIVAL 2026 | POSTPONED", "ANY GIVEN DAY | POSTPONED")
        expectThat(titlesListedAs(meantAsWritten)).isEqualTo(meantAsWritten.map(::GigTitle))
    }

    @Test
    fun `drops the promoter a title is prefixed with`() {
        expectThat(
            titlesListedAs(
                listOf(
                    "Sherwood Magazine presents: Regal Cheer / Haemogoblin / Mulch",
                    "UK Death Dealers presents: Suffer / Gravery / The Slaughtering / Grave Torture",
                    // the promoter and the bill's separators off one title
                    "RETRIBUTION ALIVE presents: Technologist + Maxdmyz + Low Road",
                )
            )
        ).isEqualTo(
            listOf(
                GigTitle("Regal Cheer / Haemogoblin / Mulch"),
                GigTitle("Suffer / Gravery / The Slaughtering / Grave Torture"),
                GigTitle("Technologist / Maxdmyz / Low Road"),
            )
        )
    }

    // The colon is the whole of what marks a promoter off, so a title that only says the word keeps
    // it - there is nothing to say where a name ends and the bill begins.
    @Test
    fun `leaves a promoter the title doesn't punctuate`() {
        val meantAsWritten = listOf("Jbm presents SMELLS LIKE NIRVANA", "The Presents", "Bloodstock presents")
        expectThat(titlesListedAs(meantAsWritten)).isEqualTo(meantAsWritten.map(::GigTitle))
    }

    @Test
    fun `drops an on sale note off the end of a title`() {
        expectThat(
            titlesListedAs(
                listOf(
                    "BRITISH LION's 6 NIGHTS RESIDENCY at CART & HORSES E15 - ON SALE NOW‼️",
                    "ONSLAUGHT | On Sale Now!",
                )
            )
        ).isEqualTo(
            listOf(
                GigTitle("BRITISH LION's 6 NIGHTS RESIDENCY at CART & HORSES E15"),
                GigTitle("ONSLAUGHT"),
            )
        )
    }

    @Test
    fun `leaves an on sale note the title doesn't punctuate`() {
        val meantAsWritten = listOf("On Sale Now Records Launch Party")
        expectThat(titlesListedAs(meantAsWritten)).isEqualTo(meantAsWritten.map(::GigTitle))
    }

    @Test
    fun `leaves a free entry note the title carries in the middle`() {
        val meantAsWritten = listOf("Open Mic - Bubblebath - FREE ENTRY - ALL WELCOME")
        expectThat(titlesListedAs(meantAsWritten)).isEqualTo(meantAsWritten.map(::GigTitle))
    }

    @Test
    fun `drops the venue's own name a title ends on`() {
        val cartAndHorses = Venue(someVenue, "Cart & Horses")
        expectThat(
            titlesListedAs(
                listOf(
                    "ATOMIC ROOSTER at Cart & Horses",
                    "Wrong Jovi – Live at Cart & Horses, London",
                    "BRITISH LION's 6 NIGHTS RESIDENCY at CART & HORSES E15 - ON SALE NOW‼️",
                    "UP THE IRONS: London's Debut At Cart & Horses",
                    // the comma it ended on was all that kept the bill from being separated
                    "WE THREE KINGS + THE HEAT INC @ The Cart & Horses, London",
                    "WHITESNAKES UK – Halloween Special at Cart & Horses - SOLD OUT",
                ),
                cartAndHorses,
            )
        ).isEqualTo(
            listOf(
                GigTitle("ATOMIC ROOSTER"),
                GigTitle("Wrong Jovi"),
                GigTitle("BRITISH LION's 6 NIGHTS RESIDENCY"),
                GigTitle("UP THE IRONS: London's Debut"),
                GigTitle("WE THREE KINGS / THE HEAT INC"),
                GigTitle("WHITESNAKES UK – Halloween Special - SOLD OUT"),
            )
        )
        expectThat(titlesListedAs(listOf("Propaganda - Indie Club Night at Barfly!"), Venue(someVenue, "Barfly")))
            .isEqualTo(listOf(GigTitle("Propaganda - Indie Club Night")))
        expectThat(titlesListedAs(listOf("Maze live at the 229"), Venue(someVenue, "229")))
            .isEqualTo(listOf(GigTitle("Maze")))
    }

    @Test
    fun `drops the venue under the name its own listing writes it`() {
        val taproom = Venue(someVenue, "Blondies Brewery Taproom", listOf("Blondies Taproom"))
        expectThat(titlesListedAs(listOf("Savanah | Sleeping Mountain at Blondies Taproom"), taproom))
            .isEqualTo(listOf(GigTitle("Savanah | Sleeping Mountain")))
    }

    @Test
    fun `leaves a venue that isn't the gig's own`() {
        val meantAsWritten = listOf("COFFINS @ DOWNSTAIRS AT THE DOME", "SABBAT @ HELGIS / VENOMWOLF")
        expectThat(titlesListedAs(meantAsWritten, Venue(someVenue, "The Black Heart")))
            .isEqualTo(meantAsWritten.map(::GigTitle))
    }

    @Test
    fun `leaves a venue the title says something with`() {
        val meantAsWritten = listOf("ION MAIDEN Live at Cart & Horses - 1st Night!!!", "Live at Cart & Horses with Ed Gamble")
        expectThat(titlesListedAs(meantAsWritten, Venue(someVenue, "Cart & Horses")))
            .isEqualTo(meantAsWritten.map(::GigTitle))
    }

    @Test
    fun `drops a comma a title ends on`() {
        expectThat(titlesListedAs(listOf("Within Temptation,", "FOSSILIZATION + PHOBOCOSM ,")))
            .isEqualTo(listOf(GigTitle("Within Temptation"), GigTitle("FOSSILIZATION / PHOBOCOSM")))
    }

    @Test
    fun `leaves a title that is nothing but the note`() {
        val meantAsWritten = listOf("[FREE ENTRY]", "FREE ENTRY:", "UK Death Dealers presents:")
        expectThat(titlesListedAs(meantAsWritten)).isEqualTo(meantAsWritten.map(::GigTitle))
    }

    private fun titlesListedAs(titles: List<String>, at: Venue = Venue(someVenue, "Some Venue")): List<GigTitle> {
        val listing = object : GigsSource {
            override val venue = at
            override fun latestGigs() =
                titles.mapIndexed { i, title -> someGig(GigTitle(title), "https://example.com/$i", realText) }
        }
        return WithTidiedTitles(listing).latestGigs().map { it.title }
    }
}
