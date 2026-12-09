package metalgigs

import strikt.api.expectThat
import strikt.assertions.isEqualTo
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset.UTC
import kotlin.test.Test

class LogStatsTest {

    @Test
    fun `counts the page by the last render of each logical date, a backdated one under its own date`() {
        val log = gigsLog(
            GigsRendered("a.html", 10, LocalDate.of(2026, 8, 12), Instant.parse("2026-08-12T08:00:00Z")),
            GigsRendered("b.html", 12, LocalDate.of(2026, 8, 12), Instant.parse("2026-08-12T13:00:00Z")),
            GigsRendered("c.html", 30, LocalDate.of(2026, 8, 1), Instant.parse("2026-08-13T01:00:00Z")),
        )

        expectThat(logStats(log, UTC, onOrAfterTheDay).onThePage).isEqualTo(mapOf(
            LocalDate.of(2026, 8, 1) to 30,
            LocalDate.of(2026, 8, 12) to 12,
        ))
    }

    @Test
    fun `counts each day's upcoming gigs from what the log held by its end`() {
        val early = gigOn("https://example.com/early", GigDate(2026, 8, 11))
        val late = gigOn("https://example.com/late", GigDate(2026, 9, 1))
        val log = gigsLog(
            GigObserved(early, Instant.parse("2026-08-10T09:00:00Z")),
            GigObserved(late, Instant.parse("2026-08-11T23:59:00Z")),
            GigWithdrawn(late.id, Instant.parse("2026-08-13T09:00:00Z")),
        )

        expectThat(logStats(log, UTC, onOrAfterTheDay).upcomingScraped).isEqualTo(mapOf(
            LocalDate.of(2026, 8, 10) to 1,
            LocalDate.of(2026, 8, 11) to 2,
            LocalDate.of(2026, 8, 12) to 1,
            LocalDate.of(2026, 8, 13) to 0,
        ))
    }

    @Test
    fun `counts a gig relisted at a new url once`() {
        val moved = gigOn("https://example.com/lola-aus", GigDate(2026, 9, 1))
        val listed = gigOn("https://example.com/lola-aus-lucky-hit", GigDate(2026, 9, 1))
        val log = gigsLog(
            GigObserved(moved, Instant.parse("2026-08-10T09:00:00Z")),
            GigObserved(listed, Instant.parse("2026-08-11T09:00:00Z")),
            GigReplaced(replaced = moved.id, by = listed.id, recordedAt = Instant.parse("2026-08-11T09:00:00Z")),
        )

        expectThat(logStats(log, UTC, onOrAfterTheDay).upcomingScraped).isEqualTo(mapOf(
            LocalDate.of(2026, 8, 10) to 1,
            LocalDate.of(2026, 8, 11) to 1,
        ))
    }

    @Test
    fun `counts every gig the page has shown up to each logical date, replaying the log as it stood at each render`() {
        val moved = gigOn("https://example.com/lola-aus", GigDate(2026, 9, 1))
        val listed = gigOn("https://example.com/lola-aus-lucky-hit", GigDate(2026, 9, 1))
        val gone = gigOn("https://example.com/gone", GigDate(2026, 8, 10))
        val notMetal = gigOn("https://example.com/not-metal", GigDate(2026, 9, 1))
        val judgedLate = gigOn("https://example.com/judged-late", GigDate(2026, 9, 1))
        val log = gigsLog(
            GigObserved(moved, Instant.parse("2026-08-09T09:00:00Z")),
            GigObserved(gone, Instant.parse("2026-08-09T09:00:00Z")),
            GigObserved(notMetal, Instant.parse("2026-08-09T09:00:00Z")),
            GigObserved(judgedLate, Instant.parse("2026-08-09T09:00:00Z")),
            GigClassified(moved.id, Instant.parse("2026-08-09T09:00:00Z"), Genre.Metal, ClassificationSource.LLM),
            GigClassified(gone.id, Instant.parse("2026-08-09T09:00:00Z"), Genre.Metal, ClassificationSource.LLM),
            GigClassified(notMetal.id, Instant.parse("2026-08-09T09:00:00Z"), Genre.Other, ClassificationSource.LLM),
            GigsRendered("10th.html", 2, LocalDate.of(2026, 8, 10), Instant.parse("2026-08-10T09:00:00Z")),
            GigObserved(listed, Instant.parse("2026-08-11T08:00:00Z")),
            GigReplaced(replaced = moved.id, by = listed.id, recordedAt = Instant.parse("2026-08-11T08:00:00Z")),
            GigsRendered("11th.html", 1, LocalDate.of(2026, 8, 11), Instant.parse("2026-08-11T09:00:00Z")),
            GigClassified(judgedLate.id, Instant.parse("2026-08-11T10:00:00Z"), Genre.Metal, ClassificationSource.LLM),
            GigsRendered("12th.html", 2, LocalDate.of(2026, 8, 12), Instant.parse("2026-08-12T09:00:00Z")),
        )

        expectThat(logStats(log, UTC, onOrAfterTheDay).shownSoFar).isEqualTo(mapOf(
            LocalDate.of(2026, 8, 10) to 2,
            LocalDate.of(2026, 8, 11) to 2,
            LocalDate.of(2026, 8, 12) to 3,
        ))
    }


    @Test
    fun `counts the log's entries by the end of each day, carrying the size over a day nothing was recorded`() {
        val gig = gigOn("https://example.com/gig", GigDate(2026, 9, 1))
        val log = gigsLog(
            GigObserved(gig, Instant.parse("2026-08-10T09:00:00Z")),
            GigClassified(gig.id, Instant.parse("2026-08-10T09:01:00Z"), Genre.Metal, ClassificationSource.LLM),
            GigsRendered("12th.html", 1, LocalDate.of(2026, 8, 12), Instant.parse("2026-08-12T09:00:00Z")),
        )

        expectThat(logStats(log, UTC, onOrAfterTheDay).logSize).isEqualTo(mapOf(
            LocalDate.of(2026, 8, 10) to 2,
            LocalDate.of(2026, 8, 11) to 2,
            LocalDate.of(2026, 8, 12) to 3,
        ))
    }

    @Test
    fun `counts the entries recorded each day by type, naming every type the log can hold even one it holds none of`() {
        val gig = gigOn("https://example.com/gig", GigDate(2026, 9, 1))
        val log = gigsLog(
            GigObserved(gig, Instant.parse("2026-08-10T09:00:00Z")),
            GigClassified(gig.id, Instant.parse("2026-08-11T09:00:00Z"), Genre.Metal, ClassificationSource.LLM),
            GigsRendered("11th.html", 1, LocalDate.of(2026, 8, 11), Instant.parse("2026-08-11T10:00:00Z")),
        )

        expectThat(logStats(log, UTC, onOrAfterTheDay).recordedByType).isEqualTo(mapOf(
            "observed" to mapOf(LocalDate.of(2026, 8, 10) to 1, LocalDate.of(2026, 8, 11) to 0),
            "classified" to mapOf(LocalDate.of(2026, 8, 10) to 0, LocalDate.of(2026, 8, 11) to 1),
            "rendered" to mapOf(LocalDate.of(2026, 8, 10) to 0, LocalDate.of(2026, 8, 11) to 1),
            "replaced" to mapOf(LocalDate.of(2026, 8, 10) to 0, LocalDate.of(2026, 8, 11) to 0),
            "withdrawn" to mapOf(LocalDate.of(2026, 8, 10) to 0, LocalDate.of(2026, 8, 11) to 0),
        ))
    }

    @Test
    fun `counts the gigs the log holds on the date each takes place, by how it was judged`() {
        val metal = gigOn("https://example.com/metal", GigDate(2026, 9, 1))
        val alsoMetal = gigOn("https://example.com/also-metal", GigDate(2026, 9, 1))
        val other = gigOn("https://example.com/other", GigDate(2026, 9, 1))
        val unjudged = gigOn("https://example.com/unjudged", GigDate(2026, 9, 2))
        val withdrawn = gigOn("https://example.com/withdrawn", GigDate(2026, 9, 2))
        val at = Instant.parse("2026-08-10T09:00:00Z")
        val log = gigsLog(
            GigObserved(metal, at), GigObserved(alsoMetal, at), GigObserved(other, at), GigObserved(unjudged, at), GigObserved(withdrawn, at),
            GigClassified(metal.id, at, Genre.Metal, ClassificationSource.LLM),
            GigClassified(alsoMetal.id, at, Genre.Metal, ClassificationSource.User),
            GigClassified(other.id, at, Genre.Other, ClassificationSource.LLM),
            GigClassified(withdrawn.id, at, Genre.Metal, ClassificationSource.LLM),
            GigWithdrawn(withdrawn.id, at.plusSeconds(60)),
        )

        expectThat(logStats(log, UTC, onOrAfterTheDay).gigsByDate).isEqualTo(mapOf(
            "Metal" to mapOf(LocalDate.of(2026, 9, 1) to 2),
            "Other" to mapOf(LocalDate.of(2026, 9, 1) to 1),
            "Pending" to mapOf(LocalDate.of(2026, 9, 2) to 1),
        ))
    }

    private val onOrAfterTheDay: (List<Gig>, LocalDate) -> List<Gig> = { gigs, day -> gigs.filter { it.date >= GigDate(day) } }

    private fun gigsLog(vararg entries: LogEntry): GigsLog {
        val file = File.createTempFile("events", ".ndjson").apply { deleteOnExit() }
        return GigsLog(file).apply { append(entries.toList()) }
    }

    private fun gigOn(url: String, date: GigDate) =
        Gig(GigId(VenueId("Test Venue"), GigUrl(url)), GigTitle("Gig"), date, PosterUrl("https://example.com/poster.jpg"), GigDescription(""), Lineup.none, status = null)
}
