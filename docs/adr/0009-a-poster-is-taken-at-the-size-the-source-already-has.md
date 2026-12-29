| Union Chapel | nothing | the listing's data names each poster by its Directus asset id, and the card's own url asks for it 782 square without enlarging: on 2026-12-23 a 1593x1200 upload came back 782x782, an 846x482 one 782x482 and a 360x360 one as it was |
# 9. A poster is taken at the largest size the listing already knows about, without another request

Accepted. Recorded 2026-08-25, describing the poster handling across `scrape/venues`. Amended 2026-09-18: a
Squarespace venue's poster is the image block in the gig's own copy, its card's thumbnail being the venue's
featured image rather than the night's artwork. Amended 2026-11-04: AltTickets replaced DHP (ADR 14). Amended 2026-11-15: Nambucca added. Amended 2026-11-25: British Airways ARC added. Amended 2026-11-26: Cart & Horses added. Amended 2026-11-26: Troxy added. Amended 2026-11-26: New River Studios added. Amended 2026-12-23: Union Chapel's site was rebuilt.

## Context

Posters render at 768px, and a listing's thumbnail is sized for its own cards: 200px at The Underworld,
550x300 at Paper Dress Vintage, 600px at Windmill Brixton, 650px at Alexandra Palace, 750x450 at Islington
Assembly Hall. Rendering those means enlarging a thumbnail, while behind each the site holds something
bigger and the listing already says enough to ask for it. Separately, a poster is where a broken selector
hides best: it matches something, the same something on every card, and no check reading a gig's text would
notice (ADR 3).

## Decision

The full-size image is recovered from what the listing already carries, with no extra request.

| Venue | Recovered by | Measured |
| --- | --- | --- |
| The Underworld | dropping the imgix `w=` | `w=200` gives 200px, dropping it the full 1667px; asking beyond caps rather than upscales |
| Windmill Brixton | dropping Music Glue's `mode=`/`width=` | 600x750 with them, 1080x1350 without |
| Paper Dress Vintage | stripping `-lbox-<W>x<H>-FFF` | originals 800px-2560px across a sample |
| Islington Assembly Hall | stripping `-<W>x<H>-c-center` | uploads behind the 750x450 crops ran to 2560x1536 |
| Alexandra Palace | the widest `srcset` entry | `src` is 650px, `srcset` carries the same image to 2048px |
| The O2 | the square crop, not the 480x281 | the square is at least 564px and survives render's own square crop |
| Eventim Apollo | nothing | the card's url already asks the CDN for 768 square |
| Dice | nothing | same imgix CDN, linked with no `w` at all |
| New River Studios | nothing | the api's `image.url` is the upload itself, 750x1061 to 1810x2560 on the 11 events listed on 2026-11-26, beside the resizes it names under `sizes` |
| Barfly | the narrowest `srcset` entry from 768px up | Webflow's `srcset` runs 500w, 800w, 1080w, 1600w and the upload, which reached a 3508px print PNG on 2026-12-19; an upload narrower than 768 has no larger entry, and its `src` is taken |
| Troxy | swapping Ticketmaster's crop suffix for `_SOURCE` | the card's `_TABLET_LANDSCAPE_LARGE_16_9.jpg` is 2048x1152; the upload behind it measured 2048x1517, 2048x2248, 2051x2051 and 6000x4000 on four gigs, and answered for all 23 cards showing the crop on 2026-11-26, the other 9 linking `_SOURCE` already |

Where a card holds more than one image, which is the gig's is stated: **Electric Brixton** takes the
thumbnail from its own container, `.event-image` also holding an empty `img` for the rollover animation;
**Windmill Brixton** takes the first `img`, the second being a backup the theme swaps in on failure;
**Eventim Apollo** takes the first `<picture>`, the narrow-breakpoint one being a generic house image on some
listings.

Where a poster is not an `img`: a CSS `background-image` at Scala, Electric Ballroom and Paper
Dress Vintage; a lazy-loaded `data-src` on an anchor's background at Islington Assembly Hall, with no `src`
until the theme's JavaScript runs; `data-image` at Squarespace venues, whose Events List block resolves `src`
eagerly on some sites and not others.

Where a listing's picture is not the gig's, the event page's is taken instead. **The Black Heart** and **The
Dome** hang a Squarespace card off whatever the venue set as that event's featured image, which is as often a
band's press shot or a landscape crop as the night's artwork, while the poster is the first image block in the
copy below it - on a page already fetched for the description (ADR 7), so still no request of its own. The
card's thumbnail is the fallback, and only when the page carries no image at all. Measured on 2026-09-18:

| Venue | Listed | With an image block | A different picture from the card | The same picture at a new url |
| --- | --- | --- | --- | --- |
| The Dome | 67 | 67 | 64 | 3 |
| The Black Heart | 47 | 46 | 25 | 21 |

The same upload reaches the two places by different paths - the card's dated one, the block's uuid one - and
escapes a space as `%2B` in one and `+` in the other, which is why a picture that doesn't change still changes
url. The one Black Heart gig with no image block keeps its card's thumbnail; a second, whose card carried no
thumbnail at all, is published under its page's poster where before it would have failed that whole listing
(ADR 2).

Where a listing has no poster, the source asks the next thing that might:

- **AMG** serves `image: ""` for an event with no artwork while the page still renders AMG's shared default.
  The hero is the page's only full-bleed image (`sizes=100vw`), a CDN resize whose query string is dropped to
  recover the bare asset. The page url is built from the encoded name and first act's id; a listing's
  `encodedName` can lag the canonical slug, answered with a 308 the client follows.
- **AltTickets** has no image on its listing, so the event page's JSON-LD names it: 400x400, on all 150 pages read on
  2026-11-04, where `og:image` is missing from Allt's. The same page's 1170x375 banner has more pixels and fewer of the
  band: the card's square crop leaves 375x375 of it, one of Tophouse's five members whole. Neither size is a resize of
  the other, each having its own file name, so no url is derived. A gig with no artwork gets a 240x240 `no_image.jpg`
  of AltTickets' logo, 18 of the 150; it is taken as it stands, `SharedPosterCheck` saying so if it passes 20 at a venue.
- **Roundhouse** asks the event page's hero when a card renders an empty image slot, as Malugi's did on
  2026-09-27 above a page carrying its banner. The page is fetched for the description anyway; on a card that
  does carry one, the hero is the same artwork cropped wide, so the card's stays first.
- **Bush Hall** is the one venue whose listing has nothing bigger behind it: every card image measures
  154x154, whether See Tickets names it by uuid or writes the size into the file name, and no larger variant
  answers - dropping a `-154x154` suffix or asking for `-300x300`, `-768x768` or `-1000x1000` all 404. Two of
  the 56 cards listed on 2026-09-05 carry no image at all. The event page's `og:image` is a different asset at
  300x300, present on every page read, and that page is already being fetched for the copy. 300 is still under
  the 768 render targets, but `RESIZE_GEOMETRY`'s `>` never enlarges, so it is the difference between a card
  drawn at 300px and one drawn at 154px behind a 260px slot.
- **Nambucca** marks every card `no_event_image`, so the artwork is the event page's `img[itemprop=image]`, at the
  widest size its `srcset` names - the upload itself, where `src` is WordPress's 1024px resize. Of the 14 pages read
  on 2026-11-15 twelve carry one, six of them beside an embedded video, and two (Big Sandy's, Tokyo Taboo's) carry
  the video alone, with no `og:image` on any page. Those take the video's own still from YouTube, `hqdefault.jpg`
  at 480x360: every video has one, where `maxresdefault.jpg` answered a 404 for one of the two.
- **British Airways ARC** gives every card a 450x253 crop under `width="450" height="450"`. The event page,
  fetched for the copy anyway, carries the same picture in its banner at 1000x562 and 768x432, measured on The
  Damned's and Interpol's on 2026-11-25, and the first `source` is the wider. A 450x450 square would survive
  render's square crop whole, but it is only an `og:image`, and on one page of the nine listed that day.
- **Cart & Horses** lists its calendar (ADR 8) as a date and a heading, with no picture. The event page, fetched
  for the copy anyway, links the upload itself from `a.hb-single`: 768x1024 on Vulgaris's on 2026-11-26, where the
  banner beside it is a 730x973 resize and the carousel the source read before gave a 368x368 square crop of
  it. All 42 pages listed that day carried exactly one such link.
- **OVO Arena** carries `"ImageURL": false` - not a url, null, or an absent field. Kondor reads a missing and
  a null field as absent, but a boolean where a string belongs fails the whole month's parse rather than the
  one event, so it is read as a node: anything but a string is no poster.

Everything else goes through `posterUrlFrom`, which fails naming the gig (ADR 2): an unmatched selector and an
empty API field both arrive as `""`, and `PosterUrl`'s own message has no gig to name.

## Consequences

Render sizes the image down for the card instead of enlarging a thumbnail, at no extra request per gig. Each
recovery depends on a CDN's url grammar, so a site changing its image pipeline silently returns a thumbnail
again, which nothing checks. A DHP gig can be published under the venue's crowd shot rather than its artwork,
a deliberate trade against dropping it. `SharedPosterCheck` (ADR 3) is the counterweight: the only check
reading what is shown with a gig rather than what it says.

A published image is named from a hash of its poster url (`ImageCache.kt`), so moving a venue to a different
picture re-downloads and re-encodes every one of that venue's gigs once, including the ones whose picture
hasn't changed, and prunes what they were published under. Taking a Squarespace poster from the copy also puts
it behind the same selector the description reads, so a venue restyling its event page loses both at once
rather than one of them.

## Alternatives rejected

**Fetching the original separately** - every one is recoverable from the url the listing gives, Bush Hall
excepted, where the bigger one comes off a page already being fetched rather than out of a request of its own. **Asking imgix
beyond the crop** - it caps rather than upscaling. **The O2's 480x281 crop** - render crops square and the wide
one letterboxes. **Giving up on a blank DHP card** - its own page often renders the poster, and is already
being fetched. **A `str` converter for OVO's `ImageURL`** - a boolean there fails the whole month. **A
Squarespace event page's `og:image`** - Squarespace builds it from the same featured image the card carries,
so it is the press shot again, at a `?format=1500w` crop of it.
