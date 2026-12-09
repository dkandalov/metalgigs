package metalgigs.classify

import metalgigs.ClassificationSource
import metalgigs.Confidence
import metalgigs.Genre
import metalgigs.GigClassified
import metalgigs.GigId
import metalgigs.GigsLog
import metalgigs.Ollama
import metalgigs.classify.labelling.LabelledGig
import metalgigs.classify.labelling.LabelledGigs
import metalgigs.classify.labelling.Split
import metalgigs.classify.labelling.splitOf
import metalgigs.httpClient
import metalgigs.llmCallTimeout
import metalgigs.ollamaCallTimeout
import metalgigs.venueWithId
import org.http4k.ai.llm.chat.AnthropicAI
import org.http4k.ai.llm.chat.Chat
import org.http4k.ai.model.ApiKey
import org.http4k.ai.model.ModelName
import org.http4k.ai.model.SystemPrompt
import org.junit.jupiter.api.Assumptions.assumeTrue
import java.io.File
import kotlin.test.Test

// An experiment rather than a check on this project's behaviour: it puts prompts through the gigs a
// person labelled and reports what they got right, which way they got it wrong, and how sure they
// said they were.
//
// Why it asks once: docs/adr/0013-a-classifier-is-scored-against-gigs-a-person-labelled.md
//
// Skipped unless SCORE_CONFIDENCE is set, the way COMPARE_CLASSIFIERS gates its neighbour.
// SCORE_CONFIDENCE_LOCAL=<ollama tag> adds a model hosted here as a free candidate. Setting an env
// var is not an input Gradle can see, so asking again about an unchanged experiment needs
// --rerun-tasks.
class ConfidenceExperiment {

    @Test
    fun `scores prompts against the gigs a person labelled`() {
        assumeTrue(System.getenv("SCORE_CONFIDENCE") != null, "set SCORE_CONFIDENCE=1 to run this experiment")

        val dataset = LabelledGigs(File("src/test/resources/metalgigs/classify/labelling"))
        val labelled = dataset.allLabelled()
        // a gig whose page said too little went to its poster instead, and a text prompt asked about
        // that description is answering a different question from the one the label was given for
        val onText = labelled.filter { it.gig.description.value.length >= THIN_TEXT_THRESHOLD }
        val population = onText.map { it.gig }

        // The log answers for what runs today rather than the prompt in use being asked again: those
        // verdicts are the ones the page was built from, they cost nothing to read, and a gig the
        // daily run reached through its poster answers here as it did there.
        val log = GigsLog(File("events.ndjson"))
        val candidates = listOf(
            "the log" to recordedVerdicts(log),
        ) + listOfNotNull(
            System.getenv("SCORE_CONFIDENCE_LOCAL")?.let { "scoped, $it here" to localClassifier(it) },
            // asking the billed classifier is a call per gig and real money, so it is opt-in
            System.getenv("SCORE_CONFIDENCE_PAID")?.let { "scoped, billed" to paidClassifier() },
        )

        val results = candidates.map { (name, classifier) -> name to answersOf(name, classifier, population) }

        val report = confidenceReport(labelled, onText, results, modelVerdictsIn(log))
        File("build/confidence-score.md").apply { parentFile.mkdirs() }.writeText(report)
        println(report)
    }

    private fun paidClassifier(): GigClassifier {
        val apiKey = ApiKey.of(
            System.getenv("ANTHROPIC_API_KEY") ?: error("scoring the billed classifier needs ANTHROPIC_API_KEY")
        )
        val http = httpClient(llmCallTimeout)
        return LlmGigClassifier(
            http,
            Chat.AnthropicAI(apiKey = apiKey, http = http, systemPrompt = SystemPrompt.of(scopedClassifierSystemPrompt)),
            readVerdict = ::gradedVerdict,
        )
    }

    private fun localClassifier(model: String): GigClassifier {
        val http = httpClient(ollamaCallTimeout)
        return LlmGigClassifier(
            http,
            Chat.Ollama(http, SystemPrompt.of(scopedClassifierSystemPrompt)),
            textModel = ModelName.of(model),
            visionModel = ModelName.of(model),
            readVerdict = ::gradedVerdict,
        )
    }
}

private fun confidenceReport(
    labelled: List<LabelledGig>,
    onText: List<LabelledGig>,
    results: List<Pair<String, Answers>>,
    modelVerdicts: Map<GigId, GigClassified>,
): String {
    val labelFor = onText.associateBy { it.gig.id }
    val offPage = onText.count { !it.canBeDerivedPurelyFromText }
    val lines = mutableListOf(
        "# What the labelled gigs say",
        "",
        "${labelled.size} labelled gig(s), ${onText.size} of them judged on page text and asked about here. " +
            "$offPage of those carry a label the page itself cannot support (canBeDerivedPurelyFromText = " +
            "false) and are inconclusive whatever a classifier answered, so they are left out of every count " +
            "and listed at the end: one called wrong measures the listing's silence, and one called right " +
            "is a guess that landed (ADR 13).",
        "",
        "**missing** is a gig labelled Metal that the classifier called Other - it never reaches the page, " +
            "and nothing downstream reports that it didn't. **wrongly shown** is one it called Metal that a " +
            "person calls Non-metal - it appears on the page, where it can at least be seen and overridden.",
        "",
    )

    results.forEach { (name, answers) ->
        val scored = scoredAgainstLabels(answers, labelFor)
        lines += "## $name"
        lines += ""
        lines += "| split | gigs | correct | missing | wrongly shown | Metal recall | Metal precision |"
        lines += "|---|---|---|---|---|---|---|"
        listOf<Pair<String, (LabelledGig) -> Boolean>>(
            "train" to { splitOf(it.gig) == Split.Train },
            "test" to { splitOf(it.gig) == Split.Test },
            "both" to { true },
        ).forEach { (label, inSplit) ->
            val rows = scored.filter { it.labelled.canBeDerivedPurelyFromText && inSplit(it.labelled) }
            val heldMetal = rows.count { it.labelled.genre == Genre.Metal }
            val givenMetal = rows.count { it.given == Genre.Metal }
            val found = rows.count { it.labelled.genre == Genre.Metal && it.correct }
            lines += "| $label | ${rows.size} | ${rows.count { it.correct }} (${percent(rows.count { it.correct }, rows.size)}) | " +
                "${rows.count { it.labelled.genre == Genre.Metal && it.given == Genre.Other }} | " +
                "${rows.count { it.given == Genre.Metal && it.labelled.genre == Genre.Other }} | " +
                "$found/$heldMetal | $found/$givenMetal |"
        }
        lines += ""

        // the log answers with a person's override wherever it holds one, so a gig somebody both
        // labelled and overrode agrees with its label for a reason no classifier earned
        val overridden = scored.count { it.source == ClassificationSource.User }
        if (overridden > 0) {
            lines += "${overridden} of these answer(s) are a person's override rather than a verdict a " +
                "classifier gave, scored against the same person's label."
            lines += ""
        }

        val unreachable = scored.filterNot { it.labelled.canBeDerivedPurelyFromText }
        if (unreachable.isNotEmpty()) {
            lines += "${unreachable.size} gig(s) whose page cannot carry the label are inconclusive - not counted above."
            lines += ""
        }

        // scored on the same rows the tables above use. The off-page rows are the hard ones and land
        // disproportionately in Low, so leaving them in flatters the gap between the two buckets
        val graded = scored.filter { it.confidence != null && it.labelled.canBeDerivedPurelyFromText }
        if (graded.isNotEmpty()) {
            lines += "| confidence | answers | correct | accuracy |"
            lines += "|---|---|---|---|"
            Confidence.entries.forEach { confidence ->
                val held = graded.filter { it.confidence == confidence }
                lines += "| $confidence | ${held.size} | ${held.count { it.correct }} | ${percent(held.count { it.correct }, held.size)} |"
            }
            lines += ""

            val offPageGraded = unreachable.filter { it.confidence != null }
            if (offPageGraded.isNotEmpty()) {
                val low = offPageGraded.count { it.confidence == Confidence.Low }
                lines += "Of ${offPageGraded.size} answer(s) about a page that cannot carry its label, $low said " +
                    "Low (${percent(low, offPageGraded.size)}), against " +
                    "${percent(graded.count { it.confidence == Confidence.Low }, graded.size)} of the rest."
                lines += ""
            }
        }
    }

    lines += inconclusive(labelled.filterNot { it.canBeDerivedPurelyFromText }, modelVerdicts)

    results.forEach { (name, answers) ->
        if (answers.failed.isNotEmpty()) {
            lines += "## $name had no answer for ${answers.failed.size} gig(s)"
            lines += ""
            lines += answers.failed.map { (gig, reason) -> "- **${gig.title}** - $reason" }
            lines += ""
        }
    }
    return lines.joinToString("\n")
}

// Every off-page row rather than only the ones asked about above: a page that said too little went
// to its poster, and whether the poster was what the model answered from is the question here.
private fun inconclusive(offPage: List<LabelledGig>, modelVerdicts: Map<GigId, GigClassified>): List<String> {
    if (offPage.isEmpty()) return emptyList()
    val verdicts = offPage.map { it to modelVerdicts[it.gig.id] }
    // a verdict recorded before the log said which evidence it was given says neither
    fun judgedOn(verdict: GigClassified?) = when (verdict?.useVision) {
        true -> "poster"
        false -> "text"
        null -> if (verdict == null) "-" else "not recorded"
    }
    val evidence = verdicts.groupingBy { (_, verdict) -> judgedOn(verdict) }.eachCount()
    return listOf(
        "## Inconclusive: ${offPage.size} labelled gig(s) whose page cannot carry the label",
        "",
        "What the log's own model answered, and what it was shown: " +
            "${evidence["poster"] ?: 0} judged on the poster, ${evidence["text"] ?: 0} on the page text, " +
            "${evidence["not recorded"] ?: 0} from before the log recorded which, and ${evidence["-"] ?: 0} " +
            "with no verdict of a model's in the log.",
        "",
        "| gig | venue | a person says | the model said | judged on | model |",
        "|---|---|---|---|---|---|",
    ) + verdicts.map { (labelled, verdict) ->
        "| ${labelled.gig.title.value.replace("|", "/")} | ${venueWithId(labelled.gig.id.venueId)} | ${labelled.genre} | " +
            "${verdict?.genre ?: "-"} | ${judgedOn(verdict)} | ${verdict?.llmModel ?: "-"} |"
    } + ""
}

// The model's own latest verdict for each gig, whatever a person later overrode it with: the log
// answers with the override, and the question an off-page row asks is what the model made of it.
private fun modelVerdictsIn(log: GigsLog): Map<GigId, GigClassified> =
    log.entries.filterIsInstance<GigClassified>()
        .filter { it.source == ClassificationSource.LLM }
        .groupBy { it.id }
        .mapValues { (_, verdicts) -> verdicts.maxBy { it.seq } }

private data class Scored(
    val labelled: LabelledGig,
    val given: Genre,
    val confidence: Confidence?,
    val source: ClassificationSource,
) {
    val correct get() = given == labelled.genre
}

private fun scoredAgainstLabels(answers: Answers, labelFor: Map<GigId, LabelledGig>) =
    answers.verdicts.mapNotNull { (id, verdict) ->
        labelFor[id]?.let { Scored(it, verdict.genre, verdict.confidence, verdict.source) }
    }

private fun percent(part: Int, whole: Int) = if (whole == 0) "n/a" else "${part * 100 / whole}%"
