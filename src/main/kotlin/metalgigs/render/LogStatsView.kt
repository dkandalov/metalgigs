package metalgigs.render

import metalgigs.LogStats
import org.http4k.template.ViewModel
import java.time.LocalDate

data class LogStatsView(private val stats: LogStats) : ViewModel {
    val onThePageRows: String = stats.onThePage.toJsonRows()
    val shownSoFarRows: String = stats.shownSoFar.toJsonRows()
    val upcomingScrapedRows: String = stats.upcomingScraped.toJsonRows()
    val logSizeRows: String = stats.logSize.toJsonRows()
    val recordedByTypeRows: String = stats.recordedByType.entries
        .joinToString(",", "{", "}") { (type, perDay) -> """"$type":${perDay.toJsonRows()}""" }

    override fun template() = "log-stats"
}

private fun Map<LocalDate, Int>.toJsonRows() =
    entries.joinToString(",", "[", "]") { (day, count) -> """["$day",$count]""" }
