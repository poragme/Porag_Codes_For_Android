package com.porag.codes;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.TreeSet;

public class Languages {

    public static final int KIND_CODE = 0;
    public static final int KIND_MARKUP = 1;
    public static final int KIND_CSS = 2;
    public static final int KIND_JSON = 3;
    public static final int KIND_YAML = 4;
    public static final int KIND_MARKDOWN = 5;

    public static class Snippet {
        public final String trigger, insert;
        public final int cursorBack;
        Snippet(String t, String i, int cb) { trigger = t; insert = i; cursorBack = cb; }
    }

    public static class Lang {
        public String name, mark, ext;
        public int badge;
        public int kind = KIND_CODE;
        public String[] lineComments = new String[0];
        public boolean blockComment = false;      // /* */
        public String strings = "\"'";
        public boolean tripleString = false;
        public boolean insensitive = false;       // keywords case-insensitive (SQL)
        public boolean hashPreproc = false;       // C-family #include lines
        public Set<String> keywords = new HashSet<>();
        public Set<String> builtins = new HashSet<>();
        public Set<String> funcs = new HashSet<>();     // builtins offered as name() calls (e.g. Python input())
        public Set<String> methods = new HashSet<>();   // names offered after a '.' (e.g. Python .append)
        public List<Snippet> snippets = new ArrayList<>();

        Lang kw(String s) { for (String w : s.split(" ")) if (!w.isEmpty()) keywords.add(w); return this; }
        Lang bi(String s) { for (String w : s.split(" ")) if (!w.isEmpty()) builtins.add(w); return this; }
        Lang fn(String s) { for (String w : s.split(" ")) if (!w.isEmpty()) funcs.add(w); return this; }
        Lang mt(String s) { for (String w : s.split(" ")) if (!w.isEmpty()) methods.add(w); return this; }
        Lang sn(String t, String i, int cb) { snippets.add(new Snippet(t, i, cb)); return this; }
    }

    private static Lang mk(String name, String mark, String ext, int badge) {
        Lang l = new Lang(); l.name = name; l.mark = mark; l.ext = ext; l.badge = badge; return l;
    }

    public static final List<Lang> ALL = new ArrayList<>();
    public static Lang byName(String n) { for (Lang l : ALL) if (l.name.equals(n)) return l; return ALL.get(0); }

    // ================= auto-suggestions =================
    public static class Suggestion {
        public final String display, insert;
        public final int cursorBack;
        Suggestion(String d, String i, int cb) { display = d; insert = i; cursorBack = cb; }
    }

    public static class SuggestResult {
        public int wordStart;
        public final List<Suggestion> items = new ArrayList<>();
    }

    private static boolean isWordChar(char c) {
        return Character.isLetterOrDigit(c) || c == '_' || c == '$';
    }

    /**
     * Completions for the partial word ending at {@code cursor} in {@code text}.
     * Pure Java (no Android classes) so the logic can be unit-tested on a JVM.
     * If the word directly follows a '.', only that language's method names are
     * offered (e.g. Python ".ap" -> ".append()").
     */
    public static SuggestResult suggest(Lang lang, String text, int cursor) {
        SuggestResult res = new SuggestResult();
        res.wordStart = cursor;
        if (lang == null || text == null || cursor < 0 || cursor > text.length()) return res;
        int start = cursor;
        while (start > 0 && isWordChar(text.charAt(start - 1))) start--;
        res.wordStart = start;
        String prefix = text.substring(start, cursor);
        final int LIMIT = 14;

        boolean afterDot = start > 0 && text.charAt(start - 1) == '.';
        if (afterDot) {
            if (!lang.methods.isEmpty()) {
                String low = prefix.toLowerCase(Locale.US);
                LinkedHashMap<String, Suggestion> map = new LinkedHashMap<>();
                for (String m : new TreeSet<>(lang.methods)) {
                    if (prefix.isEmpty() || m.toLowerCase(Locale.US).startsWith(low)) {
                        if (!m.equals(prefix))
                            map.put("." + m, new Suggestion("." + m + "()", m + "()", 1));
                    }
                    if (map.size() >= LIMIT) break;
                }
                res.items.addAll(map.values());
            }
            return res;
        }

        if (prefix.isEmpty()) return res;
        String low = prefix.toLowerCase(Locale.US);
        LinkedHashMap<String, Suggestion> map = new LinkedHashMap<>();

        // ---- context: is the partial word at the start of its line? ----
        // "Start of line/statement" = nothing but whitespace before the word
        // on its line. Anything else (after '=', '(', ',', an operator, ...)
        // is expression position, where statement snippets such as
        // "import os" must never be offered: inside an expression the user
        // wants a value or a function call, e.g. for "in" they want input().
        int lineStart = start;
        while (lineStart > 0 && text.charAt(lineStart - 1) != '\n') lineStart--;
        boolean atLineStart = true;
        for (int i = lineStart; i < start; i++) {
            char c = text.charAt(i);
            if (c != ' ' && c != '\t' && c != '\r') { atLineStart = false; break; }
        }
        boolean exprPos = !atLineStart;

        // 1) statement snippets first — but only at the start of a line, and
        //    import snippets never appear in expression position at all
        int snipCount = 0;
        List<Snippet> extraSnips = new ArrayList<>();
        for (Snippet sn : lang.snippets) {
            if (sn.trigger.toLowerCase(Locale.US).startsWith(low) && !sn.trigger.equalsIgnoreCase(prefix)) {
                if (exprPos && isImportSnippet(sn)) continue;
                if (atLineStart && snipCount < 6) { map.put(sn.trigger, new Suggestion(sn.trigger, sn.insert, sn.cursorBack)); snipCount++; }
                else extraSnips.add(sn);
            }
        }
        // 2) function builtins, offered as name() with the cursor inside.
        //    In expression position these come first, so "in" offers
        //    input(), int(), isinstance() before any plain keyword.
        if (!lang.funcs.isEmpty()) {
            TreeSet<String> fs = new TreeSet<>();
            for (String w : lang.funcs) if (w.toLowerCase(Locale.US).startsWith(low) && !w.equalsIgnoreCase(prefix)) fs.add(w);
            for (String w : fs) {
                if (map.size() >= LIMIT) break;
                if (!map.containsKey(w)) map.put(w, new Suggestion(w + "()", w + "()", 1));
            }
            // Fuzzy top-up in expression position only: "isinstance" does not
            // literally start with "in", but it is one of the functions a
            // user typing "in" after '=' is reaching for. Candidates must
            // share the first typed letter and contain the rest as a
            // subsequence; capped, exact matches always stay ahead.
            if (exprPos && prefix.length() >= 2) {
                int fuzzy = 0;
                for (String w : new TreeSet<>(lang.funcs)) {
                    if (fuzzy >= 3 || map.size() >= LIMIT) break;
                    if (map.containsKey(w)) continue;
                    String wl = w.toLowerCase(Locale.US);
                    if (wl.charAt(0) == low.charAt(0) && isSubsequence(low, wl)) {
                        map.put(w, new Suggestion(w + "()", w + "()", 1));
                        fuzzy++;
                    }
                }
            }
        }
        // 3) keywords + builtins, alphabetical. The module keywords
        //    import/from are statement keywords, so they are not offered
        //    in expression position either.
        TreeSet<String> words = new TreeSet<>();
        for (String w : lang.keywords) if (w.toLowerCase(Locale.US).startsWith(low) && !w.equalsIgnoreCase(prefix)) words.add(w);
        for (String w : lang.builtins) if (w.toLowerCase(Locale.US).startsWith(low) && !w.equalsIgnoreCase(prefix)) words.add(w);
        for (String w : words) {
            if (exprPos && isImportKeyword(lang, w)) continue;
            if (!map.containsKey(w)) map.put(w, new Suggestion(w, w, 0));
            if (map.size() >= LIMIT) break;
        }
        // 4) words already used in the document
        if (map.size() < LIMIT) {
            TreeSet<String> doc = new TreeSet<>();
            int i = 0, n = text.length();
            while (i < n) {
                char c = text.charAt(i);
                if (isWordChar(c) && !Character.isDigit(c)) {
                    int e = i;
                    while (e < n && isWordChar(text.charAt(e))) e++;
                    String w = text.substring(i, e);
                    if (w.length() > prefix.length() && w.toLowerCase(Locale.US).startsWith(low)) doc.add(w);
                    i = e;
                } else i++;
            }
            for (String w : doc) {
                if (!map.containsKey(w)) map.put(w, new Suggestion(w, w, 0));
                if (map.size() >= LIMIT) break;
            }
        }
        // 5) any remaining matching snippets (extraSnips already excludes
        //    import snippets when in expression position)
        for (Snippet sn : extraSnips) {
            if (map.size() >= LIMIT) break;
            if (!map.containsKey(sn.trigger)) map.put(sn.trigger, new Suggestion(sn.trigger, sn.insert, sn.cursorBack));
        }
        res.items.addAll(map.values());
        return res;
    }

    /** Snippets that start a module-import statement (Python-style). */
    private static boolean isImportSnippet(Snippet sn) {
        String t = sn.trigger.toLowerCase(Locale.US);
        return t.equals("import") || t.startsWith("import ") || t.startsWith("from ");
    }

    /** True when every char of needle appears in hay in order (fuzzy match). */
    private static boolean isSubsequence(String needle, String hay) {
        int j = 0;
        for (int i = 0; i < hay.length() && j < needle.length(); i++)
            if (hay.charAt(i) == needle.charAt(j)) j++;
        return j == needle.length();
    }

    /** The import/from keywords themselves, for module-based languages. */
    private static boolean isImportKeyword(Lang lang, String w) {
        if (!w.equalsIgnoreCase("import") && !w.equalsIgnoreCase("from")) return false;
        return lang.name.equals("Python") || lang.name.equals("JavaScript") || lang.name.equals("TypeScript");
    }

    static {
        Lang l;

        l = mk("Python", "Py", "py", 0xFF3776AB);
        l.lineComments = new String[]{"#"}; l.strings = "\"'"; l.tripleString = true;
        l.kw("False None True and as assert async await break class continue def del elif else except finally for from global if import in is lambda nonlocal not or pass raise return try while with yield match case");
        l.bi("print len range str int float list dict set tuple bool type isinstance open input enumerate zip map filter sum min max abs round sorted reversed repr id hash iter next super object Exception ValueError TypeError KeyError IndexError");
        l.bi("any all chr ord dir help getattr setattr hasattr callable format pow divmod hex oct bin ascii bytes bytearray memoryview frozenset slice property staticmethod classmethod exit quit credits license");
        // module names, so "import o" -> "os", "import ma" -> "math", etc.
        l.bi("os sys math random time json re datetime collections itertools requests functools pathlib typing io string textwrap calendar glob shutil subprocess threading array copy pprint");
        // function builtins, offered as name() calls (input() above all in expressions)
        l.fn("print input len range str int float list dict set tuple bool type isinstance open enumerate zip map filter sum min max abs round sorted reversed repr id hash iter next any all chr ord dir help getattr setattr hasattr callable format pow hex oct bin bytes bytearray super object");
        l.mt("append extend insert remove pop keys values items get split join strip replace format upper lower find count sort reverse index copy clear update add discard startswith endswith encode decode title capitalize swapcase isdigit isalpha isspace zfill center ljust rjust read readline readlines write writelines close seek tell");
        l.sn("print", "print()", 1).sn("def", "def name():\n    ", 10).sn("main", "if __name__ == \"__main__\":\n    ", 0)
         .sn("for", "for i in range(10):\n    ", 0).sn("class", "class Name:\n    def __init__(self):\n        ", 0)
         .sn("try", "try:\n    \nexcept Exception as e:\n    print(e)", 0)
         .sn("import", "import ", 0)
         .sn("import os", "import os", 0).sn("import sys", "import sys", 0)
         .sn("import math", "import math", 0).sn("import random", "import random", 0)
         .sn("import time", "import time", 0).sn("import json", "import json", 0)
         .sn("import re", "import re", 0).sn("import datetime", "import datetime", 0)
         .sn("from datetime import datetime", "from datetime import datetime", 0)
         .sn("import collections", "import collections", 0)
         .sn("import itertools", "import itertools", 0)
         .sn("import requests", "import requests", 0)
         .sn("if", "if condition:\n    ", 0).sn("while", "while condition:\n    ", 0)
         .sn("with", "with open(\"file.txt\") as f:\n    ", 0)
         .sn("listcomp", "[x for x in items]", 0);
        ALL.add(l);

        l = mk("HTML", "Ht", "html", 0xFFE34F26); l.kind = KIND_MARKUP;
        l.bi("html head body title meta link script style div span p a img ul ol li table tr td th form input button header footer nav main section article h1 h2 h3 h4 h5 h6 br hr strong em small label select option textarea video audio source canvas svg path");
        l.sn("html5", "<!DOCTYPE html>\n<html lang=\"en\">\n<head>\n<meta charset=\"UTF-8\">\n<title>Document</title>\n</head>\n<body>\n\n</body>\n</html>", 0)
         .sn("div", "<div></div>", 6).sn("a", "<a href=\"\"></a>", 8).sn("img", "<img src=\"\" alt=\"\">", 12);
        ALL.add(l);

        l = mk("HTML5", "H5", "html", 0xFFF06529); l.kind = KIND_MARKUP;
        l.bi("html head body title meta link script style div span p a img ul ol li table tr td th form input button header footer nav main section article aside figure figcaption h1 h2 h3 h4 h5 h6 br hr strong em label select option textarea video audio source canvas svg path details summary dialog template picture");
        l.sn("html5", "<!DOCTYPE html>\n<html lang=\"en\">\n<head>\n<meta charset=\"UTF-8\">\n<meta name=\"viewport\" content=\"width=device-width, initial-scale=1.0\">\n<title>Document</title>\n</head>\n<body>\n\n</body>\n</html>", 0)
         .sn("div", "<div></div>", 6).sn("form", "<form action=\"\">\n\n</form>", 0);
        ALL.add(l);

        l = mk("CSS", "Cs", "css", 0xFF1572B6); l.kind = KIND_CSS;
        l.kw("@media @import @keyframes @font-face @supports @charset important inherit initial unset auto none solid block inline flex grid absolute relative fixed static sticky hidden visible center left right top bottom bold italic pointer cover contain repeat wrap column row");
        l.bi("color background margin padding border display position width height font-size font-family font-weight text-align justify-content align-items flex-direction border-radius box-shadow transition transform opacity cursor overflow z-index line-height letter-spacing max-width min-height list-style text-decoration vertical-align float clear visibility white-space object-fit gap grid-template-columns animation");
        l.sn("flex", "display: flex;\njustify-content: center;\nalign-items: center;", 0).sn("media", "@media (max-width: 768px) {\n  \n}", 0);
        ALL.add(l);

        l = mk("JavaScript", "JS", "js", 0xFFF7DF1E);
        l.lineComments = new String[]{"//"}; l.blockComment = true; l.strings = "\"'`";
        l.kw("break case catch class const continue debugger default delete do else export extends false finally for function if import in instanceof let new null return static super switch this throw true try typeof undefined var void while with yield async await of get set");
        l.bi("console document window fetch Promise Array Object String Number Boolean Math JSON Date Map Set Symbol parseInt parseFloat isNaN setTimeout setInterval addEventListener querySelector getElementById localStorage alert require module exports");
        l.bi("sessionStorage location history navigator encodeURIComponent decodeURIComponent BigInt WeakMap WeakSet Reflect Proxy ArrayBuffer Error TypeError RangeError queueMicrotask structuredClone");
        l.mt("push pop shift unshift slice splice map filter reduce forEach find findIndex indexOf lastIndexOf includes join split replace replaceAll trim trimStart trimEnd toLowerCase toUpperCase charAt substring startsWith endsWith repeat padStart padEnd concat keys values entries assign stringify parse toString then catch finally getElementById querySelector addEventListener appendChild removeChild setAttribute getAttribute");
        l.sn("log", "console.log()", 1).sn("func", "function name() {\n  \n}", 0).sn("arrow", "const name = () => {\n  \n};", 0)
         .sn("for", "for (let i = 0; i < n; i++) {\n  \n}", 0).sn("fetch", "fetch(url)\n  .then(r => r.json())\n  .then(data => console.log(data));", 0);
        ALL.add(l);

        l = mk("TypeScript", "TS", "ts", 0xFF3178C6);
        l.lineComments = new String[]{"//"}; l.blockComment = true; l.strings = "\"'`";
        l.kw("break case catch class const continue default delete do else enum export extends false finally for function if import in instanceof interface let new null return static super switch this throw true try type typeof var void while async await of get set abstract implements namespace private protected public readonly declare keyof");
        l.bi("console document window fetch Promise Array Object String Number Boolean Math JSON Date Map Set parseInt parseFloat setTimeout setInterval any string number boolean unknown never void");
        l.sn("log", "console.log()", 1).sn("iface", "interface Name {\n  \n}", 0).sn("func", "function name(): void {\n  \n}", 0);
        ALL.add(l);

        l = mk("Java", "Ja", "java", 0xFFED8B00);
        l.lineComments = new String[]{"//"}; l.blockComment = true; l.strings = "\"'";
        l.kw("abstract assert boolean break byte case catch char class const continue default do double else enum extends final finally float for goto if implements import instanceof int interface long native new package private protected public return short static strictfp super switch synchronized this throw throws transient try void volatile while true false null var record sealed permits");
        l.bi("String System Object Integer Double Boolean Math Arrays ArrayList HashMap List Map Set Override Deprecated StringBuilder Exception RuntimeException Thread Runnable Comparable");
        l.bi("Scanner Random Collections Optional Stream Files Paths StringBuffer Character Long Float Byte Short Void Class Enum");
        l.mt("toString length charAt substring indexOf lastIndexOf equals equalsIgnoreCase split trim toLowerCase toUpperCase replace startsWith endsWith contains valueOf parseInt parseDouble format print println printf append add remove get set size isEmpty containsKey put keySet values entrySet sort reverse stream collect");
        l.sn("main", "public static void main(String[] args) {\n    \n}", 0).sn("sout", "System.out.println()", 1)
         .sn("class", "public class Name {\n    \n}", 0).sn("for", "for (int i = 0; i < n; i++) {\n    \n}", 0);
        ALL.add(l);

        l = mk("Kotlin", "Kt", "kt", 0xFF7F52FF);
        l.lineComments = new String[]{"//"}; l.blockComment = true; l.strings = "\"";
        l.kw("as break class continue do else false for fun if in interface is null object package return super this throw true try typealias typeof val var when while data sealed inner open final abstract override private protected public internal companion init constructor by lazy suspend async await import");
        l.bi("println print String Int Double Boolean Array List MutableList Map MutableMap Set Unit Any Nothing Exception Thread runBlocking let apply also run with");
        l.sn("main", "fun main() {\n    \n}", 0).sn("println", "println()", 1).sn("fun", "fun name() {\n    \n}", 0)
         .sn("class", "class Name {\n    \n}", 0);
        ALL.add(l);

        l = mk("C", "C", "c", 0xFFA8B9CC);
        l.lineComments = new String[]{"//"}; l.blockComment = true; l.strings = "\"'"; l.hashPreproc = true;
        l.kw("auto break case char const continue default do double else enum extern float for goto if inline int long register restrict return short signed sizeof static struct switch typedef union unsigned void volatile while _Bool _Complex");
        l.bi("printf scanf fprintf sprintf malloc free calloc realloc strlen strcpy strcmp memcpy memset fopen fclose NULL EOF size_t FILE stdio stdlib string math");
        l.sn("main", "int main() {\n    \n    return 0;\n}", 0).sn("include", "#include <stdio.h>", 0)
         .sn("printf", "printf(\"%d\\n\", );", 3).sn("for", "for (int i = 0; i < n; i++) {\n    \n}", 0);
        ALL.add(l);

        l = mk("C++", "C+", "cpp", 0xFF00599C);
        l.lineComments = new String[]{"//"}; l.blockComment = true; l.strings = "\"'"; l.hashPreproc = true;
        l.kw("alignas alignof and asm auto bitand bool break case catch char char16_t char32_t class concept const consteval constexpr constinit continue co_await co_return co_yield decltype default delete do double else enum explicit export extern false float for friend goto if inline int long mutable namespace new noexcept not nullptr operator or private protected public register requires return short signed sizeof static static_assert static_cast struct switch template this throw true try typedef typeid typename union unsigned using virtual void volatile wchar_t while override final");
        l.bi("std cout cin endl string vector map set unordered_map pair make_pair sort begin end push_back size length iostream algorithm memory");
        l.sn("main", "int main() {\n    \n    return 0;\n}", 0).sn("include", "#include <bits/stdc++.h>", 0)
         .sn("cout", "std::cout << << std::endl;", 12).sn("for", "for (int i = 0; i < n; i++) {\n    \n}", 0);
        ALL.add(l);

        l = mk("C#", "C#", "cs", 0xFF239120);
        l.lineComments = new String[]{"//"}; l.blockComment = true; l.strings = "\"'";
        l.kw("abstract as base bool break byte case catch char checked class const continue decimal default delegate do double else enum event explicit extern false finally fixed float for foreach goto if implicit in int interface internal is lock long namespace new null object operator out override params private protected public readonly record ref return sbyte sealed short sizeof stackalloc static string struct switch this throw true try typeof uint ulong unchecked unsafe ushort using virtual void volatile while async await get set var dynamic");
        l.bi("Console String Int32 Double Boolean Math Array List Dictionary Exception Task Convert DateTime Enumerable WriteLine ReadLine ToString Length Count Add");
        l.sn("main", "static void Main(string[] args) {\n    \n}", 0).sn("wl", "Console.WriteLine()", 1)
         .sn("class", "public class Name {\n    \n}", 0);
        ALL.add(l);

        l = mk("Go", "Go", "go", 0xFF00ADD8);
        l.lineComments = new String[]{"//"}; l.blockComment = true; l.strings = "\"'`";
        l.kw("break case chan const continue default defer else fallthrough for func go goto if import interface map package range return select struct switch type var");
        l.bi("fmt Println Printf Print len cap make new append copy close delete panic recover string int int64 float64 bool byte rune error true false nil iota");
        l.sn("main", "package main\n\nimport \"fmt\"\n\nfunc main() {\n\t\n}", 0).sn("pln", "fmt.Println()", 1)
         .sn("func", "func name() {\n\t\n}", 0).sn("for", "for i := 0; i < n; i++ {\n\t\n}", 0);
        ALL.add(l);

        l = mk("Rust", "Rs", "rs", 0xFFDEA584);
        l.lineComments = new String[]{"//"}; l.blockComment = true; l.strings = "\"";
        l.kw("as async await break const continue crate dyn else enum extern false fn for if impl in let loop match mod move mut pub ref return self Self static struct super trait true type unsafe use where while");
        l.bi("println print format vec String Vec Option Some None Result Ok Err Box i32 i64 u32 u64 usize f64 bool char str std io Clone Copy Debug Default Iterator collect unwrap expect main");
        l.sn("main", "fn main() {\n    \n}", 0).sn("pln", "println!(\"{}\", );", 3)
         .sn("fn", "fn name() {\n    \n}", 0).sn("let", "let mut x = ;", 1);
        ALL.add(l);

        l = mk("Bash", "Sh", "sh", 0xFF4EAA25);
        l.lineComments = new String[]{"#"}; l.strings = "\"'";
        l.kw("if then else elif fi for while until do done case esac function select in echo read exit return break continue local export source shift set unset declare typeset let eval exec test true false");
        l.bi("cd pwd ls cp mv rm mkdir touch cat grep sed awk find chmod chown curl wget tar sudo apt ps kill echo printf date whoami hostname systemctl service ssh scp rsync head tail sort uniq wc xargs");
        l.sn("shebang", "#!/bin/bash\n", 0).sn("if", "if [ condition ]; then\n    \nfi", 0)
         .sn("for", "for i in 1 2 3; do\n    echo $i\ndone", 0).sn("func", "name() {\n    \n}", 0);
        ALL.add(l);

        l = mk("Shell", "Sh", "sh", 0xFF5391FE);
        l.lineComments = new String[]{"#"}; l.strings = "\"'";
        l.kw("if then else elif fi for while until do done case esac function in echo read exit return break continue local export set unset test true false");
        l.bi("cd pwd ls cp mv rm mkdir cat grep sed awk find chmod curl wget tar sudo ps kill date ssh scp head tail sort wc");
        l.sn("shebang", "#!/bin/sh\n", 0).sn("if", "if [ condition ]; then\n    \nfi", 0);
        ALL.add(l);

        l = mk("PHP", "Ph", "php", 0xFF777BB4);
        l.lineComments = new String[]{"//", "#"}; l.blockComment = true; l.strings = "\"'";
        l.kw("abstract and array as break callable case catch class clone const continue declare default do echo else elseif empty enddeclare endfor endforeach endif endswitch endwhile extends final finally fn for foreach function global goto if implements include include_once instanceof insteadof interface isset list match namespace new or print private protected public readonly require require_once return static switch throw trait try unset use var while xor yield true false null");
        l.bi("strlen count is_array is_string intval floatval str_replace str_split explode implode array_push array_map array_filter preg_match json_encode json_decode mysqli PDO Exception DateTime var_dump isset");
        l.sn("php", "<?php\n\n", 0).sn("echo", "echo \"\";", 3).sn("func", "function name($x) {\n    \n}", 0)
         .sn("for", "for ($i = 0; $i < n; $i++) {\n    \n}", 0);
        ALL.add(l);

        l = mk("Ruby", "Rb", "rb", 0xFFCC342D);
        l.lineComments = new String[]{"#"}; l.strings = "\"'";
        l.kw("alias and begin BEGIN break case class def defined do else elsif end END ensure false for if in module next nil not or redo rescue retry return self super then true undef unless until when while yield require puts attr_accessor");
        l.bi("puts print gets chomp to_s to_i to_f length size push map select each times range String Array Hash Integer Float Exception raise new inspect freeze lambda proc");
        l.sn("puts", "puts \"\"", 1).sn("def", "def name\n  \nend", 0).sn("class", "class Name\n  \nend", 0)
         .sn("each", "list.each do |item|\n  puts item\nend", 0);
        ALL.add(l);

        l = mk("Swift", "Sw", "swift", 0xFFF05138);
        l.lineComments = new String[]{"//"}; l.blockComment = true; l.strings = "\"";
        l.kw("associatedtype class deinit enum extension fileprivate fileprivate func import init inout internal let open operator private precedencegroup protocol Protocol public rethrows static struct subscript typealias var break case catch continue default defer do else fallthrough for guard if in repeat return throw switch where while as Any false is nil self Self super throws true try guard let");
        l.bi("print String Int Double Bool Array Dictionary Set Optional Result print UIKit Foundation ViewController UIView UILabel UIButton Codable Equatable Hashable");
        l.sn("main", "import Foundation\n\n", 0).sn("print", "print(\"\")", 2).sn("func", "func name() {\n    \n}", 0)
         .sn("var", "var name: String = \"\"", 1);
        ALL.add(l);

        l = mk("Dart", "Da", "dart", 0xFF0175C2);
        l.lineComments = new String[]{"//"}; l.blockComment = true; l.strings = "\"'";
        l.kw("abstract as assert async await break case catch class const continue covariant default deferred do dynamic else enum export extends extension external factory false final finally for get hide if implements import in interface is late library mixin new null of on operator part required rethrow return set show static super switch sync this throw true try type typedef var void while with yield");
        l.bi("print String int double bool List Map Set Widget BuildContext StatelessWidget StatefulWidget MaterialApp Scaffold AppBar Text Center Column Row Container SizedBox EdgeInsets Colors runApp setState Future Stream");
        l.sn("main", "void main() {\n  \n}", 0).sn("print", "print('');", 2)
         .sn("widget", "class Name extends StatelessWidget {\n  @override\n  Widget build(BuildContext context) {\n    return Container();\n  }\n}", 0);
        ALL.add(l);

        l = mk("SQL", "Sq", "sql", 0xFFE38D13);
        l.lineComments = new String[]{"--"}; l.blockComment = true; l.strings = "'\""; l.insensitive = true;
        l.kw("SELECT FROM WHERE INSERT INTO VALUES UPDATE SET DELETE CREATE TABLE DROP ALTER INDEX PRIMARY KEY FOREIGN REFERENCES NOT NULL UNIQUE CHECK DEFAULT JOIN LEFT RIGHT INNER OUTER ON GROUP BY ORDER ASC DESC LIMIT OFFSET HAVING DISTINCT AS AND OR IN IS LIKE BETWEEN EXISTS CASE WHEN THEN ELSE END UNION ALL COUNT SUM AVG MIN MAX INT VARCHAR TEXT DATE TIMESTAMP BOOLEAN SERIAL AUTO_INCREMENT CONSTRAINT RETURNING WITH TRUNCATE GRANT REVOKE");
        l.bi("");
        l.sn("select", "SELECT * FROM table WHERE id = ;", 1).sn("insert", "INSERT INTO table (col) VALUES ();", 2)
         .sn("create", "CREATE TABLE name (\n    id INT PRIMARY KEY,\n    name VARCHAR(100)\n);", 0);
        ALL.add(l);

        l = mk("XML", "Xm", "xml", 0xFFF16529); l.kind = KIND_MARKUP;
        l.bi("xml version encoding standalone item name value id class type href src xmlns");
        l.sn("xml", "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n", 0);
        ALL.add(l);

        l = mk("JSON", "{}", "json", 0xFF8A8A8A); l.kind = KIND_JSON;
        l.kw("true false null");
        l.sn("obj", "{\n  \"key\": \"value\"\n}", 0).sn("arr", "[\n  1,\n  2,\n  3\n]", 0);
        ALL.add(l);

        l = mk("YAML", "Ya", "yaml", 0xFFCB171E); l.kind = KIND_YAML;
        l.lineComments = new String[]{"#"}; l.strings = "\"'";
        l.kw("true false null yes no on off");
        l.sn("map", "name: value\nlist:\n  - item1\n  - item2\n", 0);
        ALL.add(l);

        l = mk("Lua", "Lu", "lua", 0xFF2C2D72);
        l.lineComments = new String[]{"--"}; l.blockComment = false; l.strings = "\"'";
        l.kw("and break do else elseif end false for function goto if in local nil not or repeat return then true until while pairs ipairs");
        l.bi("print pairs ipairs tostring tonumber type require string table math io os error pcall setmetatable next select rawget rawset");
        l.sn("print", "print(\"\")", 2).sn("func", "function name()\n    \nend", 0)
         .sn("for", "for i = 1, 10 do\n    print(i)\nend", 0).sn("local", "local x = ", 0);
        ALL.add(l);

        l = mk("Perl", "Pl", "pl", 0xFF39457E);
        l.lineComments = new String[]{"#"}; l.strings = "\"'";
        l.kw("sub my our local use package return if else elsif unless while until for foreach next last redo die warn print say given when default state require no strict warnings scalar defined undef shift chomp split join push pop keys values each int length substr index sprintf open close");
        l.bi("print say sprintf substr length split join push pop shift keys values scalar defined open close STDIN STDOUT ARGV ENV");
        l.sn("strict", "use strict;\nuse warnings;\n", 0).sn("sub", "sub name {\n    \n}", 0).sn("print", "print \"\\n\";", 3);
        ALL.add(l);

        l = mk("R", "R", "r", 0xFF276DC3);
        l.lineComments = new String[]{"#"}; l.strings = "\"'";
        l.kw("if else repeat while function for in next break TRUE FALSE NULL Inf NaN NA return library require attach detach source setwd");
        l.bi("print c list data.frame matrix vector length nrow ncol summary plot lm glm mean median sd var min max sum paste paste0 read.csv write.csv ggplot aes head tail names rownames colnames apply sapply lapply factor as.numeric as.character install.packages");
        l.sn("print", "print(\"\")", 2).sn("func", "name <- function(x) {\n  \n}", 0)
         .sn("df", "df <- data.frame(\n  name = c(\"\"),\n  value = c(1)\n)", 0).sn("for", "for (i in 1:10) {\n  print(i)\n}", 0);
        ALL.add(l);

        l = mk("Scala", "Sc", "scala", 0xFFDC322F);
        l.lineComments = new String[]{"//"}; l.blockComment = true; l.strings = "\"";
        l.kw("abstract case catch class def do else extends false final finally for forSome if implicit import lazy match new null object override package private protected return sealed super this throw trait try true type val var while with yield given enum export extension inline opaque open transparent using");
        l.bi("println String Int Double Boolean Array List Map Set Option Some None Either Left Right Unit Any AnyRef App Exception Future collect map filter foldLeft reduce");
        l.sn("main", "object Main extends App {\n    println(\"Hello\")\n}", 0).sn("def", "def name(): Unit = {\n    \n}", 0)
         .sn("println", "println(\"\")", 2);
        ALL.add(l);

        l = mk("Markdown", "Md", "md", 0xFF083FA1); l.kind = KIND_MARKDOWN;
        l.sn("h1", "# Title\n", 0).sn("link", "[text](url)", 0).sn("img", "![alt](image.png)", 0)
         .sn("code", "```\n\n```", 0).sn("table", "| Col 1 | Col 2 |\n|---|---|\n| a | b |\n", 0);
        ALL.add(l);
    }
}
