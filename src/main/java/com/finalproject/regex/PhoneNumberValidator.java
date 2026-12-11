// File summary (Akshat Parekh): Validates phone numbers in several common formats and returns a reason when invalid (adapted from Assignment 4, Task 2).
package com.finalproject.regex;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Data Validation feature (phone number). Originally ported from the
 * course's Assignment 4, Task 2 (that assignment's own submission is
 * unaffected by anything here - this is a separate, later copy of the idea,
 * inside a different project).
 *
 * Rule set note: the version submitted for Assignment 4 only accepted three
 * punctuated shapes and deliberately REJECTED a plain 10-digit number with
 * no separators at all - a quirk of that assignment's own spec, not a real
 * phone-number rule. Now that this file supports the Share Deals bonus
 * feature below (see docs/PROJECT_PROPOSAL.md) instead of standing as its
 * own graded demo, that restriction was dropped so a friend's phone number
 * typed as plain digits (e.g. "4165551234") is accepted too, alongside the
 * original three formatted shapes.
 */
public final class PhoneNumberValidator {

    // Static-only utility class - never instantiated.
    private PhoneNumberValidator() {
    }

    // The shapes this validator accepts, once any country code/prefix has
    // been stripped off: "(123) 456-7890", "123-456-7890", "123 456 7890",
    // or plain "1234567890" with no separators at all.
    private static final Pattern ACCEPTED_SHAPE = Pattern.compile(
            "^(?:\\(\\d{3}\\) \\d{3}-\\d{4}|\\d{3}-\\d{3}-\\d{4}|\\d{3} \\d{3} \\d{4}|\\d{10})$"
    );

    public static String findValidationFailureReason(String rawPhoneNumber) {
        // Step 1: reject null/empty input before touching it with regex.
        if (rawPhoneNumber == null || rawPhoneNumber.isEmpty()) {
            return "Phone number is empty";
        }
        // Step 2: reject anything with leading/trailing whitespace - trim() would
        // silently "fix" it, but we want to flag it as an error instead.
        if (!rawPhoneNumber.equals(rawPhoneNumber.trim())) {
            return "Contains leading or trailing whitespace";
        }

        // Working copy we'll strip a country-code prefix off of, if one is present.
        String workingNumber = rawPhoneNumber;

        if (workingNumber.startsWith("+")) {
            // Starts with '+' - try to pull out the digits right after it as a country code.
            Matcher leadingCountryCode = Pattern.compile("^\\+(\\d+)").matcher(workingNumber);
            if (!leadingCountryCode.find()) {
                // '+' wasn't followed by digits at all - not a country code, just invalid.
                return "Contains a special character other than '(', ')', space or hyphen";
            }
            String countryCode = leadingCountryCode.group(1);
            // Only +1 (North America) is accepted by this spec - anything else is rejected
            // with a message naming exactly which code was wrong.
            if (!countryCode.equals("1")) {
                return "Starts with country code +" + countryCode + " - only +1 is allowed";
            }
            // Strip off "+1" so what's left is just the local-format number.
            workingNumber = workingNumber.substring(leadingCountryCode.end());
            // If a separator immediately follows (e.g. "+1-416..." or "+1 416..."), strip
            // that single separator character too so we're left with a clean number.
            if (workingNumber.startsWith("-") || workingNumber.startsWith(" ")) {
                workingNumber = workingNumber.substring(1);
            }
        } else if (workingNumber.replaceAll("[^0-9]", "").length() == 11 && workingNumber.startsWith("1")) {
            // No '+', but stripping all non-digits gives exactly 11 digits starting with '1'
            // (e.g. "1416-555-1234") - treat the leading '1' the same way as a country code.
            workingNumber = workingNumber.substring(1);
            if (workingNumber.startsWith("-") || workingNumber.startsWith(" ")) {
                workingNumber = workingNumber.substring(1);
            }
        }

        // From here on, workingNumber should look like a plain North American number
        // (country code/prefix already handled above, if there was one).

        // Step 3: letters are never valid in a phone number.
        if (workingNumber.matches(".*[A-Za-z].*")) {
            return "Contains alphabetic characters";
        }
        // Step 4: only digits, parentheses, spaces and hyphens are allowed from here.
        if (!workingNumber.matches("^[0-9() -]+$")) {
            return "Contains a special character other than '(', ')', space or hyphen";
        }

        // Step 5: there should be at most one '(' and one ')' in the whole number.
        long openParenCount = workingNumber.chars().filter(symbol -> symbol == '(').count();
        long closeParenCount = workingNumber.chars().filter(symbol -> symbol == ')').count();
        if (openParenCount > 1 || closeParenCount > 1) {
            return "Contains more than one pair of parentheses";
        }
        // Step 6: no doubled-up separators like "--" or two spaces in a row.
        if (workingNumber.contains("--") || workingNumber.contains("  ")) {
            return "Contains consecutive hyphens or spaces";
        }
        // Step 7: the accepted shapes are always exactly 10 characters (plain digits,
        // no separators), 12 characters ("123-456-7890" / "123 456 7890"), or 14
        // characters ("(123) 456-7890") - a quick length check before the full regex.
        if (workingNumber.length() != 10 && workingNumber.length() != 12 && workingNumber.length() != 14) {
            return "Total length (including any separators/parentheses) must be 10, 12 or 14 characters";
        }
        // Step 8: now run the full shape check against the accepted formats.
        if (!ACCEPTED_SHAPE.matcher(workingNumber).matches()) {
            return "Does not match an accepted phone number format";
        }

        // Step 9: pull out just the 10 digits so we can check real NANP numbering rules.
        String digitsOnly = workingNumber.replaceAll("[^0-9]", "");
        char areaCodeFirstDigit = digitsOnly.charAt(0);       // 1st digit = start of area code
        char centralOfficeFirstDigit = digitsOnly.charAt(3);  // 4th digit = start of exchange code

        // Real area codes never start with 0 or 1 - reject if they do.
        if (areaCodeFirstDigit < '2' || areaCodeFirstDigit > '9') {
            return "Area code must start with a digit from 2-9";
        }
        // Same rule applies to the exchange/central-office code.
        if (centralOfficeFirstDigit == '0' || centralOfficeFirstDigit == '1') {
            return "Central office code cannot start with 0 or 1";
        }

        // Every check passed - this is a valid North American phone number.
        return null;
    }

    // Convenience wrapper for callers that only care yes/no, not the reason why.
    public static boolean isValid(String phoneNumber) {
        return findValidationFailureReason(phoneNumber) == null;
    }
}
