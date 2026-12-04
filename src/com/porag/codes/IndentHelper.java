package com.porag.codes;

/**
 * Smart auto-indent logic (pure Java, no Android dependencies — unit-tested
 * on the JVM). Added in v1.3 after Fuad's
 *   if notg>20:
 *   print("hi")
 * failed with "SyntaxError: bad input on line 3" because the body line was
 * not indented. Now pressing Enter after a block-opener line automatically
 * indents the new line, so this mistake mostly cannot happen.
 */
public final class IndentHelper {

    /** Python-style: a line ending in ':' opens a block. */
    public static final int MODE_COLON = 0;
    /** Brace languages: a line ending in '{' opens a block. */
    public static final int MODE_BRACE = 1;
    /** Everything else: only carry the current line's indent over. */
    public static final int MODE_PLAIN = 2;

    private IndentHelper() { }

    /** Pick the indent mode for a language by name. */
    public static int modeForLanguage(String langName) {
        if (langName == null) return MODE_PLAIN;
        switch (langName) {
            case "Python":
                return MODE_COLON;
            case "JavaScript": case "TypeScript": case "Java": case "Kotlin":
            case "C": case "C++": case "C#": case "Go": case "Rust":
            case "PHP": case "Swift": case "Dart": case "Scala":
                return MODE_BRACE;
            default:
                return MODE_PLAIN;
        }
    }

    /**
     * Compute the indentation string to insert immediately AFTER a newline
     * that has just been typed.
     *
     * @param text      the document text AFTER the '\n' was inserted
     * @param newlinePos index of the just-inserted '\n' in {@code text}
     * @param mode      one of MODE_COLON / MODE_BRACE / MODE_PLAIN
     * @return the whitespace to insert at {@code newlinePos + 1}; the cursor
     *         belongs at {@code newlinePos + 1 + result.length()}
     */
    public static String indentAfterNewline(String text, int newlinePos, int mode) {
        if (text == null || newlinePos < 0 || newlinePos >= text.length()) return "";
        if (text.charAt(newlinePos) != '\n') return "";

        // start of the line that the newline terminates
        int lineStart = newlinePos;
        while (lineStart > 0 && text.charAt(lineStart - 1) != '\n') lineStart--;
        String line = text.substring(lineStart, newlinePos);

        String base = leadingWhitespace(line);
        String trimmed = line.trim();
        // Enter on a blank / whitespace-only line: nothing sensible to copy.
        if (trimmed.isEmpty()) return "";

        boolean opener = false;
        if (mode == MODE_COLON) opener = trimmed.endsWith(":");
        else if (mode == MODE_BRACE) opener = trimmed.endsWith("{");

        if (!opener) return base;
        return base + indentUnit(text, lineStart);
    }

    /** Leading spaces/tabs of a line ("" if none). */
    public static String leadingWhitespace(String line) {
        int i = 0;
        while (i < line.length() && (line.charAt(i) == ' ' || line.charAt(i) == '\t')) i++;
        return line.substring(0, i);
    }

    /**
     * The indent unit this document uses: a tab if any line is tab-indented,
     * else the smallest positive space-indent found on lines other than the
     * current one, else the default of 4 spaces.
     */
    public static String indentUnit(String text, int currentLineStart) {
        String[] lines = text.split("\n", -1);
        int pos = 0;
        int smallest = Integer.MAX_VALUE;
        for (String ln : lines) {
            int ls = pos;
            pos += ln.length() + 1;
            if (ln.startsWith("\t")) return "\t";
            if (ls == currentLineStart) continue;
            String lead = leadingWhitespace(ln);
            if (lead.indexOf('\t') >= 0) return "\t";
            if (lead.length() > 0 && lead.length() < smallest) smallest = lead.length();
        }
        if (smallest != Integer.MAX_VALUE) {
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < smallest; i++) sb.append(' ');
            return sb.toString();
        }
        return "    ";
    }
}
