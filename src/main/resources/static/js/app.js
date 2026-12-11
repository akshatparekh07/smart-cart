"use strict";

/**
 * Frontend for SmartCart — a grocery price comparison site. Plain vanilla
 * JS, no build step and no framework, so it runs straight from the bundled
 * Java backend with zero setup. Error handling is treated as a first-class
 * concern throughout: every network call is wrapped, every form validates
 * client-side before it ever reaches the server, unexpected JS errors are
 * caught globally, and the user always sees what went wrong in plain
 * language (both inline and as a toast) rather than a silent failure.
 */

const API_BASE = "/api";
const SAMPLE_QUERIES = ["chicken", "milk", "coffee", "bread", "eggs", "rice", "cheese", "apples"];

// One emoji per Browse category (see data/CategoryClassifier.java on the
// backend, which this list's keys must match) - used as the fallback for
// a product thumbnail, so a missing/broken scraped image never shows a
// browser's default broken-image icon, just a sensible stand-in instead.
const CATEGORY_EMOJI = {
  "Produce": "🥦",
  "Dairy and eggs": "🥚",
  "Meat and seafood": "🍗",
  "Bakery": "🍞",
  "Beverages": "☕",
  "Pantry staples": "🍚",
  "Snacks and sweets": "🍫",
  "Other": "🛒",
};

function categoryEmoji(category) {
  return CATEGORY_EMOJI[category] || "🛒";
}

// Per-product emoji, checked against the product's own name before falling
// back to the (much coarser) per-category emoji above. Without this every
// single meat-and-seafood item - ground chicken, chicken strips, chicken
// wieners, drumsticks - rendered the exact same 🍗, which looked like a
// bug even though it was "working as designed" (no real scraped image for
// that offer). Ordered most-specific-first since product names are messy,
// multi-word strings (e.g. "wieners" must be checked before a looser
// "chicken" match would otherwise win on a chicken-wiener product).
const PRODUCT_EMOJI_RULES = [
  [/\b(wieners?|hot ?dogs?|sausages?|bratwurst|chorizo|salami|pepperoni)\b/i, "🌭"],
  [/\b(bacon|ham|prosciutto|pork)\b/i, "🥓"],
  [/\b(beef|steak|burger)\b/i, "🥩"],
  [/\b(turkey)\b/i, "🦃"],
  [/\b(chicken|poultry|wings?|drumsticks?|thighs?)\b/i, "🍗"],
  [/\b(shrimp|prawns?|salmon|tuna|cod|tilapia|seafood|crab|lobster|squid|fish)\b/i, "🐟"],
  [/\b(eggs?)\b/i, "🥚"],
  [/\b(milk)\b/i, "🥛"],
  [/\b(cheese|cheddar|mozzarella|parmesan|feta)\b/i, "🧀"],
  [/\b(yog?hurt)\b/i, "🥣"],
  [/\b(butter|margarine)\b/i, "🧈"],
  [/\b(apples?)\b/i, "🍎"],
  [/\b(bananas?)\b/i, "🍌"],
  [/\b(onions?)\b/i, "🧅"],
  [/\b(potato(es)?)\b/i, "🥔"],
  [/\b(tomato(es)?)\b/i, "🍅"],
  [/\b(carrots?)\b/i, "🥕"],
  [/\b(lettuce|spinach|kale|salad)\b/i, "🥬"],
  [/\b(peppers?)\b/i, "🫑"],
  [/\b(oranges?|clementines?|citrus)\b/i, "🍊"],
  [/\b(grapes?)\b/i, "🍇"],
  [/\b(avocado(s)?)\b/i, "🥑"],
  [/\b(broccoli)\b/i, "🥦"],
  [/\b(mushrooms?)\b/i, "🍄"],
  [/\b(garlic)\b/i, "🧄"],
  [/\b(bagels?)\b/i, "🥯"],
  [/\b(croissants?)\b/i, "🥐"],
  [/\b(cakes?|cupcakes?|pastr(y|ies)|donuts?|doughnuts?)\b/i, "🍰"],
  [/\b(cookies?|biscuits?)\b/i, "🍪"],
  [/\b(pies?)\b/i, "🥧"],
  [/\b(bread|buns?|baguettes?|rolls?)\b/i, "🍞"],
  [/\b(coffee)\b/i, "☕"],
  [/\b(tea)\b/i, "🍵"],
  [/\b(juice)\b/i, "🧃"],
  [/\b(water)\b/i, "💧"],
  [/\b(soda|pop|cola)\b/i, "🥤"],
  [/\b(beer)\b/i, "🍺"],
  [/\b(wine)\b/i, "🍷"],
  [/\b(flour)\b/i, "🌾"],
  [/\b(rice)\b/i, "🍚"],
  [/\b(pasta|spaghetti|noodles?|macaroni|penne)\b/i, "🍝"],
  [/\b(cereal)\b/i, "🥣"],
  [/\b(soup|canned)\b/i, "🥫"],
  [/\b(beans?|lentils?|chickpeas?)\b/i, "🫘"],
  [/\b(chips?|crisps?)\b/i, "🍟"],
  [/\b(chocolate|candy|candies)\b/i, "🍫"],
  [/\b(ice ?cream)\b/i, "🍦"],
  [/\b(popcorn)\b/i, "🍿"],
  [/\b(nuts?|peanuts?|almonds?|cashews?)\b/i, "🥜"],
];

function productEmoji(productName, category) {
  if (productName) {
    for (const [pattern, emoji] of PRODUCT_EMOJI_RULES) {
      if (pattern.test(productName)) return emoji;
    }
  }
  return categoryEmoji(category);
}

// One accent color per category - gives each Browse section and its cards
// a distinct visual identity at a glance, not just a different emoji
// buried in the text.
const CATEGORY_COLOR = {
  "Produce": "#16a34a",
  "Dairy and eggs": "#d97706",
  "Meat and seafood": "#dc2626",
  "Bakery": "#b45309",
  "Beverages": "#0891b2",
  "Pantry staples": "#7c3aed",
  "Snacks and sweets": "#db2777",
  "Other": "#64748b",
};

function categoryColor(category) {
  return CATEGORY_COLOR[category] || "#64748b";
}

function qs(selector, scope) {
  return (scope || document).querySelector(selector);
}
function qsa(selector, scope) {
  return Array.from((scope || document).querySelectorAll(selector));
}

function escapeHtml(value) {
  return String(value)
    .replace(/&/g, "&amp;")
    .replace(/</g, "&lt;")
    .replace(/>/g, "&gt;")
    .replace(/"/g, "&quot;");
}

function renderJson(container, data) {
  container.innerHTML = "<pre>" + escapeHtml(JSON.stringify(data, null, 2)) + "</pre>";
}

function renderError(container, message) {
  container.innerHTML =
    '<div class="empty-state"><span class="empty-icon">⚠️</span><p><span class="badge err">Something went wrong</span><br>' +
    escapeHtml(message) + "</p></div>";
  toast(message, "err");
}

/**
 * Ripple click feedback, delegated once on the document so every button -
 * present now or rendered later - gets it with no per-element wiring.
 */
function initRipple() {
  document.addEventListener("pointerdown", (event) => {
    const btn = event.target.closest("button");
    if (!btn || btn.disabled) return;
    const rect = btn.getBoundingClientRect();
    const size = Math.max(rect.width, rect.height) * 1.6;
    const ripple = document.createElement("span");
    ripple.className = "ripple";
    ripple.style.width = ripple.style.height = size + "px";
    ripple.style.left = (event.clientX - rect.left - size / 2) + "px";
    ripple.style.top = (event.clientY - rect.top - size / 2) + "px";
    btn.appendChild(ripple);
    ripple.addEventListener("animationend", () => ripple.remove());
  });
}

/**
 * 3D "tilt toward the cursor" hover effect for any `.tilt-card` element,
 * delegated on the document (so it works on cards rendered long after
 * page load, e.g. a fresh Savings/Browse render) and skipped on touch
 * devices via the `.tilt-card` CSS's own `(hover: hover) and (pointer:
 * fine)` guard - this just no-ops harmlessly there.
 */
function initTiltEffect() {
  const MAX_TILT_DEG = 7;
  document.addEventListener("pointermove", (event) => {
    if (event.pointerType === "touch") return;
    const card = event.target.closest(".tilt-card");
    if (!card) return;
    const rect = card.getBoundingClientRect();
    const px = (event.clientX - rect.left) / rect.width;
    const py = (event.clientY - rect.top) / rect.height;
    const rotateY = (px - 0.5) * MAX_TILT_DEG * 2;
    const rotateX = (0.5 - py) * MAX_TILT_DEG * 2;
    card.style.transform =
      "perspective(700px) rotateX(" + rotateX.toFixed(2) + "deg) rotateY(" + rotateY.toFixed(2) + "deg) translateY(-3px)";
    card.style.setProperty("--glare-x", (px * 100).toFixed(1) + "%");
    card.style.setProperty("--glare-y", (py * 100).toFixed(1) + "%");
  });
  document.addEventListener("pointerout", (event) => {
    const card = event.target.closest(".tilt-card");
    if (!card) return;
    if (event.relatedTarget && card.contains(event.relatedTarget)) return;
    card.style.transform = "";
  });
}

/**
 * Turns a `.carousel-wrap` (see style.css) into a real interactive slider:
 * synced dot pagination, arrow buttons that scroll one card at a time,
 * autoplay that pauses the instant a person interacts with it, and - on
 * desktop only, touch keeps its native smooth finger-swipe - click-and-
 * drag-with-momentum, the same physical feel as a native app carousel.
 */
function initCarousel(wrap) {
  const track = wrap.querySelector(".carousel-track");
  const prevBtn = wrap.querySelector(".carousel-prev");
  const nextBtn = wrap.querySelector(".carousel-next");
  const dotsWrap = wrap.querySelector(".carousel-dots");
  const cards = track ? Array.from(track.children) : [];
  if (!track || !cards.length) return;

  if (dotsWrap) {
    dotsWrap.innerHTML = cards
      .map((_, i) => '<button class="carousel-dot" data-index="' + i + '" aria-label="Go to item ' + (i + 1) + '"></button>')
      .join("");
  }
  const dots = dotsWrap ? Array.from(dotsWrap.children) : [];

  function nearestIndex() {
    let best = 0;
    let bestDist = Infinity;
    cards.forEach((card, i) => {
      const dist = Math.abs(card.offsetLeft - track.scrollLeft);
      if (dist < bestDist) { bestDist = dist; best = i; }
    });
    return best;
  }

  function scrollToIndex(index) {
    const clamped = Math.max(0, Math.min(cards.length - 1, index));
    track.scrollTo({ left: cards[clamped].offsetLeft, behavior: "smooth" });
  }

  function updateChrome() {
    const idx = nearestIndex();
    dots.forEach((dot, i) => dot.classList.toggle("active", i === idx));
    if (prevBtn) prevBtn.disabled = track.scrollLeft <= 4;
    if (nextBtn) nextBtn.disabled = track.scrollLeft >= track.scrollWidth - track.clientWidth - 4;
  }

  let scrollRaf = null;
  track.addEventListener("scroll", () => {
    if (scrollRaf) return;
    scrollRaf = requestAnimationFrame(() => { updateChrome(); scrollRaf = null; });
  }, { passive: true });

  if (prevBtn) prevBtn.addEventListener("click", () => scrollToIndex(nearestIndex() - 1));
  if (nextBtn) nextBtn.addEventListener("click", () => scrollToIndex(nearestIndex() + 1));
  dots.forEach((dot) => dot.addEventListener("click", () => scrollToIndex(Number(dot.dataset.index))));

  // ---- Autoplay: advances one card at a time, pauses on any interaction ----
  let autoplayId = null;
  function stopAutoplay() { if (autoplayId) clearInterval(autoplayId); autoplayId = null; }
  function startAutoplay() {
    stopAutoplay();
    if (cards.length < 2) return;
    autoplayId = setInterval(() => {
      const idx = nearestIndex();
      scrollToIndex(idx >= cards.length - 1 ? 0 : idx + 1);
    }, 4200);
  }
  wrap.addEventListener("mouseenter", stopAutoplay);
  wrap.addEventListener("mouseleave", startAutoplay);
  wrap.addEventListener("focusin", stopAutoplay);
  wrap.addEventListener("focusout", startAutoplay);

  // ---- Desktop click-and-drag with momentum (touch keeps native scrolling) ----
  let dragging = false;
  let moved = false;
  let startX = 0;
  let startScroll = 0;
  let lastX = 0;
  let lastT = 0;
  let velocity = 0;
  let momentumId = null;

  track.addEventListener("pointerdown", (event) => {
    if (event.pointerType === "touch") return;
    // Clicking a real control inside a card (Follow button, action links,
    // form fields) should behave like a normal click, not start a drag.
    // Capturing the pointer here would steal the click/pointerup from the
    // control, so skip drag-tracking entirely when the press starts on one.
    if (event.target.closest("button, a, input, select, textarea, label")) {
      return;
    }
    dragging = true;
    moved = false;
    startX = event.clientX;
    startScroll = track.scrollLeft;
    lastX = event.clientX;
    lastT = performance.now();
    velocity = 0;
    if (momentumId) cancelAnimationFrame(momentumId);
    track.classList.add("dragging");
    track.setPointerCapture(event.pointerId);
    stopAutoplay();
  });
  track.addEventListener("pointermove", (event) => {
    if (!dragging) return;
    const dx = event.clientX - startX;
    if (Math.abs(dx) > 5) moved = true;
    track.scrollLeft = startScroll - dx;
    const now = performance.now();
    const dt = now - lastT || 16;
    velocity = (event.clientX - lastX) / dt;
    lastX = event.clientX;
    lastT = now;
  });
  function endDrag() {
    if (!dragging) return;
    dragging = false;
    track.classList.remove("dragging");
    let vel = -velocity * 16;
    function glide() {
      if (Math.abs(vel) < 0.5) { updateChrome(); startAutoplay(); return; }
      track.scrollLeft += vel;
      vel *= 0.92;
      momentumId = requestAnimationFrame(glide);
    }
    momentumId = requestAnimationFrame(glide);
  }
  track.addEventListener("pointerup", endDrag);
  track.addEventListener("pointercancel", endDrag);
  track.addEventListener("pointerleave", () => { if (dragging) endDrag(); });
  // A drag that actually moved the track shouldn't also fire the click on
  // whatever was under the pointer (e.g. an action-link) when released.
  track.addEventListener("click", (event) => {
    if (moved) { event.preventDefault(); event.stopPropagation(); moved = false; }
  }, true);

  updateChrome();
  startAutoplay();
}

function initAllCarousels(scope) {
  qsa(".carousel-wrap", scope).forEach(initCarousel);
}

/**
 * Builds a product thumbnail, shared by the search-result offer cards and
 * the Browse view's category/deal cards: a real scraped image when one was
 * found (see the backend's GroceryItem#imageUrl), with graceful,
 * client-side fallback to a category emoji if there's no image at all, or
 * if the image genuinely fails to load (many retailer/deal sites block
 * hotlinking, so some broken thumbnails are expected - this never shows
 * the browser's default broken-image icon for that).
 */
function renderThumb(imageUrl, productName, category, sizeClass) {
  const emoji = productEmoji(productName, category);
  const color = categoryColor(category);
  const cls = sizeClass || "offer-thumb";
  const fallbackStyle = 'background:' + color + '22;color:' + color + ';';
  // Product photos are no longer shown (scraped images were mostly logos and banners), so every
  // card uses its category emoji, the same as every other card.
  return '<div class="' + cls + '" style="' + fallbackStyle + '">' + emoji + "</div>";
}

/**
 * "Get directions" + "Order delivery" links for an offer/deal card. Both
 * are plain, no-API-key search links built client-side from the retailer
 * name and whatever location text the record has (plus the chosen "near
 * me" city, if any, to disambiguate a chain with many locations) - NOT a
 * verified link to the exact store or the exact product. Google Maps gets
 * a place search so it's honest about being "find this store", not a
 * pinpointed address we don't have; the delivery links are a storefront
 * search on each app, since we have no guarantee the specific item is
 * listed there. Framed plainly in the UI as a jumping-off point, not a
 * guaranteed match.
 */
/**
 * The dataset's "retailer" field is really "Retailer (Brand)" — e.g.
 * "Atlantic Superstore (N/A)" or "Superstore (PC Blue Menu)" — and that
 * bracketed brand/placeholder is meaningless to a map or delivery-app
 * search (it was literally sending Google Maps a query containing the
 * text "(N/A)", which is why Directions often turned up nothing useful).
 * Strip it for link-building only; the full "Retailer (Brand)" string is
 * still shown as-is everywhere else in the UI.
 */
function cleanRetailerForLinks(retailer) {
  return (retailer || "").replace(/\s*\([^)]*\)\s*$/, "").trim() || retailer || "";
}

/**
 * A single "📍 Directions" link for one specific store branch's own street
 * address (not the generic city-level search renderActionLinks builds) -
 * used inside the per-branch location list below, where we actually know
 * exactly which address to point at.
 */
function renderBranchDirectionsLink(retailer, branchAddress) {
  const cleanRetailer = cleanRetailerForLinks(retailer);
  const placeQuery = [cleanRetailer, branchAddress].filter(Boolean).join(", ");
  const mapsUrl = "https://www.google.com/maps/search/?api=1&query=" + encodeURIComponent(placeQuery);
  return '<a class="action-link" href="' + mapsUrl + '" target="_blank" rel="noopener">📍 Directions</a>';
}

/**
 * Several rows in the bundled dataset are the exact same product at the
 * exact same price from the exact same retailer/city - e.g. four different
 * No Frills branches in Windsor all carrying "Neilson Chocolate Milk,
 * 750 mL" at $1.00 - and without grouping, Compare Groceries showed the
 * same-looking card four or five times in a row. This collapses every
 * offer sharing a backend-computed dedupeKey (see
 * GroceryCatalog#parseBranchLocation / GroceryItem#dedupeKey on the Java
 * side) into ONE representative offer, collecting every distinct
 * branchLocation (store name + address) it saw along the way onto that
 * representative as branchLocations - so one card is shown, with every
 * real branch that carries it listed underneath, each with its own precise
 * Directions link, instead of one near-identical card per branch.
 */
function groupDuplicateOffers(offers) {
  const groups = [];
  const indexByKey = new Map();
  offers.forEach((offer) => {
    const key = offer.dedupeKey ||
      [offer.productName, offer.retailer, offer.category, offer.priceText, offer.location]
        .join("\u0001").toLowerCase();
    if (indexByKey.has(key)) {
      const group = groups[indexByKey.get(key)];
      if (offer.branchLocation && group.branchLocations.indexOf(offer.branchLocation) === -1) {
        group.branchLocations.push(offer.branchLocation);
      }
    } else {
      indexByKey.set(key, groups.length);
      groups.push(Object.assign({}, offer, {
        branchLocations: offer.branchLocation ? [offer.branchLocation] : [],
      }));
    }
  });
  return groups;
}

/**
 * The "Available at N locations" list shown under a card whose offer was
 * carried by more than one real store branch (see groupDuplicateOffers) -
 * each branch's own name/address, with its own precise Directions link,
 * rather than one generic city-level link shared by every branch.
 */
function renderBranchLocationList(retailer, branchLocations) {
  if (!branchLocations || branchLocations.length < 2) {
    return "";
  }
  const rows = branchLocations
    .map(
      (branch) =>
        '<li class="offer-location-row">' +
          '<span class="offer-location-label">' + escapeHtml(branch) + "</span>" +
          renderBranchDirectionsLink(retailer, branch) +
        "</li>"
    )
    .join("");
  return (
    '<div class="offer-locations">' +
      '<div class="offer-locations-heading">Available at ' + branchLocations.length + " locations:</div>" +
      '<ul class="offer-locations-list">' + rows + "</ul>" +
    "</div>"
  );
}

function renderActionLinks(retailer, location, sourceUrl) {
  if (!retailer) return "";
  const cleanRetailer = cleanRetailerForLinks(retailer);
  const city = getActiveCity();
  const placeQuery = [cleanRetailer, location || "", city && !location ? city : ""]
    .filter(Boolean)
    .join(", ");
  const mapsUrl = "https://www.google.com/maps/search/?api=1&query=" + encodeURIComponent(placeQuery);

  const directionsLink = '<a class="action-link" href="' + mapsUrl + '" target="_blank" rel="noopener">📍 Directions</a>';

  // When we actually scraped a real link to this exact item's listing, open THAT directly —
  // it's the genuine page the item is on, with no marketplace login wall in the way. Only
  // fall back to generic Uber Eats/Instacart store-name searches (which can't point at the
  // specific item, and often gate store browsing behind a sign-in/address prompt) when we
  // have no real listing URL for this offer.
  if (sourceUrl && /^https?:\/\//i.test(sourceUrl)) {
    return (
      '<div class="action-links">' +
        '<a class="action-link" href="' + escapeHtml(sourceUrl) + '" target="_blank" rel="noopener">🔗 View Listing</a>' +
        directionsLink +
      "</div>"
    );
  }

  const uberEatsUrl = "https://www.ubereats.com/search?q=" + encodeURIComponent(cleanRetailer);
  const instacartUrl = "https://www.instacart.com/store/s?k=" + encodeURIComponent(cleanRetailer);
  return (
    '<div class="action-links">' +
      directionsLink +
      '<a class="action-link" href="' + uberEatsUrl + '" target="_blank" rel="noopener">🛵 Uber Eats</a>' +
      '<a class="action-link" href="' + instacartUrl + '" target="_blank" rel="noopener">🛒 Instacart</a>' +
    "</div>"
  );
}

// ------------------------------------------------------------ Watchlist
// New feature: "follow" a real offer from any card; the watchlist itself
// lives only in this browser's localStorage (recordId + the real price at
// the moment followed) - see activateTab("watchlist") for the server round
// trip that re-checks current prices.

const WATCHLIST_STORAGE_KEY = "smartcart_watchlist";

function getWatchlist() {
  try {
    const raw = localStorage.getItem(WATCHLIST_STORAGE_KEY);
    return raw ? JSON.parse(raw) : [];
  } catch (error) {
    return [];
  }
}

function saveWatchlist(list) {
  try {
    localStorage.setItem(WATCHLIST_STORAGE_KEY, JSON.stringify(list));
  } catch (error) {
    // localStorage unavailable (private browsing, quota) - the follow button
    // simply won't persist; nothing else in the app depends on it.
  }
}

function isFollowed(recordId) {
  return getWatchlist().some((w) => w.recordId === recordId);
}

function toggleFollow(recordId, productName, retailer, rawAmount, priceText) {
  const list = getWatchlist();
  const idx = list.findIndex((w) => w.recordId === recordId);
  if (idx !== -1) {
    list.splice(idx, 1);
    saveWatchlist(list);
    toast("Removed from your watchlist.", "ok");
    return false;
  }
  list.push({
    recordId,
    productName,
    retailer,
    priceAtFollow: typeof rawAmount === "number" ? rawAmount : null,
    priceTextAtFollow: priceText || null,
    followedAt: new Date().toISOString(),
  });
  saveWatchlist(list);
  toast("Added to your watchlist — check the ⭐ Watchlist tab any time.", "ok");
  return true;
}

/**
 * Share Deals via Email/Phone (bonus, student's own design) - a single
 * "📤 Share" button on each offer card. Clicking it opens one shared modal
 * (#shareModal in index.html) with an email field and a phone field - the
 * user can fill in either one, or both. Hitting Send in the modal
 * validates whichever field(s) have something typed through the real Data
 * Validation feature (POST /api/validate/email -> regex/EmailValidator.java,
 * POST /api/validate/phone -> regex/PhoneNumberValidator.java) - an invalid
 * field shows that validator's own human-readable reason right under it,
 * and nothing is sent until every filled-in field is valid.
 *
 * Only on success does this hand off to the device's own apps: a valid
 * email opens the user's mail client via a plain mailto: link, and a valid
 * phone opens the user's messaging app via an sms: link - both pre-filled
 * with the deal's name/retailer/price. No message is actually sent by
 * this server (that would need a third-party mail/SMS API or SMTP setup,
 * outside this project's zero-dependency scope); this just hands off to
 * the browser/OS the same way clicking any other mailto:/sms: link would.
 * This is what finally gives EmailValidator.java and PhoneNumberValidator.java
 * a real GUI caller, not just curl/Postman-only API endpoints.
 */
function renderShareButton(item) {
  if (!item || !item.productName) return "";
  const payload = [item.productName, item.retailer || "", item.priceText || ""]
    .map((v) => escapeHtml(String(v)));
  return (
    '<button type="button" class="share-btn" ' +
      'data-share-product="' + payload[0] + '" data-share-retailer="' + payload[1] + '" ' +
      'data-share-price="' + payload[2] + '" title="Share this deal">📤 Share</button>'
  );
}

/** Opens the shared #shareModal, pre-filled with this one offer's deal summary. */
function openShareModal(product, retailer, price) {
  const modal = qs("#shareModal");
  if (!modal) return;
  modal.dataset.dealProduct = product;
  modal.dataset.dealRetailer = retailer;
  modal.dataset.dealPrice = price;
  qs("#shareModalSummary").textContent =
    product + (retailer ? " at " + retailer : "") + (price ? " for " + price : "");
  qs("#shareEmailInput").value = "";
  qs("#sharePhoneInput").value = "";
  [qs("#shareEmailError"), qs("#sharePhoneError"), qs("#shareGeneralError")].forEach((el) => {
    el.hidden = true;
  });
  modal.hidden = false;
  qs("#shareEmailInput").focus();
}

function closeShareModal() {
  const modal = qs("#shareModal");
  if (modal) modal.hidden = true;
}

/** Validates one field via a real Data Validation route; returns the failure reason, or null if the field was empty or valid. */
async function validateShareField(path, fieldName, value) {
  if (!value) return null; // empty is fine here - the field is optional, "at least one" is checked separately
  const result = await callApi(path, { method: "POST", body: JSON.stringify({ [fieldName]: value }) });
  return result.valid ? null : result.reason;
}

async function handleShareSend() {
  const modal = qs("#shareModal");
  const emailInput = qs("#shareEmailInput");
  const phoneInput = qs("#sharePhoneInput");
  const emailError = qs("#shareEmailError");
  const phoneError = qs("#sharePhoneError");
  const generalError = qs("#shareGeneralError");
  const sendBtn = qs("#shareModalSend");

  const email = emailInput.value.trim();
  const phone = phoneInput.value.trim();
  [emailError, phoneError, generalError].forEach((el) => { el.hidden = true; });

  if (!email && !phone) {
    generalError.textContent = "⚠️ Enter an email, a phone number, or both.";
    generalError.hidden = false;
    return;
  }

  sendBtn.disabled = true;
  try {
    const [emailReason, phoneReason] = await Promise.all([
      validateShareField("/validate/email", "email", email),
      validateShareField("/validate/phone", "phone", phone),
    ]);

    let hasError = false;
    if (emailReason) {
      emailError.textContent = "⚠️ " + emailReason;
      emailError.hidden = false;
      hasError = true;
    }
    if (phoneReason) {
      phoneError.textContent = "⚠️ " + phoneReason;
      phoneError.hidden = false;
      hasError = true;
    }
    if (hasError) return;

    const dealProduct = modal.dataset.dealProduct;
    const dealRetailer = modal.dataset.dealRetailer || "a local store";
    const dealPrice = modal.dataset.dealPrice || "a great price";

    const subject = "💰 Deal alert: " + dealProduct + " for " + dealPrice;
    // A friendlier, multi-line body for email - a greeting, the deal spelled
    // out on its own lines so it's easy to scan, and a light sign-off.
    const emailBody =
      "Hey!\n\n" +
      "Found this on SmartCart and thought you'd want to grab it:\n\n" +
      "🛒 " + dealProduct + "\n" +
      "🏷️ " + dealPrice + " at " + dealRetailer + "\n\n" +
      "Thought it might be worth it before it's gone!\n\n" +
      "— Sent via SmartCart";
    // SMS apps handle long, multi-line bodies poorly (and some strip query
    // strings entirely), so this stays a single short line instead.
    const smsBody =
      "Deal alert! " + dealProduct + " is " + dealPrice + " at " + dealRetailer + " — saw it on SmartCart.";

    if (email) {
      window.location.href =
        "mailto:" + encodeURIComponent(email) +
        "?subject=" + encodeURIComponent(subject) + "&body=" + encodeURIComponent(emailBody);
    }
    if (phone) {
      // sms: URI support (and its query-string syntax) varies by platform -
      // this is a best-effort hand-off, same spirit as mailto: above, not a
      // guaranteed send. Opened in a new tab so it doesn't fight mailto:
      // above for the current tab's navigation when both are filled in.
      window.open("sms:" + encodeURIComponent(phone) + "?body=" + encodeURIComponent(smsBody), "_blank");
    }
    closeShareModal();
    toast("Opening your " + (email && phone ? "email and messaging apps" : email ? "email client" : "messaging app") + " to share this deal…", "ok");
  } catch (error) {
    generalError.textContent = "⚠️ " + (error.message || "Couldn't validate that - try again.");
    generalError.hidden = false;
  } finally {
    sendBtn.disabled = false;
  }
}

/** A small ⭐ Follow / Following toggle button - needs the offer's real recordId, so items without one (shouldn't normally happen) just get no button. */
function renderFollowButton(item) {
  if (!item || !item.recordId) return "";
  const followed = isFollowed(item.recordId);
  const payload = [
    item.recordId, item.productName || "", item.retailer || "",
    typeof item.rawAmount === "number" ? item.rawAmount : "", item.priceText || "",
  ].map((v) => escapeHtml(String(v)));
  return (
    '<button type="button" class="follow-btn' + (followed ? " following" : "") + '" ' +
      'data-follow-recordid="' + payload[0] + '" data-follow-name="' + payload[1] + '" ' +
      'data-follow-retailer="' + payload[2] + '" data-follow-rawamount="' + payload[3] + '" ' +
      'data-follow-pricetext="' + payload[4] + '" ' +
      'title="' + (followed ? "Remove from watchlist" : "Follow this price") + '">' +
      (followed ? "★ Following" : "☆ Follow") +
    "</button>"
  );
}

function renderSkeleton(container, rows) {
  const count = rows || 3;
  let items = "";
  for (let i = 0; i < count; i++) items += '<div class="skeleton-card" style="animation-delay:' + (i * 0.08) + 's"></div>';
  container.innerHTML = '<div class="skeleton-list">' + items + "</div>";
}

// ---------------------------------------------------------------- Toasts

function toast(message, kind) {
  const host = qs("#toastHost");
  if (!host) return;
  const el = document.createElement("div");
  el.className = "toast" + (kind === "ok" ? " toast-ok" : "");
  el.innerHTML =
    '<span class="toast-icon">' + (kind === "ok" ? "✅" : "⚠️") + "</span><span>" + escapeHtml(message) + "</span>";
  host.appendChild(el);
  setTimeout(() => {
    el.classList.add("toast-fade");
    setTimeout(() => el.remove(), 220);
  }, 4200);
}

// ------------------------------------------------------ Global error traps
// Error handling is a top priority everywhere: catch anything that slips
// past a local try/catch (a bug in a render function, a bad selector, etc.)
// so the user always gets a visible, friendly message instead of a dead UI.

window.addEventListener("error", (event) => {
  toast("Something unexpected happened on this page. Try again, or refresh.", "err");
});
window.addEventListener("unhandledrejection", (event) => {
  toast("Something unexpected happened while talking to the server.", "err");
});
window.addEventListener("online", () => {
  qs("#offlineBanner").hidden = true;
  toast("Back online.", "ok");
  checkHealth();
});
window.addEventListener("offline", () => {
  qs("#offlineBanner").hidden = false;
});

/**
 * Wraps fetch() with: JSON (de)serialization, a client-side timeout so a
 * hung request can't freeze the UI forever, and uniform error extraction
 * from both network failures and the backend's structured JSON error body.
 */
async function callApi(path, options) {
  if (navigator.onLine === false) {
    throw new Error("You're offline right now — check your connection and try again.");
  }
  const controller = new AbortController();
  const timeoutId = setTimeout(() => controller.abort(), 20000);
  try {
    const response = await fetch(API_BASE + path, {
      ...options,
      signal: controller.signal,
      headers: { "Content-Type": "application/json", ...(options && options.headers) },
    });
    let body = null;
    const text = await response.text();
    if (text) {
      try {
        body = JSON.parse(text);
      } catch (parseError) {
        throw new Error("The server sent back something we couldn't understand. Please try again.");
      }
    }
    if (!response.ok) {
      const message = (body && body.message) || ("That didn't work (status " + response.status + "). Please try again.");
      throw new Error(message);
    }
    return body;
  } catch (error) {
    if (error.name === "AbortError") {
      throw new Error("That took too long to respond. Please try again in a moment.");
    }
    if (error instanceof TypeError) {
      throw new Error("Couldn't reach SmartCart's server. Please check your connection and try again.");
    }
    throw error;
  } finally {
    clearTimeout(timeoutId);
  }
}

function formToParams(form) {
  const data = new FormData(form);
  const params = new URLSearchParams();
  for (const [key, value] of data.entries()) {
    if (value !== "" && value !== null) params.set(key, value);
  }
  return params;
}

function formToObject(form) {
  const data = new FormData(form);
  const obj = {};
  for (const [key, value] of data.entries()) {
    const field = form.elements.namedItem(key);
    if (field && field.type === "checkbox") {
      obj[key] = field.checked;
    } else if (field && field.type === "number") {
      if (value !== "") obj[key] = Number(value);
    } else if (value !== "") {
      obj[key] = value;
    }
  }
  for (const el of form.elements) {
    if (el.type === "checkbox" && !(el.name in obj)) obj[el.name] = false;
  }
  return obj;
}

// ------------------------------------------------- Client-side validation
// Catch obviously-bad input before it ever leaves the browser, so the user
// gets instant feedback instead of waiting on a round trip for an error
// the form could have caught itself.

function validateForm(form) {
  const problems = [];
  qsa("[required]", form).forEach((el) => {
    el.classList.remove("invalid");
    const value = (el.value || "").trim();
    if (!value) {
      problems.push({ el, message: fieldLabel(el) + " is required." });
    } else if (el.type === "number") {
      const n = Number(value);
      const min = el.min !== "" ? Number(el.min) : null;
      const max = el.max !== "" ? Number(el.max) : null;
      if (isNaN(n)) problems.push({ el, message: fieldLabel(el) + " must be a number." });
      else if (min !== null && n < min) problems.push({ el, message: fieldLabel(el) + " must be at least " + min + "." });
      else if (max !== null && n > max) problems.push({ el, message: fieldLabel(el) + " must be at most " + max + "." });
    }
  });
  if (problems.length) problems[0].el.classList.add("invalid");
  return problems;
}

function fieldLabel(el) {
  const label = el.closest("label");
  if (label) {
    const text = Array.from(label.childNodes)
      .filter((n) => n.nodeType === Node.TEXT_NODE)
      .map((n) => n.textContent.trim())
      .join(" ")
      .trim();
    if (text) return text;
  }
  return el.name || "This field";
}

// ----------------------------------------------------- Compare rendering

function unitLabel(category) {
  if (category === "weight-g") return "g";
  if (category === "volume-ml") return "mL";
  if (category === "each") return "item";
  return null;
}

const BACK_TO_BROWSE_LINK = '<button type="button" class="browse-back-link" id="backToBrowseLink">← Back to browsing all categories</button>';

function renderCompareResults(container, data) {
  if (!data.offers || data.offers.length === 0) {
    const suggestions = data.didYouMean && data.didYouMean.length
      ? '<div class="empty-state"><span class="empty-icon">🤔</span><p>No exact match for <strong>' +
        escapeHtml(data.query) + "</strong>. Did you mean: " +
        data.didYouMean.map((w) => "<strong>" + escapeHtml(w) + "</strong>").join(", ") +
        "?</p></div>"
      : '<div class="empty-state"><span class="empty-icon">🫙</span><p>No matches yet for <strong>' +
        escapeHtml(data.query) + "</strong>. Try another item, or a shorter word.</p></div>";
    container.innerHTML = BACK_TO_BROWSE_LINK + suggestions;
    return;
  }

  // Collapse same-product/same-price/same-retailer/same-city rows that only
  // differ by which physical store branch carries them (see
  // groupDuplicateOffers) down to one card per genuinely distinct offer,
  // before ranking position (🏆, #2, #3, ...) or "N deal(s) found" are
  // computed from it - otherwise four branches of the same No Frills deal
  // would both inflate the count AND occupy four of the ranked slots.
  const groupedOffers = groupDuplicateOffers(data.offers);

  const normalizedValues = groupedOffers
    .map((o) => o.normalizedValue)
    .filter((v) => typeof v === "number" && !isNaN(v));
  const maxValue = normalizedValues.length ? Math.max(...normalizedValues) : 0;

  let cards = "";
  groupedOffers.forEach((offer, index) => {
    const isBest = index === 0;
    const unit = unitLabel(offer.comparableCategory);
    const hasNormalized = unit && typeof offer.normalizedValue === "number";
    const barWidth = hasNormalized && maxValue > 0
      ? Math.max(6, Math.round((offer.normalizedValue / maxValue) * 100))
      : 100;

    const unitPriceHtml = hasNormalized
      ? '<span class="price-unit">$' + offer.normalizedValue.toFixed(4) + " / " + unit + "</span>" +
        '<div class="unit-bar-track"><div class="unit-bar-fill" style="width:' + barWidth + '%"></div></div>'
      : "";

    const sourceLink = offer.sourceUrl
      ? '<a href="' + escapeHtml(offer.sourceUrl) + '" target="_blank" rel="noopener">View source ↗</a>'
      : "";

    cards +=
      '<div class="offer-card' + (isBest ? " best" : "") + '" style="animation-delay:' + (index * 0.035) + 's">' +
        '<div class="offer-rank">' + (isBest ? "🏆" : index + 1) + "</div>" +
        '<div class="offer-main">' +
          '<div class="offer-main-row">' +
            renderThumb(offer.imageUrl, offer.productName, offer.category) +
            '<div class="offer-text">' +
              '<div class="offer-name">' + escapeHtml(offer.productName) + "</div>" +
              '<div class="offer-meta">' +
                '<span class="retailer">' + escapeHtml(offer.retailer || "Unknown store") + "</span>" +
                (offer.category ? '<span>· ' + escapeHtml(offer.category) + "</span>" : "") +
                (offer.location ? '<span>· ' + escapeHtml(offer.location) + "</span>" : "") +
                (isBest ? '<span class="badge ok">Best deal</span>' : "") +
              "</div>" +
              (offer.reason ? '<div class="why-reason">💡 ' + escapeHtml(offer.reason) + "</div>" : "") +
              (offer.branchLocations.length >= 2
                ? renderBranchLocationList(offer.retailer, offer.branchLocations) +
                  (offer.sourceUrl
                    ? '<div class="action-links"><a class="action-link" href="' + escapeHtml(offer.sourceUrl) +
                      '" target="_blank" rel="noopener">🔗 View Listing</a></div>'
                    : "")
                : renderActionLinks(offer.retailer, offer.location, offer.sourceUrl)) +
            "</div>" +
          "</div>" +
        "</div>" +
        '<div class="offer-price">' +
          '<span class="price-main">' + escapeHtml(offer.priceText || "-") + "</span>" +
          unitPriceHtml +
          renderFollowButton(offer) +
          renderShareButton(offer) +
          sourceLink +
        "</div>" +
      "</div>";
  });

  const correctionNote = data.correctedFrom
    ? ' <span class="hint">(showing results for "' + escapeHtml(data.query) + '" — you searched "' +
      escapeHtml(data.correctedFrom) + '")</span>'
    : "";

  const relatedHtml = renderPeopleAlsoSearchFor(data.peopleAlsoSearchFor);

  container.innerHTML =
    BACK_TO_BROWSE_LINK +
    '<p class="result-summary">' + groupedOffers.length + " deal(s) found for <strong>" + escapeHtml(data.query) +
    "</strong>, cheapest first — adjusted for pack size wherever we can." + correctionNote + "</p>" +
    relatedHtml +
    '<div class="offer-list">' + cards + "</div>";
}

// --------------------------------------------------- "People Also Search For"
// New feature: a real HashMap of which search terms get searched together in
// the SAME browser tab (see core/CoSearchTracker.java) - genuinely empty
// until enough real same-tab searches have happened to populate it, never a
// hand-picked or guessed "related searches" list.

function renderPeopleAlsoSearchFor(related) {
  if (!related || related.length === 0) return "";
  return (
    '<div class="related-searches">' +
      '<span class="related-label">🔁 People also searched for:</span>' +
      related.map((word) =>
        '<button type="button" class="related-chip" data-related-search="' + escapeHtml(word) + '">' + escapeHtml(word) + "</button>"
      ).join("") +
    "</div>"
  );
}

// ------------------------------------------------- Tool-panel renderers
// None of these panels show raw JSON to the visitor; every feature result
// (search frequency, validation, pattern extraction) goes through one of the
// small components below instead of a `<pre>{...}</pre>` dump.

function statPill(label, value) {
  return '<div class="stat-pill"><span class="stat-value">' + escapeHtml(String(value)) +
    '</span><span class="stat-label">' + escapeHtml(label) + "</span></div>";
}

function statStrip(pairs) {
  return '<div class="stat-strip">' + pairs.map((p) => statPill(p[0], p[1])).join("") + "</div>";
}

function plainRow(title, sub, value) {
  return (
    '<div class="plain-row">' +
      '<div class="row-main">' +
        '<div class="row-title">' + escapeHtml(title) + "</div>" +
        (sub ? '<div class="row-sub">' + escapeHtml(sub) + "</div>" : "") +
      "</div>" +
      (value !== undefined && value !== null ? '<div class="row-value">' + escapeHtml(String(value)) + "</div>" : "") +
    "</div>"
  );
}

function chipRow(items, emptyText) {
  if (!items || items.length === 0) {
    return '<p class="hint">' + escapeHtml(emptyText || "Nothing found.") + "</p>";
  }
  return '<div class="chip-row">' + items.map((i) => '<span class="chip">' + escapeHtml(String(i)) + "</span>").join("") + "</div>";
}

function emptyPanel(icon, text) {
  return '<div class="empty-state"><span class="empty-icon">' + icon + "</span><p>" + escapeHtml(text) + "</p></div>";
}

function renderSearchFrequencyResult(container, data) {
  let html = statStrip([["Total searches for \"" + data.word + "\"", data.totalSearches || 0]]);
  if (data.occurrenceIndexesInReferenceText && data.occurrenceIndexesInReferenceText.length) {
    html += '<div class="extract-group" style="margin-top:1rem"><h4>Positions in reference text</h4>' +
      chipRow(data.occurrenceIndexesInReferenceText) + "</div>";
  }
  container.innerHTML = html;
}

function flameTier(relativeVolume) {
  if (relativeVolume >= 0.85) return "🔥🔥🔥";
  if (relativeVolume >= 0.5) return "🔥🔥";
  return "🔥";
}

function renderTopSearches(container, data) {
  const entries = data.topSearches || [];
  if (!entries.length) {
    container.innerHTML = emptyPanel("📊",
      "Nothing trending yet — search for a grocery item in Compare Groceries and it'll start showing up here.");
    return;
  }

  const header = statStrip([
    ["Unique terms tracked", data.uniqueTermsTracked || entries.length],
    ["Total searches recorded", data.totalSearchesRecorded || 0],
    ["Showing top", entries.length],
  ]);

  const rows = entries.map((entry) => {
    const pct = Math.max(4, Math.round((entry.relativeVolume || 0) * 100));
    const offer = entry.cheapestOffer;
    let metaHtml;
    if (offer) {
      metaHtml =
        '<span class="trend-stat">' + entry.searchCount + " search" + (entry.searchCount === 1 ? "" : "es") + "</span>" +
        '<span class="trend-dot">·</span>' +
        '<span class="trend-stat">🛒 ' + entry.matchingOfferCount + " deal" + (entry.matchingOfferCount === 1 ? "" : "s") + " found</span>" +
        '<span class="trend-dot">·</span>' +
        '<span class="trend-stat trend-best">best: ' + escapeHtml(offer.priceText || "") +
          " at " + escapeHtml(offer.retailer || "") + "</span>";
    } else {
      metaHtml =
        '<span class="trend-stat">' + entry.searchCount + " search" + (entry.searchCount === 1 ? "" : "es") + "</span>" +
        '<span class="trend-dot">·</span>' +
        '<span class="trend-stat trend-muted">no live offers yet for this term</span>';
    }

    return (
      '<div class="trend-row">' +
        '<div class="trend-rank">#' + entry.rank + "</div>" +
        '<div class="trend-main">' +
          '<div class="trend-word-line">' +
            '<span class="trend-word">' + escapeHtml(entry.word) + "</span>" +
            '<span class="trend-flame">' + flameTier(entry.relativeVolume || 0) + "</span>" +
          "</div>" +
          '<div class="trend-bar-track"><div class="trend-bar-fill" style="width:' + pct + '%"></div></div>' +
          '<div class="trend-meta">' + metaHtml + "</div>" +
        "</div>" +
      "</div>"
    );
  }).join("");

  container.innerHTML = header + '<div class="trend-list">' + rows + "</div>";
}

// ------------------------------------------------------- Basket Planner
// New feature - see basket/BasketPlanner.java for the actual engine. This
// just renders its two real comparisons: cheapest single store, vs. the
// cheapest split-the-cart plan.

function renderBasketPick(pick) {
  if (!pick.found) {
    return '<li class="basket-line missing"><span class="basket-line-name">' + escapeHtml(pick.query) + "</span>" +
      '<span class="basket-line-note">not found right now</span></li>';
  }
  const offer = pick.offer;
  return (
    '<li class="basket-line">' +
      '<span class="basket-line-name">' + escapeHtml(pick.query) + "</span>" +
      '<span class="basket-line-detail">' + escapeHtml(offer.productName) + " · " + escapeHtml(offer.retailer || "") + "</span>" +
      '<span class="basket-line-price">' + escapeHtml(offer.priceText || "-") + "</span>" +
    "</li>"
  );
}

// How many single-store cards to show before the shopper has to ask for more -
// a full ranked list of every retailer that matched anything is overwhelming
// to scan; the top handful is the real decision anyway.
const BASKET_VISIBLE_STORES = 3;

function renderBasketStoreCard(opt, rank) {
  const coverageNote = opt.fullCoverage
    ? '<span class="badge ok">Has everything</span>'
    : '<span class="badge warn">' + opt.itemsFound + " / " + opt.itemsRequested + " items found here</span>";
  const rankBadge = rank === 0
    ? '<span class="basket-rank-badge">🏆 Best overall</span>'
    : '<span class="basket-rank-badge muted">#' + (rank + 1) + "</span>";
  return (
    '<div class="basket-store-card' + (rank === 0 ? " best" : "") + '">' +
      rankBadge +
      '<div class="basket-store-head"><strong>' + escapeHtml(opt.retailer) + "</strong>" + coverageNote + "</div>" +
      '<div class="basket-store-total">$' + opt.total.toFixed(2) +
        (opt.fullCoverage ? "" : '<span class="basket-store-total-note">for the ' + opt.itemsFound + " item(s) found</span>") +
      "</div>" +
      "<ul class=\"basket-line-list\">" + opt.picks.map(renderBasketPick).join("") + "</ul>" +
    "</div>"
  );
}

function renderBasketResult(container, data) {
  if (!data.singleStoreOptions || data.singleStoreOptions.length === 0) {
    container.innerHTML = emptyPanel("🧺", "None of those items matched anything in the catalog yet. Try fewer or more common item names.");
    return;
  }

  const options = data.singleStoreOptions;
  const visible = options.slice(0, BASKET_VISIBLE_STORES);
  const hidden = options.slice(BASKET_VISIBLE_STORES);

  const visibleCardsHtml = visible.map((opt, i) => renderBasketStoreCard(opt, i)).join("");
  const hiddenCardsHtml = hidden.map((opt, i) => renderBasketStoreCard(opt, i + BASKET_VISIBLE_STORES)).join("");
  const showMoreHtml = hidden.length > 0
    ? '<div class="basket-store-grid basket-store-grid-extra" hidden>' + hiddenCardsHtml + "</div>" +
      '<button type="button" class="basket-show-more-btn">Show ' + hidden.length + " more store(s)</button>"
    : "";

  const split = data.splitPlan;
  const bestSingle = options[0];

  // Itemized "who buys what where" for the split plan, grouped by store, instead
  // of a bare retailer->total dump a shopper can't actually act on.
  const foundBySRetailer = new Map();
  const notFound = [];
  (split.picks || []).forEach((pick) => {
    if (!pick.found) { notFound.push(pick); return; }
    const retailer = pick.offer.retailer || "Unknown store";
    if (!foundBySRetailer.has(retailer)) foundBySRetailer.set(retailer, []);
    foundBySRetailer.get(retailer).push(pick);
  });
  const splitStoreGroupsHtml = Array.from(foundBySRetailer.entries()).map(([retailer, picks]) => {
    const subtotal = picks.reduce((sum, p) => sum + (p.offer.rawAmount || 0), 0);
    return (
      '<div class="basket-split-store">' +
        '<div class="basket-split-store-head"><strong>' + escapeHtml(retailer) + "</strong>" +
          '<span class="basket-split-store-total">$' + subtotal.toFixed(2) + "</span></div>" +
        "<ul class=\"basket-line-list\">" + picks.map(renderBasketPick).join("") + "</ul>" +
      "</div>"
    );
  }).join("");
  const splitMissingHtml = notFound.length > 0
    ? '<p class="basket-savings-note">' + notFound.map((p) => escapeHtml(p.query)).join(", ") +
      (notFound.length === 1 ? " wasn't" : " weren't") + " found at any store right now.</p>"
    : "";

  // Top summary strip: the two real options side by side, with the better one called out,
  // instead of making the shopper mentally diff two separate sections below.
  let summaryHtml;
  if (data.savingsVsBestFullCoverageStore != null && data.savingsVsBestFullCoverageStore > 0.005) {
    summaryHtml =
      '<div class="basket-summary">' +
        '<div class="basket-summary-option"><span class="basket-summary-label">One store</span>' +
          '<span class="basket-summary-amount">$' + bestSingle.total.toFixed(2) + "</span>" +
          '<span class="basket-summary-sub">' + escapeHtml(bestSingle.retailer) + "</span></div>" +
        '<div class="basket-summary-vs">vs</div>' +
        '<div class="basket-summary-option recommended"><span class="basket-summary-label">Split the cart</span>' +
          '<span class="basket-summary-amount">$' + split.total.toFixed(2) + "</span>" +
          '<span class="basket-summary-sub">across ' + split.storeCount + " store(s)</span></div>" +
        '<div class="basket-summary-call">💡 Save about $' + data.savingsVsBestFullCoverageStore.toFixed(2) +
          " by splitting your trip</div>" +
      "</div>";
  } else if (data.savingsVsBestFullCoverageStore != null) {
    summaryHtml =
      '<div class="basket-summary">' +
        '<div class="basket-summary-option recommended"><span class="basket-summary-label">One store</span>' +
          '<span class="basket-summary-amount">$' + bestSingle.total.toFixed(2) + "</span>" +
          '<span class="basket-summary-sub">' + escapeHtml(bestSingle.retailer) + "</span></div>" +
        '<div class="basket-summary-vs">vs</div>' +
        '<div class="basket-summary-option"><span class="basket-summary-label">Split the cart</span>' +
          '<span class="basket-summary-amount">$' + split.total.toFixed(2) + "</span>" +
          '<span class="basket-summary-sub">across ' + split.storeCount + " store(s)</span></div>" +
        '<div class="basket-summary-call">👍 One trip to ' + escapeHtml(bestSingle.retailer) +
          " is already about as good as splitting it up</div>" +
      "</div>";
  } else {
    summaryHtml =
      '<p class="basket-savings-note">No single store had every item on your list, so here are the best options for one trip, ' +
      "plus the cheapest place to get each item if you're willing to split your shopping.</p>";
  }

  container.innerHTML =
    summaryHtml +
    '<div class="page-head" style="margin-top:1.4rem"><h3>🏆 Best single store</h3><p class="hint">Cheapest option(s) if you only want to visit one store.</p></div>' +
    '<div class="basket-store-grid">' + visibleCardsHtml + "</div>" +
    showMoreHtml +
    '<div class="page-head" style="margin-top:1.4rem"><h3>🧩 Split the cart</h3><p class="hint">Cheapest offer for each item, grouped by where you\'d pick it up — total across ' +
      split.storeCount + " store(s): <strong>$" + split.total.toFixed(2) + "</strong></p></div>" +
    splitMissingHtml +
    '<div class="basket-split-grid">' + splitStoreGroupsHtml + "</div>";

  const moreBtn = container.querySelector(".basket-show-more-btn");
  if (moreBtn) {
    moreBtn.addEventListener("click", () => {
      const extra = container.querySelector(".basket-store-grid-extra");
      if (!extra) return;
      extra.hidden = false;
      moreBtn.remove();
    });
  }
}

// -------------------------------------------------------------- Watchlist
// New feature - the followed list lives in localStorage; this just does the
// one real server round trip to re-check current prices for those items.

function renderWatchlistResult(container, followed, offersByRecordId) {
  if (followed.length === 0) {
    container.innerHTML = emptyPanel("⭐", "You haven't followed anything yet — click ☆ Follow on any price in Compare, Browse or Savings.");
    return;
  }

  const rows = followed.map((w) => {
    const current = offersByRecordId ? offersByRecordId[w.recordId] : undefined;
    if (!current) {
      return (
        '<div class="watch-row">' +
          '<div class="watch-row-name">' + escapeHtml(w.productName) + '<span class="watch-row-retailer">' + escapeHtml(w.retailer || "") + "</span></div>" +
          '<div class="watch-row-note">No longer available from this offer — it may have rotated out of the current catalog.</div>' +
          '<button type="button" class="follow-btn following" data-follow-recordid="' + escapeHtml(w.recordId) + '" data-follow-name="' +
            escapeHtml(w.productName) + '" data-follow-retailer="' + escapeHtml(w.retailer || "") + '" data-follow-rawamount="" data-follow-pricetext="" title="Remove from watchlist">★ Following</button>' +
        "</div>"
      );
    }
    const priceNow = typeof current.rawAmount === "number" ? current.rawAmount : null;
    const priceThen = w.priceAtFollow;
    let verdict = '<span class="badge">No change tracked yet</span>';
    if (priceNow != null && typeof priceThen === "number") {
      const diff = priceNow - priceThen;
      verdict = diff < -0.005
        ? '<span class="badge ok">⬇ Down $' + Math.abs(diff).toFixed(2) + " since you followed it</span>"
        : diff > 0.005
          ? '<span class="badge warn">⬆ Up $' + diff.toFixed(2) + " since you followed it</span>"
          : '<span class="badge">No change since you followed it</span>';
    }
    return (
      '<div class="watch-row">' +
        '<div class="watch-row-name">' + escapeHtml(current.productName) + '<span class="watch-row-retailer">' + escapeHtml(current.retailer || "") + "</span></div>" +
        '<div class="watch-row-price">Now: ' + escapeHtml(current.priceText || "-") +
          (priceThen != null ? " <span class=\"watch-row-was\">(was $" + priceThen.toFixed(2) + " when followed)</span>" : "") + "</div>" +
        verdict +
        '<button type="button" class="follow-btn following" data-follow-recordid="' + escapeHtml(w.recordId) + '" data-follow-name="' +
          escapeHtml(current.productName) + '" data-follow-retailer="' + escapeHtml(current.retailer || "") + '" data-follow-rawamount="' +
          (priceNow != null ? priceNow : "") + '" data-follow-pricetext="' + escapeHtml(current.priceText || "") + '" title="Remove from watchlist">★ Following</button>' +
      "</div>"
    );
  }).join("");

  container.innerHTML = '<div class="watch-list">' + rows + "</div>";
}

async function loadWatchlistTab() {
  const container = qs("#watchlistResult");
  if (!container) return;
  const followed = getWatchlist();
  if (followed.length === 0) {
    renderWatchlistResult(container, followed, {});
    return;
  }
  renderSkeleton(container, Math.min(followed.length, 4));
  try {
    const data = await callApi("/watchlist/check", {
      method: "POST",
      body: JSON.stringify({ recordIds: followed.map((w) => w.recordId) }),
    });
    renderWatchlistResult(container, followed, data.offers || {});
  } catch (error) {
    renderError(container, error.message || "Could not check your watchlist right now.");
  }
}

// ------------------------------------------- Restored text-mining features

function renderWordCompletionResult(container, data) {
  if (!data.completions || data.completions.length === 0) {
    container.innerHTML = emptyPanel("⌨️", "Nothing in the catalog starts with \"" + data.prefix + "\" yet.");
    return;
  }
  container.innerHTML = chipRow(data.completions);
}

function renderFrequencyCountResult(container, data) {
  if (data.mode === "referenceText") {
    let html = statStrip([["Occurrences of \"" + data.word + "\" in your text", data.occurrenceCount || 0]]);
    if (data.occurrenceIndexes && data.occurrenceIndexes.length) {
      html += '<div class="extract-group" style="margin-top:1rem"><h4>Character positions</h4>' +
        chipRow(data.occurrenceIndexes) + "</div>";
    }
    container.innerHTML = html;
    return;
  }
  let html = statStrip([
    ["Total occurrences of \"" + data.word + "\"", data.totalOccurrences || 0],
    ["Product records containing it", data.documentsContainingWord || 0],
  ]);
  if (data.topDocuments && data.topDocuments.length) {
    html += '<div style="margin-top:1rem">' + data.topDocuments.map((d) =>
      plainRow(d.title || d.documentId, d.source || "", d.occurrenceCount)
    ).join("") + "</div>";
  }
  container.innerHTML = html;
}

function renderPageRankingResult(container, data) {
  if (!data.rankedPages || data.rankedPages.length === 0) {
    container.innerHTML = emptyPanel("🏆", "No loaded product records mention \"" + data.term + "\".");
    return;
  }
  container.innerHTML = data.rankedPages.map((p) =>
    plainRow(
      "#" + p.rank + " · " + (p.title || p.documentId),
      "occurrences: " + p.occurrenceCount + " · price relevance: " + p.priceRelevance.toFixed(2),
      p.score.toFixed(2)
    )
  ).join("");
}

function renderInvertedIndexResult(container, data) {
  if (!data.documents || data.documents.length === 0) {
    container.innerHTML = emptyPanel("📇", "No product record contains \"" + data.term + "\".");
    return;
  }
  let html = statStrip([["Records containing \"" + data.term + "\"", data.documentCount || 0]]);
  html += '<div style="margin-top:1rem">' + data.documents.map((d) =>
    plainRow(d.title || d.documentId, d.source || "", "")
  ).join("") + "</div>";
  container.innerHTML = html;
}

// --------------------------------------------------------------- Forms

function bindForm(formId, resultId, handler, render, skeletonRows) {
  const form = qs("#" + formId);
  const result = qs("#" + resultId);
  const renderFn = render || renderJson;
  if (!form) return;
  form.addEventListener("submit", async (event) => {
    event.preventDefault();
    const problems = validateForm(form);
    if (problems.length) {
      toast(problems[0].message, "err");
      problems[0].el.focus();
      return;
    }
    const submitBtn = form.querySelector('button[type="submit"]');
    if (submitBtn) submitBtn.disabled = true;
    if (result) renderSkeleton(result, skeletonRows);
    try {
      const data = await handler(form);
      renderFn(result, data);
    } catch (error) {
      renderError(result, error.message || "Unknown error.");
    } finally {
      if (submitBtn) submitBtn.disabled = false;
    }
  });
}

// ------------------------------------------------------------- Navigation

const PANEL_IDS = [
  "compare", "searchfreq", "savings",
  "basket", "watchlist",
  "wordcompletion", "frequencycount", "pageranking", "invertedindex",
];

function activateTab(tab) {
  if (PANEL_IDS.indexOf(tab) === -1) return;
  qsa(".panel").forEach((p) => p.classList.remove("active"));
  const panel = qs("#panel-" + tab);
  if (panel) panel.classList.add("active");

  qsa(".nav-link[data-tab]").forEach((b) => b.classList.toggle("active", b.dataset.tab === tab));
  qsa(".mobile-link[data-tab]").forEach((b) => b.classList.toggle("active", b.dataset.tab === tab));

  qs("#mobileNav").classList.remove("open");
  const dropdown = qs("#toolsDropdown");
  if (dropdown) dropdown.classList.remove("open");

  if (tab === "searchfreq") { refreshTopSearches(); loadExternalTrending(); }
  if (tab === "savings") loadSavings();
  if (tab === "watchlist") loadWatchlistTab();

  window.scrollTo({ top: 0, behavior: "smooth" });
}

function initNav() {
  qsa("[data-tab]").forEach((el) => {
    el.addEventListener("click", () => activateTab(el.dataset.tab));
  });

  const toolsToggle = qs("#toolsToggle");
  const dropdown = qs("#toolsDropdown");
  if (toolsToggle && dropdown) {
    toolsToggle.addEventListener("click", (event) => {
      event.stopPropagation();
      dropdown.classList.toggle("open");
    });
    document.addEventListener("click", (event) => {
      if (!dropdown.contains(event.target)) dropdown.classList.remove("open");
    });
    document.addEventListener("keydown", (event) => {
      if (event.key === "Escape") dropdown.classList.remove("open");
    });
  }

  const menuToggle = qs("#menuToggle");
  const mobileNav = qs("#mobileNav");
  if (menuToggle && mobileNav) {
    menuToggle.addEventListener("click", () => mobileNav.classList.toggle("open"));
  }
}

// ---------------------------------------------------------------- Health

function animateCount(el, target) {
  const start = Number(el.dataset.target) || 0;
  if (start === target) return;
  el.dataset.target = target;
  const duration = 900;
  const startTime = performance.now();
  function tick(now) {
    const progress = Math.min(1, (now - startTime) / duration);
    const eased = 1 - Math.pow(1 - progress, 3);
    el.textContent = Math.round(start + (target - start) * eased).toLocaleString();
    if (progress < 1) requestAnimationFrame(tick);
  }
  requestAnimationFrame(tick);
}

async function checkHealth() {
  const pill = qs("#healthStrip");
  const statStatus = qs("#statStatus");
  const statStatusLabel = qs("#statStatusLabel");
  try {
    const data = await callApi("/health");
    pill.textContent = "● Live";
    pill.className = "health-pill ok";
    if (statStatus) statStatus.style.color = "#eaffef";
    if (statStatusLabel) statStatusLabel.textContent = "connected & ready";
    const statOffers = qs("#statOffers");
    if (statOffers && typeof data.groceryOfferCount === "number") animateCount(statOffers, data.groceryOfferCount);
  } catch (error) {
    pill.textContent = "● Offline";
    pill.className = "health-pill err";
    if (statStatusLabel) statStatusLabel.textContent = "can't reach the server";
    toast("Couldn't connect to SmartCart's server. Some features may not work.", "err");
  }
}

// ------------------------------------------------------------- Sample chips

function initSuggestionChips() {
  const row = qs("#suggestionChips");
  if (!row) return;
  row.innerHTML = SAMPLE_QUERIES
    .map((q) => '<button type="button" class="chip" data-query="' + escapeHtml(q) + '">' + escapeHtml(q) + "</button>")
    .join("");
  row.addEventListener("click", (event) => {
    const chip = event.target.closest(".chip");
    if (!chip) return;
    const input = qs("#compareQuery");
    input.value = chip.dataset.query;
    qs("#compareForm").requestSubmit();
  });
}

// ------------------------------------------------ Live search autocomplete

/**
 * As-you-type suggestions under the main search box - reuses the existing
 * Word Completion feature (GET /api/wordcompletion, the vocabulary Trie)
 * for ordinary prefix matches, e.g. "milk" shows "milk", "milkfish".
 * Every suggestion is a real word that has actually shown up in the
 * underlying product/page text, not a canned list.
 */
function initSearchAutocomplete() {
  const input = qs("#compareQuery");
  const list = qs("#compareSuggestions");
  if (!input || !list) return;

  let debounceTimer = null;
  let requestSeq = 0; // guards against a slow earlier response overwriting a newer one
  let activeIndex = -1;
  let currentCompletions = [];

  function closeSuggestions() {
    list.hidden = true;
    list.innerHTML = "";
    activeIndex = -1;
    currentCompletions = [];
    input.setAttribute("aria-expanded", "false");
  }

  function selectSuggestion(word) {
    input.value = word;
    closeSuggestions();
    qs("#compareForm").requestSubmit();
  }

  /**
   * Renders the dropdown of Word Completion matches ("milk" -> "milk",
   * "milkfish").
   */
  function renderSuggestions(words) {
    currentCompletions = words;
    activeIndex = -1;
    if (!words.length) {
      closeSuggestions();
      return;
    }
    list.innerHTML = words
      .map(
        (word, i) =>
          '<li class="search-suggestion" role="option" data-index="' + i + '">' +
            '<span class="suggestion-icon">🔍</span>' + escapeHtml(word) +
          "</li>"
      )
      .join("");
    list.hidden = false;
    input.setAttribute("aria-expanded", "true");
  }

  function setActive(index) {
    const items = list.querySelectorAll(".search-suggestion");
    items.forEach((el) => el.classList.remove("active"));
    if (index >= 0 && index < items.length) {
      items[index].classList.add("active");
      items[index].scrollIntoView({ block: "nearest" });
    }
    activeIndex = index;
  }

  input.addEventListener("input", () => {
    const query = input.value.trim();
    clearTimeout(debounceTimer);
    if (query.length < 2) {
      closeSuggestions();
      return;
    }
    debounceTimer = setTimeout(async () => {
      const thisSeq = ++requestSeq;
      try {
        const data = await callApi("/wordcompletion?prefix=" + encodeURIComponent(query) + "&limit=8");
        if (thisSeq !== requestSeq) return; // a newer keystroke's request already landed
        renderSuggestions(data.completions || []);
      } catch (error) {
        if (thisSeq !== requestSeq) return;
        closeSuggestions(); // fail quiet - autocomplete is a convenience, not critical path
      }
    }, 180);
  });

  input.addEventListener("keydown", (event) => {
    if (list.hidden || !currentCompletions.length) return;
    if (event.key === "ArrowDown") {
      event.preventDefault();
      setActive((activeIndex + 1) % currentCompletions.length);
    } else if (event.key === "ArrowUp") {
      event.preventDefault();
      setActive((activeIndex - 1 + currentCompletions.length) % currentCompletions.length);
    } else if (event.key === "Enter" && activeIndex !== -1) {
      event.preventDefault();
      selectSuggestion(currentCompletions[activeIndex]);
    } else if (event.key === "Escape") {
      closeSuggestions();
    }
  });

  // mousedown (not click) fires before the input's blur event, so the
  // suggestion can be read and acted on before closeSuggestions() on blur
  // would otherwise wipe the list out from under it.
  list.addEventListener("mousedown", (event) => {
    const item = event.target.closest(".search-suggestion");
    if (!item) return;
    event.preventDefault();
    selectSuggestion(currentCompletions[Number(item.dataset.index)]);
  });

  input.addEventListener("blur", () => {
    setTimeout(closeSuggestions, 100);
  });
}

// ------------------------------------------------------- Live Data Sources

async function refreshTopSearches() {
  const result = qs("#searchfreqResult");
  if (!result) return;
  renderSkeleton(result, 5);
  try {
    const data = await callApi("/searchfrequency/top?limit=25");
    renderTopSearches(result, data);
  } catch (error) {
    renderError(result, error.message);
  }
}

/** Turns an RSS pubDate string into "3h ago" / "2d ago" - falls back to the
 * raw string if it can't be parsed, never throws. */
function timeAgo(dateString) {
  if (!dateString) return "";
  const then = new Date(dateString).getTime();
  if (Number.isNaN(then)) return dateString;
  const minutes = Math.max(0, Math.round((Date.now() - then) / 60000));
  if (minutes < 1) return "just now";
  if (minutes < 60) return minutes + "m ago";
  const hours = Math.round(minutes / 60);
  if (hours < 24) return hours + "h ago";
  const days = Math.round(hours / 24);
  return days + "d ago";
}

/**
 * Real-world "trending in Canadian grocery deals" context, external to this
 * site's own search activity - see feed/GroceryDealsFeed.java for what
 * this pulls from and why (a public RSS feed, deliberately not Google
 * Trends, which has no official free API). This never blocks or replaces
 * the real-usage Trending Searches above it - if this feed is unavailable
 * (offline, site down), it just shows a clearly-labeled empty state.
 */
async function loadExternalTrending() {
  const container = qs("#externalTrendingResult");
  if (!container) return;
  renderSkeleton(container, 3);
  try {
    const data = await callApi("/trending/deals");
    if (!data.available || !data.items || !data.items.length) {
      container.innerHTML =
        '<div class="empty-state"><span class="empty-icon">📡</span><p>The live deals feed isn\'t reachable right now — ' +
        "your own real search trends above are still fully up to date.</p></div>";
      return;
    }
    const rows = data.items
      .map(
        (item) =>
          '<a class="external-deal-row" href="' + escapeHtml(item.link) + '" target="_blank" rel="noopener">' +
            '<span class="external-deal-icon">🏷️</span>' +
            '<span class="external-deal-text">' +
              '<div class="external-deal-title">' + escapeHtml(item.title) + "</div>" +
              '<div class="external-deal-time">' + escapeHtml(timeAgo(item.pubDate)) + "</div>" +
            "</span>" +
            '<span class="external-deal-open">Open ↗</span>' +
          "</a>"
      )
      .join("");
    container.innerHTML =
      '<div class="external-deals-list">' + rows + "</div>" +
      '<div class="external-deals-source">Source: <a href="' + escapeHtml(data.sourceUrl) + '" target="_blank" rel="noopener">' +
      escapeHtml(data.source) + "</a></div>";
  } catch (error) {
    container.innerHTML =
      '<div class="empty-state"><span class="empty-icon">📡</span><p>The live deals feed isn\'t reachable right now — ' +
      "your own real search trends above are still fully up to date.</p></div>";
  }
}

// --------------------------------------------------------------- Location
//
// "Near me" is a plain text city filter, nothing more: the bundled dataset
// only ever records a city/province string per offer (see
// GroceryCatalog#locationMatches on the backend), never real coordinates,
// so there's no actual distance to measure. Typing (or detecting) a city
// just asks the backend to keep offers whose recorded location contains
// that text, and to also keep every offer with no recorded location at all
// (most of the dataset), rather than hiding them. Persisted to
// localStorage so the choice survives a reload; wrapped in try/catch since
// localStorage can throw in some embedded/privacy contexts.

const LOCATION_STORAGE_KEY = "smartcart.city";

// A random per-tab id, kept only in sessionStorage (never sent anywhere
// identifying) so the server's CoSearchTracker can tell "searched together
// in this tab" apart from "searched by someone else entirely" - the real
// signal behind the People Also Search For feature. Falls back to a
// pure-in-memory id if sessionStorage is unavailable, so the feature just
// quietly does nothing cross-request instead of throwing.
let inMemorySessionId = null;
function getSearchSessionId() {
  try {
    let id = sessionStorage.getItem("smartcart_search_session");
    if (!id) {
      id = "s-" + Date.now().toString(36) + "-" + Math.random().toString(36).slice(2, 10);
      sessionStorage.setItem("smartcart_search_session", id);
    }
    return id;
  } catch (error) {
    if (!inMemorySessionId) {
      inMemorySessionId = "s-" + Date.now().toString(36) + "-" + Math.random().toString(36).slice(2, 10);
    }
    return inMemorySessionId;
  }
}

function getActiveCity() {
  try {
    return localStorage.getItem(LOCATION_STORAGE_KEY) || "";
  } catch (error) {
    return "";
  }
}

function setActiveCity(city) {
  const trimmed = (city || "").trim();
  try {
    if (trimmed) localStorage.setItem(LOCATION_STORAGE_KEY, trimmed);
    else localStorage.removeItem(LOCATION_STORAGE_KEY);
  } catch (error) {
    // best-effort only - a failed save just means the choice won't survive a reload
  }

  const input = qs("#locationInput");
  if (input) input.value = trimmed;
  const hiddenCity = qs("#compareCity");
  if (hiddenCity) hiddenCity.value = trimmed;
  const clearBtn = qs("#clearLocationBtn");
  if (clearBtn) clearBtn.hidden = !trimmed;
}

function setLocationStatus(message) {
  const status = qs("#locationStatus");
  if (status) status.textContent = message || "";
}

/**
 * Best-effort "use my location": the browser's own Geolocation API gives
 * coordinates (no API key, standard browser permission prompt), then a
 * single free, no-key reverse-geocoding lookup (OpenStreetMap's Nominatim)
 * turns that into a city name. Either step can fail or be denied - offline,
 * permission refused, or the lookup blocked - and this falls back to just
 * asking the person to type their city instead, rather than leaving them
 * stuck on a spinner.
 */
function useMyLocation() {
  if (!navigator.geolocation) {
    setLocationStatus("Your browser can't share location — type your city instead.");
    return;
  }
  setLocationStatus("Finding your city…");
  navigator.geolocation.getCurrentPosition(
    async (position) => {
      const { latitude, longitude } = position.coords;
      try {
        const response = await fetch(
          "https://nominatim.openstreetmap.org/reverse?format=jsonv2&lat=" + latitude + "&lon=" + longitude,
          { headers: { Accept: "application/json" } }
        );
        if (!response.ok) throw new Error("lookup failed");
        const data = await response.json();
        const address = data.address || {};
        const city = address.city || address.town || address.village || address.municipality || address.county;
        if (!city) throw new Error("no city in result");
        setActiveCity(city);
        setLocationStatus("Showing deals near " + city + ".");
        loadBrowse();
      } catch (error) {
        setLocationStatus("Couldn't work out your city — type it in instead.");
      }
    },
    () => setLocationStatus("Location access denied — type your city instead."),
    { timeout: 10000 }
  );
}

function initLocationBar() {
  const savedCity = getActiveCity();
  setActiveCity(savedCity);
  if (savedCity) setLocationStatus("Showing deals near " + savedCity + ".");

  const input = qs("#locationInput");
  if (input) {
    input.addEventListener("change", () => {
      setActiveCity(input.value);
      setLocationStatus(input.value.trim() ? "Showing deals near " + input.value.trim() + "." : "");
      loadBrowse();
    });
  }

  const useBtn = qs("#useMyLocationBtn");
  if (useBtn) useBtn.addEventListener("click", useMyLocation);

  const clearBtn = qs("#clearLocationBtn");
  if (clearBtn) {
    clearBtn.addEventListener("click", () => {
      setActiveCity("");
      setLocationStatus("");
      loadBrowse();
    });
  }
}

// --------------------------------------------------------------- Savings
//
// A dashboard of our own design (not in the original course proposal):
// concrete, computed evidence of what price comparison actually finds,
// rather than another "search one item at a time" screen. Everything here
// comes straight from GET /api/savings, which is itself built entirely on
// the same Compare Groceries ranking logic (see GroceryCatalog#computeSavings
// on the backend) - no separate or fabricated numbers.

function renderSavings(container, data) {
  if (!data.spotlights || !data.spotlights.length) {
    container.innerHTML =
      '<div class="empty-state"><span class="empty-icon">💰</span><p>Not enough comparable offers yet to compute real savings — ' +
      "check back once more data has been scraped.</p></div>";
    return;
  }

  let html =
    '<div class="stat-row savings-stats">' +
      '<div class="stat-tile"><span class="stat-value" data-count="' + data.termsAnalyzed + '" data-target="0">0</span><span class="stat-label">common items analyzed</span></div>' +
      '<div class="stat-tile"><span class="stat-value" data-count="' + data.totalOffers + '" data-target="0">0</span><span class="stat-label">offers currently tracked</span></div>' +
      '<div class="stat-tile"><span class="stat-value" data-count="' + data.totalRetailers + '" data-target="0">0</span><span class="stat-label">retailers compared</span></div>' +
    "</div>";

  html +=
    '<div class="browse-heading"><h2>💰 Biggest price spreads found right now</h2>' +
    '<p class="hint">Same named product, different retailers — real cheapest vs. priciest prices actually found. Drag, or use the arrows, to browse.</p></div>' +
    '<div class="carousel-wrap">' +
      '<button class="carousel-arrow carousel-prev" aria-label="Scroll left">‹</button>' +
      '<div class="carousel-track spotlight-strip">';

  data.spotlights.forEach((s, index) => {
    html +=
      '<div class="spotlight-card tilt-card" style="animation-delay:' + (index * 0.04) + 's">' +
        '<div class="spotlight-spread">' + s.spreadPercent.toFixed(0) + '% spread</div>' +
        '<div class="spotlight-query">"' + escapeHtml(s.query) + '"</div>' +
        '<div class="spotlight-row spotlight-cheap">' +
          renderThumb(s.cheapest.imageUrl, s.cheapest.productName, s.cheapest.category, "deal-thumb") +
          '<div class="spotlight-text">' +
            '<div class="spotlight-label">✅ Cheapest</div>' +
            '<div class="deal-name">' + escapeHtml(s.cheapest.productName) + "</div>" +
            '<div class="deal-meta">' + escapeHtml(s.cheapest.retailer) + "</div>" +
            '<div class="deal-price">' + escapeHtml(s.cheapest.priceText || "-") + "</div>" +
          "</div>" +
        "</div>" +
        '<div class="spotlight-row spotlight-expensive">' +
          renderThumb(s.priciest.imageUrl, s.priciest.productName, s.priciest.category, "deal-thumb") +
          '<div class="spotlight-text">' +
            '<div class="spotlight-label">Priciest</div>' +
            '<div class="deal-name">' + escapeHtml(s.priciest.productName) + "</div>" +
            '<div class="deal-meta">' + escapeHtml(s.priciest.retailer) + "</div>" +
            '<div class="deal-price">' + escapeHtml(s.priciest.priceText || "-") + "</div>" +
          "</div>" +
        "</div>" +
      "</div>";
  });
  html +=
      "</div>" +
      '<button class="carousel-arrow carousel-next" aria-label="Scroll right">›</button>' +
      '<div class="carousel-dots"></div>' +
    "</div>";

  if (data.leaderboard && data.leaderboard.length) {
    const maxWins = Math.max(...data.leaderboard.map((r) => r.timesCheapest));
    html +=
      '<div class="browse-heading"><h2>🏆 Retailer leaderboard</h2>' +
      '<p class="hint">Which retailer turned out to be the cheapest, across the items spotlighted above.</p></div>' +
      '<div class="leaderboard-list">' +
      data.leaderboard.map((r) =>
        '<div class="leaderboard-row">' +
          '<span class="leaderboard-name">' + escapeHtml(r.retailer) + "</span>" +
          '<div class="leaderboard-bar-track"><div class="leaderboard-bar-fill" style="width:' + Math.max(8, Math.round((r.timesCheapest / maxWins) * 100)) + '%"></div></div>' +
          '<span class="leaderboard-count">' + r.timesCheapest + "×</span>" +
        "</div>"
      ).join("") +
      "</div>";
  }

  container.innerHTML = html;
  initAllCarousels(container);
  qsa(".stat-value[data-count]", container).forEach((el) => animateCount(el, Number(el.dataset.count)));
}

async function loadSavings() {
  const container = qs("#savingsResult");
  if (!container) return;
  try {
    const data = await callApi("/savings?limit=10");
    renderSavings(container, data);
  } catch (error) {
    renderError(container, error.message);
  }
}

// ------------------------------------------------------------ Browse view

/**
 * One compact card used for both a category's own grid and the Best Deals
 * strip - same shape as a search-result offer card, just denser, since a
 * Browse page is meant to be skimmed rather than read item-by-item.
 */
function renderBrowseCard(item, cardClass, extraMeta) {
  const unit = unitLabel(item.comparableCategory);
  const hasNormalized = unit && typeof item.normalizedValue === "number";
  const priceLine = hasNormalized
    ? escapeHtml(item.priceText || "-") + '<span class="deal-ratio"> · $' + item.normalizedValue.toFixed(4) + " / " + unit + "</span>"
    : escapeHtml(item.priceText || "-");
  const reasonHtml = item.reason
    ? '<div class="why-reason">💡 ' + escapeHtml(item.reason) + "</div>"
    : "";

  return (
    '<div class="' + cardClass + '">' +
      renderThumb(item.imageUrl, item.productName, item.category || item.dealCategory, "deal-thumb") +
      '<div class="deal-name">' + escapeHtml(item.productName) + "</div>" +
      '<div class="deal-meta">' + escapeHtml(item.retailer || "Unknown store") + (extraMeta || "") + "</div>" +
      '<div class="deal-price">' + priceLine + "</div>" +
      renderFollowButton(item) +
      reasonHtml +
      renderActionLinks(item.retailer, item.location, item.sourceUrl) +
    "</div>"
  );
}

function renderBrowse(container, data) {
  const hasAnything = (data.categories && data.categories.length) || (data.bestDeals && data.bestDeals.length);
  if (!hasAnything) {
    container.innerHTML =
      '<div class="empty-state"><span class="empty-icon">🛒</span><p>Nothing to browse yet — try the search box above, ' +
      "or check back once the first live scrape completes.</p></div>";
    return;
  }

  let html = "";

  if (data.bestDeals && data.bestDeals.length) {
    html +=
      '<div class="browse-heading"><h2>🔥 Best Deals Overall</h2>' +
      '<p class="hint">Cheapest relative to the average for that kind of product — not a literal discount. Drag, or use the arrows, to browse.</p></div>' +
      '<div class="carousel-wrap">' +
        '<button class="carousel-arrow carousel-prev" aria-label="Scroll left">‹</button>' +
        '<div class="carousel-track best-deals-strip">' +
          data.bestDeals.map((d) => renderBrowseCard(d, "deal-card tilt-card", ' · <span class="badge ok">' + escapeHtml(d.dealCategory) + "</span>")).join("") +
        "</div>" +
        '<button class="carousel-arrow carousel-next" aria-label="Scroll right">›</button>' +
        '<div class="carousel-dots"></div>' +
      "</div>";
  }

  (data.categories || []).forEach((cat) => {
    const color = categoryColor(cat.name);
    html +=
      '<div class="category-section" style="--cat-color:' + color + '">' +
        '<div class="category-title">' +
          '<span class="category-badge" style="background:' + color + '">' + categoryEmoji(cat.name) + "</span>" +
          escapeHtml(cat.name) +
          '<span class="category-count">' + cat.items.length + " shown</span>" +
        "</div>" +
        '<div class="browse-grid">' +
          cat.items.map((item) => renderBrowseCard(item, "browse-card")).join("") +
        "</div>" +
      "</div>";
  });

  container.innerHTML = html;
  initAllCarousels(container);
}

async function loadBrowse() {
  const container = qs("#browseResult");
  if (!container) return;
  try {
    const city = getActiveCity();
    const cityParam = city ? "&city=" + encodeURIComponent(city) : "";
    const data = await callApi("/browse?perCategory=8&bestDeals=12" + cityParam);
    renderBrowse(container, data);
  } catch (error) {
    renderError(container, error.message);
  }
}

/** Switches from search results back to the Browse view, re-fetching it so it reflects whatever's freshest. */
function showBrowse() {
  const compareResult = qs("#compareResult");
  const browseSection = qs("#browseSection");
  const queryInput = qs("#compareQuery");
  if (queryInput) queryInput.value = "";
  if (compareResult) compareResult.hidden = true;
  if (browseSection) browseSection.hidden = false;
  loadBrowse();
}

/** Switches from the Browse view to showing search results (called right as a search is submitted, before the response comes back). */
function showSearchResults() {
  const compareResult = qs("#compareResult");
  const browseSection = qs("#browseSection");
  if (browseSection) browseSection.hidden = true;
  if (compareResult) compareResult.hidden = false;
}

// ---------------------------------------------------------------- Wiring

function init() {
  initNav();
  initSuggestionChips();
  initSearchAutocomplete();
  initLocationBar();
  initTiltEffect();
  initRipple();
  checkHealth();
  loadBrowse();

  if (navigator.onLine === false) qs("#offlineBanner").hidden = false;

  const compareForm = qs("#compareForm");
  if (compareForm) {
    compareForm.addEventListener("submit", (event) => {
      // The search box is deliberately optional (its own placeholder says
      // "...or just browse below") - validateForm() only checks fields
      // marked [required], so an empty "Find Deals" click would otherwise
      // sail straight past it, hit the server, and come back with its raw
      // "Missing required parameter: 'query'" message rendered verbatim
      // into the page. That's an internal API error leaking into a
      // production page for what is, from a shopper's seat, a completely
      // normal click. Stop it here instead: skip the /api/compare request
      // entirely (stopImmediatePropagation keeps the fetch handler
      // registered below via bindForm from running for this same submit).
      if (!qs("#compareQuery").value.trim()) {
        event.preventDefault();
        event.stopImmediatePropagation();
        // A shopper who has already set a location is asking "what's cheap
        // near me", not for a specific item - they shouldn't have to also
        // type something before seeing anything. Take them straight to the
        // location-filtered deals (showBrowse() re-fetches /browse with the
        // active city) instead of just nudging them to scroll down.
        if (getActiveCity()) {
          showBrowse();
          return;
        }
        toast("Type something to search for, or just browse the deals below.", "err");
        return;
      }
      // Runs alongside (not instead of) the bindForm submit handler below -
      // multiple listeners on the same submit event are fine. This one only
      // flips which section is visible; bindForm still does the actual
      // fetch + render once this has run.
      showSearchResults();
    });
  }

  // #backToBrowseLink is injected dynamically (it's part of renderCompareResults'
  // output), so its click is handled via delegation on a stable ancestor
  // rather than a direct listener that would need re-binding after every render.
  const resultContainer = qs("#compareResult");
  if (resultContainer) {
    resultContainer.addEventListener("click", (event) => {
      if (event.target.closest("#backToBrowseLink")) showBrowse();
      const relatedChip = event.target.closest("[data-related-search]");
      if (relatedChip) {
        const input = qs("#compareQuery");
        if (input) {
          input.value = relatedChip.dataset.relatedSearch;
          qs("#compareForm").requestSubmit();
        }
      }
    });
  }

  bindForm("compareForm", "compareResult", (form) => {
    const params = formToParams(form);
    params.set("sessionId", getSearchSessionId());
    return callApi("/compare?" + params.toString());
  },
    renderCompareResults, 4
  );

  bindForm("searchfreqForm", "searchfreqResult", (form) =>
    callApi("/searchfrequency", { method: "POST", body: JSON.stringify(formToObject(form)) }).then((data) => {
      toast("Got it — this search now counts toward Trending.", "ok");
      return data;
    }),
    renderSearchFrequencyResult
  );

  // Delegated on <body> rather than any one container, since Follow buttons
  // appear on cards across several panels (Compare, Browse, Savings).
  document.body.addEventListener("click", (event) => {
    const btn = event.target.closest(".follow-btn");
    if (!btn) return;
    const rawAmount = btn.dataset.followRawamount ? parseFloat(btn.dataset.followRawamount) : null;
    const nowFollowing = toggleFollow(
      btn.dataset.followRecordid, btn.dataset.followName, btn.dataset.followRetailer,
      rawAmount, btn.dataset.followPricetext
    );
    btn.classList.toggle("following", nowFollowing);
    btn.textContent = nowFollowing ? "★ Following" : "☆ Follow";
    btn.title = nowFollowing ? "Remove from watchlist" : "Follow this price";
    if (!nowFollowing && btn.closest("#watchlistResult")) {
      loadWatchlistTab(); // unfollowed from the Watchlist tab itself - just re-render the (now shorter) list
    }
  });

  // Share Deals via Email/Phone - "Share" buttons appear on offer cards
  // across several panels (Compare, Browse, Savings), so this is delegated
  // on <body> too, same as Follow above. Opens the one shared #shareModal.
  document.body.addEventListener("click", (event) => {
    const shareBtn = event.target.closest(".share-btn");
    if (!shareBtn) return;
    openShareModal(
      shareBtn.dataset.shareProduct, shareBtn.dataset.shareRetailer, shareBtn.dataset.sharePrice
    );
  });

  const shareModal = qs("#shareModal");
  if (shareModal) {
    qs("#shareModalSend").addEventListener("click", handleShareSend);
    qs("#shareModalCancel").addEventListener("click", closeShareModal);
    qs("#shareModalClose").addEventListener("click", closeShareModal);
    // Clicking the dim backdrop (not the card itself) also closes it.
    shareModal.addEventListener("click", (event) => {
      if (event.target === shareModal) closeShareModal();
    });
    document.addEventListener("keydown", (event) => {
      if (event.key === "Escape" && !shareModal.hidden) closeShareModal();
    });
  }

  const topBtn = qs("#refreshTopSearches");
  if (topBtn) {
    topBtn.addEventListener("click", refreshTopSearches);
  }

  bindForm("basketForm", "basketResult", (form) => {
    const items = (form.elements.items.value || "")
      .split("\n")
      .map((s) => s.trim())
      .filter(Boolean);
    const city = (form.elements.city.value || "").trim();
    return callApi("/basket", { method: "POST", body: JSON.stringify({ items, city: city || null }) });
  },
    renderBasketResult, 3
  );

  bindForm("wordCompletionForm", "wordCompletionResult", (form) => {
    const params = formToParams(form);
    return callApi("/wordcompletion?" + params.toString());
  },
    renderWordCompletionResult
  );

  bindForm("frequencyCountForm", "frequencyCountResult", (form) =>
    callApi("/frequencycount", { method: "POST", body: JSON.stringify(formToObject(form)) }),
    renderFrequencyCountResult
  );

  bindForm("pageRankingForm", "pageRankingResult", (form) => {
    const params = formToParams(form);
    return callApi("/pageranking?" + params.toString());
  },
    renderPageRankingResult, 3
  );

  bindForm("invertedIndexForm", "invertedIndexResult", (form) => {
    const params = formToParams(form);
    return callApi("/invertedindex?" + params.toString());
  },
    renderInvertedIndexResult
  );

}

document.addEventListener("DOMContentLoaded", init);
