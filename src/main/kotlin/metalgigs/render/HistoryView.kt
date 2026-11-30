package metalgigs.render

import metalgigs.GigHistory
import org.http4k.template.ViewModel
import java.time.LocalDate

data class HistoryView(private val history: GigHistory) : ViewModel {
    val onThePageRows: String = history.onThePage.toJsonRows()
    val shownSoFarRows: String = history.shownSoFar.toJsonRows()
    val upcomingScrapedRows: String = history.upcomingScraped.toJsonRows()
    val logSizeRows: String = history.logSize.toJsonRows()
    val recordedByTypeRows: String = history.recordedByType.entries
        .joinToString(",", "{", "}") { (type, perDay) -> """"$type":${perDay.toJsonRows()}""" }

    override fun template() = "history"
}

private fun Map<LocalDate, Int>.toJsonRows() =
    entries.joinToString(",", "[", "]") { (day, count) -> """["$day",$count]""" }
