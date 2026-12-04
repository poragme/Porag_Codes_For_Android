package com.porag.codes;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Friendly Bangla hints for common Python errors (v1.3). Pure Java, no
 * Android dependencies — unit-tested on the JVM.
 *
 * The original error text is always shown unchanged; a hint is only ever
 * APPENDED below it, and only when a known pattern matches.
 */
public final class ErrorHints {

    private ErrorHints() { }

    public static final String HINT_INDENT =
        "💡 পরামর্শ: if/for/def-এর পরের লাইনটা একটু ভিতরে লিখতে হয় — লাইনের শুরুতে Tab চাপুন।";
    public static final String HINT_NAME =
        "💡 পরামর্শ: এই নামের ভেরিয়েবল বা ফাংশনটা পাওয়া যাচ্ছে না — বানান ভুল হয়েছে কিনা দেখুন, আর ব্যবহারের আগে সেটা বানানো হয়েছে কিনা দেখুন।";
    public static final String HINT_SYNTAX =
        "💡 পরামর্শ: ওই লাইনে বন্ধনী ( ), কোটেশন \" \" আর ':' ঠিকমতো দেওয়া হয়েছে কিনা দেখুন।";
    public static final String HINT_TYPE =
        "💡 পরামর্শ: ভুল ধরনের মান ব্যবহার হয়েছে — যেমন লেখা (string) আর সংখ্যা একসাথে যোগ করা যায় না।";
    public static final String HINT_VALUE =
        "💡 পরামর্শ: মানটা ঠিক ফরম্যাটে নেই — যেমন int() দিয়ে লেখাকে সংখ্যায় বদলাতে গেলে এমন হয়।";
    public static final String HINT_ZERODIV =
        "💡 পরামর্শ: শূন্য (0) দিয়ে ভাগ করা যায় না — ভাগ করার আগে সংখ্যাটা 0 কিনা দেখুন।";
    public static final String HINT_INDEX =
        "💡 পরামর্শ: লিস্টে যতগুলো জিনিস আছে, তার চেয়ে বড় নম্বর (index) চাওয়া হয়েছে।";
    public static final String HINT_KEY =
        "💡 পরামর্শ: ডিকশনারিতে এই নামের (key) কোনো মান নেই — key-এর বানানটা দেখুন।";
    public static final String HINT_MODULE =
        "💡 পরামর্শ: এই মডিউলটা পাওয়া যাচ্ছে না — নামের বানান দেখুন; অফলাইন মোডে সব মডিউল থাকে না।";

    private static final Pattern LINE_NO = Pattern.compile("line\\s+(\\d+)");

    /**
     * @param errorText the error output from the Python run (may be a traceback)
     * @param code      the source code that was run
     * @return a Bangla hint line, or null when no known pattern matches
     */
    public static String hintFor(String errorText, String code) {
        if (errorText == null || errorText.isEmpty()) return null;

        // --- indentation problems first: Skulpt reports them as
        // "SyntaxError: bad input on line N", which must win over the
        // generic SyntaxError hint below.
        if (errorText.contains("bad input")
                || errorText.contains("IndentationError")
                || errorText.contains("expected an indented block")
                || looksLikeMissingIndent(errorText, code)) {
            return HINT_INDENT;
        }
        if (errorText.contains("NameError") || errorText.contains("is not defined")) {
            return HINT_NAME;
        }
        if (errorText.contains("ModuleNotFoundError") || errorText.contains("No module named")) {
            return HINT_MODULE;
        }
        if (errorText.contains("ZeroDivisionError")) return HINT_ZERODIV;
        if (errorText.contains("IndexError")) return HINT_INDEX;
        if (errorText.contains("KeyError")) return HINT_KEY;
        if (errorText.contains("ValueError")) return HINT_VALUE;
        if (errorText.contains("TypeError")) return HINT_TYPE;
        if (errorText.contains("SyntaxError")) return HINT_SYNTAX;
        return null;
    }

    /**
     * The specific case from Fuad's screenshot: the error's line has NO
     * indentation, but the previous non-empty line ends with ':' — the
     * body of the block was written flush-left.
     */
    static boolean looksLikeMissingIndent(String errorText, String code) {
        if (code == null) return false;
        Matcher m = LINE_NO.matcher(errorText);
        if (!m.find()) return false;
        int lineNo;
        try { lineNo = Integer.parseInt(m.group(1)); } catch (Exception e) { return false; }
        String[] lines = code.split("\n", -1);
        if (lineNo < 1 || lineNo > lines.length) return false;
        String errLine = lines[lineNo - 1];
        if (!IndentHelper.leadingWhitespace(errLine).isEmpty()) return false;
        if (errLine.trim().isEmpty()) return false;
        for (int i = lineNo - 2; i >= 0; i--) {
            String prev = lines[i].trim();
            if (prev.isEmpty()) continue;
            return prev.endsWith(":");
        }
        return false;
    }
}
