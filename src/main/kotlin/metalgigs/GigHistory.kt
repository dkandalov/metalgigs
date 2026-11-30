package metalgigs

import java.time.LocalDate
import java.time.ZoneId

data class GigHistory(
    val onThePage: Map<LocalDate, Int>,
    val upcomingScraped: Map<LocalDate, Int>,
)

fun gigHistory(log: GigsLog, zone: ZoneId): GigHistory =
    GigHistory(onThePagePerDay(log), upcomingScrapedPerDay(log, zone))

// The last render of a logical date is what the page was left showing; the others were replaced by it.
private fun onThePagePerDay(log: GigsLog): Map<LocalDate, Int> =
    log.entries.filterIsInstance<GigsRendered>()
        .sortedBy { it.seq }
        .groupBy { it.logicalDate }
        .mapValues { (_, renders) -> renders.last().gigCount }
        .toSortedMap()

// Gigs of any genre the log held at the end of each day, dated that day or later.
private fun upcomingScrapedPerDay(log: GigsLog, zone: ZoneId): Map<LocalDate, Int> {
    val observedOn = log.entries.filterIsInstance<GigObserved>().map { it.recordedAt.atZone(zone).toLocalDate() }
    if (observedOn.isEmpty()) return emptyMap()
    val lastDay = log.entries.maxOf { it.recordedAt }.atZone(zone).toLocalDate()

    return generateSequence(observedOn.min()) { it.plusDays(1) }
        .takeWhile { it <= lastDay }
        .associateWith { day ->
            val endOfDay = day.plusDays(1).atStartOfDay(zone).toInstant()
            log.currentGigs(recordedBefore = endOfDay).count { it.date >= GigDate(day) }
        }
}
