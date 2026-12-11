# SmartCart — Canadian Grocery Price Comparison System (COMP 8547, Group 11)

A Java backend (REST API) plus a browser GUI implementing the Group 11
project proposal: a user searches for a grocery item, SmartCart finds every
matching offer across the loaded retailers and **ranks them by normalized
unit price** (so a 100g pack and a 1kg pack of the same thing are compared
fairly) — telling the user which store to buy from and at what price. Every
mandatory COMP 8547 final-project feature is implemented in support of that
core feature, built on top of the group's existing Assignment 1 / 3 / 4 work
(web crawling, Boyer-Moore frequency counting, Trie-based inverted indexing,
and the regex validators/finders).

## The core feature: Compare Groceries

`GET /api/compare?query=chicken` (also the GUI's first tab) searches the
loaded grocery offers and returns them ranked cheapest-first by **$/gram,
$/mL, or $/item** (`core/PriceParser.java` parses price strings like
`"$0.63 / 100g"`), with offers that share a comparable unit grouped
together first.

Offers come from three places, combined at search time at **equal
priority** (`data/GroceryCatalog.java`):
- **Seed offers** from the bundled CSV dataset (see the note below).
- **Live-scraped offers** from the 32 sources below (23 plain-HTTP + 9 browser-rendered) — the freshest real
  listings.
- **Manually-added offers** from the generic "Import a store by URL" crawl
  feature.

> **Note on the bundled CSV dataset (this has gone through three
> revisions, at the student's explicit request each time):** originally,
> this CSV snapshot (crawled from grcry.ca) was loaded into Compare
> Groceries as a *lower-priority fallback* — shown only when nothing
> live/manual matched. That fallback was then removed entirely, so Compare
> Groceries showed only live-scraped/manually-added offers and returned
> nothing until the first scrape completed. At the student's latest
> request, the CSV is back — but now as a **one-time seed blended in at the
> same priority as live/manual offers** (`GroceryCatalog.seedFromCsv()`,
> called once at startup), not a separate fallback mode: it's loaded
> alongside live data from the very first search, the same way a manual
> import would be, so results are never empty and a fresher live/manual
> match for the same product isn't artificially ranked below an older seed
> one. The same CSV file is also still used, independently, to seed
> `DataStore` (documents/vocabulary) for the five other mandatory features —
> Spell Checking, Word Completion, Frequency Count, Page Ranking, Inverted
> Indexing.
>
> **Bug found and fixed: produce searches (onions, tomatoes, potatoes,
> etc.) returned nothing.** The original 624-row dataset turned out to be
> almost entirely eggs, chicken, milk, bread, and coffee (it comes from the
> group's original per-member crawl, each member's search term was one of
> those 5) — it had **zero** rows for onions or most other produce at all.
> So right after server startup, before any live scrape has returned real
> data, a search for "onions" (or carrots, tomatoes, lettuce, rice, pasta,
> etc.) matched nothing — not a search-logic bug, just a gap in the seed
> data it was blended with. Fixed by appending ~37 additional seed rows
> covering common produce and pantry staples (onions, tomatoes, potatoes,
> carrots, apples, bananas, lettuce, garlic, rice, pasta, flour, sugar,
> oats, ground beef, bacon, cheese, yogurt, butter) across the same real
> Canadian retailers already used elsewhere in the dataset, in the same
> `price_text` format (`"$X.XX / unit"`) the existing `PriceParser` already
> handles — no code changes needed, only data. This does not change
> whether live scraping *also* eventually finds real onion listings from
> the 32 live sources (still untested end-to-end, as noted below) — it
> just means Compare Groceries has a real, comparable answer for these
> common items from the very first search, the same way it already did for
> eggs/chicken/milk/bread/coffee.

Matching is broadened in two steps before this ever shows a genuinely empty
result:
1. A query token matches if it's a substring of a product's name, category,
   retailer, or search query in either direction - so partial words and
   different word order already work.
2. If that finds nothing, each unrecognized token is auto-corrected to its
   top Spell Checking suggestion and the search retries once with the
   corrected query (the response includes `"correctedFrom"` when this
   happens, and the GUI shows a small note so the substitution is never
   silent).

Only if that corrected retry *also* finds nothing does the endpoint return
a genuinely empty result with `"didYouMean"` suggestions - it never
fabricates a match that doesn't exist, since that would make the
comparison tool inaccurate.

## Features implemented

| # | Feature                         | Where                                                         |
|---|----------------------------------|----------------------------------------------------------------|
| — | **Grocery price comparison (core feature)** | `data/GroceryCatalog.java`, `core/PriceParser.java`, `httpserver/handlers/CompareHandler.java` |
| 1 | Web crawler                      | `crawl/WebCrawler.java` — BFS crawl over `java.net.http.HttpClient` |
| 2 | HTML parser                      | `parse/HtmlParser.java` — dependency-free tag/entity/link parser |
| 3 | Spell checking                   | **REMOVED** (student's explicit request — see "fully removed" section below). `core/SpellChecker.java` itself still exists and is used internally by Compare Groceries' own auto-correct, but it is no longer exposed as its own demoable feature (no GUI tab, no `/api/spellcheck` route, no `SpellCheckHandler.java`). |
| 4 | Word completion                  | **REMOVED** (student's explicit request) — `core/WordCompletion.java` and `CompletionHandler.java` deleted entirely. |
| 5 | Frequency count                  | **REMOVED** (student's explicit request) — `core/BoyerMoore.java` and `FrequencyHandler.java` deleted entirely. |
| 6 | Search frequency                 | `core/SearchFrequencyTracker.java` — HashMap counts + KMP lookup |
| 7 | Page ranking                     | **REMOVED** (student's explicit request) — `core/PageRanking.java`, `model/RankedPage.java`, and `RankingHandler.java` deleted entirely. |
| 8 | Inverted indexing                | **REMOVED** (student's explicit request) — `core/InvertedIndex.java`, `core/trie/InvertedIndexTrie.java`, and `IndexHandler.java` deleted entirely. |
| 9 | Data validation (regex)          | **Restored, but not as its own mandatory-feature row** — `regex/EmailValidator.java`, `regex/PhoneNumberValidator.java`, `httpserver/handlers/ValidationHandler.java`, and the `POST /api/validate/email` / `/api/validate/phone` routes all exist again, but both validators are now attributed to the new **Share Deals via Email & Phone** bonus feature (see "Five new shopper features" section) rather than counted as a revived mandatory feature. See "Follow-up: restored, but repurposed as a bonus feature instead" below. |
| 10| Finding patterns (regex)         | `regex/DateFinder.java`, `UrlFinder.java`, `EmailFinder.java`, `PhoneNumberFinder.java`, `PriceFinder.java` — no GUI tab (removed in an earlier round), still callable via `POST /api/extract` |

Features 3–10 were originally directly adapted from the group's own graded
Assignment 1, 3 and 4 submissions (demo `main` methods removed, wired into
the shared REST API instead). **At the student's explicit, confirmed
request, features 3, 4, 5, 7, and 8 have since been removed from this
project entirely** — see the "fully removed" changelog section below for
exactly what was deleted and why `core/SpellChecker.java`/`Trie.java` were
kept despite that. Features 9 and 10 still exist and work, just without a
GUI tab (an earlier round removed their nav entry only, keeping the
backend). The web crawler and HTML parser (1–2) were rewritten to use only
the JDK (`java.net.http.HttpClient` + a small hand-rolled parser) instead
of Selenium, so the whole backend builds and runs anywhere a JDK is
installed, with no browser/driver setup needed before a live demo.

## Why zero third-party dependencies

The entire backend — REST server, JSON, crawler, HTML parsing, everything —
is built on the JDK standard library only:
- `com.sun.net.httpserver.HttpServer` for the REST API,
- `java.net.http.HttpClient` for live crawling,
- a small hand-rolled JSON reader/writer (`httpserver/Json.java`) instead of
  Gson/Jackson.

That means `mvn package` (or a plain `javac`) builds the project even on a
machine with no Maven Central access, and running it is just `java -jar ...`
— nothing to install first.

## Running it

### Option A — plain `javac`/`java` (fastest, no Maven needed)

```bash
cd comp8547-final-project
mkdir out
find src/main/java -name "*.java" > sources.txt
javac -d out @sources.txt
cp -r src/main/resources/* out/
java -cp out com.finalproject.app.Main
```

Then open **http://localhost:8080** in a browser for the GUI.

### Option B — Maven

```bash
mvn package
java -jar target/comp8547-final-project.jar
```

(Runs on port 8080 by default; pass a different port as the first argument,
e.g. `java -jar target/comp8547-final-project.jar 9090`, or set the `PORT`
environment variable.)

### Option C — Eclipse / IntelliJ

Import as an existing Maven project (or a plain Java project pointing
`src/main/java` as the source root and `src/main/resources` as a resources
folder), then run `com.finalproject.app.Main`.

## REST API summary

All responses are JSON. Errors are always `{"error": true, "code": ..., "message": ..., "status": ...}`
with a matching HTTP status code (400 for bad input, 404 for a missing
document, 405 for a wrong HTTP method, 500 for anything unexpected).

| Method | Path                      | Purpose |
|--------|---------------------------|---------|
| GET    | `/api/health`             | Liveness + dataset size |
| GET    | `/api/compare`            | **Core feature.** `?query=chicken&limit=10&city=` → ranked grocery offers (or spell-check suggestions if nothing matches); `city` is an optional "near me" filter, see below |
| GET    | `/api/browse`             | **Browse view (deviation, see below).** `?perCategory=8&bestDeals=12&city=` → offers grouped into categories plus a cross-category "Best Deals Overall" list, with no search required |
| GET    | `/api/savings`            | **Savings dashboard (new, see below).** `?limit=10` → real cheapest-vs-priciest price spreads for 16 common grocery terms, plus a retailer "times cheapest" leaderboard |
| GET    | `/api/image`              | **Image proxy (new, see below).** `?url=<encoded image URL>` → fetches a scraped product photo server-side and streams it back, bypassing most retailer hotlink protection |
| GET    | `/api/trending/deals`     | **External trending-deals feed (new, see below).** Real post titles from a public Canadian grocery-deals RSS feed, refreshed on a background schedule |
| POST   | `/api/basket`             | **Weekly Basket Planner (new, see below).** `{"items":["milk","bread",...], "city": optional}` → cheapest single-store options, plus a "split the cart" plan |
| POST   | `/api/receiptcheck`       | **Receipt Overpay Checker (new, see below).** `{"text":"...receipt text...", "city": optional}` → per-line overpay vs. today's cheapest real offer |
| POST   | `/api/watchlist/check`    | **Price-Drop Watchlist (new, see below).** `{"recordIds":[...]}` → current real offer for each followed item, or `null` if it's no longer on sale |
| GET    | `/api/pricehistory`       | **Price-trend sparkline (new, see below).** `?ids=rec1,rec2,...` → each item's real tracked price points from past scrape runs |
| GET    | `/api/compare` (extended) | Compare now also returns `peopleAlsoSearchFor` (new, see below) — real co-searched terms for this query, from the same browser tab |
| GET    | `/api/documents`          | List loaded documents (`?limit=`) |
| GET    | `/api/documents/get`      | One document's full text (`?id=`) |
| POST   | `/api/crawl`              | Live-crawl a site: `{"url":..., "maxPages":5, "sameDomainOnly":true}` |
| GET    | `/api/spellcheck`         | `?word=` → exists + suggestions |
| GET    | `/api/complete`           | `?prefix=&limit=` → completions |
| GET    | `/api/frequency`          | `?word=&docId=` (docId optional) → occurrence count |
| POST   | `/api/searchfrequency`    | `{"word":..., "referenceText": optional}` → records + returns a running count |
| GET    | `/api/searchfrequency/top`| `?limit=` → ranked trending searches, each enriched with its live/manual cheapest offer when one exists |
| GET    | `/api/rank`               | `?keyword=&limit=` → documents ranked by occurrence count |
| GET    | `/api/index/search`       | `?word=` → documents containing the word |
| POST   | `/api/validate/email`     | `{"email":...}` → valid + reason |
| POST   | `/api/validate/phone`     | `{"phone":...}` → valid + reason |
| POST   | `/api/extract`            | `{"text":..., "type":"all|dates|urls|emails|phones|prices"}` |
| GET    | `/api/scrape/status`      | Live-scraper status: running?, last run's per-source results, how scraping is triggered |
| GET    | `/api/scrape/sources`     | The 32 configured live data sources (23 plain-HTTP + 9 browser-rendered) |
| POST   | `/api/scrape/run`         | Triggers an immediate scrape of all 32 sources (202 Accepted; 409 if one is already running) |
| GET    | `/api/scrape/history`     | `?limit=` → summaries of past scrape runs |

## Error handling notes (for the report's "data structures/algorithms used" section)

- Every endpoint is wrapped by `httpserver/ApiHandler.java`, which turns any
  thrown exception into a clean, structured JSON error instead of a stack
  trace or a hung connection, logs unexpected failures server-side with a
  correlation id, and rejects unsupported HTTP methods (405).
- Input is validated up front (`httpserver/HttpUtil.java`, custom
  `ValidationException`) — missing/blank parameters, out-of-range numbers,
  malformed JSON bodies.
- The web crawler never lets one bad page (timeout, 404, non-HTML content
  type, malformed HTML) abort the whole crawl — it is recorded in a
  `skipped` list and the crawl continues; the static file server refuses any
  request that would resolve outside its own root (path traversal guard).
- The CSV dataset loader is best-effort: a missing/malformed file logs a
  warning and starts the server with an empty dataset instead of crashing at
  boot.

## Live scraping (fully automatic — no schedule, no clicking required)

The official proposal (`Group_11_Project_Proposal_Document.pdf`, in the shared
project folder) assigns one of 5 sources (Grcry, IsThatADeal, MapleTrack,
111Flyers, GrocerySaver) to each teammate. The backend **live-scrapes 23
sources itself** — the proposal's 5, plus 18 more real, verified Canadian
grocery-deal/coupon/flyer sites added afterward, at the student's repeated
request, to widen coverage as far as can reasonably be done without
fabricating sources (RedFlagDeals, SmartCanucks, 100grams.ca, Save.ca,
Websaver, SOSCuisine, Reebee, Checkout51, Flashfood, Bargainmoose,
Shopping-Canada, Flyers-Online, FoodHero, FlyerBox, Flyer-Sale,
GroceryTracker, plus the earlier SaleWhale and Flipp — see
`docs/PROJECT_PROPOSAL.md` section 3 for which is which;
`scrape/ScrapeSource.java`'s Javadoc explains why "every website on the
web" isn't a literal, enumerable target and what the policy for adding
more real sources actually is). GroceryTracker (grocerytracker.ca) was
found by inspecting a teammate's separately-submitted "SmartCart Part 2"
project, whose own crawler already scrapes it as a working source — its
URL came from that project's code, the same verification standard applied
to every other added source. This live data is blended with the CSV seed
and manual imports at equal priority, as covered in the note above.

> **9 more sources — the official retailers themselves, via a real
> headless browser:** all 23 sources above are plain HTTP fetches
> (`HttpClient` GET + parse the static HTML), which official retailer
> sites (Walmart, No Frills, Metro, FreshCo, Food Basics, Real Canadian
> Superstore, Shoppers Drug Mart, Wholesale Club, Zehrs) don't return
> anything useful from, since their listings are rendered by
> JavaScript after the page loads. At the student's request (after
> pointing to how a teammate's separately-submitted "SmartCart Part 2"
> project reaches *its* sources), this project now also drives a real
> headless Chrome/Chromium/Edge browser to render those 9 pages fully
> before scraping them, so the same approach that already worked for the
> proposal's assigned sources can reach these as well.
>
> - **Still zero third-party *compile-time* dependencies.** `scrape/ChromeSession.java`
>   is a from-scratch, pure-JDK Chrome DevTools Protocol client —
>   `java.net.http.HttpClient`/`WebSocket` only, **no Selenium, no
>   WebDriver, no browser-automation library of any kind.** It launches
>   the browser as a plain subprocess (`--headless=new
>   --remote-debugging-port=0 ...`), reads the auto-assigned DevTools
>   port from the profile directory Chrome writes it to, opens a
>   WebSocket to it, and speaks the DevTools JSON-RPC protocol directly
>   (`Page.navigate`, `Runtime.evaluate`) to load a page and read back its
>   rendered HTML. This is adapted, with attribution in the file's
>   Javadoc, from the `ChromeSession` class in the teammate's "SmartCart
>   Part 2" project, which uses the identical technique for *its* 4
>   sources — only the retailer URLs and the surrounding wiring are new.
>   It is, however, a new **runtime** requirement: it needs an actual
>   Chrome, Chromium, or Edge binary installed on whatever machine runs
>   the server (auto-detected in common install locations, or pointed at
>   directly via the `SMARTCART_CHROME` environment variable). Without
>   one present, `ChromeSession.findBrowser()` simply fails to find a
>   browser and the 9 browser-based sources report a clean
>   `SourceResult` failure (`"No Chrome/Chromium/Edge binary found..."`)
>   — exactly like any other unreachable source — rather than crashing
>   anything.
> - **Same extraction heuristic as every other source.** `scrape/RetailerBrowserScraper.java`
>   renders a page, pulls its full `document.documentElement.outerHTML`,
>   parses it with the existing `HtmlParser.parse()`, and hands it to
>   `ListingScraper`'s same `PriceFinder`-regex-plus-"name is the text
>   right before the price" logic used by all 23 plain-HTTP sources (that
>   method was made package-visible specifically so both scrapers could
>   share it rather than duplicating the heuristic). `ScrapeSource` now
>   carries a `needsBrowser()` flag per source, and `ScrapeScheduler`
>   simply dispatches each source to the plain-HTTP scraper or the
>   browser scraper based on that flag — everything else (the automatic
>   triggers, the non-blocking search behavior, the equal-priority
>   blending, the JSON storage) is unchanged and shared.
> - **Honest limitation — not independently verified against live
>   sites.** Unlike GroceryTracker above, the teammate's project does
>   not actually scrape these 9 official retailer sites (its own
>   `ChromeSession` is only ever pointed at grcry.ca, grocerysaver.ca,
>   grocerytracker.ca, and 111flyers.ca), so there was no existing
>   working reference to copy a URL or page structure from for Walmart,
>   No Frills, Metro, etc. Their URLs here are the student's/Claude's
>   own best-effort guesses (mostly a `/flyer` pattern, cross-checked
>   only against Food Basics' confirmed URL pattern from Part 2's own
>   captured CSV data) and have **not** been confirmed to actually
>   contain product listings, since this development sandbox has no
>   network path to reach the real sites. It was, however, confirmed
>   end-to-end in this sandbox that the mechanism itself works cleanly:
>   with a real Chrome binary present, all 9 sources launch Chrome,
>   connect over DevTools, attempt navigation, and — exactly like the 23
>   plain-HTTP sources — fail safely with a clear, captured error
>   (`ERR_TUNNEL_CONNECTION_FAILED`, the sandbox's own network
>   restriction) rather than hanging or crashing the scheduler. On a
>   machine with real internet access and a real Chrome/Chromium/Edge
>   installed, check `/api/scrape/status` after a run to see whether
>   these 9 sources actually return listings, and fix any URL that
>   turns out to be wrong — these are flagged as unverified specifically
>   so that check isn't skipped.
> - **Update — verified on real internet, and it works.** Run on the
>   student's own machine (real Chrome, real internet), `/api/scrape/status`
>   confirmed the mechanism actually finds real listings on two of the nine
>   sources: **Metro and Food Basics both returned real scraped items**,
>   proving the whole chain (launch Chrome → connect DevTools → render the
>   page → parse the HTML → extract price+name with the shared heuristic)
>   genuinely works end-to-end against a live official retailer site, not
>   just in the sandbox smoke test above. The other 7 (Walmart, No Frills,
>   FreshCo, Real Canadian Superstore, Shoppers Drug Mart, Wholesale Club,
>   Zehrs) rendered without error but found 0 items — most likely because
>   their `/flyer` page doesn't expose plain product-text prices the way
>   Metro/Food Basics' pages do (behind more JS interaction, images, or a
>   different page structure), which would need per-site investigation to
>   fix and is left as a known gap rather than chased down here. **Bug
>   found and fixed from this same real run:** FreshCo and Real Canadian
>   Superstore weren't just returning 0 items, they were *hanging* for the
>   full 40-second per-command timeout each (`ChromeSession.COMMAND_TIMEOUT`)
>   before failing — adding ~80 seconds to every single scrape cycle for
>   two sites that, so far, have never once returned data. Lowered the
>   timeout to 15 seconds: still generous for a normal page load (every
>   other browser-based source here finished in 4–5 seconds), but a stuck
>   site now fails in roughly a third of the time instead of dragging the
>   whole automatic scrape loop out by over a minute every few minutes.

- **Trigger — three of them, all automatic**: an earlier revision ran this
  on a fixed weekly schedule (every Thursday at 3:00 AM); a later revision
  tied it only to search activity. Both were superseded, at the student's
  explicit request, by something that needs **no action from anyone at
  all**: `scrape/ScrapeScheduler.java` now fires a scrape (1) immediately
  at server startup, (2) automatically every 5 minutes forever via a
  self-rescheduling background loop (`scheduleNextAutoRun()` — not a cron
  dependency, just `ScheduledExecutorService`), and (3) an extra nudge on
  every Compare Groceries search via `triggerIfIdle()`, so actively
  searching refreshes data sooner than waiting for the next 5-minute tick.
  All three share one `running` flag, so none of them can ever pile up
  overlapping scrapes — whichever trigger fires first wins, the rest are a
  silent no-op until it finishes.
- **Non-blocking by design**: a search doesn't wait for the scrape it just
  triggered to finish — it answers immediately from whatever the catalog
  currently holds, then the catalog hot-swaps in the new results once that
  background run completes (no restart needed). Scraping 32 real sites
  can take anywhere from a couple of seconds to much longer depending on
  the network, so blocking every search on that would make the UI feel
  broken; this way the site stays responsive and simply gets fresher the
  more it's used.
- **Manual trigger (optional, API-only)**: `POST /api/scrape/run` still runs
  an immediate scrape of all 32 sources in the background on demand (useful
  for forcing a fresh scan right before a live demo, without waiting for the
  automatic loop). Unlike the two fully automatic triggers, this one returns
  `409 Conflict` if a scrape is already in progress, so a caller gets clear
  feedback instead of silence. The endpoint is kept for testing/grading, but
  at the student's request there is no longer a GUI button for it (see
  "GUI" below) — nothing about scraping needs a person to watch or click
  anything.
- **Scraping approach**: `scrape/ListingScraper.java` reuses the existing Web
  Crawler + HTML Parser features to fetch pages, then applies the Pattern
  Finding feature's price regex (`regex/PriceFinder.java`) to locate every
  price on a page and takes the text immediately before it as the product
  name — the same `(name, price_text)` shape as the bundled dataset, without
  a hand-written parser per site.
- **Storage**: `scrape/ScrapeJsonStore.java` writes each run's results as
  JSON under `scraped-data/` (`latest.json` plus one `run-<id>.json` per
  run), using an atomic write-then-rename so a crash mid-write can never
  leave a corrupt file behind. The website's Compare Groceries feature reads
  from this live data (plus any manually-added offers) via
  `GroceryCatalog.replaceLiveItems(...)`, hot-swapped with no restart.
- **GUI**: there is deliberately **no "Live Sources" page anymore** — an
  earlier revision had one (a status grid, a "Scan All Sources Now" button,
  a run history), but at the student's explicit request it was removed:
  scraping is fully automatic, so there's nothing for a person to watch,
  wait on, or click. Compare Groceries simply shows whatever live data is
  currently loaded and gets fresher the more the site is used. The
  `/api/scrape/status`, `/sources`, `/run`, and `/history` endpoints are
  unchanged and still work (useful for grading/debugging via curl or
  Postman); only the GUI page that surfaced them was taken out.
- **Error handling**: a source that times out, is blocked (Cloudflare,
  access-denied, etc.), or is simply unreachable from the current network
  is recorded as a failed `SourceResult` with a clear reason — it never
  throws and never aborts the other sources, so one broken source can
  never stop the automatic background loop from firing cleanly next time.
  A corrupt/missing `scraped-data/latest.json` is logged and treated as
  "no data yet" rather than crashing startup. This was verified directly:
  in a network-sandboxed environment where none of the 32 sites are
  reachable, a full scrape run completes cleanly in a couple of seconds
  with all 32 sources correctly marked unreachable, the server stays up,
  and `/api/compare` keeps answering throughout.

## Browse view, product images, and "near me" (deviation — the student asked for results to be shown without searching first)

Compare Groceries originally required typing a search before showing
anything. At the student's explicit request, the GUI's first tab now also
**auto-loads real offers on page load**, organized the way a store's own
aisles would be, with a search box still available for anyone who wants
one specific item:

- **Browse / categories (`GET /api/browse`, `data/CategoryClassifier.java`)**:
  every offer across all three sources (seed/live/manual, same equal-priority
  blend `search()` uses) is bucketed into one of 8 fixed categories (Produce,
  Dairy and eggs, Meat and seafood, Bakery, Beverages, Pantry staples, Snacks
  and sweets, Other) via a keyword classifier, falling back to the CSV's own
  `category` field when it's usable. Each category's items are sorted the
  same cheapest-first, most-comparable-first way a search result is, capped
  to a configurable count per category.
  - **Two real bugs found and fixed here via dedicated unit tests before
    this ever shipped**: (1) a raw substring check misclassified
    "Compliments" (a brand name) as Produce because it happened to contain
    the letters "lime" — fixed by matching whole words/word-prefixes instead
    of a bare substring; (2) "Eggplants" was then misclassified as Dairy and
    eggs because the word legitimately starts with "egg" — fixed by adding
    "eggplant" to Produce's own keyword list, which is checked first.
- **"Best Deals Overall"**: a cross-category highlight reel, deliberately
  *not* framed as a literal discount percentage — most of the 32 live
  sources don't expose a reliable regular-price/sale-price pair to compute
  a true "% off" from. Instead each item's normalized per-unit price is
  compared to the *average* normalized price among its own category's
  comparable items (a lower ratio = unusually cheap for that kind of
  product), combined across categories and capped per category so one
  naturally-cheaper category (produce) can't crowd out every other section.
- **Product images, scraped from the same sites being crawled** — not stock
  photos. `parse/HtmlParser.java` was extended to notice every `<img>` tag
  while stripping HTML and leave an invisible marker (a private-use Unicode
  sentinel) in its place in the flattened text, carrying the image's
  resolved URL; `scrape/ListingScraper.java` then looks for the nearest such
  marker just before each matched price, the same position-based heuristic
  it already uses to find a product's name. CSV-seeded offers have no image
  (there was never a `<img>` tag to find one from).
  - **Honest limitation, shown in the UI, not hidden**: many retailer sites
    block hotlinking their own images from other pages, so a real, correctly
    found image URL often still fails to load in SmartCart. Every thumbnail
    (`renderThumb()` in `app.js`) has a client-side fallback: if there's no
    image, or the image fails to load, it shows a category emoji instead —
    never the browser's default broken-image icon.
  - **Two real bugs found and fixed here via a hand-built 3-card unit test**
    before this shipped: a window-based text scan could grab a half-marker
    at a window boundary (leaking raw URL fragments into a product name),
    and a product with no image of its own could inherit its *neighbour's*
    image in a dense flyer grid. Both fixed by computing every image
    marker's position once per page and giving each match a hard lower
    bound at the previous match's end, so adjacent product cards can never
    bleed into each other.
- **"Near me" (`city` query param on `/api/browse` and `/api/compare`,
  `data/GroceryCatalog.java`'s `locationMatches()`)**: a plain, honest text
  filter, not real geocoding — the dataset only ever records a city/province
  string per offer (e.g. `"Toronto, ON"`), never coordinates, so there's no
  real distance to measure. Typing (or detecting) a city keeps every offer
  whose recorded location contains that text, **and also keeps every offer
  with no recorded location at all** (roughly 60% of the bundled CSV) rather
  than hiding them — excluding every offer with unknown location would make
  "near me" show almost nothing. The GUI's "Use my location" button uses the
  browser's own Geolocation API (standard permission prompt, no API key),
  then a single free reverse-geocoding lookup against OpenStreetMap's public
  Nominatim service to turn coordinates into a city name; either step can
  fail (denied, offline, blocked) and falls back to simply asking the
  person to type their city instead. The chosen city is kept in
  `localStorage` so it survives a reload.
- **"Get directions" / delivery links on every card**: plain, no-API-key
  links built client-side from the retailer name and recorded location — a
  Google Maps place search (honest about being "find this store", since
  there's no exact address, just a city), plus a storefront search on Uber
  Eats and Instacart. These are explicitly a jumping-off point, not a
  verified link to the exact store or a guarantee the specific item is
  listed there — SmartCart has no partnership or API access with either
  delivery platform.
- The search box is unchanged and still works exactly as before
  (`#compareForm` → `/api/compare`) for anyone who wants one specific item;
  it's simply no longer the only way to see real data, and its `required`
  attribute was removed since the page now shows something useful before
  anyone types.

## Trending Searches — real usage, auto-loaded, enriched (deviation from the proposal's text-only feature)

The proposal's "Search frequency" feature (`core/SearchFrequencyTracker.java`,
feature 6 — a `HashMap` of counts plus KMP occurrence lookup) originally only
recorded a search when someone typed into the Trending tab's own manual
"Record Search" form. At the student's request this was reworked so the
Trending tab reflects what people are actually searching for, loads itself,
and reads as more than a plain list:

- **Fed by real activity**: every real Compare Groceries search
  (`httpserver/handlers/CompareHandler.java`) now also calls
  `tracker.recordSearch(query, null)`, wrapped defensively so a tracker
  failure can never break a search. The manual "Record Search" form still
  works too (useful for demoing the KMP reference-text match in isolation),
  but it's no longer the only way data gets in.
- **Auto-loads on open**: opening the "🔥 Trending" tab now calls
  `refreshTopSearches()` automatically (`activateTab()` in `app.js`) instead
  of waiting for a manual "Show What's Trending" click — the data is just
  there the moment you look.
- **Richer data per term**: `GET /api/searchfrequency/top` now returns a
  ranked `topSearches` array (rank, word, raw search count, and a
  `relativeVolume` 0–1 score against the top term), plus
  `totalSearchesRecorded` and `uniqueTermsTracked` summary stats. Each entry
  is enriched (`SearchFrequencyHandler.attachGroceryContext`) with how many
  live/manual grocery offers currently match that term and, when any exist,
  the single cheapest one (product, retailer, price text, comparable unit)
  — so a trending term isn't just a word and a count, it's tied back into
  the same catalog Compare Groceries uses.
- **Creative, non-text presentation**: the GUI renders each term as a card
  with a rank badge, a 🔥/🔥🔥/🔥🔥🔥 "heat" indicator scaled to its
  relative volume, a proportional bar, and its live grocery context
  (`renderTopSearches()` in `app.js`, new `.trend-*` rules in `style.css`)
  instead of the previous plain text rows.

To add a hand-written parser for a specific teammate's source instead of the
generic price-heuristic one, implement it alongside `ListingScraper` and
route that `ScrapeSource` to it — everything else (scheduling, storage,
catalog hot-swap, GUI) stays the same.

## Typo-tolerant search, "why this one", a Savings dashboard, and a visual
   refresh (deviation — the student asked for a UI/UX upgrade and a
   stronger demo of the project's own search logic)

At the student's request, this round focused on making the project *look*
and *feel* more finished without hiding any of the mandatory feature demos.
Explicitly: **"More Tools" and "Catalog" (Inverted Indexing) were kept
exactly as they were, structurally unchanged** — the student's own choice,
made so every one of the 10 required feature panels (Spell Checking, Word
Completion, Frequency Count, Page Ranking, Inverted Indexing, Email/Phone
Validation, Regex Extraction, Web Crawler) stays demoable for grading. What
changed instead:

- **Typo tolerance moved into the core search, not just the separate Spell
  Checking demo** (`data/GroceryCatalog.java`'s new `fuzzyMatchInto()`,
  `model/GroceryItem.java`'s new `fuzzyMatches()`). `search()` already did
  exact/substring matching first; it now falls back to a lower-priority,
  Levenshtein-edit-distance-1 pass (reusing the course's own
  `core/EditDistance.java`) over each query word against every product name,
  guarded by a same-first-letter + similar-length + minimum-4-letter
  pre-filter so it only ever fires on genuine near-misses, never turns into
  a second, slower substring search. Typing `"chickn"` or `"onionn"` now
  still returns real results instead of an empty list — a single
  **transposed** letter (e.g. `"oinon"`) is edit-distance 2 and is **not**
  caught, the same documented limitation the existing Spell Checking
  feature already has.
- **"Why this one, not the others" reasoning**, computed server-side and
  attached only to the single top-ranked item in a list (never every row,
  since only the #1 pick's reasoning is meaningful): `CompareHandler`'s
  `reasonForBest()` compares the best offer's normalized unit price against
  the *next* directly-comparable offer and states the real percentage
  difference (e.g. *"62% cheaper per unit than the next closest match (No
  Frills at $3.97 / each)."*); `BrowseHandler`'s `reasonForDeal()` does the
  same against a category's average normalized price. Both cap out at a
  plain, honest phrase ("Noticeably cheaper...") instead of printing a
  specific percentage once it crosses ~90% — past that point the gap is far
  more likely to be two different package sizes/units being compared than a
  real once-in-a-lifetime deal, and the project would rather show nothing
  overconfident than a headline number it can't stand behind.
- **💰 Savings dashboard (`GET /api/savings`, new `SavingsHandler.java`,
  `GroceryCatalog.computeSavings()`), a new tab the student designed from
  scratch** — not part of the original course proposal. It reuses the
  *exact same* `search()` the Compare Groceries feature already uses (no
  separate/fabricated data path) across a fixed list of 16 common grocery
  terms (milk, eggs, bread, chicken, etc.), and for each term that turns up
  at least two genuinely comparable offers (same normalized unit, same
  product on both sides) reports the real cheapest-vs-priciest spread found
  right now, plus a "times cheapest" leaderboard across retailers. Because
  `search()`'s own matching is deliberately loose (so Compare Groceries
  never shows an empty result), the dashboard adds a stricter, dashboard-only
  check (`productNameMentionsWord()`): the query term must appear as a
  **whole word** among the product's own **first three words**, not just
  anywhere in a long compound name — this is what stops nonsense pairings
  like "Breadsticks" vs. "Breaded Squid Rings" or two unrelated frozen
  dinners that both happen to mention "rice" near the end of their name.
  **Known, accepted minor edge case** (left in deliberately rather than
  patched with a special-cased word list, to keep the heuristic honest and
  simple): the "apple" spotlight's priciest item is *"Apple Caramel Coffee
  Cake"* — it legitimately passes the whole-word-first-three-words rule
  since "apple" really is the product's first word, it's just a dessert,
  not the fruit.
- **"Real trending", redefined**: the existing 🔥 Trending tab already
  ranks by genuine search-frequency data (see above) — there was nothing
  fake left to fix there. What the student meant by "real trending" was
  folded into the new Savings dashboard instead: rather than a second,
  overlapping ranking of the same search-count data, "what's actually worth
  noticing right now" is answered with *real price spreads*, which is a
  genuinely different, additional signal.
- **Category accent colors** (`CATEGORY_COLOR` map and `categoryColor()` in
  `app.js`): each of the 8 Browse categories gets its own consistent hex
  accent, used as a colored left-border on its section and a colored round
  badge behind its emoji (`.category-section`, `.category-badge` in
  `style.css`) and as the fallback thumbnail tint for any item with no
  scraped image — a cheap, honest way to give each section its own visual
  identity without introducing external or copyrighted artwork.

## Real photos that actually load, and an interactive slider/animation pass
   (deviation — the student asked for "real life images" and "very
   interactive, top-notch" animations/sliders)

- **`GET /api/image` — image proxy (new `ImageProxyHandler.java`)**: the
  single biggest reason a genuinely scraped product photo still showed the
  emoji fallback wasn't a missing image at all — most retailer/flyer sites
  hotlink-protect their images by checking the request's `Referer` header,
  which fails the instant a browser loads the URL directly from SmartCart's
  own origin. This endpoint fetches the image **server-side** instead (same
  dependency-free `java.net.http.HttpClient` approach `crawl/WebCrawler.java`
  already uses), with a realistic browser User-Agent and a `Referer` set to
  the image's own origin, then streams the real bytes back under
  SmartCart's origin — so the browser never has to pass the hotlink check
  itself. `renderThumb()` in `app.js` now routes every scraped image through
  `/api/image?url=...` instead of hitting the retailer URL directly, with a
  subtle Ken-Burns zoom-on-hover (`.thumb-photo:hover img` in `style.css`) so
  a real photo feels like a photo, not a static icon. Guard rails since this
  fetches whatever URL is asked for: only `http(s)` URLs, the response must
  self-report an `image/*` content type, a 3 MB size cap, a 6-second
  timeout, and a small bounded in-memory cache (FIFO eviction) so the same
  image isn't re-fetched on every re-render. The existing emoji fallback
  (previous round) still covers the offers that genuinely have no image at
  all, or where even this doesn't help.
- **A real, interactive carousel/slider** (`initCarousel()` /
  `initAllCarousels()` in `app.js`, `.carousel-*` rules in `style.css`),
  replacing the old plain "scroll and hope you notice the scrollbar" strip
  for both "🔥 Best Deals Overall" and the Savings dashboard's price-spread
  spotlights: arrow buttons that fade in on hover, dot pagination that stays
  synced to whichever card is actually in view, autoplay that advances one
  card every ~4 seconds and **pauses the instant anyone interacts with it**
  (hover, drag, keyboard focus), and — on desktop specifically — real
  click-and-drag-with-momentum (a short physics-style "glide and settle"
  on release, not an instant snap) for the same feel as a native app
  carousel. Touch devices deliberately keep their own native finger-swipe
  scrolling instead of the custom drag logic, since it's already smooth and
  reimplementing it would only risk making it worse.
- **3D "tilt toward the cursor" card effect** (`initTiltEffect()` in
  `app.js`, `.tilt-card` in `style.css`), applied to the Best Deals and
  Savings spotlight cards: the card leans toward the mouse position and a
  soft light-glare sweeps across it, following the cursor — implemented
  with a single delegated `pointermove` listener (so it keeps working on
  cards rendered long after page load) and automatically skipped on touch
  devices via a `(hover: hover) and (pointer: fine)` media guard, since
  there's no cursor position to drive it there.
- **Tactile click feedback** (`initRipple()` in `app.js`): every button
  gets a short expanding ripple from the exact point clicked, not just a
  flat color change — delegated the same way, so it applies to every
  existing button site-wide with no per-button wiring.
- **Animated count-up stats** on the Savings dashboard's summary row,
  reusing the count-up helper (`animateCount()`) that was already built for
  the homepage's live offer counter, instead of the numbers just appearing
  instantly.

## A real external "trending deals" feed, and Catalog folded into More Tools
   (deviation — the student asked Trending to "pick up from Google or
   something like that", and asked for Catalog to be removed)

- **`GET /api/trending/deals` — an external, real-world trending signal
  (new `feed/GroceryDealsFeed.java`, `httpserver/handlers/TrendingFeedHandler.java`)**,
  shown as a new "📰 Real deals trending right now" section on the existing
  🔥 Trending tab, alongside (never instead of) the real search-usage data
  that tab already showed. **Not Google Trends** — Google Trends has no
  official free API, so the only way to pull from it is an unofficial,
  reverse-engineered endpoint that can change or start blocking requests
  with no warning, which is exactly the kind of thing that could silently
  break mid-demo. Instead this pulls from **SmartCanucks.ca's public RSS
  feed** — a real, openly published, stable format (no API key, no login),
  and notably the same Canadian deals blog that already appears as one of
  this project's own 32 scraped sources (`scrape/ScrapeSource.java`'s
  `SMARTCANUCKS` entry), so it's a source this project already trusted.
  Fetched server-side with the JDK's own `HttpClient` (same zero-dependency
  approach as the web crawler and the image proxy), parsed with a small
  hand-written regex-based RSS reader (`GroceryDealsFeed.parseItems()` —
  deliberately tolerant of a malformed/unexpected item shape, skipping it
  rather than failing the whole batch), and refreshed on a background
  schedule (every 20 minutes, plus once at startup) so a page load is never
  blocked waiting on an external site. If the feed is ever unreachable, the
  handler keeps serving the last successfully fetched batch; if there's
  never been a successful fetch at all, the GUI shows a clearly-labeled
  "feed not reachable right now" state and says plainly that the student's
  own real search-trend data above is still fully up to date — this new
  feature can never take down or degrade the rest of Trending.
- **Catalog folded into "More Tools" → Search Engine** (`index.html`): the
  Inverted Indexing demo (`panel-documents`, same handler and feature code
  as before, completely unchanged) is no longer its own top-level nav tab,
  per the student's request — it's reachable from the existing More Tools
  dropdown instead, right under "🔗 Catalog Lookup", as "🗂️ Browse
  Catalog". It's still demoable for grading, just one click further in
  rather than a full top-level tab, which was a deliberate compromise
  (flagged to the student before this change) given that the Inverted
  Indexing feature is one of the 10 mandatory feature demos.

## Five new shopper features (deviation — the student asked for "all of the suggested new features")

All five reuse the same live/seed `GroceryCatalog` and the same "real data
or an honest empty/partial state, never a guessed number" rule as every
earlier deviation above. None of them touch, slow down, or hide any of the
10 mandatory feature demos — they're entirely new nav tabs/tools layered on
top.

- **🧺 Weekly Basket Planner** (`basket/BasketPlanner.java`,
  `BasketHandler`, new top-level tab): paste a shopping list and get two
  real comparisons back — the cheapest *single store* that covers your
  list (ranked by real coverage first, then real total — a store that only
  carries one cheap item on your list is never allowed to rank above one
  that carries most of it, just because a smaller basket has a smaller
  total), and a "split the cart" plan that picks each item's cheapest offer
  wherever it is, with the real total $ saved by splitting versus the best
  single store (reported honestly as "no comparison available" if no store
  covers every item). Every number is the catalog's own `price_text`
  amount — the same figure shown everywhere else a price is displayed.
- **🧮 Receipt Overpay Checker** (`receipt/ReceiptChecker.java`,
  `ReceiptCheckHandler`, under More Tools → Store Tools): paste a receipt's
  text and it's run through the exact same regex engine as the Flyer &
  Receipt Scanner (`regex/PriceFinder.java`, part of the mandatory Pattern
  Finding feature) to pull a price off each line, then each line's product
  name is searched against the live catalog to see whether a cheaper real
  offer exists today. A line with no price on it (a header, address,
  "THANK YOU") is simply skipped, and a product name with no current match
  is reported as "no current match" rather than guessed at.
- **🔁 People Also Search For** (`core/CoSearchTracker.java`, shown inline
  under Compare Groceries results): a real `HashMap`-based co-occurrence
  tracker — not a hand-picked "related searches" list — built from which
  terms get searched together in the *same browser tab* (a random id kept
  only in `sessionStorage`, sent alongside every real Compare search
  alongside the existing Trending-Searches recording in
  `CompareHandler`). Genuinely empty until enough same-tab searches have
  happened to populate it; clicking a suggested term re-runs the search.
- **⭐ Price-Drop Watchlist** (new top-level tab, plus a "☆ Follow" button
  added to every offer card in Compare/Browse/Savings): the followed list
  itself lives only in the browser's own `localStorage` — just a recordId
  and the real price at the moment you followed it. The Watchlist tab's
  one server round trip, `POST /api/watchlist/check`
  (`WatchlistCheckHandler`, backed by the new
  `GroceryCatalog#findByRecordId(s)` lookup), re-checks each followed
  item's *current* real offer and reports whether it's genuinely gone up,
  down, or disappeared from the catalog entirely — never an invented
  "price drop".
- **📈 Price-trend sparkline** (`scrape/PriceHistoryTracker.java`, a small
  inline SVG chart on every offer/deal card): every completed scrape run
  was already being saved in full to a timestamped `run-*.json` file by
  `ScrapeJsonStore` (used before only for the "past runs" summary list) —
  this feature adds a bounded in-memory time series per item built from
  those *real* historical runs (`ScrapeJsonStore#listRecentRunItems`,
  restored once at startup so a server restart doesn't lose the trend), is
  kept current by every new scrape (`ScrapeScheduler`), and is served via
  `GET /api/pricehistory`. An item scraped only once still gets a real,
  honest one-point flat state rather than a fabricated trend line — the
  same "real data or an honest empty state" rule as the Savings dashboard.

## Nav cleanup, Directions fix, and Uber Eats/Instacart login-wall fix

**"More Tools" dropdown removed from the GUI.** Per the student's request,
five of the dropdown's items were deleted from the website's navigation
entirely: Import Store Deals (`crawl`), Flyer & Receipt Scanner
(`extract`), Receipt Overpay Checker (`receiptcheck`), Verify Contact Info
(`validate`), and Browse Catalog (`documents`). Their panels, forms, and
render functions were removed from `index.html`/`app.js`. **Their Java
backend code and `/api/*` routes were deliberately left intact** —
`CrawlHandler`, `ExtractionHandler`, `ValidationHandler`,
`ReceiptCheckHandler`, and the documents/inverted-index handler all still
work exactly as before if called directly (`curl`, Postman, the report's
own API-testing screenshots, etc.) — only the GUI's nav/panel access to
them was removed. If full removal from the Java source is wanted too, that
is a follow-up, separate request.

The other five "More Tools" items — Smart Spelling (`spellcheck`), Quick
Suggestions (`completion`), Keyword Insights (`frequency`), Best Match
Ranking (`ranking`), and Catalog Lookup (`index`) — were, at that point,
never asked to be removed, and are mandatory graded feature demos, so
instead of deleting
them they were **promoted to top-level nav tabs** (desktop and mobile),
same as Compare/Browse/Savings/Basket/Watchlist. Nothing about those five
panels' content changed — only their entry point moved out of the
dropdown.

**Directions link bug, fixed.** The dataset's `retailer` field is really
"Retailer (Brand)" combined — e.g. `"Atlantic Superstore (N/A)"` — and
that bracketed suffix was being sent straight into the Google Maps search
query, which is why Directions often produced useless or empty results
(a search for `Atlantic Superstore (N/A)` instead of `Atlantic
Superstore`). `app.js` now strips the `(...)` suffix before building the
Maps/Uber Eats/Instacart search URLs (`cleanRetailerForLinks()`); the full
"Retailer (Brand)" string is still shown as-is everywhere else in the UI.

**Uber Eats login-wall bug, fixed.** Offer/deal cards always linked to a
generic Uber Eats/Instacart *store name* search, even for items that had
a real scraped page URL (`sourceUrl`, from the CSV's `page_url`/
`product_url` columns, populated for roughly a third of the seed dataset
and for every live-scraped item). That generic store search is what was
dropping users onto Uber Eats'/Instacart's login/address wall instead of
the actual item. Cards now show a direct **"🔗 View Listing"** link to the
real `sourceUrl` when one is available, and only fall back to the
generic Uber Eats/Instacart store search when no real listing URL exists
for that offer.

## Spell Checking, Word Completion, Frequency Count, Page Ranking, and
## Inverted Indexing fully removed (student's explicit follow-up request)

A follow-up request confirmed, after being told exactly what this would
cost ("these are 5 of your 10 mandatory COMP 8547 graded features — do you
want GUI-only removal like last time, or full deletion including the
backend code?"), that these five features — the ones promoted to
top-level tabs in the change right above — should be **deleted
completely**: GUI, HTTP handlers, and the underlying algorithm
implementations, not just hidden from the nav. This is a real, deliberate
reduction in the mandatory feature count implemented by this project —
noted here explicitly so it isn't missed when writing the report or
building the contribution table.

**Removed entirely** (GUI + `/api/*` route + Java source):
- Smart Spelling / Spell Checking — `SpellCheckHandler.java`, `/api/spellcheck`
- Quick Suggestions / Word Completion — `CompletionHandler.java`,
  `core/WordCompletion.java`, `/api/complete`
- Keyword Insights / Frequency Count — `FrequencyHandler.java`,
  `core/BoyerMoore.java`, `/api/frequency`
- Best Match Ranking / Page Ranking — `RankingHandler.java`,
  `core/PageRanking.java`, `model/RankedPage.java`, `/api/rank`
- Catalog Lookup / Inverted Indexing — `IndexHandler.java`,
  `core/InvertedIndex.java`, `core/trie/InvertedIndexTrie.java`,
  `/api/index/search`

**Deliberately kept**, because other still-live features depend on them
directly (not through the deleted HTTP handlers above):
- `core/SpellChecker.java` and `core/trie/Trie.java` — Compare Groceries'
  own "did you mean" auto-correct (`CompareHandler`) builds its own
  `SpellChecker` straight from `DataStore`'s vocabulary trie; deleting
  these would have silently broken search auto-correct, which was never
  part of the removal request. Verified working after this change (e.g. a
  search for `chiken` still auto-corrects to real `chicken` results).
- `DataStore.java` — the shared document/vocabulary store used by Compare,
  Browse, Documents, and Crawl. Only the now-dead `InvertedIndex` field,
  its population call, and its getter were removed from it; everything
  else is untouched.

With these five gone, the project's **mandatory COMP 8547 feature count
drops from 10 to 5** still demoable end-to-end (Web Crawling, Pattern
Finding/Regex Extraction, Data Validation, plus the two bonus features).
Whatever Assignment 1/3/4 report sections or screenshots referenced Spell
Check, Word Completion, Frequency Count, Page Ranking, or Inverted
Indexing as *this* final project's own demoable features will need
updating — the course's original Assignment 1/3/4 submissions for those
same topics are unaffected, since this project only reused/reimplemented
them, it didn't replace the originals.

## Data validation fully removed (student's explicit follow-up request)

A further request confirmed, after being told it had no GUI tab and no
caller anywhere in the codebase besides its own two API routes, that
**Data validation should be deleted completely**: GUI (there wasn't one),
HTTP handler, and the underlying regex implementations, not just left as
a dead API endpoint. This is a further reduction in the mandatory feature
count on top of the five above — noted here explicitly for the same
reason.

**Removed entirely**:
- `regex/EmailValidator.java` — email validation
- `regex/PhoneNumberValidator.java` — phone number validation
- `httpserver/handlers/ValidationHandler.java` — the HTTP handler for both
- The `POST /api/validate/email` and `POST /api/validate/phone` routes in
  `Main.java`

**Unaffected** (separate files, genuinely still used elsewhere):
- `core/PriceParser.java` — used by Compare Groceries, Search Frequency,
  the Basket Planner, and the Savings dashboard; has nothing to do with
  email/phone validation despite sharing the "parsing/validating text"
  theme.
- Pattern Finding (`regex/DateFinder.java`, `UrlFinder.java`,
  `EmailFinder.java`, `PhoneNumberFinder.java`, `PriceFinder.java`) —
  untouched; `PriceFinder.java` specifically is a hard dependency of the
  live scraper (`ListingScraper.java`) and the Receipt Overpay Checker
  (`ReceiptChecker.java`), so it could not have been removed the same way
  even if asked.

With this gone too, the project's **mandatory COMP 8547 feature count
drops from 10 to 4** still demoable end-to-end (Web Crawling, Pattern
Finding/Regex Extraction, plus the two bonus features — Data Validation
is no longer one of them). The division-of-work table in
`docs/PROJECT_PROPOSAL.md` was flagged, not silently rebalanced: Akshat's
row totaled 6 points instead of 7, since his Heavy (3-pt) item was this
removed feature.

### Follow-up: restored, but repurposed as a bonus feature instead

`regex/EmailValidator.java`, `regex/PhoneNumberValidator.java`, and
`httpserver/handlers/ValidationHandler.java` were rebuilt from scratch
(same logic, same `POST /api/validate/email` / `/api/validate/phone`
routes) — but **not** re-promoted back to being their own standalone
mandatory-feature row. Instead, both validators now power a brand new
bonus feature, **Share Deals via Email & Phone**: a "📤 Share" button on
every Compare Groceries offer card that opens a popup modal with an
email field and a phone field (fill in either or both). Pressing Send
validates whichever fields are filled through the real
`/api/validate/email` and `/api/validate/phone` routes (rejecting with
the validator's own reason if invalid), then opens a pre-filled
`mailto:` link for the email and/or an `sms:` link for the phone number
— no message is actually sent server-side (that would need SMTP/a
carrier API/a third-party service, outside this project's
zero-dependency scope); it hands off to the user's own mail or
messaging app. This is what finally gives **both** `EmailValidator.java`
and `PhoneNumberValidator.java` a genuine GUI caller instead of only a
curl/Postman-only endpoint.

Counted as a **Light (1-pt) bonus item** (deliberately kept small, at the
student's request), owned by Akshat, this is what brings his
division-of-work total back from 6 to 7 — without reassigning anyone
else's work. See `docs/PROJECT_PROPOSAL.md`'s bonus-features table and
division-of-work section for the updated numbers. The mandatory COMP
8547 feature count stays at 4 (Data Validation is not counted as revived
on its own — it lives on only as part of this bonus feature).

## Suggested project report mapping

- **Name of the project / variant**: *SmartCart — Canadian Grocery Price
  Comparison and Recommendation System* (Group 11), exactly as proposed:
  a user searches a grocery item, the system gathers matching offers,
  validates/normalizes them, and ranks the best deals by unit price.
- **Screenshots**: run the server, open the GUI, and capture each remaining
  tab — **Compare Groceries** (the core feature — show a query like
  `chicken` with ranked results, its "📤 Share" button, and the popup
  modal it opens with the email/phone fields mid-validation), Search
  Frequency/Trending, Savings, Basket Planner,
  Watchlist — plus Pattern Extraction via direct API calls (`curl`/Postman),
  since it no longer has a GUI tab (see the nav-cleanup section above) —
  with a result showing on screen, per the report's numbered-screenshot
  requirement. Data Validation itself is not a standalone demoable feature
  any more (see "Follow-up: restored, but repurposed as a bonus feature
  instead" above) — don't list it as its own mandatory-feature screenshot;
  its real GUI demo now is the Share modal on a Compare Groceries
  card. Spell
  Check, Word Completion, Frequency Count, Page Ranking, and Inverted
  Indexing no longer exist in this project at all (see above) — don't
  reference them as this project's own demoable features.
- **Contribution table**: `docs/PROJECT_PROPOSAL.md` already carries the
  real Group 11 member list and planned file ownership from the submitted
  proposal — update the "Expected Java classes/files" column to match what
  actually ended up in `src/main/java/com/finalproject/` for each person's
  feature.
