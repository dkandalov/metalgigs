package metalgigs.scrape

import dev.forkhandles.result4k.peekFailure
import dev.forkhandles.result4k.resultFrom
import dev.forkhandles.result4k.valueOrNull
import metalgigs.Gig
import metalgigs.Lineup
import org.http4k.core.HttpHandler

// Why a venue's source also asks Dice: docs/adr/0015-a-lineup-is-the-acts-a-source-names-held-apart-from-the-title.md
internal fun List<Gig>.withLineupsOnDiceAt(venueOnDice: String, client: HttpHandler) =
    withLineups(DiceLineups(venueOnDice, DicePartnerApi(client)::eventsAt))

internal fun List<Gig>.withLineups(onDice: DiceLineups) =
    map { gig -> gig.copy(lineup = preferredLineup(own = gig.lineup, onDice = onDice.lineupFor(gig))) }

internal class WithLineupsOnDiceAt(
    private val venueOnDice: String,
    private val source: GigsSource,
    private val client: HttpHandler,
) : GigsSource by source {
    override fun latestGigs() = source.latestGigs().withLineupsOnDiceAt(venueOnDice, client)
}

internal fun preferredLineup(own: Lineup, onDice: Lineup) = when {
    onDice == Lineup.none -> own
    own == Lineup.none || onDice.value.size >= 2 -> onDice
    else -> own
}

internal class DiceLineups(private val venueOnDice: String, private val eventsAt: (String) -> List<DicePartnerEvent>) {
    fun lineupFor(gig: Gig) = eventFor(gig, events)?.let { lineupFrom(actsOn(it)) } ?: Lineup.none

    private val events by lazy {
        resultFrom { eventsAt(venueOnDice) }
            .peekFailure { println("  Dice's lineups for $venueOnDice couldn't be read, so its gigs keep their own - ${it.message}") }
            .valueOrNull().orEmpty()
    }
}

internal fun eventFor(gig: Gig, events: List<DicePartnerEvent>): DicePartnerEvent? {
    val listedAs = lettersOf(gig.title.value)
    return events.filter { it.startsOn == gig.date }
        .filter { event -> sameName(listedAs, lettersOf(event.name)) || event.artists.any { isNamedWithin(name = it, within = listedAs) } }
        .maxByOrNull { it.artists.size }
}

private fun sameName(one: String, other: String) =
    one == other || isNamedWithin(name = one, within = other) || isNamedWithin(name = other, within = one)

private fun isNamedWithin(name: String, within: String) = lettersOf(name).let { it.length >= shortestName && within.contains(it) }

private const val shortestName = 4

internal fun actsOn(event: DicePartnerEvent): List<String> =
    event.artists.filterNot { artist ->
        event.artists.count { other -> other != artist && isNamedWithin(name = other, within = lettersOf(artist)) } >= 2
    }
