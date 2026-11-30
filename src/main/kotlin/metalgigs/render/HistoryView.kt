package metalgigs.render

import metalgigs.GigHistory
import org.http4k.template.ViewModel
import java.time.LocalDate

data class HistoryView(private val history: GigHistory) : ViewModel {
    val onThePageRows: String = history.onThePage.toJsonRows()
    val upcomingScrapedRows: String = history.upcomingScraped.toJsonRows()

    override fun template() = "history"
}

private fun Map<LocalDate, Int>.toJsonRows() =
    entries.joinToString(",", "[", "]") { (day, count) -> """["$day",$count]""" }
