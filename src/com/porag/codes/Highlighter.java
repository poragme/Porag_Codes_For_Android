package com.porag.codes;

import android.text.Editable;
import android.text.style.ForegroundColorSpan;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public class Highlighter {

    // Palette (GitHub-Dark-inspired, tuned for the charcoal editor)
    public static final int C_TEXT    = 0xFFD6DEEB;
    public static final int C_KEYWORD = 0xFF82AAFF;
    public static final int C_BUILTIN = 0xFFFFCB6B;
    public static final int C_STRING  = 0xFFC3E88D;
    public static final int C_COMMENT = 0xFF6B7F8D;
    public static final int C_NUMBER  = 0xFFF78C6C;
    public static final int C_TAG     = 0xFF4EC9B0;
    public static final int C_ATTR    = 0xFFFFCB6B;
    public static final int C_PREPROC = 0xFFFF9CAC;
    public static final int C_HEADING = 0xFF82AAFF;

    public static class HlSpan extends ForegroundColorSpan {
        public final boolean italic;
        HlSpan(int color, boolean italic) { super(color); this.italic = italic; }
    }

    private static class R {
        final int s, e, c; final boolean it;
        R(int s, int e, int c, boolean it) { this.s = s; this.e = e; this.c = c; this.it = it; }
    }

    public static void highlight(Editable ed, Languages.Lang lang) {
        HlSpan[] old = ed.getSpans(0, ed.length(), HlSpan.class);
        for (HlSpan s : old) ed.removeSpan(s);
        String t = ed.toString();
        List<R> ranges = new ArrayList<>();
        switch (lang.kind) {
            case Languages.KIND_MARKUP:   markup(t, lang, ranges); break;
            case Languages.KIND_CSS:      css(t, ranges); break;
            case Languages.KIND_JSON:     json(t, ranges); break;
            case Languages.KIND_YAML:     yaml(t, lang, ranges); break;
            case Languages.KIND_MARKDOWN: markdown(t, ranges); break;
            default:                      code(t, lang, ranges); break;
        }
        for (R r : ranges) {
            if (r.e > r.s && r.e <= ed.length()) {
                HlSpan sp = new HlSpan(r.c, r.it);
                ed.setSpan(sp, r.s, r.e, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                if (r.it) ed.setSpan(new android.text.style.StyleSpan(android.graphics.Typeface.ITALIC),
                        r.s, r.e, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            }
        }
        // remove stray italic StyleSpans left from previous pass
        // (they are re-added above only where needed; clear all non-Hl StyleSpans first is handled by caller order)
    }

    public static void clearItalic(Editable ed) {
        android.text.style.StyleSpan[] ss = ed.getSpans(0, ed.length(), android.text.style.StyleSpan.class);
        for (android.text.style.StyleSpan s : ss) ed.removeSpan(s);
    }

    // ---------- generic code languages ----------
    private static void code(String t, Languages.Lang L, List<R> out) {
        int n = t.length(), i = 0;
        boolean lineStart = true;
        while (i < n) {
            char c = t.charAt(i);
            if (c == '\n') { lineStart = true; i++; continue; }
            // preprocessor (#include etc.) for C-family
            if (L.hashPreproc && c == '#' && lineStart) {
                int e = i; while (e < n && t.charAt(e) != '\n') e++;
                out.add(new R(i, e, C_PREPROC, false)); i = e; continue;
            }
            if (c != ' ' && c != '\t' && c != '\r') lineStart = false;
            // line comments
            boolean consumed = false;
            for (String lc : L.lineComments) {
                if (t.startsWith(lc, i)) {
                    int e = i; while (e < n && t.charAt(e) != '\n') e++;
                    out.add(new R(i, e, C_COMMENT, true)); i = e; consumed = true; break;
                }
            }
            if (consumed) continue;
            // block comment
            if (L.blockComment && t.startsWith("/*", i)) {
                int e = t.indexOf("*/", i + 2); e = (e < 0) ? n : e + 2;
                out.add(new R(i, e, C_COMMENT, true)); i = e; continue;
            }
            // strings
            if (L.strings.indexOf(c) >= 0) {
                int e;
                if (L.tripleString && (t.startsWith("\"\"\"", i) || t.startsWith("'''", i))) {
                    String q = t.substring(i, i + 3);
                    int end = t.indexOf(q, i + 3); e = (end < 0) ? n : end + 3;
                } else {
                    e = i + 1;
                    while (e < n) {
                        char ch = t.charAt(e);
                        if (ch == '\\') { e += 2; continue; }
                        if (ch == c) { e++; break; }
                        if (ch == '\n' && c != '`') break;
                        e++;
                    }
                    if (e > n) e = n;
                }
                out.add(new R(i, e, C_STRING, false)); i = e; continue;
            }
            // numbers
            if (Character.isDigit(c) || (c == '.' && i + 1 < n && Character.isDigit(t.charAt(i + 1)))) {
                int e = i;
                if (t.startsWith("0x", i) || t.startsWith("0X", i)) { e = i + 2; while (e < n && "0123456789abcdefABCDEF_".indexOf(t.charAt(e)) >= 0) e++; }
                else if (t.startsWith("0b", i) || t.startsWith("0B", i)) { e = i + 2; while (e < n && "01_".indexOf(t.charAt(e)) >= 0) e++; }
                else { while (e < n && "0123456789._".indexOf(t.charAt(e)) >= 0) e++;
                       if (e < n && (t.charAt(e) == 'e' || t.charAt(e) == 'E')) { int e2 = e + 1; if (e2 < n && (t.charAt(e2) == '+' || t.charAt(e2) == '-')) e2++; while (e2 < n && Character.isDigit(t.charAt(e2))) e2++; e = e2; } }
                while (e < n && "fFlLuUdDmM".indexOf(t.charAt(e)) >= 0) e++;
                out.add(new R(i, e, C_NUMBER, false)); i = e; continue;
            }
            // words
            if (Character.isLetter(c) || c == '_' || c == '$' || c == '@') {
                int e = i;
                while (e < n) { char ch = t.charAt(e); if (Character.isLetterOrDigit(ch) || ch == '_' || ch == '$') e++; else break; }
                String w = t.substring(i, e);
                String lw = L.insensitive ? w.toUpperCase(Locale.US) : w;
                if (L.keywords.contains(lw) || (L.insensitive && L.keywords.contains(w))) out.add(new R(i, e, C_KEYWORD, false));
                else if (L.builtins.contains(w)) out.add(new R(i, e, C_BUILTIN, false));
                i = e; continue;
            }
            i++;
        }
    }

    // ---------- HTML / XML ----------
    private static void markup(String t, Languages.Lang L, List<R> out) {
        int n = t.length(), i = 0;
        while (i < n) {
            if (t.startsWith("<!--", i)) {
                int e = t.indexOf("-->", i + 4); e = (e < 0) ? n : e + 3;
                out.add(new R(i, e, C_COMMENT, true)); i = e; continue;
            }
            if (t.startsWith("<?", i)) {
                int e = t.indexOf("?>", i + 2); e = (e < 0) ? n : e + 2;
                out.add(new R(i, e, C_PREPROC, false)); i = e; continue;
            }
            if (t.charAt(i) == '<') {
                int e = i + 1;
                boolean inStr = false; char q = 0;
                while (e < n) {
                    char ch = t.charAt(e);
                    if (inStr) { if (ch == q) inStr = false; }
                    else if (ch == '"' || ch == '\'') { inStr = true; q = ch; }
                    else if (ch == '>') { e++; break; }
                    e++;
                }
                // tag name
                int s = i + 1; if (s < n && t.charAt(s) == '/') s++;
                int ne = s; while (ne < e && (Character.isLetterOrDigit(t.charAt(ne)) || t.charAt(ne) == '-' || t.charAt(ne) == '!')) ne++;
                if (ne > s) out.add(new R(s, ne, C_TAG, false));
                out.add(new R(i, Math.min(i + 1, e), C_TAG, false));
                if (e > i) out.add(new R(e - 1, e, C_TAG, false));
                // attributes + string values inside tag
                int p = ne;
                while (p < e) {
                    char ch = t.charAt(p);
                    if (ch == '"' || ch == '\'') {
                        int se = p + 1; while (se < e && t.charAt(se) != ch) se++;
                        out.add(new R(p, Math.min(se + 1, e), C_STRING, false)); p = se + 1; continue;
                    }
                    if (Character.isLetter(ch) || ch == '-' || ch == '_' || ch == ':') {
                        int ae = p; while (ae < e && (Character.isLetterOrDigit(t.charAt(ae)) || "-_:".indexOf(t.charAt(ae)) >= 0)) ae++;
                        int look = ae; while (look < e && (t.charAt(look) == ' ' || t.charAt(look) == '\t')) look++;
                        if (look < e && t.charAt(look) == '=') out.add(new R(p, ae, C_ATTR, false));
                        p = ae; continue;
                    }
                    p++;
                }
                i = e; continue;
            }
            i++;
        }
    }

    // ---------- CSS ----------
    private static void css(String t, List<R> out) {
        int n = t.length(), i = 0;
        while (i < n) {
            char c = t.charAt(i);
            if (t.startsWith("/*", i)) { int e = t.indexOf("*/", i + 2); e = (e < 0) ? n : e + 2; out.add(new R(i, e, C_COMMENT, true)); i = e; continue; }
            if (c == '"' || c == '\'') { int e = i + 1; while (e < n && t.charAt(e) != c && t.charAt(e) != '\n') e++; e = Math.min(e + 1, n); out.add(new R(i, e, C_STRING, false)); i = e; continue; }
            if (c == '@') { int e = i + 1; while (e < n && (Character.isLetterOrDigit(t.charAt(e)) || t.charAt(e) == '-')) e++; out.add(new R(i, e, C_PREPROC, false)); i = e; continue; }
            if (c == '#') { int e = i + 1; while (e < n && "0123456789abcdefABCDEF".indexOf(t.charAt(e)) >= 0) e++; if (e - i >= 4) { out.add(new R(i, e, C_NUMBER, false)); i = e; continue; } i++; continue; }
            if (Character.isDigit(c)) { int e = i; while (e < n && "0123456789.%a-zA-Z".indexOf(t.charAt(e)) >= 0) e++; out.add(new R(i, e, C_NUMBER, false)); i = e; continue; }
            if (Character.isLetter(c) || c == '-' || c == '_') {
                int e = i; while (e < n && (Character.isLetterOrDigit(t.charAt(e)) || t.charAt(e) == '-' || t.charAt(e) == '_')) e++;
                int look = e; while (look < n && (t.charAt(look) == ' ' || t.charAt(look) == '\t')) look++;
                String w = t.substring(i, e);
                if (look < n && t.charAt(look) == ':') out.add(new R(i, e, C_ATTR, false));
                else if (w.equals("important") || w.equals("inherit") || w.equals("initial") || w.equals("none") || w.equals("auto")) out.add(new R(i, e, C_KEYWORD, false));
                i = e; continue;
            }
            i++;
        }
    }

    // ---------- JSON ----------
    private static void json(String t, List<R> out) {
        int n = t.length(), i = 0;
        while (i < n) {
            char c = t.charAt(i);
            if (c == '"') {
                int e = i + 1; while (e < n) { char ch = t.charAt(e); if (ch == '\\') { e += 2; continue; } if (ch == '"') { e++; break; } e++; }
                if (e > n) e = n;
                int look = e; while (look < n && (t.charAt(look) == ' ' || t.charAt(look) == '\t' || t.charAt(look) == '\n' || t.charAt(look) == '\r')) look++;
                out.add(new R(i, e, (look < n && t.charAt(look) == ':') ? C_ATTR : C_STRING, false));
                i = e; continue;
            }
            if (Character.isDigit(c) || c == '-') { int e = i + 1; while (e < n && "0123456789.eE+-".indexOf(t.charAt(e)) >= 0) e++; out.add(new R(i, e, C_NUMBER, false)); i = e; continue; }
            if (Character.isLetter(c)) { int e = i; while (e < n && Character.isLetter(t.charAt(e))) e++; String w = t.substring(i, e); if (w.equals("true") || w.equals("false") || w.equals("null")) out.add(new R(i, e, C_KEYWORD, false)); i = e; continue; }
            i++;
        }
    }

    // ---------- YAML ----------
    private static void yaml(String t, Languages.Lang L, List<R> out) {
        int n = t.length(), i = 0;
        while (i < n) {
            int lineEnd = t.indexOf('\n', i); if (lineEnd < 0) lineEnd = n;
            int p = i;
            while (p < lineEnd && (t.charAt(p) == ' ' || t.charAt(p) == '\t' || t.charAt(p) == '-')) p++;
            // key:
            int ke = p; while (ke < lineEnd && (Character.isLetterOrDigit(t.charAt(ke)) || "_-.".indexOf(t.charAt(ke)) >= 0)) ke++;
            if (ke > p && ke < lineEnd && t.charAt(ke) == ':') out.add(new R(p, ke, C_ATTR, false));
            // rest of line: strings, comments, numbers, bools
            int q = Math.max(ke, p);
            while (q < lineEnd) {
                char c = t.charAt(q);
                if (c == '#') { out.add(new R(q, lineEnd, C_COMMENT, true)); q = lineEnd; break; }
                if (c == '"' || c == '\'') { int e = q + 1; while (e < lineEnd && t.charAt(e) != c) e++; e = Math.min(e + 1, lineEnd); out.add(new R(q, e, C_STRING, false)); q = e; continue; }
                if (Character.isDigit(c)) { int e = q; while (e < lineEnd && "0123456789.".indexOf(t.charAt(e)) >= 0) e++; out.add(new R(q, e, C_NUMBER, false)); q = e; continue; }
                if (Character.isLetter(c)) { int e = q; while (e < lineEnd && Character.isLetter(t.charAt(e))) e++; String w = t.substring(q, e); if (L.keywords.contains(w)) out.add(new R(q, e, C_KEYWORD, false)); q = e; continue; }
                q++;
            }
            i = lineEnd + 1;
        }
    }

    // ---------- Markdown ----------
    private static void markdown(String t, List<R> out) {
        int n = t.length(), i = 0;
        while (i < n) {
            int lineEnd = t.indexOf('\n', i); if (lineEnd < 0) lineEnd = n;
            int p = i; while (p < lineEnd && t.charAt(p) == ' ') p++;
            if (p < lineEnd && t.charAt(p) == '#') out.add(new R(i, lineEnd, C_HEADING, false));
            else if (t.startsWith("```", p)) {
                int e = t.indexOf("```", p + 3); e = (e < 0) ? n : e + 3;
                out.add(new R(p, e, C_STRING, false)); i = e; continue;
            } else {
                int q = i;
                while (q < lineEnd) {
                    char c = t.charAt(q);
                    if (c == '`') { int e = t.indexOf('`', q + 1); if (e < 0 || e > lineEnd) e = lineEnd; else e++; out.add(new R(q, e, C_STRING, false)); q = e; continue; }
                    if (c == '*' && q + 1 < lineEnd && t.charAt(q + 1) == '*') { int e = t.indexOf("**", q + 2); if (e >= 0 && e <= lineEnd) { out.add(new R(q, e + 2, C_BUILTIN, false)); q = e + 2; continue; } }
                    if (c == '[') { int e = t.indexOf(']', q); if (e >= 0 && e < lineEnd) out.add(new R(q, e + 1, C_TAG, false)); q = (e >= 0 ? e + 1 : q + 1); continue; }
                    q++;
                }
            }
            i = lineEnd + 1;
        }
    }
}
