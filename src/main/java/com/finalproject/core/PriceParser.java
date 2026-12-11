package com.finalproject.core;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Parses the dataset's "price_text" field (e.g. "$13.00 / each",
 * "$2.50 / 100g", "$0.52 / 100ml") into a raw dollar amount plus a
 * best-effort *normalized* per-unit value, so SmartCart can compare prices
 * across retailers and package sizes rather than just comparing sticker
 * prices (per the project proposal: "Comparing just the price will not
 * suffice ... SmartCart will also calculate the normalized price").
 *
 * Units are grouped into a small number of comparable categories so, e.g.,
 * a "100g" price and a "lb" price can both be converted to a $-per-gram
 * figure and ranked together, while an "each" price (a whole item, no
 * weight/volume given) is kept in its own category since it is not
 * meaningfully comparable to a per-gram price.
 */
public final class PriceParser {

    // Static-only utility class - never instantiated.
    private PriceParser() {
    }

    // Pulls the dollar amount out of text like "$13.00 / each" - group(1) is the
    // amount ("13.00"), group(2) (optional) is whatever follows the "/" as the unit.
    private static final Pattern PRICE_PATTERN = Pattern.compile(
            "\\$\\s*([0-9]+(?:\\.[0-9]{1,2})?)\\s*(?:/\\s*([A-Za-z0-9.]+))?"
    );
    // Splits a combined quantity+unit string like "100g" into quantity (100) and
    // unit (g) - covers every weight/volume spelling the dataset uses.
    private static final Pattern QUANTITY_UNIT = Pattern.compile(
            "^([0-9]+(?:\\.[0-9]+)?)\\s*(g|gram|grams|kg|kilogram|kilograms|ml|millilitre|millilitres|l|litre|litres|lb|lbs|pound|pounds)$",
            Pattern.CASE_INSENSITIVE
    );

    public static final class ParsedPrice {
        public final double rawAmount;           // the dollar figure as printed, e.g. 2.50
        public final String rawUnit;             // e.g. "each", "100g", "lb" - as written in the data
        public final String comparisonCategory;  // "weight-g", "volume-ml", "each", "raw"
        public final Double normalizedValue;     // $ per gram / $ per mL / $ per item; null if not comparable

        ParsedPrice(double rawAmount, String rawUnit, String comparisonCategory, Double normalizedValue) {
            this.rawAmount = rawAmount;
            this.rawUnit = rawUnit;
            this.comparisonCategory = comparisonCategory;
            this.normalizedValue = normalizedValue;
        }
    }

    /** Returns null if no price could be found in the text at all. */
    public static ParsedPrice parse(String priceText) {
        // Nothing to parse if the field is missing or blank.
        if (priceText == null || priceText.isBlank()) {
            return null;
        }
        // Try to pull a dollar amount (and optional unit) out of the text.
        Matcher m = PRICE_PATTERN.matcher(priceText.trim());
        if (!m.find()) {
            // No recognizable "$amount" pattern at all - give up and report "no price found".
            return null;
        }
        // Convert the matched amount text into an actual double.
        double amount = Double.parseDouble(m.group(1));
        // Whatever came after the "/", if anything - this is the raw unit text.
        String unit = m.group(2);
        if (unit == null || unit.isBlank()) {
            // No unit at all (just a flat "$5.00") - treat the dollar amount itself
            // as the comparable value, bucketed as its own "raw" category.
            return new ParsedPrice(amount, "", "raw", amount);
        }
        unit = unit.trim();

        if (unit.equalsIgnoreCase("each") || unit.equalsIgnoreCase("ea") || unit.equalsIgnoreCase("unit")) {
            // Whole-item pricing - not a weight/volume, so it gets its own category
            // and the sticker price itself is the "normalized" value.
            return new ParsedPrice(amount, unit, "each", amount);
        }

        // Try to split the unit into a quantity + base unit, e.g. "100g" -> 100 and "g".
        Matcher qm = QUANTITY_UNIT.matcher(unit);
        if (qm.matches()) {
            double quantity = Double.parseDouble(qm.group(1));
            String baseUnit = qm.group(2).toLowerCase();
            if (quantity <= 0) {
                // A zero or negative quantity makes no sense to divide by - fall back
                // to reporting the raw price only, not comparable to anything else.
                return new ParsedPrice(amount, unit, "raw", amount);
            }
            // From here, convert everything down to a single common base unit per
            // category (grams for weight, millilitres for volume) so wildly
            // different package sizes/units can still be ranked against each other.
            if (baseUnit.startsWith("g") || baseUnit.startsWith("gram")) {
                // Already in grams - just divide price by quantity to get $/gram.
                return new ParsedPrice(amount, unit, "weight-g", amount / quantity);
            }
            if (baseUnit.startsWith("kg") || baseUnit.startsWith("kilogram")) {
                // 1 kg = 1000 g, so multiply the quantity before dividing.
                return new ParsedPrice(amount, unit, "weight-g", amount / (quantity * 1000.0));
            }
            if (baseUnit.startsWith("lb") || baseUnit.startsWith("pound")) {
                // 1 lb = 453.592 g - the real conversion factor, so pound-priced items
                // land in the same "weight-g" category as gram/kg-priced ones.
                return new ParsedPrice(amount, unit, "weight-g", amount / (quantity * 453.592));
            }
            if (baseUnit.startsWith("ml") || baseUnit.startsWith("millilitre")) {
                // Already in millilitres - divide price by quantity for $/mL.
                return new ParsedPrice(amount, unit, "volume-ml", amount / quantity);
            }
            if (baseUnit.startsWith("l") || baseUnit.startsWith("litre")) {
                // 1 L = 1000 mL.
                return new ParsedPrice(amount, unit, "volume-ml", amount / (quantity * 1000.0));
            }
        }
        // Unit present but not one we can normalize (e.g. "bag", "box") - still
        // report the raw price so it shows up in results, just not ranked
        // against differently-sized packages.
        return new ParsedPrice(amount, unit, "raw", null);
    }
}
