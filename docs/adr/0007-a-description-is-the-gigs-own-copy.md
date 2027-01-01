# 7. A description is the gig's own copy, scoped per venue, and cut by wording where markup will not do

Accepted. Recorded 2026-08-25, describing the `eventPageContent` of every source under `scrape/venues`. Amended 2026-11-04: AltTickets replaced DHP (ADR 14). Amended 2026-11-25: The Lexington's site was redesigned. Amended 2026-11-26: Troxy added. Amended 2026-11-26: EartH added. Amended 2026-11-26: New River Studios added. Amended 2026-12-15: The O2's copy block is optional, and OVO Arena's taken to be. Amended 2026-12-16: AltTickets strips a sold out gig's page. Amended 2026-12-23: Union Chapel's site was rebuilt. Amended 2027-01-01: a Fiddler's Elbow card with no excerpt prints its body.

## Context

Nothing renders a description; it exists to tell the classifier what kind of gig this is. That makes its
failure quiet - a description half the venue's nav still classifies, just worse, and nobody sees it. Taking a
whole page's text gets that every time: the page around the copy is the nav, footer, mailing-list form,
cookie notice, address, age policy, door times, prices, calendar links, and often a rail of *other gigs'
titles*. On a listing whose promoter wrote a sentence, that furniture is most of the text - and the same on
every page of that venue, which is what `ContaminationCheck` measures (ADR 3).

## Decision

Every source scopes its own `eventPageContent` to the block the promoter writes, the comment recording what
was in the way. Only a selector that matched nothing says `null`, which is the one thing a source can tell
about itself: `selectOrNull`'s cut returns `String`, so a match cannot be reported as nothing found. `""` is
a page that said nothing, one that was all furniture this venue cuts, or one with no copy block at all -
which is why a venue whose block is optional is scoped to the container holding it rather than to the block:
See Tickets renders no narratives section whatever on a listing whose promoter wrote nothing, 3 of the 8 Bush
Hall pages sampled on 2026-09-05, and scoping to the section itself would fail the venue's whole listing over
the gigs it books without copy.

| Venue | Taken | What was in the way |
| --- | --- | --- |
| Cart & Horses | `.page_header, .page_content_inner` | Useyourlocal scopes an event page to nothing, so opening times, address and socials reach every gig |
| Roundhouse | `.event-hero__heading-wrapper, section.event-about` less two blocks | the related-events carousel sits *inside* it, as does a card carrying 142 words of booking schedule, digital-ticket notice and restoration levy |
| Electric Brixton | `.event-context` | door times, price, age and ID policy, a mailing-list form, the footer |
| Windmill Brixton | `.EventDetailDescription` | the one block the promoter writes |
| The O2 | `.event_description` of `div.content_item.textarea` | the site's nav, its own venue furniture and a mailing-list form surround the one block the promoter writes. The block is optional - Don Toliver's rescheduled night kept its "Event Details" heading with nothing under it, which failed the arena's whole listing on every scrape from 2026-12-11 to 2026-12-15 - so the copy is taken from the container holding the heading |
| OVO Arena | `.event_description` of `.event_detail` | door times and ticket links above, then age policy, an AXS transfer notice, travel warnings about whatever is on at the stadium next door - none of it about the act, and on a short listing far longer than the copy. The template is The O2's, so the block is taken as optional here too, though no page had been seen without one by 2026-12-15: its "Event Details" heading sits loose beside the block rather than in a container of its own, so the event's whole block is what the copy is taken from |
| Alexandra Palace | `.ap_text_block, #key-information` | `#event_content` also holds a sidebar of Buy Tickets / FAQs / Accessibility repeated on every page |
| Eventim Apollo | `.event-hero .variable-color.mt-sm` | the one hero element belonging to the gig; measured 82 to 1343 characters |
| Squarespace | `.eventitem-column-content` less its button blocks | `article.eventitem` holds the date twice over, the postal address, Calendar and ICS links - longer than some blurbs; inside the column, a ticket button ("buy tickets" at The Black Heart, "TICKETS" at The Dome) is the whole text of a page whose promoter wrote nothing, so two such gigs carried one description word for word (2026-09-15) |
| AltTickets | what follows `Event Information` in `.information.venue article`, plus the `Performing Artist(s)` block | the same article goes on to the ticket limit, the venue's address, its accessibility policy and how to claim a companion ticket, as bare text nodes among the headings, so the copy is walked node by node and stops at the bill or the address. A gig not on sale has no such article, and says "This event is not on sale yet" instead. Nor has one whose tickets have gone, on the night of the show or the day before, which failed The Garage's listing on four scrapes and Oslo Hackney's on two between 2026-12-05 and 2026-12-13. The one such page kept, Boston Manor's on 2026-12-13, held the heading and a "Sold Out" banner in `.tickets` where the tickets were, so any banner there is read as a page that said nothing, whatever it says. A url whose gig has gone answers 200 with "Sorry, we couldn't find the event you were looking for" and neither of these, and is still no copy found |
| The Underworld | `article.event` less its footer | the sitewide "other events" widget |
| Union Chapel | the copy column's blocks up to the first venue heading, plus the "When" box beside it | see below |
| Scala | the lineup header box plus everything after "About &lt;artist&gt;" | see below |
| Bush Hall | the event detail column, cut to its narratives section | See Tickets fills the same column with price rows, a low-income ticket FAQ, an accessibility link and the basket; the section's own header ("More information about X tickets") is See Tickets' words rather than the gig's |
| The Lexington | the stage times and `.event-desc` of `.event-details` | the date and price sit in `.info-rows`, the ticket link in `.btn-row`, the venue's 18+ line in `.id-note`, and every page closes with a rail of its next five nights, other gigs' titles among them. The copy block is taken from the container holding it, the stage times beside it being rendered only where there are some |
| Nambucca | `[itemprop=description]` | the date, address and ticket button sit in their own blocks beside it, and nothing but the promoter's copy is inside |
| Troxy | `#event-description` less its "Please Note:" paragraph and `#read-more` | every page closes its copy on the ticket terms - an age, a per-household limit, sometimes fixed-tier pricing - in 18 wordings across the 32 pages read on 2026-11-26, and on the link that unfolds the copy; one page, Kings Of Gaana's, held the terms alone |
| EartH | Dice's `raw_description` less the venue's own lines | the venue opens a listing on its room ("This event will take place in EartH Theatre.") and closes it on its access FAQ and a paragraph about its free studios - 48, 46 and 46 of the 51 gigs listed on 2026-11-26, one of them on a restoration levy too - each a line of its own around the promoter's copy; four gigs say nothing else, and with the lines left in `validateGigs` withheld the whole listing as mostly shared text |
| Dingwalls | `.elementor-location-single` | |
| Paper Dress Vintage | `.event__content` | |

Where markup cannot tell the difference, the cut is **by wording**:

- **The Underworld** and **Electric Ballroom** print a standard age policy as a sibling paragraph of the
  blurb, most of the text on a thin listing. Matched as typed - "This is a 14+ event" and "This event is a
  14+ event"; "Please note this show is 14+", "Strictly 18+ / physical photo ID required at entry", "Proof of
  age is required at entry".
- **Islington Assembly Hall** closes every listing with ticket terms and a £1.50 Venue Levy, about 470
  characters - the entire description where the promoter wrote nothing. They are sibling paragraphs in one
  wysiwyg block, the usual leading asterisk sometimes missing. Its "Support the Supports" campaign is a
  third, 403 characters word for word on 12 of 18 listings as of 2026-08-28 and half the text on the
  thinnest; the log dates its arrival, 45 of 74 gigs changing by that paragraph alone. The "Presented by
  &lt;promoter&gt;" line is kept: it names who booked the show, the one thing some listings say beyond
  boilerplate.
- **Union Chapel** has copy and venue sections as flat siblings, told apart only by each heading. Across six
  listings everything from "Book For A Pre-Show Dinner" on is the same ~1,850 characters of cafe, bar and
  access policy, longer than most gigs' copy. Remaining ticketing instructions sit *among* the copy, so they
  go line by line. The site rebuilt by 2026-12-23 kept that copy as it was typed, in a column of `#info`
  beside an aside, and the venue's part now opens with "Margins Early Dinners Info" on some pages and "Please
  note that Margins will not be running before this event" on others. The aside's "When" box - date, doors,
  curfew, age - stands where the sidebar did; its Accessibility box was the same one line on each page read. The
  column is taken rather than the block inside it, so a page whose promoter wrote nothing reads as blank
  rather than as a selector that stopped matching.
- **Scala** leads with ticketing and access furniture and closes with calendar links; the copy follows the
  "About" heading on every listing read. Its date line goes with the furniture - the date is already a field,
  and as prose only reads as a second date.
- **Roundhouse** filters its url to `type=event`, dropping youth-programme courses that share 145 words of
  access and bursary copy embedded in each course's own text block - unscopeable.
- **Electric Ballroom** drops Bongo's Bingo, a club night rather than a gig, by the promoter's own ticket
  host on the card - the only cards linking there, three of the 106 events listed on 2026-08-28, one with an
  empty copy block. The title will not do it: the venue types Bongo's with U+2019, and each special is
  titled differently.
- **The Lexington** takes only the cards the venue labels "Gig", 74 of the 97 listed on 2026-11-25, which
  needs neither a name nor a ticket host to recognise. Its club nights - White Heat, Pop Never Dies and the
  rest, 15 of them - are labelled "Club", and 8 carry no label at all: the Monday pop quiz seven times and a
  free DJ night. Its own "Gigs" and "Clubs" filters are not what does it: before the redesign of 2026-11 the
  club filter answered 14 of 17 club nights, so only the unfiltered listing is known to be complete.
- **The Lexington** reads copy that says only that the act plays live - "live", "play live", "Mary
  Middlefield plays live", 12 of the 83 gigs listed on 2026-09-06 - as no copy at all. It says nothing the
  title does not, and two pairs of unrelated acts carry it word for word, so taken as a description it is one
  gig's text on another, which withheld the venue's whole listing the first time it was scraped. The literal
  "plays live" is what identifies it, so an act whose copy merely ends on the word ("They are incredible live")
  keeps it.
- **Signature Brew Haggerston** drops Comedy Incorporated, a stand-up night rather than a gig, by the name
  Dice lists it under - seven of the 45 events there on 2026-08-29, five titled with the promoter's name
  alone and two subtitled "Killer 10s". The title does it here where it will not at Electric Ballroom: the
  name is in every one of them, in ASCII, and no band shares it.

Three sources decode before the text is text: **New Cross Inn** renders client-side through Alpine.js, the
markup sitting in an `x-html` attribute as a JavaScript string literal whose every escape JSON has too, so
the JSON parser decodes it and the result is parsed for its text (the meta description is no substitute - it
is "Buy tickets for X live at Y" every time); **Squarespace** is handed an embed's fallback markup
html-escaped, so `text()` yields a visible `<a href=…>Grieve by Morag Tong</a>`, re-parsed to keep what the
link says and drop the tags; **AMG** serves the promoter's copy as HTML in the listing API.

**The Squarespace copy keeps its lines.** `text()` flattens every block boundary to a space, which serves the
classifier and loses what a bill's acts are told apart by: "WARPSTORMER BIRDWITCH" is two acts and "ISHTAR
TERRA" is one, and flattened they read alike. So the boundaries - block elements and `<br>` - are marked with
U+241E, a character no promoter types, before `text()` is called and cut into lines afterwards. Nothing else
about the text changes: the same characters in the same order, and blank lines dropped. It is what lets
`WithBilledGuests` (ADR 6) read The Black Heart's bill off the copy rather than fetching the event page a
second time and carrying a second copy of the Squarespace selector to read it with.

Where a source has a better description than the event page it takes it and saves the request: **Dice** takes
`rawDescription`, the venue's own copy, not the sibling `description` that appends Dice's footer ("Presented
by …", "This is an 18+ event"); **The Fiddler's Elbow** leaves event pages empty and puts everything in the
listing excerpt - or, for an event given none, the body its card prints in the excerpt's place, empty on the
one such card of the six listed on 2027-01-01 - the one description read off a listing, so its failure names
that; **AMG** carries copy in
the listing call; **New River Studios'** events api carries each event's `description` as the markup the
promoter typed, read as its text - 47 to 7212 characters across the 47 events of August to November 2026, none
blank, and nothing of the venue's own repeated across the 11 listed on 2026-11-26. **AMG** also synthesises one where there is none - 32 of the 334 events those venues listed
as of 2026-08-17 - from acts and genres, which is exactly what a description is for here, acts left in the
API's headliner-first order. A cancelled show has its copy replaced by AMG's standard notice, word for word
across venues, so that notice counts as no description: taken as copy it would read as one gig's text on
another. **The Dev** has no event page, so the title is the description - `""` would say a page was read and
said nothing, the one thing that never happened there.

## Consequences

Scoping is per venue and must be redone when a site is redesigned; `ContaminationCheck` notices, and only
surfaces it. Real content is deliberately dropped with the furniture in a few places, each measured as
boilerplate first. Cutting by wording is brittle where selectors are not, and silently: a venue that
rephrases a cut phrase keeps it, and one that adds a paragraph has it join every gig's copy until
`ContaminationCheck` says so, as Islington Assembly Hall's campaign did. A cut greedy enough to take
everything says `""`, which nothing tells from a page that was empty to start with. The Squarespace venues
log one run of changed gigs where the copy gains its line breaks.

## Alternatives rejected

**The whole page's text** - nav, footer, address, other gigs' titles. **Auto-stripping what
`ContaminationCheck` finds** - it risks eating real copy. **New Cross Inn's meta description** - the same
sentence every time. **Dice's `description`** - it appends Dice's footer. **Leaving an AMG event blank** - its
lineup and genres are what the classifier needs. **A hand-rolled unescaper** - JSON has every escape used.
**Flattening the Squarespace copy and reading a bill back out of it** - "WARPSTORMER BIRDWITCH" and "ISHTAR
TERRA" are the same two shouted words once the boundary is gone.
