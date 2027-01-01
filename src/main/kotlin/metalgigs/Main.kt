package metalgigs

import dev.forkhandles.result4k.failureOrNull
import dev.forkhandles.result4k.resultFrom
import dev.forkhandles.result4k.valueOrNull
import metalgigs.classify.*
import metalgigs.render.*
import metalgigs.scrape.*
import metalgigs.scrape.venues.*
import metalgigs.validate.*
import org.http4k.ai.llm.chat.Chat
import org.http4k.ai.llm.chat.AnthropicAI
import org.http4k.ai.llm.model.Content
import org.http4k.ai.llm.model.Resource
import org.http4k.ai.model.ApiKey
import org.http4k.ai.model.SystemPrompt
import org.http4k.connect.model.Base64Blob
import org.http4k.connect.model.MimeType
import org.http4k.core.HttpHandler
import org.http4k.core.then
import org.http4k.filter.ClientFilters
import org.http4k.template.HandlebarsTemplates
import java.io.File
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

fun main(rawArgs: Array<String>) {
    System.setProperty("com.sun.security.enableAIAcaIssuers", "true")
    // JDK 26 denies every AIA fetch not listed here; The Garage serves its leaf cert alone, leaving
    // its Sectigo intermediate to be fetched
    System.setProperty("com.sun.security.allowedAIALocations", "http://crt.sectigo.com/")

    val args = decodeArgs(rawArgs)

    when (args.firstOrNull()) {
        "scrape" -> {
            val scrapeArgs = args.drop(1)
            scrapeGigs(venueIds = (scrapeArgs - "force").map { VenueId(it) }.toSet(), force = scrapeArgs.contains("force"))
        }
        "classify" -> {
            val classifyArgs = args.drop(1)
            if (classifyArgs.firstOrNull() == "status") {
                printClassificationStatus()
            } else if (classifyArgs.firstOrNull() == "override") {
                val url = classifyArgs.getOrNull(1)
                val genre = classifyArgs.getOrNull(2)?.let { arg -> Genre.entries.find { it.name.equals(arg, ignoreCase = true) } }
                if (url == null || genre == null) {
                    println("Usage: classify override <url> <${Genre.entries.joinToString("|") { it.name.lowercase() }}>")
                } else {
                    overrideGigGenre(url, genre)
                }
            } else {
                // a limit is the numeric argument and a venue id is any other, so the two are told
                // apart by shape rather than by position, as force already is
                val named = classifyArgs - "force"
                classifyUnclassifiedGigs(
                    venueIds = named.filter { it.toIntOrNull() == null }.map { VenueId(it) }.toSet(),
                    limit = named.firstNotNullOfOrNull { it.toIntOrNull() },
                    force = classifyArgs.contains("force"),
                )
            }
        }
        "render" -> {
            val renderArgs = args.drop(1)
            val today = renderArgs.firstNotNullOfOrNull { arg -> resultFrom { LocalDate.parse(arg) }.valueOrNull() }
            renderGigsHtml(today = today ?: LocalDate.now(), force = renderArgs.contains("force"), fullUnresolved = renderArgs.contains("full-unresolved"))
        }
        "daily-update" -> dailyUpdate(force = args.drop(1).contains("force"))
        "compact" -> compactLog()
        "log-stats" -> renderLogStatsHtml()
        else -> println("Usage: [daily-update [force]|scrape [venue-id...] [force]|classify [venue-id...] [limit] [force]|classify status|classify override <url> <genre>|render [yyyy-mm-dd] [force] [full-unresolved]|compact|log-stats]")
    }
}

private fun decodeArgs(rawArgs: Array<String>) =
    if (rawArgs.size == 1) rawArgs[0].split('\u001F').map { it.replace('\u001E', ' ') } else rawArgs.toList()

private fun dailyUpdate(today: LocalDate = LocalDate.now(), force: Boolean = false) {
    val log = GigsLog(eventsFile)
    if (!force && log.alreadyRenderedFor(today)) {
        println("Skipping - already updated for $today; pass force to update anyway")
        return
    }

    println("== scrape ==")
    val scrapeRuns = scrapeGigs(force = force)

    println()
    println("== classify ==")
    val classification = classifyUnclassifiedGigs()

    // Before render rather than after it, because render is the step that refuses to run - a table
    // of what the two steps before it did is worth having on the run that ends there.
    println()
    println("== venues ==")
    val venueRuns = withClassifications(
        scrapeRuns,
        classified = classification.classified.groupingBy { it.id.venueId }.eachCount(),
        failedToClassify = classification.failed.groupingBy { (gig, _) -> gig.id.venueId }.eachCount(),
    )
    venueRunTable(venueRuns).forEach { println(it) }

    println()
    println("== render ==")
    renderGigsHtml(today = today)
}

private fun scrapeGigs(venueIds: Set<VenueId> = emptySet(), force: Boolean = false): List<VenueRun> {
    val scrapeCooldown: Duration = Duration.ofDays(1)

    // Most sources want a redirect followed - Paper Dress Vintage links its gigs by shortlink - but
    // the Dice ones read a gig's own url off the redirect itself, so they take the client that hands
    // one back rather than the one that follows it.
    val unredirectedClient = unredirectedHttpClient()
    val client = ClientFilters.FollowRedirects().then(unredirectedClient)
    val sourcesByVenueId = allSources(client, unredirectedClient).associateBy { it.venue.id }

    val unknownIds = venueIds - sourcesByVenueId.keys
    check(unknownIds.isEmpty()) { "Unknown venue id(s): $unknownIds. Known venue ids: ${sourcesByVenueId.keys}" }
    val sources = if (venueIds.isEmpty()) sourcesByVenueId.values.toList() else venueIds.map { sourcesByVenueId.getValue(it) }

    val log = GigsLog(eventsFile)
    val lastScrapedAt = log.lastScrapedAt()
    val now = Instant.now()

    val (skipped, toScrape) = sources.partition { source ->
        !force && lastScrapedAt[source.venue.id]?.isAfter(now.minus(scrapeCooldown)) == true
    }
    val attempts = scrapeShowingTable(toScrape, skipped)
    val scrapedByVenue = attempts.mapNotNull { attempt -> attempt.gigs.valueOrNull()?.let { attempt.venueId to it } }.toMap()

    val currentGigs = log.currentGigs()
    val validation = validateGigs(scrapedByVenue, GigDate(LocalDate.now()), currentGigs)
    validation.reports.forEach { (heading, problems) ->
        println(heading)
        problems.forEach { println("  ${venueWithId(it.venueId)} (${it.detail}) ${it.whereItLands()}".trimEnd()) }
    }

    val withheldVenues = validation.withheld.map { it.id.venueId }.toSet()
    val alreadyReplaced = log.replacements()
    val listings = scrapedByVenue.mapValues { (_, listing) -> withoutReplacedCopies(listing, alreadyReplaced) }
    val corrections = correctionsToLog(
        listings = listings.filterKeys { it !in withheldVenues },
        previous = currentGigs,
        sourcesByVenueId = sourcesByVenueId,
        client = client,
        unredirectedClient = unredirectedClient,
        from = GigDate(LocalDate.now()),
        at = now,
    )
    val gigs = keepingFlyerReadings(
        scraped = keepingDhpPosters(scraped = listings.values.flatten(), logged = currentGigs, replacements = corrections.replacements),
        logged = currentGigs,
    )
    val toObserve = log.newOrChangedGigs(gigs)
    corrections.replacements.forEach { println("  ${venueWithId(it.replaced.venueId)} relisted ${it.replaced.url} as ${it.by.url}") }
    corrections.withdrawals.forEach { println("  ${venueWithId(it.id.venueId)} withdrew ${it.id.url}") }

    val observed = toObserve.filterNot { it.id.venueId in withheldVenues }.map { gig -> GigObserved(gig, now) }
    log.append(observed + corrections.replacements + corrections.withdrawals)
    val withheld = toObserve.size - observed.size
    println("Logged ${observed.size} new or changed gig(s) of ${gigs.size} scraped" +
        if (withheld > 0) ", withholding $withheld that failed validation" else "")

    val disagreements = disagreementsAfter(log, listings.filterKeys { it !in withheldVenues }, GigDate(LocalDate.now()))

    cacheImagesReportingFailures(client, gigs, "gig image(s) - those gigs will have no poster")

    return venueRunsFrom(
        skipped.map { it.venue.id },
        attempts,
        newOrChanged = toObserve,
        alreadyLogged = currentGigs.map { it.id }.toSet(),
        problems = problemsByVenue(attempts, validation.reports, withheldVenues, corrections, disagreements),
    )
}

// Why the page is checked against the listing: docs/adr/0005-a-gig-is-identified-by-the-url-it-lives-at.md
private fun disagreementsAfter(log: GigsLog, listings: Map<VenueId, List<Gig>>, today: GigDate): Map<VenueId, ListingDisagreement> {
    val held = log.currentGigs().groupBy { it.id.venueId }
    val shown = log.metalGigs().groupBy { it.id.venueId }
    return listings
        .mapValues { (venueId, listing) ->
            disagreementWith(listing = listing, held = held[venueId].orEmpty(), shown = shown[venueId].orEmpty(), today = today)
        }
        .onEach { (venueId, disagreement) ->
            disagreement.unlisted.forEach { println("  ${venueWithId(venueId)} no longer lists ${it.id.url}, which is still on the page") }
            disagreement.hidden.forEach { println("  ${venueWithId(venueId)} lists ${it.id.url}, which the log doesn't hold") }
            disagreement.shownTwice.forEach { (one, other) ->
                println("  ${venueWithId(venueId)} has ${one.date} on the page twice under one description, as ${one.id.url} and ${other.id.url}")
            }
        }
}

private fun scrapeShowingTable(toScrape: List<GigsSource>, skipped: List<GigsSource>): List<ScrapeAttempt> {
    val console = System.out
    val table = ScrapeTable((toScrape + skipped).map { it.venue.id }, toScrape.size, console)
    table.printHeader()

    // A gig whose event page won't read fails its source outright rather than being built without a
    // description, so one dead page costs that venue its whole listing for this run. Caught per
    // venue so it doesn't cost the others theirs too; nothing is logged for it, so the cooldown sees
    // it as unscraped and comes back within the day.
    //
    // A venue that failed is left out of what's validated rather than entered against an empty list,
    // so it isn't reported a second time as having listed nothing.
    System.setOut(table.sourceOutput)
    val attempts = try {
        toScrape.mapIndexed { index, source ->
            table.started(index + 1, source.venue.id)
            val startedAt = Instant.now()
            val gigs = resultFrom { source.latestGigs() }
            ScrapeAttempt(source.venue.id, gigs, Duration.between(startedAt, Instant.now()))
                .also { table.finished(index + 1, it) }
        }
    } finally {
        System.setOut(console)
    }
    skipped.forEach { table.skipped(it.venue.id) }
    if (skipped.isNotEmpty()) println("Skipped venues were scraped within the last day; pass force to scrape anyway")
    return attempts
}

private data class ScrapeCorrections(val replacements: List<GigReplaced>, val withdrawals: List<GigWithdrawn>)

// Only this run can see a gig go missing: by the next one the old url is no longer current and
// there is nothing left to compare, so what the listing says is settled here rather than read
// back later. Asked of the venues whose gigs aren't withheld - a listing that failed a check is not
// one to conclude anything from - and only of gigs still to come, a night already played being one
// no page prints.
//
// Costs one request per gig the venue has stopped listing, spent whether or not anything listed
// that night looks like it, and repeated every run for the gigs it neither pairs nor withdraws.
private fun correctionsToLog(
    listings: Map<VenueId, List<Gig>>,
    previous: List<Gig>,
    sourcesByVenueId: Map<VenueId, GigsSource>,
    client: HttpHandler,
    unredirectedClient: HttpHandler,
    from: GigDate,
    at: Instant,
): ScrapeCorrections {
    val corrections = listings.map { (venueId, listing) ->
        correctionsIn(
            scraped = listing,
            previous = previous.filter { it.id.venueId == venueId },
            from = from,
            listedElsewhere = listings.filterKeys { it != venueId }.values.flatten(),
            samePicture = { one, other ->
                resultFrom { samePixels(downloadToCache(client, one, imageCacheDir), downloadToCache(client, other, imageCacheDir)) }
                    .valueOrNull() ?: false
            },
        ) {
            missingGigSays(unredirectedClient, it, sourcesByVenueId.getValue(venueId)::saysNotFound)
        }
    }
    return ScrapeCorrections(
        replacements = corrections.flatMap { it.replaced }.map { (replaced, by) -> GigReplaced(replaced, by, at) },
        withdrawals = corrections.flatMap { it.withdrawn }.map { GigWithdrawn(it, at) },
    )
}

private fun problemsByVenue(
    attempts: List<ScrapeAttempt>,
    reports: List<GigsReport>,
    withheldVenues: Set<VenueId>,
    corrections: ScrapeCorrections,
    disagreements: Map<VenueId, ListingDisagreement>,
): Map<VenueId, List<String>> = (
    attempts.mapNotNull { attempt -> attempt.gigs.failureOrNull()?.let { attempt.venueId to (it.message ?: it.toString()) } } +
        reports.flatMap { it.problems }.map { it.venueId to it.detail } +
        withheldVenues.map { it to "listing withheld" } +
        corrections.replacements.groupingBy { it.replaced.venueId }.eachCount().map { (venueId, count) -> venueId to "$count gig(s) relisted" } +
        corrections.withdrawals.groupingBy { it.id.venueId }.eachCount().map { (venueId, count) -> venueId to "$count gig(s) withdrawn" } +
        disagreements.filterValues { it.unlisted.isNotEmpty() }.map { (venueId, it) -> venueId to "${it.unlisted.size} gig(s) on the page no longer listed" } +
        disagreements.filterValues { it.hidden.isNotEmpty() }.map { (venueId, it) -> venueId to "${it.hidden.size} listed gig(s) not held" } +
        disagreements.filterValues { it.shownTwice.isNotEmpty() }.map { (venueId, it) -> venueId to "${it.shownTwice.size} night(s) on the page twice" }
    ).groupBy({ it.first }, { it.second })

// Scoped by venue and forced the way scrape is, and for the same reason: a source that has changed
// what it says about its gigs leaves that venue's verdicts standing on text it no longer serves,
// and nothing else revisits a gig once it has been judged. Forcing re-asks about gigs that already
// have an LLM verdict, at a paid call each, which is why it's never what a routine run does.
//
// Unlike scrape, the venues here are every venue in the log rather than every venue with a source:
// a venue nothing scrapes still has its gigs classified like any other.
private fun classifyUnclassifiedGigs(venueIds: Set<VenueId> = emptySet(), limit: Int? = null, force: Boolean = false): ClassificationRun {
    val client = httpClient()
    val log = GigsLog(eventsFile)
    val currentGigs = log.currentGigs()
    val recordedAt = Instant.now()

    val unknownIds = venueIds - allVenues.map { it.id }.toSet()
    check(unknownIds.isEmpty()) { "Unknown venue id(s): $unknownIds. Known venue ids: ${allVenues.map { it.id }}" }
    val toConsider = if (venueIds.isEmpty()) currentGigs else currentGigs.filter { it.id.venueId in venueIds }

    val apiKey = ApiKey.of(
        System.getenv("ANTHROPIC_API_KEY")
            ?: error("ANTHROPIC_API_KEY environment variable is required for LLM classification")
    )
    val chat = Chat.AnthropicAI(apiKey = apiKey, http = httpClient(llmCallTimeout), systemPrompt = SystemPrompt.of(llmClassifierSystemPrompt))

    val settled = if (force) log.overriddenByUser() else log.alreadyClassified()
    val classifier = WithAlwaysMetalVenues(LlmGigClassifier(client, chat))
    val run = classifyGigs(toConsider, settled, recordedAt, limit, classifier)
    val classifications = run.classified
    log.append(classifications)

    val affectedKeys = classifications.map { it.id }.toSet()
    val statusByGig = log.classificationStatus()
    val newlyMetalGigs = log.metalGigs().filter { it.id in affectedKeys }

    printClassificationSummary(classifications, newlyMetalGigs.size, currentGigs, statusByGig, run.failed)

    return run
}

private fun renderGigsHtml(today: LocalDate = LocalDate.now(), force: Boolean = false, fullUnresolved: Boolean = false) {
    val log = GigsLog(eventsFile)
    val statusByGig = log.classificationStatus()
    // the same window the page uses, so an unclassified gig too far out to be rendered doesn't
    // hold up a render it would never have appeared in
    val upcomingGigs = gigsOnThePage(log.currentGigs(), today)
    val unresolved = upcomingGigs.filter { gig -> statusByGig[gig.id] !is ClassificationStatus.Classified }
        .sortedBy { it.date }

    if (unresolved.isNotEmpty() && !force) {
        val shown = if (fullUnresolved) unresolved else unresolved.take(5)
        val listing = shown.joinToString("\n") { gig ->
            val status = statusByGig[gig.id] ?: ClassificationStatus.Pending
            "  ${gig.date}  ${venueWithId(gig.id.venueId)}  ${gig.title}\n  $status\n  ${gig.id.url}"
        }
        val hint = if (shown.size < unresolved.size) " Soonest ${shown.size} (pass full-unresolved to see all)" else ""
        error("${unresolved.size} upcoming gig(s) not yet classified - run classify/override first, or pass force to render anyway.$hint:\n$listing")
    }

    val metalGigs = log.metalGigs()
    val gigs = gigsOnThePage(metalGigs, today)
    publishGigImages(gigs, keep = metalGigs)

    val renderer = HandlebarsTemplates().CachingClasspath()
    val html = renderer(GigsView(groupGigsByDate(gigs), updatedOn = today))

    val renderedAt = Instant.now()
    // Read before archiveRender overwrites it, since the sitemap dates the page by whether this
    // render differs from the published one.
    val publishedHtml = indexFile.takeIf { it.exists() }?.readText()
    val archived = archiveRender(html, renderedDir = renderedDir, indexFile = indexFile, at = renderedAt)
    val sitemapUpdated = updateSitemap(sitemapFile, publishedHtml = publishedHtml, html = html, on = today)
    log.append(listOf(GigsRendered(archived.name, gigs.size, today, renderedAt)))

    println("Rendered ${gigs.size} gig(s) as of $today to $indexFile, archived as $archived")
    println(if (sitemapUpdated) "  $sitemapFile now says lastmod $today" else "  page unchanged, so $sitemapFile keeps its lastmod")
}

private fun printClassificationStatus(today: LocalDate = LocalDate.now()) {
    val log = GigsLog(eventsFile)
    val statusByGig = log.classificationStatus()
    val currentGigs = log.currentGigs()
    val upcoming = excludeGigsInThePast(currentGigs, today)

    printBreakdown("Overall", currentGigs, statusByGig)
    println()
    printBreakdown("Upcoming from $today", upcoming, statusByGig)

    val pendingByVenue = upcoming
        .filter { statusByGig[it.id] !is ClassificationStatus.Classified }
        .groupingBy { venueWithId(it.id.venueId).name }
        .eachCount()

    if (pendingByVenue.isNotEmpty()) {
        println()
        println("Upcoming Pending by venue:")
        pendingByVenue.entries.sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key })
            .forEach { (venue, count) -> println("  ${count.toString().padStart(4)}  $venue") }
    }
}

private fun overrideGigGenre(url: String, genre: Genre) {
    val log = GigsLog(eventsFile)
    val gig = log.currentGigs().find { it.id.url == GigUrl(url) }
        ?: error("No current gig found with url $url")

    log.append(listOf(
        GigClassified(gig.id, Instant.now(), genre, ClassificationSource.User),
    ))
}

private fun renderLogStatsHtml() {
    val stats = logStats(GigsLog(eventsFile), ZoneId.systemDefault(), ::gigsOnThePage)
    if (stats.onThePage.isEmpty() || stats.shownSoFar.isEmpty() || stats.upcomingScraped.isEmpty()) {
        println("Nothing to chart - the log holds no renders or no observations yet")
        return
    }
    logStatsFile.writeText(HandlebarsTemplates().CachingClasspath()(LogStatsView(stats)))
    println("Charted ${stats.onThePage.size} rendered day(s) and ${stats.upcomingScraped.size} day(s) of upcoming gigs to $logStatsFile")
}

// Why these checks: docs/adr/0001-the-log-is-append-only.md
private fun compactLog() {
    val log = GigsLog(eventsFile)
    val compacted = log.compact()

    val compactedFile = File("events-compacted.ndjson").apply { delete() }
    try {
        GigsLog(compactedFile).append(compacted.entries)
        val compactedLog = GigsLog(compactedFile)

        check(compactedLog.currentGigs().toSet() == log.currentGigs().toSet()) { "Compacted log holds different gigs" }
        check(compactedLog.classificationStatus() == log.classificationStatus()) { "Compacted log judges gigs differently" }
        check(compactedLog.metalGigs().toSet() == log.metalGigs().toSet()) { "Compacted log renders different gigs" }
        check(compactedLog.alreadyClassified() == log.alreadyClassified()) { "Compacted log has classified different gigs" }
        check(compactedLog.lastScrapedAt() == log.lastScrapedAt()) { "Compacted log dates the last scrape differently" }
        check(compactedLog.firstSeenAt() == log.firstSeenAt()) { "Compacted log dates gigs' first sighting differently" }

        val sizeBefore = eventsFile.length()
        compactedFile.copyTo(eventsFile, overwrite = true)

        val observed = compacted.entries.count { it is GigObserved }
        val classified = compacted.entries.count { it is GigClassified }
        val dropped = compacted.observationsDropped + compacted.classificationsDropped

        println("Compacted ${compacted.entries.size + dropped} log entries to ${compacted.entries.size}:")
        println("  observed:   ${observed + compacted.observationsDropped} -> $observed")
        println("  classified: ${classified + compacted.classificationsDropped} -> $classified")
        println("  rendered:   ${compacted.entries.count { it is GigsRendered }} (kept)")
        println("  ${sizeBefore / 1024}KB -> ${eventsFile.length() / 1024}KB")
    } finally {
        compactedFile.delete()
    }
}

private fun allSources(client: HttpHandler, unredirectedClient: HttpHandler): List<GigsSource> {
    // AltTickets answered a 429 some 95 requests into a run with no pause on 2026-11-04, and none across
    // 150 event pages at two or three a second.
    val altTicketsPause: Duration = Duration.ofMillis(500)

    val joinedActs = JoinedActsReadByModel(Chat.Ollama(httpClient(ollamaCallTimeout), SystemPrompt.of(billReadingSystemPrompt)))
    return listOf(
        CartAndHorsesGigsSource(client, joinedActs, LocalDate.now()),
        NewCrossInnGigsSource(client),
        TheBlackHeartGigsSource(client),
        TheUnderworldGigsSource(client),
        DomeLondonGigsSource(client, joinedActs),
        FiddlersElbowGigsSource(client),
        BlondiesBreweryTaproomGigsSource(unredirectedClient),
        BlondiesBarGigsSource(unredirectedClient),
        HelgisGigsSource(unredirectedClient),
        ElectricBallroomGigsSource(client, LocalDate.now()),
        ElectricBrixtonGigsSource(client),
        DingwallsGigsSource(client, joinedActs),
        TheGarageGigsSource(pausing(altTicketsPause).then(client), joinedActs),
        RoundhouseGigsSource(client),
        SignatureBrewBlackhorseRoadGigsSource(unredirectedClient),
        SignatureBrewHaggerstonGigsSource(unredirectedClient),
        O2ForumKentishTownGigsSource(client),
        O2AcademyBrixtonGigsSource(client),
        TheGraceGigsSource(pausing(altTicketsPause).then(client), joinedActs),
        O2AcademyIslingtonGigsSource(client),
        O2ShepherdsBushEmpireGigsSource(client),
        UnionChapelGigsSource(client, joinedActs),
        ScalaGigsSource(client, joinedActs),
        TwoTwoNineGigsSource(unredirectedClient),
        AlexandraPalaceGigsSource(client, joinedActs),
        PaperDressVintageGigsSource(client, joinedActs),
        WindmillBrixtonGigsSource(client, joinedActs),
        IslingtonAssemblyHallGigsSource(client, joinedActs, LocalDate.now()),
        BarflyGigsSource(client, joinedActs),
        EventimApolloGigsSource(client),
        OvoArenaGigsSource(client, joinedActs),
        IndigoAtTheO2GigsSource(client, joinedActs),
        TheO2ArenaGigsSource(client, joinedActs),
        BritishAirwaysArcGigsSource(client, joinedActs),
        BushHallGigsSource(client),
        TheLexingtonGigsSource(client, joinedActs, LocalDate.now()),
        NambuccaGigsSource(client, joinedActs, LocalDate.now()),
        StrongroomGigsSource(unredirectedClient),
        ShacklewellArmsGigsSource(unredirectedClient),
        TroxyGigsSource(client),
        EarthGigsSource(unredirectedClient),
        NewRiverStudiosGigsSource(client, joinedActs),
        OsloHackneyGigsSource(pausing(altTicketsPause).then(client), joinedActs),
        WembleyStadiumGigsSource(client),
        DevGigSource(client, Chat.Ollama(httpClient(ollamaCallTimeout), SystemPrompt.of(flyerExtractionSystemPrompt)), joinedActs),
    ).map(::WithTidiedTitles)
}

private fun GigsProblem.whereItLands() = when {
    gigs.isEmpty() -> ""
    gigs.size == 1 -> gigs.first().id.url
    else -> "${gigs.size} gigs, e.g. ${gigs.first().id.url}"
}

private fun cacheImagesReportingFailures(client: HttpHandler, gigs: List<Gig>, what: String) {
    val failures = gigs.mapNotNull { gig ->
        resultFrom { downloadToCache(client, gig.posterUrl, imageCacheDir) }.failureOrNull()
            ?.let { "${gig.date}  ${venueWithId(gig.id.venueId)}  ${gig.title}: ${it.message}" }
    }
    if (failures.isNotEmpty()) {
        println("Could not download ${failures.size} $what:")
        failures.forEach { println("  $it") }
    }
}

// keep is every metal gig, not just the rendered ones, so a gig off either end of the page's window
// - already played, or further than a year out - doesn't take its image with it. Only an image no
// gig claims any more is removed, so one coming into range needs no refetch.
private fun publishGigImages(renderedGigs: List<Gig>, keep: List<Gig>) {
    val client = httpClient()

    val failures = renderedGigs.mapNotNull { gig ->
        resultFrom { publishGigImage(client, gig, cacheDir = imageCacheDir, publishedDir = publishedImagesDir) }.failureOrNull()
            ?.let { "${gig.date}  ${venueWithId(gig.id.venueId)}  ${gig.title}: ${it.message}" }
    }
    if (failures.isNotEmpty()) {
        println("Could not publish ${failures.size} image(s) - those gigs will render with a broken image:")
        failures.forEach { println("  $it") }
    }

    val unpublished = unpublishedImageFiles(keep, publishedImagesDir.listFiles()?.toList() ?: emptyList())
    unpublished.forEach { it.delete() }
    if (unpublished.isNotEmpty()) println("Unpublished ${unpublished.size} image(s) no gig claims any more (still held in $imageCacheDir)")
}

private fun printClassificationSummary(
    classifications: List<GigClassified>,
    newlyMetal: Int,
    currentGigs: List<Gig>,
    statusByGig: Map<GigId, ClassificationStatus>,
    failed: List<Pair<Gig, String>>,
) {
    println("Classified this run: ${classifications.size} ($newlyMetal Metal, ${classifications.size - newlyMetal} Other)")
    classificationCostReport(classifications).forEach { println("  $it") }
    if (failed.isNotEmpty()) {
        println("Could not classify ${failed.size} gig(s) - they stay Pending:")
        failed.forEach { (gig, reason) -> println("  ${gig.date}  ${venueWithId(gig.id.venueId)}  ${gig.title}: $reason") }
    }
    println()

    printBreakdown("Overall", currentGigs, statusByGig)
}

private fun printBreakdown(label: String, gigs: List<Gig>, statusByGig: Map<GigId, ClassificationStatus>) {
    val statuses = gigs.map { statusByGig[it.id] }
    val metal = statuses.count { (it as? ClassificationStatus.Classified)?.genre == Genre.Metal }
    val other = statuses.count { (it as? ClassificationStatus.Classified)?.genre == Genre.Other }

    println("$label (${gigs.size} gigs):")
    println("  Metal:   $metal")
    println("  Other:   $other")
    println("  Pending: ${gigs.size - metal - other}")
}

fun fetchPosterForClassifying(client: HttpHandler, posterUrl: PosterUrl): Content.Image {
    val resized = File.createTempFile("classify-poster", ".webp")
    try {
        convertToWebp(source = downloadToCache(client, posterUrl, imageCacheDir), target = resized)
        return Content.Image(Resource.Binary(Base64Blob.encode(resized.readBytes()), MimeType.IMAGE_WEBP))
    } finally {
        resized.delete()
    }
}

private val eventsFile = File("events.ndjson")
private val publishedImagesDir = File("images")
private val imageCacheDir = File(".image-cache")
private val indexFile = File("index.html")
private val sitemapFile = File("sitemap.xml")
private val renderedDir = File(".rendered")
private val logStatsFile = File("log-stats.html")
