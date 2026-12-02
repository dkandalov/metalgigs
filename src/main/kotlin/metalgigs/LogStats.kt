package metalgigs

import java.time.LocalDate
import java.time.ZoneId

data class LogStats(
    val onThePage: Map<LocalDate, Int>,
    val shownSoFar: Map<LocalDate, Int>,
    val upcomingScraped: Map<LocalDate, Int>,
    val logSize: Map<LocalDate, Int>,
    val recordedByType: Map<String, Map<LocalDate, Int>>,
    val gigsByDate: Map<String, Map<LocalDate, Int>>,
)

// pageOf picks the gigs a page rendered as of a date shows, out of the Metal gigs the log held then.
fun logStats(log: GigsLog, zone: ZoneId, pageOf: (List<Gig>, LocalDate) -> List<Gig>): LogStats {
    val lastRenders = lastRenderOfEachDay(log)
    return LogStats(
        onThePage = lastRenders.mapValues { (_, render) -> render.gigCount },
        shownSoFar = shownSoFarPerDay(log, lastRenders, pageOf),
        upcomingScraped = upcomingScrapedPerDay(log, zone),
        logSize = logSizePerDay(log, zone),
        recordedByType = recordedByTypePerDay(log, zone),
        gigsByDate = gigsByDatePerJudgement(log),
    )
}

// Every gig the log holds now, past or upcoming, counted on the date it takes place and split by its genre,
// or as Pending while nothing has judged it.
private fun gigsByDatePerJudgement(log: GigsLog): Map<String, Map<LocalDate, Int>> {
    val statusByGig = log.classificationStatus()
    val byJudgement = log.currentGigs().groupBy { gig ->
        when (val status = statusByGig[gig.id]) {
            is ClassificationStatus.Classified -> status.genre.name
            ClassificationStatus.Pending, null -> "Pending"
        }
    }
    return (Genre.entries.map { it.name } + "Pending").associateWith { judgement ->
        byJudgement[judgement].orEmpty().groupingBy { it.date.value }.eachCount().toSortedMap()
    }
}

// Counts only the entries compaction kept, so a day before a compaction reads smaller than the log was then.
private fun logSizePerDay(log: GigsLog, zone: ZoneId): Map<LocalDate, Int> =
    runningCountPerDay(log.entries, daysOf(log, zone), zone)

// Every type the log can hold, named and ordered as events.ndjson writes them, so a type it holds none of
// yet is charted as nothing rather than left out.
private fun recordedByTypePerDay(log: GigsLog, zone: ZoneId): Map<String, Map<LocalDate, Int>> {
    val days = daysOf(log, zone)
    val byType = log.entries.groupBy { JLogEntry.extractTypeName(it) }
    return JLogEntry.subConverters.keys.associateWith { type ->
        val recordedPerDay = byType[type].orEmpty().groupingBy { it.recordedAt.atZone(zone).toLocalDate() }.eachCount()
        days.associateWith { day -> recordedPerDay[day] ?: 0 }
    }
}

private fun daysOf(log: GigsLog, zone: ZoneId): List<LocalDate> {
    if (log.entries.isEmpty()) return emptyList()
    val recordedOn = log.entries.map { it.recordedAt.atZone(zone).toLocalDate() }
    return generateSequence(recordedOn.min()) { it.plusDays(1) }.takeWhile { it <= recordedOn.max() }.toList()
}

private fun runningCountPerDay(entries: List<LogEntry>, days: List<LocalDate>, zone: ZoneId): Map<LocalDate, Int> {
    val recordedPerDay = entries.groupingBy { it.recordedAt.atZone(zone).toLocalDate() }.eachCount()
    var size = 0
    return days.associateWith { day -> size += recordedPerDay[day] ?: 0; size }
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
