# 10. A date is read per venue, only ever the start date, and a year the listing never writes is inferred

Accepted. Recorded 2026-08-25, describing the date handling across `scrape/venues`. Amended 2026-11-04: what this says of DHP describes a source ADR 14 retired. Amended 2026-11-15: Nambucca added. Amended 2026-11-26: Troxy added. Amended 2026-11-26: New River Studios added. Amended 2026-12-21: a counted year starts from the first card's month, not from today's year. Amended 2026-12-23: Union Chapel's site was rebuilt.

## Context

A gig is a night, and the date is the one field with no fallback: a wrong one puts the gig on the wrong day,
or a year out, and nothing about the gig looks wrong. Few listings write a date a parser would like. Half omit
the year, printing "Fri 21 Aug" with nothing on the page saying which year. Several write a run of nights as a
range with the year only on the end date. Ordinal suffixes are everywhere, comma placement is inconsistent
within one venue, and month abbreviation is inconsistent within one page.

## Decision

Each source parses its venue's format, quoted in the comment beside the pattern, and takes what the site gives
over what it prints:

- **Union Chapel** reads each event's `start_date`, an ISO date in the data its listing embeds (ADR 8), rather
  than parsing "Wed, 6 Jan 2027" on the card.
- **Windmill Brixton** reads the date from the event's path, Music Glue putting it at the front of every url,
  a card printing "Sun, Aug 16" with no year near it.
- **Paper Dress Vintage** reads the year off the `data-event-month` attribute wrapping each month's cards.
- **Squarespace venues** read `time.event-date`'s `datetime`.
- **Troxy** reads each card's `datetime`, which is the printed date with dashes for dots - `13-12-26`, day
  first and the year in two digits - rather than anything machine-shaped. Each gig's own page writes it out as
  `2026-12-13`, and the two agreed on all 32 gigs listed on 2026-11-26; the card's is the one read because the
  card is what lists the gig.
- **New River Studios** reads the day off its api's `start_date`, "2026-11-27 19:30:00". The site keeps its
  clock at UTC+0 the year round, an August night's `start_date` and `utc_start_date` both reading 19:30, so
  the time is the one the venue typed and the day needs no zone applied to it.

Where a source parses text the comment carries a real example: Dingwalls' inconsistent commas ("Wednesday 2nd
September 2026", "Tuesday, 8th September 2026", "Saturday 26th September, 2026 (Afternoon Show)"), Electric
Ballroom's yearless "Thursday 13th August", DHP's "Fri.14.Aug.26", Roundhouse's "Wed 12 Aug 26". Ordinal
suffixes are discarded everywhere.

**Only the start date is used** wherever a listing writes a range - Alexandra Palace, Eventim Apollo,
Roundhouse and The O2 all do.

Two shapes of missing year are inferred, both from the listing's own order, today settling only where a count
starts:

**A year counted forward.** Cart & Horses, Electric Ballroom, Islington Assembly Hall, The Lexington and
Nambucca print no year at all. Gigs are listed in date order, so the year increments as the listing crosses back into an
earlier month. At
Islington Assembly Hall the pages continue that order, so the count carries across pages rather than
restarting - the boundary falls mid-page-4.

The count starts at the first card, whose month is taken as the first such month no earlier than the month
before today's (`yearOfFirstListed`). A listing opening on "Fri 15 Jan" on 21 December is next January's, and
one still showing last night's gig on the first of a month is not put a year off. Until 2026-12-21 the count
started from today's year whatever the first card said, which holds only while the venue still has a gig left
this year: that morning Islington Assembly Hall's last gig of 2026 had been played, its listing opened on
January, and all 49 of its gigs were logged a year early and dropped off the published page.
`NothingSoonCheck` said so, as a note under the scrape.

The Lexington is the one listing that can check the count it made, and does: its cards print the weekday
("Sun 6th September · 7pm"), which the inferred year either lands on or does not. That closes the gap this
inference otherwise leaves - a listing that stops being in date order dates gigs a year out while looking
entirely ordinary - for the venue that writes enough down to close it. 16 January is a Saturday in 2027 and a
Friday in 2026, so a year counted wrong stops matching the card that carries it. The check is made only of the
gigs kept, a club night having been dropped before a date is built for it, though its month is still counted.

Nambucca's event pages do carry a full `startDate`, and the listing is read all the same: the tests replay one
recorded event page per host, so a date taken from the page would be that one page's date on every gig.

Dingwalls prints a year on all but the odd card ("Wednesday, 28th October" between two 2026 dates), so a
yearless card takes the year of the card before it, counted forward across a new year, and is checked against
the weekday it prints the same way.

**A year rolled back.** Alexandra Palace, Eventim Apollo and The O2 write a range's year once, on its end date,
which is wrong for a range crossing a calendar year: "11 Dec - 3 Jan 2027" starts in 2026, as does "Dec 28th -
Jan 3rd 2027". The start year is rolled back whenever the start month sorts after the end month. Nothing in the
listings crosses a new year today, which is exactly why it is handled here rather than noticed later.

Time zones are handled where a source gives a timestamp. Dice stamps every event in UTC however late the gig
is, so a door after midnight in London is a day early until read back in the event's own `timezone`. OVO
Arena's `"2026-09-02T18:30:00.0000000"` is a local time with no zone, and AMG's `"2026-08-11T00:00:00Z"`
likewise - the date is the whole of what is wanted.

Two quirks are recorded because they would look like typos. The O2 abbreviates a month except where the
abbreviation saves nothing: the arena writes "Jun" as "June" and "Jul" as "July" while every other month is
three letters, so both forms are tried. Eventim Apollo writes a single date's month in full and a range's
abbreviated.

Because little of this fails loudly - The Lexington's weekday being the exception - two checks exist for date
parsing alone (ADR 3): `CrowdedDayCheck` catches a parse that has *collapsed*, landing a listing on one day;
`NothingSoonCheck` catches one that has *drifted whole* - a year read off the wrong element, a month rolled on for every row - which moves a listing bodily
forward while leaving the dates spread and ordered, its only mark being that the listing no longer begins near
now. Reading a venue's "on sale soon" strip leaves the same mark.

## Consequences

The year inference depends on the listing staying in date order; a venue reordering its cards would date gigs a
year out, and `NothingSoonCheck` is what would say so - except at The Lexington, where the card's own weekday
says so first, and says it against the gig rather than against the listing. A multi-night run is one gig, dated from its first
night. A counted listing whose first gig is eleven months off is read as last month's, and one still showing a
gig from two months back as ten months ahead; neither has been seen. Every parser here is a venue-specific fact a redesign invalidates, and the quoted format is what a
reader checks against the live page.

## Alternatives rejected

**Parsing a human date where the site carries a machine one** - `data-chron` and `datetime` are the site's own
answer. **Inferring every year from today** - the listings reach eighteen months ahead at OVO and to June 2027 at
The Garage, so only the listing's order settles any card but the first. **Starting a count from today's year** -
it is right until the venue's last gig of the year has gone, and then wrong for every card until 1 January.
**Taking the year a range writes** - it is the end date's.
**Waiting for the new-year case** - it would be noticed as wrong dates on the published page.
