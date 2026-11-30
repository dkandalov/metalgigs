package metalgigs

import org.junit.jupiter.api.Assumptions.assumeTrue
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlin.test.Test

// An experiment rather than a check on this project's behaviour: it reads the real log and draws, for
// each day of its history, how many gigs the page held and how many upcoming gigs of any genre had been scraped,
// as bar charts in an HTML page. It reads events.ndjson from the project root, which the suite
// otherwise leaves alone, so it runs only when RENDERED_CHART is set.
class RenderedGigsChartExperiment {

    @Test
    fun `chart of rendered and scraped gigs per day`() {
        assumeTrue(System.getenv("RENDERED_CHART") != null, "set RENDERED_CHART=1 to run this experiment")

        val log = GigsLog(File("events.ndjson"))
        val rendered = renderedPerDay(log)
        val scraped = upcomingScrapedPerDay(log)

        val out = File("build/rendered-gigs-per-day.html")
        out.parentFile.mkdirs()
        out.writeText(chartPage(rendered.toJson(), scraped.toJson()))

        println("${rendered.size} rendered day(s), ${scraped.size} scrape day(s), ${scraped.lastValue()} upcoming gig(s) now, written to ${out.absolutePath}")
    }

    // Only the last render of each logical date counts: the others are the same page rendered again.
    private fun renderedPerDay(log: GigsLog) =
        log.entries.filterIsInstance<GigsRendered>()
            .sortedBy { it.seq }
            .groupBy { it.logicalDate }
            .mapValues { (_, renders) -> renders.last().gigCount }
            .toSortedMap()

    // The log replayed up to the end of each day: the gigs of any genre it then held, as currentGigs
    // reads them, whose date was that day or later. Compaction keeps a gig's first and last observation
    // only, so a date a venue moved and moved again is read off whichever of the two was in force.
    private fun upcomingScrapedPerDay(log: GigsLog): Map<LocalDate, Int> {
        val entries = log.entries.sortedBy { it.seq }
        val days = entries.filterIsInstance<GigObserved>().map { it.recordedAt.londonDate() }
        return generateSequence(days.min()) { it.plusDays(1) }
            .takeWhile { it <= days.max() }
            .associateWith { day -> upcomingOn(day, entries.filter { it.recordedAt.londonDate() <= day }) }
    }

    // The same reading of the log as GigsLog.currentGigs, over only the entries recorded by then.
    private fun upcomingOn(day: LocalDate, entries: List<LogEntry>): Int {
        val replacements = entries.filterIsInstance<GigReplaced>()
        val lastMentioned = replacements.flatMap { listOf(it.replaced to it.seq, it.by to it.seq) }.toMap()
        val replaced = replacements.filter { lastMentioned[it.replaced] == it.seq }.map { it.replaced }.toSet()
        val withdrawnAt = entries.filterIsInstance<GigWithdrawn>().associate { it.id to it.seq }
        return entries.filterIsInstance<GigObserved>()
            .groupBy { it.id }
            .values
            .map { observations -> observations.maxBy { it.seq } }
            .filterNot { it.id in replaced || it.seq < (withdrawnAt[it.id] ?: UNSEQUENCED) }
            .count { it.gig.date.value >= day }
    }
}

private fun Map<LocalDate, Int>.toJson() = entries.joinToString(",", "[", "]") { (day, count) -> """["$day",$count]""" }

private fun Map<LocalDate, Int>.lastValue() = values.last()

private fun Instant.londonDate(): LocalDate = atZone(ZoneId.of("Europe/London")).toLocalDate()

private fun chartPage(renderedJson: String, scrapedJson: String) = """
<!doctype html>
<html lang="en">
<head>
<meta charset="utf-8">
<title>Rendered and scraped gigs per day</title>
<style>
  :root { color-scheme: dark; }
  .viz-root {
    --surface-1: #1a1a19; --text-primary: #f0efec; --text-secondary: #c3c2b7; --text-muted: #8f8e86;
    --grid: #2e2e2c; --axis: #5a5953;
    --series-1: #3987e5; --series-2: #d95926;
  }
  html, body { margin: 0; background: #1a1a19; }
  .viz-root { background: var(--surface-1); color: var(--text-primary); min-height: 100vh;
    font: 14px/1.4 system-ui, -apple-system, sans-serif; padding: 32px; box-sizing: border-box; }
  h1 { font-size: 20px; margin: 0 0 4px; font-weight: 600; }
  h2 { font-size: 15px; margin: 32px 0 2px; font-weight: 600; display: flex; align-items: center; gap: 8px; }
  h2 i { width: 10px; height: 10px; border-radius: 2px; display: inline-block; }
  .sub { color: var(--text-secondary); margin: 0 0 16px; }
  .stats { display: flex; gap: 32px; margin: 16px 0 8px; }
  .stat b { display: block; font-size: 24px; font-weight: 600; }
  .stat span { color: var(--text-secondary); font-size: 12px; }
  .chart { position: relative; }
  svg { display: block; width: 100%; height: auto; overflow: visible; }
  .axis text { fill: var(--text-muted); font-size: 11px; }
  .grid line { stroke: var(--grid); stroke-width: 1; }
  .hit { fill: transparent; }
  .bar { transition: opacity .1s; pointer-events: none; }
  svg:has(.hit:hover) .bar { opacity: .45; }
  svg .hit:hover + .bar { opacity: 1; }
  .tip { position: absolute; pointer-events: none; background: var(--text-primary); color: var(--surface-1);
    padding: 6px 10px; border-radius: 6px; font-size: 12px; white-space: nowrap; opacity: 0;
    transform: translate(-50%, -100%); margin-top: -8px; }
  .tip b { font-size: 14px; }
  details { margin-top: 32px; color: var(--text-secondary); }
  table { border-collapse: collapse; margin-top: 8px; font-variant-numeric: tabular-nums; }
  td, th { padding: 2px 16px 2px 0; text-align: right; }
  td:first-child, th:first-child { text-align: left; }
</style>
</head>
<body>
<div class="viz-root">
  <h1>Gigs per day</h1>
  <p class="sub">From events.ndjson: what the page held on each day, and how many upcoming gigs of any genre had been scraped</p>

  <h2><i style="background: var(--series-1)"></i>Gigs on the page</h2>
  <p class="sub">Gig count of the last render for each logical date</p>
  <div class="stats" id="stats-rendered"></div>
  <div class="chart" id="chart-rendered"></div>

  <h2><i style="background: var(--series-2)"></i>Upcoming gigs scraped</h2>
  <p class="sub">Gigs of any genre the log held at the end of each day dated that day or later, leaving out those relisted at a new url or withdrawn</p>
  <div class="stats" id="stats-scraped"></div>
  <div class="chart" id="chart-scraped"></div>

  <details><summary>Table view</summary><table id="table"><tr><th>Date</th><th>On the page</th><th>Upcoming scraped</th></tr></table></details>
</div>
<script>
const rendered = $renderedJson;
const scraped = $scrapedJson;
const DAY = 86400000;
const toTime = d => Date.parse(d + "T00:00:00Z");
const fmt = t => new Date(t).toLocaleDateString("en-GB", { day: "numeric", month: "short", year: "numeric", timeZone: "UTC" });
const allTimes = [...rendered, ...scraped].map(r => toTime(r[0]));
const first = Math.min(...allTimes), last = Math.max(...allTimes);
const days = Math.round((last - first) / DAY) + 1;

function niceStep(max) {
  const p = Math.pow(10, Math.floor(Math.log10(max))), f = max / p;
  return f < 2 ? p / 5 : f < 5 ? p / 2 : p;
}

function stats(id, items) {
  document.getElementById(id).innerHTML = items.map(([v, l]) => '<div class="stat"><b>' + v + '</b><span>' + l + '</span></div>').join("");
}

function panel(id, rows, color, unit) {
  const byTime = new Map(rows.map(([d, c], i) => [toTime(d), [c, i > 0 ? rows[i - 1][1] : null]]));
  const max = Math.max(...rows.map(r => r[1]));
  const W = Math.max(720, Math.min(1400, days * 10)), H = 280, m = { top: 12, right: 8, bottom: 28, left: 48 };
  const iw = W - m.left - m.right, ih = H - m.top - m.bottom;
  const step = iw / days, barW = Math.max(1, Math.min(24, step - 2));
  const tick = niceStep(max), yMax = Math.ceil(max / tick) * tick;
  const y = v => m.top + ih - v / yMax * ih;

  let html = '<g class="grid">';
  for (let v = tick; v <= yMax; v += tick) html += '<line x1="' + m.left + '" x2="' + (W - m.right) + '" y1="' + y(v) + '" y2="' + y(v) + '"/>';
  html += '</g><g class="axis">';
  for (let v = 0; v <= yMax; v += tick) html += '<text x="' + (m.left - 8) + '" y="' + (y(v) + 4) + '" text-anchor="end">' + v.toLocaleString("en-GB") + '</text>';
  let lastMonth = "";
  for (let i = 0; i < days; i++) {
    const d = new Date(first + i * DAY);
    const month = d.toLocaleDateString("en-GB", { month: "short", year: "2-digit", timeZone: "UTC" });
    if (month !== lastMonth && (d.getUTCDate() <= 7 || i === 0)) {
      html += '<text x="' + (m.left + i * step + step / 2) + '" y="' + (H - 8) + '">' + month + '</text>';
      lastMonth = month;
    }
  }
  html += '</g><g>';
  for (let i = 0; i < days; i++) {
    const t = first + i * DAY, entry = byTime.get(t);
    if (!entry) continue;
    const c = entry[0], x = m.left + i * step + (step - barW) / 2, top = y(c), h = m.top + ih - top, r = Math.min(4, barW / 2, h);
    html += '<rect class="hit" data-t="' + t + '" x="' + (m.left + i * step) + '" y="' + m.top + '" width="' + step + '" height="' + ih + '"/>';
    html += '<path class="bar" fill="' + color + '" d="M' + x + ',' + (top + h) + 'V' + (top + r) + 'Q' + x + ',' + top + ' ' + (x + r) + ',' + top +
      'H' + (x + barW - r) + 'Q' + (x + barW) + ',' + top + ' ' + (x + barW) + ',' + (top + r) + 'V' + (top + h) + 'Z"/>';
  }
  html += '</g><line x1="' + m.left + '" x2="' + (W - m.right) + '" y1="' + (m.top + ih) + '" y2="' + (m.top + ih) + '" stroke="var(--axis)"/>';

  const chart = document.getElementById(id);
  chart.innerHTML = '<svg viewBox="0 0 ' + W + ' ' + H + '">' + html + '</svg><div class="tip"></div>';
  const svg = chart.querySelector("svg"), tip = chart.querySelector(".tip");
  svg.addEventListener("mousemove", e => {
    const hit = e.target.closest(".hit");
    if (!hit) { tip.style.opacity = 0; return; }
    const t = +hit.dataset.t, [c, p] = byTime.get(t);
    const delta = p === null ? "" : " · " + (c - p >= 0 ? "+" : "") + (c - p) + " vs previous";
    tip.innerHTML = fmt(t) + "<br><b>" + c.toLocaleString("en-GB") + "</b> " + unit + delta;
    const box = chart.getBoundingClientRect(), bar = hit.nextSibling.getBoundingClientRect();
    tip.style.left = (bar.left + bar.width / 2 - box.left) + "px";
    tip.style.top = (bar.top - box.top) + "px";
    tip.style.opacity = 1;
  });
  svg.addEventListener("mouseleave", () => tip.style.opacity = 0);
}

const rc = rendered.map(r => r[1]), sc = scraped.map(r => r[1]);
stats("stats-rendered", [
  [rc[rc.length - 1], "latest (" + fmt(toTime(rendered[rendered.length - 1][0])) + ")"],
  [Math.max(...rc), "peak"],
  [Math.min(...rc), "lowest"],
  [rendered.length, "days rendered"],
]);
stats("stats-scraped", [
  [sc[sc.length - 1].toLocaleString("en-GB"), "latest (" + fmt(toTime(scraped[scraped.length - 1][0])) + ")"],
  [Math.max(...sc).toLocaleString("en-GB"), "peak"],
  [Math.round(rc[rc.length - 1] / sc[sc.length - 1] * 100) + "%", "of them on the page today"],
]);
panel("chart-rendered", rendered, "var(--series-1)", "gigs on the page");
panel("chart-scraped", scraped, "var(--series-2)", "upcoming gigs scraped");

const renderedAt = new Map(rendered), scrapedAt = new Map(scraped);
const rows = [];
for (let i = 0; i < days; i++) {
  const d = new Date(first + i * DAY).toISOString().slice(0, 10);
  if (renderedAt.has(d) || scrapedAt.has(d)) rows.push("<tr><td>" + d + "</td><td>" + (renderedAt.get(d) ?? "–") + "</td><td>" + (scrapedAt.get(d)?.toLocaleString("en-GB") ?? "–") + "</td></tr>");
}
document.getElementById("table").insertAdjacentHTML("beforeend", rows.reverse().join(""));
</script>
</body>
</html>
""".trimIndent()
