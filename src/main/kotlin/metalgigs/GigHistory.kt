package metalgigs

import java.time.LocalDate
import java.time.ZoneId

data class GigHistory(
    val onThePage: Map<LocalDate, Int>,
    val shownSoFar: Map<LocalDate, Int>,
    val upcomingScraped: Map<LocalDate, Int>,
    val logSize: Map<LocalDate, Int>,
)

// pageOf picks the gigs a page rendered as of a date shows, out of the Metal gigs the log held then.
fun gigHistory(log: GigsLog, zone: ZoneId, pageOf: (List<Gig>, LocalDate) -> List<Gig>): GigHistory {
    val lastRenders = lastRenderOfEachDay(log)
    return GigHistory(
        onThePage = lastRenders.mapValues { (_, render) -> render.gigCount },
        shownSoFar = shownSoFarPerDay(log, lastRenders, pageOf),
        upcomingScraped = upcomingScrapedPerDay(log, zone),
        logSize = logSizePerDay(log, zone),
    )
}

// Counts only the entries compaction kept, so a day before a compaction reads smaller than the log was then.
private fun logSizePerDay(log: GigsLog, zone: ZoneId): Map<LocalDate, Int> {
    val recordedPerDay = log.entries.groupingBy { it.recordedAt.atZone(zone).toLocalDate() }.eachCount()
    if (recordedPerDay.isEmpty()) return emptyMap()

    var size = 0
    return generateSequence(recordedPerDay.keys.min()) { it.plusDays(1) }
        .takeWhile { it <= recordedPerDay.keys.max() }
        .associateWith { day -> size += recordedPerDay[day] ?: 0; size }
}

// The last render of a logical date is what the page was left showing; the others were replaced by it.
private fun lastRenderOfEachDay(log: GigsLog): Map<LocalDate, GigsRendered> =
    log.entries.filterIsInstance<GigsRendered>()
        .sortedBy { it.seq }
        .groupBy { it.logicalDate }
        .mapValues { (_, renders) -> renders.last() }
        .toSortedMap()

// The page each render showed, replayed from the log as it stood just before the render was recorded.
// A gig relisted at a new url is counted under the id it was first listed at, so it is counted once.
private fun shownSoFarPerDay(
    log: GigsLog,
    lastRenders: Map<LocalDate, GigsRendered>,
    pageOf: (List<Gig>, LocalDate) -> List<Gig>,
): Map<LocalDate, Int> {
    val replacedBy = log.replacements().entries.associate { (replaced, by) -> by to replaced }
    val shown = mutableSetOf<GigId>()
    return lastRenders.mapValues { (_, render) ->
        val page = pageOf(log.metalGigs(recordedBefore = render.recordedAt), render.logicalDate)
        shown += page.map { gig -> generateSequence(gig.id) { replacedBy[it] }.last() }
        shown.size
    }
}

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
