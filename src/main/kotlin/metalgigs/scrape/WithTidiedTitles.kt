package metalgigs.scrape

import metalgigs.Gig
import metalgigs.GigTitle
import metalgigs.scrape.venues.cancelledSuffix
import metalgigs.scrape.venues.soldOutSuffix
import java.text.Normalizer
import java.text.Normalizer.Form.NFKC
import kotlin.text.RegexOption.COMMENTS
import kotlin.text.RegexOption.IGNORE_CASE

// Why titles are tidied as read: docs/adr/0006-a-title-is-tidied-as-the-listing-is-read.md
internal class WithTidiedTitles(private val source: GigsSource) : GigsSource by source {
    override fun latestGigs(): List<Gig> = source.latestGigs().map { gig ->
        gig.copy(title = GigTitle(tidied(gig.title.value)))
    }
}

// The title a gig is published under, which a lineup read off a heading is cut from too.
internal fun tidied(title: String): String {
    // first, so the rules below read "𝐋𝐨𝐧𝐝𝐨𝐧" - Mathematical Bold, the social-media way of
    // typing bold - as the London it is
    val tidied = Normalizer.normalize(title, NFKC)
        .replace(leadingPromoter, "")
        .replace(leadingFreeEntry, "")
        .replace(trailingFreeEntry, "")
        .replace(trailingOnSale, "")
        // before the city, whose lookahead finds it past a cancellation written this one way
        .replace(trailingCancelled, cancelledSuffix)
        .replace(trailingCity, "")
        .replace(trailingSoldOut, soldOutSuffix)
        // before the bill, whose separators are left alone in a title with a comma in it
        .replace(trailingComma, "")
        .let(::bandsSeparated)
        .trim()
    return tidied.ifBlank { title }
}

// A title listing its bands with commas joins the last of them with the "+" rather than
// separating two acts - "INHUMAN NATURE, PUPPY, AGNOSY + MORE".
private fun bandsSeparated(title: String) =
    if (title.contains(',')) title else title.replace(billSeparator, " / ")

// Signature Brew ends its titles with where the gig is, and every venue here is in London.
private val trailingCity = Regex("""\s*\|\s*London(?=(${Regex.escape(cancelledSuffix)})?\s*$)""", IGNORE_CASE)

// OVO Arena titled Within Temptation's night "Within Temptation," - the heading leading into a tagline
// ("Through Fire & Ashes Tour 2027") the page sets apart from it, which leaves the comma joining nothing.
private val trailingComma = Regex("""\s*,+\s*$""")

// Spaced, so a "+" written against a word - part of a name rather than a bill - is left alone.
private val billSeparator = Regex("""\s+\+\s+""")

// Three venues write it three ways - The Black Heart's "- [cancelled]", The Underworld's
// "| CANCELLED", and the " - CANCELLED" a Dice status already writes, which this leaves as it is.
// Postponed is a different word and stays one: a gig put back may still happen.
private val trailingCancelled = Regex(
    """
    \s* [-–—:|/]+ \s*
    [(\[]? \s* cancelled \s* [!.]* \s* [)\]]?
    \s* $
    """,
    setOf(IGNORE_CASE, COMMENTS),
)

// Three venues write it three ways - "- SOLD OUT", "| SOLD OUT", "– SOLD OUT!".
private val trailingSoldOut = Regex(
    """
    \s* [-–—:|/]+ \s*
    [(\[]? \s* sold \s* out \s* [!.]* \s* [)\]]?
    \s* $
    """,
    setOf(IGNORE_CASE, COMMENTS),
)

// Who put a gig on is not what it is, and is noise to both readers of a title - the classifier's
// prompt and the word overlap that pairs a moved gig. The colon is what identifies it: "Jbm
// presents SMELLS LIKE NIRVANA" has nothing saying where the promoter stops and the bill starts.
private val leadingPromoter = Regex(
    """
    ^ \s*
    [^:]{1,60}? \s+ presents
    \s* : \s*
    """,
    setOf(IGNORE_CASE, COMMENTS),
)

// The punctuation is what identifies it: "Free Entry Fridays" is a gig's name.
private val leadingFreeEntry = Regex(
    """
    ^ \s*
    (?:
        free \s* entry \s* [-–—:|/]+       # FREE ENTRY: the gig
      | [(\[] \s* free \s* entry [)\]]     # [FREE ENTRY] the gig
    )
    \s*
    """,
    setOf(IGNORE_CASE, COMMENTS),
)

private val trailingFreeEntry = Regex(
    """
    \s*
    (?:
        [-–—:|/]+ \s* free \s* entry       # the gig - FREE ENTRY, the gig // Free Entry
      | [(\[] \s* free \s* entry [)\]]     # the gig [FREE ENTRY]
    )
    \s* $
    """,
    setOf(IGNORE_CASE, COMMENTS),
)

// Cart & Horses ends a title "- ON SALE NOW‼️", whose "‼" NFKC has already written as "!!",
// leaving the emoji variation selector that followed it with nothing to vary. The punctuation is
// what identifies it, as with free entry.
private val trailingOnSale = Regex(
    """
    \s* [-–—:|/]+ \s*
    [(\[]? \s* on \s* sale \s* now \s* [!.\x{FE0F}]* \s* [)\]]?
    \s* $
    """,
    setOf(IGNORE_CASE, COMMENTS),
)
