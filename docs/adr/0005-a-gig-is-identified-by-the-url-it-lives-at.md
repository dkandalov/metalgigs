# 5. A gig is identified by the url it lives at, and a venue that moves one is paired as the listing is read

Accepted. Recorded 2026-08-25, describing `GigCorrection.kt` and the url each source builds. Amended
2026-09-17: the url is asked about before a replacement is looked for, the gate having lost real moves. Amended
2026-09-22: a still-served url is paired with a gig that night under the very same title. Amended 2026-09-22: AMG takes
Gigantic's ticket over any other. Amended 2026-11-04: AltTickets replaced DHP (ADR 14). Amended 2026-11-22: a
source can read a page served with a 200 as the venue saying not found. Amended 2026-11-22: a night a venue lists
twice under one title is paired while both urls are still listed. Amended 2026-11-28: so is one listed twice under
a rewritten title, where its picture was uploaded again. Amended 2026-11-28: a deleted page nothing
stands in for is recorded as withdrawn. Amended 2027-01-01: a night on the page twice under one description
is named, and nothing is paired.

## Context

Nothing upstream gives a gig an identifier we did not derive ourselves (ADR 1), so a gig is identified by
where it lives. That works until a venue edits a gig it has published: both Cart and Horses and dice.fm
build a url out of the title, so swapping in a support act moves the gig, and the log then holds one night
twice. Only the run that first misses the old url can tell - by the next one the old gig is no longer
current and there is nothing left to compare. Several sources have no per-gig url at all, or several that
would each do.

## Decision

### Choosing the url

| Source | Takes | Because |
| --- | --- | --- |
| Dice | the url dice.fm redirects to | it serves event pages under a perm_name prefixed with a short code of its own (`2wqb7p-its-never-over-…`) and answers the bare perm_name with a 308; no API hands the prefix out, so taking the listed perm_name would move every gig to a url dice.fm does not serve. A perm_name dice.fm answers with a 404 instead is taken under the event's `hash` from the partner API, once dice.fm serves that url (one of Strongroom's 23 events on 2026-11-19, five of them minutes later). The short `link.dice.fm` ticketing link is opaque and reused |
| AMG | the ticket url up to its `?` | no per-gig page exists; one gig lists several tickets whose urls differ by marketing params in an unstable order, so identity would keep changing. Stripping leaves the platform's event id, stable and still a working link |
| AMG | the *first ticket that has* a link | a ticket entry exists before its link does - ADÉLA at O2 Academy Brixton listed two entries with url `""` ahead of the branded one, and neither `isVisible` nor `ticketStatus` separates them: the blank ones were visible and on sale |
| AMG | Gigantic's ticket over any other | the tickets' order is not stable: Beast In Black at O2 Forum Kentish Town listed Gigantic and Ticketmaster first in turn, moving the gig at every swap. Preferring Ticketmaster, AMG's main platform, would have moved the fewest gigs already logged; Gigantic was chosen anyway, the gigs it moves being paired once as a still-served url under an identical title |
| OVO Arena | the page url plus the date as a fragment | a run of nights is one event page listed once per night (André Rieu's two September nights share one). Appended to every gig, not only collisions: doing it on collision would rewrite the url of a gig already logged the day a second night is announced |
| The Dev | the venue's Facebook page plus the night | there is no per-gig page, and the Instagram post is superseded every month where the page is not. The fragment is the date alone because the only other thing a flyer gig carries is a title a model read off a picture, and it reads the same bill differently between runs - a promoter's name prefixed, a colon added, a support act misread - each of which minted a second gig on that night while the title was in the url (ADR 11) |
| AltTickets | the `url` in the listing's JSON-LD | a sold-out or not-yet-on-sale card links to `#`, so the JSON-LD is the only thing naming every gig's page. The url ends in the door time, so a changed time moves the gig: Messa went from `...-19-00` to `...-18-00` by 2026-11-04, and the old url answers a 301 naming the new one |

Each is checked against that venue's prefixes by `gigUrlFrom` (ADR 2).

### Pairing a gig its venue has moved

`replacementsIn` decides, as the listing is read, what this run says about a gig the log holds and it no
longer carries. `MissingGig` records it: **`MovedTo`** - the venue redirects, an answer rather than a guess;
**`Gone`** - the page is deleted, though a gig cancelled outright looks identical, so a candidate is still
needed; **`Live`** - the page is still served, so whatever it is, it has not moved - unless that night is listed under
the very same title, which is a move made by a url that was never the venue's own page.

A redirected url is followed to its target and needs nothing else. A deleted url names nothing, so a gig on
the same night that looks like the missing one stands in - the edits that move a url are small, an added
support band or a settled festival name. Nor does a redirect to something the venue isn't listing as a gig -
its "what's on" page - so that falls back to the same look-alike. Cart and Horses moved The Heretic Order from
event 547967 to 602480 and back, answering 602480 with a 302 to `/news-offers-events/`; read as no answer,
602480 stayed current, 547967 stayed replaced by it, and the page linked to the url the venue had left until
the night itself, 2026-12-04.

**The url is asked about first, before anything like the gig is looked for.** A redirect names where the gig
went and `byUrl` resolves it, so similarity has no part in that answer and gating the request on it only lost
real moves. Retsu at Helgi's gained two supports and scored 0.2; Cart and Horses' STONED STATUE(S) scored 0.08
with its poster replaced; both old urls were answering with a redirect nobody asked for, and both nights stood
on the page as two gigs. Similarity survives where a candidate still has to be guessed, inside the `Gone` branch.

What that costs is a request per gig a venue has stopped listing, repeated every run for the ones it neither
pairs nor withdraws, since a run that does neither records nothing. Read against what a run already spends: on 2026-09-17 the
log held 1288 future gigs at the 20 of 36 venues whose sources fetch a page per gig for its description, so the
ask is a rounding error against traffic the run makes anyway.

Looking alike means the titles share enough words *or* the posters match; either arm alone misses a real
move, Signature Brew's LOLA (AUS) returning with a picture Dice re-uploaded two days later, and Cart and
Horses' relisting scoring 0.44 while keeping its poster. Similarity is over a title's words rather than its
characters, so the edit counts once however long it is and "LOLA (AUS) | London" reads as the same gig as
"LOLA (AUS) + Lucky Hit | London". Words of two characters or fewer are dropped - every second title has an
"at", a "the" or a "+". The threshold is ADR 4's.

A `Live` answer speaks for the gig only where the url is the venue's own page. AMG's is a ticket platform's
(a ticket's link, above), and when Ticketmaster's ticket was listed ahead of Gigantic's, O2
Forum Kentish Town's Beast In Black moved while Gigantic went on serving the old page, and the night stood on
the page twice. So a still-served url is paired too, but only with a gig that night under the *identical*
title - no similarity, which Union Chapel's matinee and evening sittings would pass. What this gives up is a
venue that drops one of two sittings titled the same and keeps the other; none has been seen.

`missingGigSays` asks the *old url itself* rather than the listing, so a venue keeping the page up answers
for itself. A redirect is followed no further than its own `Location` - the point is where the venue says
the gig went, not what is served there - and that `Location` is resolved against the url asked about, since
half are relative: dice.fm answers with the whole url, Cart and Horses with `/news-offers-events/…`. The
request carries a browser User-Agent, several venues answering without one with a 403.

**A status is not the only way a venue says a page is gone.** Music Glue, which serves Windmill Brixton's
site, answers a url it has dropped with a 200: the site's nav, mailing-list form and socials around
`<div class="EmptySection NotFound">` where the event would be. Read by status that is `Live`, and a rewritten
bill is never the identical title a `Live` answer needs. So a source may say what its venue's not-found page
looks like (`GigsSource.saysNotFound`, no page by default), and a page served successfully that it reads so is
`Gone`, which still needs a look-alike on that night before anything is paired. The block is matched where it
is present rather than the event's markup where it is absent, so a theme that renames either leaves the answer
at `Live`, as it was, rather than reading every gig Windmill stops listing as deleted. On 2026-11-22 four
nights stood in the log twice this way, one of them on the page - Hyperdense, Rampressure, Doubt Point, moved
when Neuro Placid joined the bill - scoring 0.50, 0.50, 0.63 and 0.67 against the gig that replaced each.

### Withdrawing a gig its venue deleted

A `Gone` answer with no look-alike that night used to say nothing, and the gig stayed current - asked about
again every run, and printed on the page as a link to a 404 until its night had passed. The Black Heart
deleted KID BOOKIE's 29 November page some time after 2026-09-18, the last run to see it listed, and listed
nothing else that night; it was on the page ten weeks later.

So the venue deleting a page with nothing standing in for it is recorded as `GigWithdrawn`, and
`currentGigs` leaves the gig out from then on (ADR 1). A deleted page is the venue's own statement,
as a redirect is, and is taken from the same request, which is now asked once rather than every run.
Whether the gig was cancelled or moved somewhere this source cannot see makes no difference to the page:
neither is a gig at that url.

Only `Gone` withdraws. A page still served is the venue not saying the gig is off, and a redirect to
something it does not list as a gig - its "what's on" page, next year's festival - points away from the gig
rather than deleting it; neither is withdrawn, though the redirect is paired where a look-alike is listed that
night, and both are otherwise left as they were, current and asked about again. A venue whose listing
failed or was withheld asks nothing, so a broken listing withdraws nothing either. Nor is tonight's gig
withdrawn, though it is still paired: a venue may drop the night's show from its listing on the day, and a
gig that has a few hours left on the page costs less than one taken off it while the doors are open. What this gives up is a
gig a venue's site answers a 404 for by mistake on one run: it is off the page until the venue lists it
again, when it is observed afresh and is current once more.

### Pairing a night its venue lists twice

Everything above starts from a url the venue has stopped listing. Cart and Horses published two December
nights again on 2026-11-17 under new event numbers - 547967 again as 602480, 503070 again as 602483 - each
with a new poster and new copy, and went on listing the old ones. Neither url of a pair was ever missing, so
nothing was asked and both nights stood on the page twice.

So two gigs a venue lists on one night under the *identical* title are one gig, and `replacementsIn` pairs
them before it looks at anything missing. Identical for the reason a `Live` answer needs it: similarity would
pass every pair of sittings (ADR 4), and no two sittings in the log share a title. The copy kept is the one the
log saw last - one it has never seen over one it holds, and of two it holds the later, which `currentGigs`
says by handing its gigs over in the order it first saw them. That is the venue's newer statement of the
night, and it is the direction every other replacement runs in, so the genre and the first sighting carry
over as they do for a move.

The venue goes on listing the older url for as long as it likes, and to the log that url is no longer a
current gig - so read again it would look like one never seen, be observed afresh on every run, and on the
next be taken for the *newer* of the pair. `withoutReplacedCopies` therefore drops, as the listing is read, a
gig the log holds as replaced by another that listing still carries, directly or through the urls between.
Only while the replacement is listed: AMG moving a gig back to a url it had left lists that url alone, and
it has to be read to be paired the other way.

### Pairing a night its venue lists twice under a rewritten title

Cart and Horses relisted Ronnie Rising's 15 January night on 2026-11-27 as 605816, "RONNIE RISING - RAINBOW/
DIO/ SABBATH Tribute - Sweden", beside 603392's "RONNIE RISING · A TRIBUTE TO RONNIE JAMES DIO", with new copy
and the poster uploaded again under a new url. The titles share 0.50 of their words, so the identical title
above missed it, and both stood on the page.

Similarity alone would pass every pair of sittings (ADR 4), but the poster tells them apart the other way
round from how it was first expected to. Matching poster urls finds the sittings - each of the seven
look-alike pairs of separate events in the log on 2026-11-28 shared one url - and misses the relistings, all
three of Cart and Horses' (Ronnie Rising, The Stiffmeisters, Atomic Rooster) having a url of their own. Behind
those urls was one picture each time: identical pixels, in two of the three not identical bytes, the upload
having been re-encoded. So two gigs a venue lists on one night are also one gig when their titles look alike
by the `Gone` branch's 0.4 *and* their posters are different urls to the same pixels. The copy kept is the one
the log saw last, as for an identical title, and `withoutReplacedCopies` drops the older url thereafter.

Pixels are compared, not bytes, by ImageMagick, and exactly, every re-upload seen being exact. The pictures come
from the download cache, filled for these urls a few steps later anyway, so a pair asked about costs at most the
two downloads that run was going to make. A picture that won't download says nothing is the same. The title is
asked first and the picture last, so a night of unrelated gigs downloads nothing.

What this gives up is a venue uploading one generic picture afresh for each of two different gigs on one night
under titles sharing 0.4 of their words; none has been seen. What it still misses is a relisting whose poster
url did not change - O2 venues' Kodaline and Satinder Sartaaj, The Underworld's Booze and Glory weekend beside
its Saturday ticket - which looks exactly like a sitting.

### Saying where the log and the listing still disagree

Every rule above was added after a wrong card was found by reading the page: a night shown twice, or a link
to a url the venue had left. Each taught pairing one more thing a venue does, and none could be the last.
What they had in common is that, once a run had logged all it concluded, the log's current gigs for a venue
were not what that venue listed. So each run that read a venue's listing compares the two, after the log has
taken this run's observations, replacements and withdrawals, and names what is left in that venue's problems:
a gig on the page the venue no longer lists, and a gig the venue lists the log doesn't hold. Venues that
failed or were withheld are compared with nothing. Neither side changes the log; it says what no rule
accounted for, whatever the venue did. Cart and Horses' Heretic Order would have been named on 2026-12-02 and
every run after, both ways round - 602480 on the page and no longer listed, 547967 listed and held as
replaced - where it was found by reading the page on the night itself.

The first half reads the gigs on the page, settled Metal, rather than every gig held. A forced scrape of every
venue on 2026-12-04 found 23 held gigs their venues no longer listed and one of them on the page, New Cross
Inn's Soulsick, its pit.live page still served. Ten of the rest were AMG gigs whose ticket sales had closed,
which its source skips on purpose, and five The Grace's from before it was read from AltTickets; said again
every run, they would teach whoever reads the column to skip it. Tonight's gig is left out of that half for
the reason it is never withdrawn. The second half is read from every gig held, since a gig a venue lists is
always logged and one the log won't hold is a replacement standing where it shouldn't.

A third thing is named from the page alone: a night it shows twice. Nambucca published its 2027-03-20 night
again on 2026-12-01 as "Fallen Rituals, Nambucca London, 20/3/27" beside "Fallen Rituals Tour" and went on
listing both - titles sharing exactly 0.40 of their words, under two different pictures, so neither rule for
a night listed twice saw it. The two descriptions differ by one opening sentence. So two gigs on the page for
one night with a poster url each, the shorter description nearly all found in the longer (ADR 4), are named
as one night shown twice. The poster is what keeps sittings out, as it does above: a matinee and its evening
share 0.88 to 1.00 of their copy and one poster url. The title is not asked: seven pairs of one gig under two urls share 0.9 of
their copy and under 0.4 of their titles. It is said rather than paired because one such night has been seen, and it
is settled by hand: a genre override takes one of the two off the page and the line stops. Cart and Horses'
relistings rewrote their copy (0.06 to 0.34 shared), so this finds nothing the picture rule does.

## Consequences

A venue that renames a gig past recognition is paired now, and one that moves it to another night is too if it
redirects; one that deletes it is withdrawn. What is still out of reach is a venue that neither redirects nor deletes, and whose page for a
dropped url no source has been taught to read. Windmill Brixton was recorded here as that venue - it stops
listing a gig and its url goes on answering 200 - and accounted for five of the eleven nights the log held
twice on 2026-09-17; what those urls were serving was not looked at then, and in November it was a not-found
page. The Dev had no per-gig page to ask at all, and its two nights were settled instead by taking the title
out of its url (ADR 11). Whether any other venue answers a dropped url this way has not been checked. The
pairing must happen while the listing is read, which is why it is recorded as `GigReplaced` (ADR 1). And a
gig's identity depends on a redirect Dice serves.

## Alternatives rejected

**Similarity alone** - real sittings and ticket types score at or above real moves (ADR 4). **Following the
redirect chain to what is served** - `Location` is the venue's own statement. **The listed Dice perm_name** - not a page.
**The whole AMG ticket url, or its first ticket** - unstable params; the first ticket often has no link.
**OVO's date only on collision** - it rewrites an already-logged url.
