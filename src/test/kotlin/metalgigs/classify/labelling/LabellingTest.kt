package metalgigs.classify.labelling

import metalgigs.ClassificationSource
import metalgigs.Genre
import metalgigs.Gig
import metalgigs.Lineup
import metalgigs.GigClassified
import metalgigs.GigDate
import metalgigs.GigDescription
import metalgigs.GigId
import metalgigs.GigObserved
import metalgigs.GigTitle
import metalgigs.GigUrl
import metalgigs.GigsLog
import metalgigs.PosterUrl
import metalgigs.Venue
import metalgigs.classify.Classification
import metalgigs.classify.GigClassifier
import metalgigs.classify.THIN_TEXT_THRESHOLD
import metalgigs.scrape.venues.cartAndHorses
import metalgigs.scrape.venues.newCrossInn
import metalgigs.scrape.venues.scala
import metalgigs.scrape.venues.theBlackHeart
import metalgigs.scrape.venues.theDev
import metalgigs.scrape.venues.theUnderworld
import metalgigs.scrape.venues.unionChapel
import org.http4k.ai.model.ModelName
import org.junit.jupiter.api.io.TempDir
import strikt.api.expectThat
import strikt.assertions.containsExactly
import strikt.assertions.containsExactlyInAnyOrder
import strikt.assertions.hasSize
import strikt.assertions.isEmpty
import strikt.assertions.isEqualTo
import java.io.File
import java.time.Instant
import kotlin.test.Test

class LabellingTest {

    private val recordedAt = Instant.parse("2026-08-01T00:00:00Z")

    private fun gig(name: String, venue: Venue = theUnderworld, description: String = "A gig called $name, described at enough length to be judged on its own page text rather than its poster") =
        Gig(
            GigId(venue.id, GigUrl("https://example.com/$name")),
            GigTitle(name),
            GigDate(2026, 8, 8),
            PosterUrl("https://example.com/$name.jpg"),
            GigDescription(description),
            Lineup.none,
            status = null,
        )

    private val doom = gig("doom")
    private val folk = gig("folk")
    private val sludge = gig("sludge")

    // four venues booking half metal and two booking none, so a batch leans towards the first four
    private val metalVenues = listOf(theUnderworld, theBlackHeart, cartAndHorses, newCrossInn)
    private val otherVenues = listOf(unionChapel, scala)

    // a log holding each gig once, and one classification of its own for each named as judged
    private fun logOf(dir: File, gigs: List<Gig>, judged: List<Gig> = gigs) =
        GigsLog(File(dir, "events.ndjson")).apply {
            append(gigs.map { GigObserved(it, recordedAt) })
            append(judged.map { GigClassified(it.id, recordedAt, Genre.Other, ClassificationSource.LLM, llmModel = "stub") })
        }

    // a log holding each gig once, judged as the pair says, so a batch has verdicts to be drawn by
    private fun logJudging(dir: File, verdicts: List<Pair<Gig, Genre>>) =
        GigsLog(File(dir, "events.ndjson")).apply {
            append(verdicts.map { (gig, _) -> GigObserved(gig, recordedAt) })
            append(verdicts.map { (gig, genre) -> GigClassified(gig.id, recordedAt, genre, ClassificationSource.LLM, llmModel = "stub") })
        }

    // each stub answers from a table, which is all the selection asks of a classifier
    private fun saying(vararg genres: Pair<Gig, Genre>): GigClassifier {
        val byId = genres.associate { (gig, genre) -> gig.id to genre }
        return GigClassifier { gig ->
            val genre = byId[gig.id] ?: error("nothing to say about ${gig.title}")
            Classification(genre, ClassificationSource.LLM, model = ModelName.of("stub"))
        }
    }

    @Test
    fun `offers the gigs the log has judged and the set has not settled`(@TempDir dir: File) {
        val log = logOf(dir, listOf(doom, folk, sludge))

        expectThat(gigsAwaitingLabels(log, emptySet()).map { it.title })
            .containsExactlyInAnyOrder(doom.title, folk.title, sludge.title)
        expectThat(gigsAwaitingLabels(log, setOf(doom.id, sludge.id)).map { it.title })
            .containsExactly(folk.title)
    }

    @Test
    fun `leaves out a gig the log has no verdict of its own for`(@TempDir dir: File) {
        // there is nothing to compare a classifier against on a gig the log has not judged, and it is
        // one the daily run has yet to reach rather than one anybody has an opinion about
        val log = logOf(dir, listOf(doom, folk), judged = listOf(doom))

        expectThat(gigsAwaitingLabels(log, emptySet()).map { it.title }).containsExactly(doom.title)
    }

    @Test
    fun `leaves out a gig whose page said too little to be judged on`(@TempDir dir: File) {
        // that gig went to its poster instead, so asking a text classifier about its description is
        // asking a different question from the one the recorded verdict answers
        val thin = gig("thin", description = "Doors 7pm")
        expectThat(thin.description.value.length < THIN_TEXT_THRESHOLD).isEqualTo(true)
        val log = logOf(dir, listOf(doom, thin))

        expectThat(gigsAwaitingLabels(log, emptySet()).map { it.title }).containsExactly(doom.title)
    }

    @Test
    fun `leaves out a gig at a venue whose gigs are metal by rule`(@TempDir dir: File) {
        // WithAlwaysMetalVenues answers for The Dev before any classifier is asked, so a label on one
        // of its gigs scores nothing - and one had already been excluded by hand for that reason
        val atTheDev = gig("dev-gig", theDev)
        val log = logOf(dir, listOf(doom, atTheDev))

        expectThat(gigsAwaitingLabels(log, emptySet()).map { it.title }).containsExactly(doom.title)
    }

    @Test
    fun `orders by the gig's own url, so stopping and starting picks up where it left off`(@TempDir dir: File) {
        val log = logOf(dir, listOf(doom, folk, sludge))

        val first = gigsAwaitingLabels(log, emptySet())
        val afterOneIsLabelled = gigsAwaitingLabels(log, setOf(first.first().id))

        expectThat(afterOneIsLabelled).isEqualTo(first.drop(1))
    }

    @Test
    fun `a batch leans on the venue, whatever the log said about the gig itself`(@TempDir dir: File) {
        // every gig still waiting at a metal venue is one the log dismissed, so a draw keyed on the
        // gig's own verdict would pass all four over. A set that scores the log cannot be chosen by
        // the log's answers (ADR 13), so what the batch reads is the venue.
        val alreadyLabelled = metalVenues.map { venue -> gig("settled-$venue", venue) }
        val waitingWhereMetalPlays = metalVenues.map { venue -> gig("waiting-$venue", venue) }
        val elsewhere = otherVenues.flatMap { venue -> (1..3).map { gig("elsewhere-$venue-$it", venue) } }
        val log = logJudging(
            dir,
            alreadyLabelled.map { it to Genre.Metal } +
                (waitingWhereMetalPlays + elsewhere).map { it to Genre.Other },
        )

        val batch = batchOf(gigsAwaitingLabels(log, alreadyLabelled.map { it.id }.toSet()), log, wanted = 5)

        expectThat(batch).hasSize(5)
        expectThat(batch.count { it in waitingWhereMetalPlays }).isEqualTo(4)
        // the fifth comes from everything waiting in url order, and the metal venues are spent
        expectThat(batch.count { it in elsewhere }).isEqualTo(1)
    }

    @Test
    fun `a batch is one gig a venue, so it is five listings rather than one venue's month`(@TempDir dir: File) {
        val log = logJudging(
            dir,
            (metalVenues + otherVenues).flatMap { venue ->
                (1..4).map { gig("gig-$venue-$it", venue) to if (it == 1) Genre.Metal else Genre.Other }
            },
        )

        val batch = batchOf(gigsAwaitingLabels(log, emptySet()), log, wanted = 5)

        expectThat(batch.map { it.id.venueId }.toSet()).hasSize(5)
    }

    @Test
    fun `a second gig from a venue already in the batch beats coming back short`(@TempDir dir: File) {
        // fewer venues waiting than the batch wants, so one gig a venue cannot fill it on its own
        val log = logJudging(dir, (1..6).map { gig("underworld-$it") to Genre.Other })

        expectThat(batchOf(gigsAwaitingLabels(log, emptySet()), log, wanted = 5)).hasSize(5)
    }

    @Test
    fun `finds only the gigs the classifiers answer differently, and says what each said`() {
        val gigs = listOf(doom, folk, sludge)

        val disagreements = disagreementsAmong(
            gigs,
            listOf(
                "a" to saying(doom to Genre.Metal, folk to Genre.Other, sludge to Genre.Metal),
                "b" to saying(doom to Genre.Metal, folk to Genre.Other, sludge to Genre.Other),
            ),
            wanted = 5,
        )

        expectThat(disagreements.map { it.first }).containsExactly(sludge)
        expectThat(disagreements.single().second).isEqualTo("disagreed - a: Metal, b: Other")
    }

    @Test
    fun `a gig some classifier had no answer for is no disagreement - there is nothing to disagree about`() {
        val disagreements = disagreementsAmong(
            listOf(doom, folk),
            listOf(
                "a" to saying(doom to Genre.Metal, folk to Genre.Other),
                "b" to saying(doom to Genre.Other),
            ),
            wanted = 5,
        )

        expectThat(disagreements.map { it.first }).containsExactly(doom)
    }

    @Test
    fun `stops looking once the batch is full, rather than asking about every gig left`() {
        val asked = mutableListOf<GigTitle>()
        fun counting(classifier: GigClassifier) = GigClassifier { gig ->
            asked += gig.title
            classifier.classify(gig)
        }
        // every gig here is one they answer differently, so a batch of one is filled by the first
        val metal = counting(saying(doom to Genre.Metal, folk to Genre.Metal, sludge to Genre.Metal))
        val other = counting(saying(doom to Genre.Other, folk to Genre.Other, sludge to Genre.Other))

        val disagreements = disagreementsAmong(listOf(doom, folk, sludge), listOf("a" to metal, "b" to other), wanted = 1)

        expectThat(disagreements.map { it.first }).containsExactly(doom)
        // asking is a model call a person is waiting on, so the two the batch didn't need are two
        // that were never made
        expectThat(asked.toSet()).containsExactly(doom.title)
    }

    @Test
    fun `the set keeps what was judged, not a pointer to it`(@TempDir dir: File) {
        val set = LabelledGigs(dir)
        val rows = listOf(
            LabelledGig(doom, Genre.Metal, "doom is metal"),
            LabelledGig(folk, Genre.Other, "a folk night"),
        )

        set.add(rows)

        expectThat(set.allLabelled()).containsExactlyInAnyOrder(*rows.toTypedArray())
        expectThat(set.allLabelled().map { it.gig.description }).containsExactlyInAnyOrder(doom.description, folk.description)
    }

    @Test
    fun `a row the page cannot answer is kept apart from the rest`(@TempDir dir: File) {
        val set = LabelledGigs(dir)
        val offPage = LabelledGig(doom, Genre.Metal, "known band, the page only says rockers", canBeDerivedPurelyFromText = false)

        set.add(listOf(LabelledGig(folk, Genre.Other, "a folk night"), offPage))

        // it is a row like any other - it is still ground truth - and it survives being written and
        // read back, because what it is for is telling a classifier's failure from the page's silence
        expectThat(set.allLabelled().filterNot { it.canBeDerivedPurelyFromText }).containsExactlyInAnyOrder(offPage)
        expectThat(set.allLabelled().count { it.canBeDerivedPurelyFromText }).isEqualTo(1)
    }

    @Test
    fun `a gig left out of the set is not one of its rows, and is not offered again`(@TempDir dir: File) {
        val set = LabelledGigs(File(dir, "set"))

        set.add(listOf(LabelledGig(doom, Genre.Metal, "doom is metal")))
        set.exclude(listOf(ExcludedGig(folk, "page names no genre at all")))

        // an exclusion is a gig the set has settled without holding an opinion on, so it counts
        // against being asked again but not towards anything a classifier is scored on
        expectThat(set.allLabelled().map { it.gig }).containsExactly(doom)
        expectThat(set.excluded().map { it.gig }).containsExactly(folk)
        expectThat(set.settled()).isEqualTo(setOf(doom.id, folk.id))

        val log = logOf(dir, listOf(doom, folk, sludge))
        expectThat(gigsAwaitingLabels(log, set.settled()).map { it.title }).containsExactly(sludge.title)
    }

    @Test
    fun `a gig lands in the same half however often the set is rebuilt, and both halves get used`() {
        val gigs = (1..200).map { gig("gig-$it") }
        val split = gigs.associateWith(::splitOf)

        expectThat(gigs.map(::splitOf)).isEqualTo(gigs.map { split.getValue(it) })
        expectThat(gigs.count { splitOf(it) == Split.Test } in 1 until gigs.size).isEqualTo(true)
    }

    @Test
    fun `an empty set reads as empty rather than failing`(@TempDir dir: File) {
        expectThat(LabelledGigs(dir).allLabelled()).isEmpty()
        expectThat(LabelledGigs(dir).excluded()).isEmpty()
    }
}
