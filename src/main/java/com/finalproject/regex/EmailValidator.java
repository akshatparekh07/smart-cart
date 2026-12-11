// File summary (Akshat Parekh): Validates an email address against explicit rules and returns a plain-language reason when it fails (adapted from Assignment 4, Task 1).
package com.finalproject.regex;

import java.util.regex.Pattern;

/**
 * Data Validation feature (email). Originally ported from the course's
 * Assignment 4, Task 1 (that assignment's own submission, with its real
 * screenshots, is unaffected by anything here - this is a separate, later
 * copy of the idea, inside a different project).
 *
 * Think of this whole class as a bouncer at a door: one email string walks
 * up, gets checked against a short list of rules in order, and the bouncer
 * stops at the very first rule it breaks and says exactly which one. If it
 * survives every rule, it's let in (represented in this file as the method
 * returning null - "no failure reason" means "valid").
 *
 * Rule set note: the version of this file submitted for Assignment 4 used
 * several deliberately unusual, assignment-specific rules (e.g. requiring a
 * digit AND an underscore in the local part, a hyphen in the domain, a
 * 3-letter-only lowercase suffix, and 2+ uppercase letters overall) that
 * were part of that assignment's own made-up spec, not real email syntax -
 * so almost no genuine email address could ever pass them. Once this file
 * stopped being its own graded Data Validation demo and became support code
 * for the Share Deals bonus feature below (see docs/PROJECT_PROPOSAL.md),
 * those artificial rules were swapped out for an ordinary, real-world email
 * syntax check instead, so a friend's actual email address is now accepted.
 *
 * Used by: httpserver/handlers/ValidationHandler.java (validateEmail()),
 * reachable both as a direct API call (POST /api/validate/email) and as a
 * real GUI feature - the "Share this deal" button on Compare Groceries
 * result cards (app.js's renderShareButton()) opens a popup modal
 * (index.html's #shareModal) where the friend's email address is
 * validated through this same endpoint before opening a mailto: link,
 * so this is no longer API-only.
 */
public final class EmailValidator {

    // This class is never built with "new EmailValidator()" - it's just a
    // box of tools (static methods you call directly on the class name), so
    // this empty private constructor exists purely to block anyone from
    // accidentally trying to instantiate it.
    private EmailValidator() {
    }

    // A regex ("regular expression") is just a pattern-description for text -
    // a mini-language for saying "I want text shaped like THIS". Pattern.compile(...)
    // turns that pattern-text into a reusable object, built ONCE when the program
    // starts (that's why this is `static final`) and reused for every email checked
    // afterward, instead of being rebuilt from scratch on every single call.
    //
    // In plain English, this pattern says: "one or more letters/digits/dots/
    // underscores/percent/plus/hyphen, then '@', then one or more domain labels
    // (letters/digits/hyphens) separated by dots, ending in a final label of at
    // least 2 letters (the suffix - .com, .ca, .io, etc.)." This matches how a
    // real email address actually looks, rather than inventing artificial rules.
    // It's run LAST, as one final whole-string sanity pass after every individual
    // rule below has already passed - a belt-and-suspenders double-check, not the
    // primary logic.
    private static final Pattern OVERALL_SHAPE = Pattern.compile(
            "^[A-Za-z0-9._%+-]+" +
                    "@" +
                    "[A-Za-z0-9-]+(?:\\.[A-Za-z0-9-]+)*" +
                    "\\.[A-Za-z]{2,}$"
    );

    // A whitelist - think of it like a guest list at a party. Only these exact
    // characters are allowed anywhere in the email: letters, digits, and the
    // handful of symbols real email addresses actually use ('.', '_', '%', '+',
    // '-', '@'). If even one character in the whole string isn't on this list
    // (an emoji, a space, a '#', a '!'), this fails immediately, before any of
    // the smarter per-section checks even get a chance to run.
    private static final Pattern ALLOWED_CHARACTERS = Pattern.compile("^[A-Za-z0-9._%+@-]+$");

    /** Returns the first validation failure reason, or {@code null} if the address is valid. */
    public static String findValidationFailureReason(String emailAddress) {
        // Step 1: a null or completely empty string isn't safe to run any of the
        // checks below on (they'd crash trying to call .length() etc. on null) -
        // catch and reject it here, first, before anything else touches it.
        if (emailAddress == null || emailAddress.isEmpty()) {
            return "Email is empty";
        }
        // Step 2: a sane overall length window, checked before doing any regex
        // work at all - cheap to check, and rules out garbage early. 254 is the
        // real-world practical maximum length for an email address.
        if (emailAddress.length() < 3 || emailAddress.length() > 254) {
            return "Length must be between 3 and 254 characters";
        }
        // Step 3: a real email can never contain whitespace (a space, tab, etc.) -
        // caught here, before we try splitting the string on '@' below.
        if (emailAddress.matches(".*\\s.*")) {
            return "Contains whitespace";
        }
        // Step 4: every character in the string must be on the whitelist defined
        // above. This blocks stray symbols (say, "jo#hn@site.com") early, before
        // the more detailed local-part/domain-part checks further down run.
        if (!ALLOWED_CHARACTERS.matcher(emailAddress).matches()) {
            return "Contains a special character other than '.', '_', '%', '+', '-' or '@'";
        }

        // Step 5: count how many '@' characters are in the string, one character
        // at a time (not with a regex this time, just a plain character filter).
        // There must be EXACTLY one - if there were zero or two, cutting the
        // string into "the part before @" and "the part after @" further down
        // wouldn't make sense (which half is which?).
        long atSymbolCount = emailAddress.chars().filter(c -> c == '@').count();
        if (atSymbolCount != 1) {
            return "Must contain exactly one '@' symbol";
        }
        // Step 6: two dots in a row ("..") never shows up in a real email address.
        if (emailAddress.contains("..")) {
            return "Contains consecutive periods";
        }

        // Now that we KNOW there's exactly one '@' (step 5 guaranteed it), it's
        // safe to physically cut the string in half at that '@'. Everything
        // before it becomes localPart, everything after becomes domainPart - and
        // from here on they get checked separately, with totally different rules.
        // The "-1" in split("@", -1) keeps a trailing empty piece instead of
        // silently dropping it, so something like "name@" still produces two
        // segments (an empty domainPart) rather than just one.
        String[] segments = emailAddress.split("@", -1);
        String localPart = segments[0];
        String domainPart = segments[1];

        // Step 7: the part before '@' can't be empty, and can't start or end with
        // a dot (e.g. ".john" or "john." would both fail here).
        if (localPart.isEmpty() || localPart.startsWith(".") || localPart.endsWith(".")) {
            return "Local part is empty, or starts/ends with a period";
        }

        // Step 8: the domain part (after '@') can't be empty, and can't start or
        // end with a hyphen or a period.
        if (domainPart.isEmpty() || domainPart.matches("^[.-].*") || domainPart.matches(".*[.-]$")) {
            return "Domain is empty, or starts/ends with a hyphen or period";
        }
        // Step 9: the domain must have at least one period, separating the main
        // domain name from its suffix (.com, .ca, .io, etc.) - "name@localhost"
        // isn't a real public email address.
        if (!domainPart.contains(".")) {
            return "Domain is missing a period (e.g. '.com')";
        }
        // Step 10: find the position of the LAST dot in the domain, and grab
        // everything after it - that's the suffix. For "my-site.com", the last
        // dot sits right before "com", so domainSuffix ends up as "com". The
        // rule: this suffix must be at least 2 letters (rejects things like
        // ".c" or a suffix with digits in it).
        String domainSuffix = domainPart.substring(domainPart.lastIndexOf('.') + 1);
        if (!domainSuffix.matches("[A-Za-z]{2,}")) {
            return "Domain suffix must be at least 2 letters";
        }

        // Step 11: the final belt-and-suspenders check - after all the individual
        // rules above have passed, also match the WHOLE address against the one
        // combined structural pattern (OVERALL_SHAPE) defined at the top of this
        // file, just in case something slipped through the cracks of the
        // individual checks.
        if (!OVERALL_SHAPE.matcher(emailAddress).matches()) {
            return "Does not match required overall email structure";
        }

        // Every single check above passed without returning early - this address
        // is valid by this spec's rules. Returning null is this file's own
        // convention for "no failure reason to report".
        return null;
    }

    // A simpler yes/no version for any caller that doesn't care WHY something
    // failed, just whether it passed - true exactly when the reason came back
    // empty (null).
    public static boolean isValid(String emailAddress) {
        return findValidationFailureReason(emailAddress) == null;
    }
}
