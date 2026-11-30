package metalgigs

import strikt.api.expectThat
import strikt.assertions.isEqualTo
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset.UTC
import kotlin.test.Test

class GigHistoryTest {

    @Test
    fun `counts the page by the last render of each logical date, a backdated one under its own date`() {
        val log = gigsLog(
            GigsRendered("a.html", 10, LocalDate.of(2026, 8, 12), Instant.parse("2026-08-12T08:00:00Z")),
            GigsRendered("b.html", 12, LocalDate.of(2026, 8, 12), Instant.parse("2026-08-12T13:00:00Z")),
            GigsRendered("c.html", 30, LocalDate.of(2026, 8, 1), Instant.parse("2026-08-13T01:00:00Z")),
        )

        expectThat(gigHistory(log, UTC).onThePage).isEqualTo(mapOf(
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

        expectThat(gigHistory(log, UTC).upcomingScraped).isEqualTo(mapOf(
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
            GigReplaced(moved.id, listed.id, Instant.parse("2026-08-11T09:00:00Z")),
        )

        expectThat(gigHistory(log, UTC).upcomingScraped).isEqualTo(mapOf(
            LocalDate.of(2026, 8, 10) to 1,
            LocalDate.of(2026, 8, 11) to 1,
        ))
    }

    private fun gigsLog(vararg entries: LogEntry): GigsLog {
        val file = File.createTempFile("events", ".ndjson").apply { deleteOnExit() }
        return GigsLog(file).apply { append(entries.toList()) }
    }

    private fun gigOn(url: String, date: GigDate) =
        Gig(GigId(VenueId("Test Venue"), GigUrl(url)), GigTitle("Gig"), date, PosterUrl("https://example.com/poster.jpg"), GigDescription(""), Lineup.none, status = null)
}
