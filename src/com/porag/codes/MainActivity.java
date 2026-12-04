package com.porag.codes;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.provider.OpenableColumns;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.util.Base64;
import android.view.Gravity;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.JavascriptInterface;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.PopupMenu;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeSet;

public class MainActivity extends Activity {

    // ---- palette ----
    static final int BG      = 0xFF0B0F14;
    static final int PANEL   = 0xFF10161E;
    static final int PANEL2  = 0xFF161E28;
    static final int EDITOR_BG = 0xFF0E1319;
    static final int TEXT    = 0xFFE6EDF3;
    static final int MUTED   = 0xFF8B98A5;
    static final int ACCENT  = 0xFF14B8C6;
    static final int ACCENT_D= 0xFF0E7C86;
    static final int BORDER  = 0xFF232E3D;

    private CodeEditor editor;
    private TextView statusBar, fileLabel, langLabel, outputText, outputTitle;
    private LinearLayout suggestionRow, root;
    private HorizontalScrollView suggestionScroll;
    private LinearLayout outputPanel;
    private Button runButton;
    private FrameLayout splash;

    // hidden WebView that hosts assets/runner.html (offline Python via Skulpt + JavaScript)
    private WebView runnerWv;
    private boolean runnerReady = false;
    private boolean runBusy = false;

    // Python input(): runner.html asks the bridge for typed input; while the
    // dialog is open the run watchdog is paused (the program is waiting for
    // the user, not looping).
    private AlertDialog inputDialog;
    private int pendingInputId = -1;

    private Languages.Lang lang = Languages.byName("Python");
    private Uri currentUri = null;
    private String fileName = "untitled.py";
    private String savedText = "";
    private float fontSp = 14f;
    private boolean applyingHistory = false;
    private boolean internalChange = false;
    // v1.3 smart auto-indent: position of a just-typed '\n' awaiting its
    // indent fix-up in afterTextChanged, plus a re-entrancy guard for the
    // fix-up edit itself.
    private int pendingNewlinePos = -1;
    private boolean applyingAutoIndent = false;
    // v1.3 friendly Bangla error hints: what was last run.
    private String lastRunCode = "";
    private String lastRunLang = "";

    private final Handler ui = new Handler();
    private Runnable pendingHighlight;

    private static class Snap { final String text; final int sel; Snap(String t, int s) { text = t; sel = s; } }
    private final Deque<Snap> undoStack = new ArrayDeque<>();
    private final Deque<Snap> redoStack = new ArrayDeque<>();
    private String beforeChangeText = null;
    private int beforeChangeSel = 0;
    private long lastUndoPush = 0;

    private static final int REQ_OPEN = 1001;
    private static final int REQ_CREATE = 1002;

    private int dp(int v) { return (int) (v * getResources().getDisplayMetrics().density + 0.5f); }

    private GradientDrawable round(int color, int radiusDp) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color); g.setCornerRadius(dp(radiusDp)); return g;
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        buildUi();
        String sample = "# Welcome to Porag Codes\n# Python runs offline on your phone \u2014 no internet needed.\n# Press \u25B6 Run and try it!\n\nprint(\"Hello, Porag!\")\n";
        internalChange = true;
        editor.setText(sample);
        internalChange = false;
        savedText = sample;
        editor.setSelection(0);
        scheduleHighlight(50);
        updateStatus();
        updateTitle();
        showSplash();
    }

    // ================= UI =================
    private void buildUi() {
        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(BG);

        // ---- toolbar ----
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setBackgroundColor(PANEL);
        bar.setPadding(dp(10), dp(6), dp(8), dp(6));

        ImageView icon = new ImageView(this);
        icon.setImageResource(R.mipmap.ic_launcher);
        LinearLayout.LayoutParams ip = new LinearLayout.LayoutParams(dp(34), dp(34));
        ip.rightMargin = dp(8);
        bar.addView(icon, ip);

        LinearLayout titles = new LinearLayout(this);
        titles.setOrientation(LinearLayout.VERTICAL);
        TextView appName = new TextView(this);
        appName.setText("Porag Codes");
        appName.setTextColor(TEXT); appName.setTextSize(15); appName.setTypeface(Typeface.DEFAULT_BOLD);
        fileLabel = new TextView(this);
        fileLabel.setTextColor(MUTED); fileLabel.setTextSize(11.5f);
        titles.addView(appName); titles.addView(fileLabel);
        bar.addView(titles, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));

        runButton = new Button(this);
        runButton.setText("\u25B6 Run");
        runButton.setTextColor(Color.WHITE);
        runButton.setTypeface(Typeface.DEFAULT_BOLD);
        runButton.setTextSize(13.5f);
        runButton.setAllCaps(false);
        runButton.setBackground(round(ACCENT_D, 8));
        runButton.setPadding(dp(14), 0, dp(14), 0);
        runButton.setOnClickListener(v -> runCode());
        LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(38));
        rp.rightMargin = dp(6);
        bar.addView(runButton, rp);

        langLabel = new TextView(this);
        langLabel.setTextColor(TEXT); langLabel.setTextSize(12.5f); langLabel.setTypeface(Typeface.DEFAULT_BOLD);
        langLabel.setText("Python");
        LinearLayout langBtn = new LinearLayout(this);
        langBtn.setOrientation(LinearLayout.HORIZONTAL);
        langBtn.setGravity(Gravity.CENTER);
        langBtn.setBackground(round(PANEL2, 8));
        langBtn.setPadding(dp(12), 0, dp(12), 0);
        langBtn.addView(langLabel);
        langBtn.setClickable(true);
        langBtn.setOnClickListener(v -> showLanguagePicker());
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(38));
        lp.rightMargin = dp(4);
        bar.addView(langBtn, lp);

        Button menuBtn = new Button(this);
        menuBtn.setText("\u22EE");
        menuBtn.setTextColor(TEXT); menuBtn.setTextSize(18);
        menuBtn.setBackground(round(PANEL2, 8));
        menuBtn.setOnClickListener(v -> showMainMenu(v));
        bar.addView(menuBtn, new LinearLayout.LayoutParams(dp(40), dp(38)));

        root.addView(bar);

        View divider = new View(this);
        divider.setBackgroundColor(BORDER);
        root.addView(divider, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 1));

        // ---- editor ----
        editor = new CodeEditor(this);
        editor.setBackgroundColor(EDITOR_BG);
        editor.setTextColor(Highlighter.C_TEXT);
        editor.setHintTextColor(0xFF4A5A68);
        editor.setHint("// start coding...");
        editor.setTypeface(Typeface.MONOSPACE);
        editor.setTextSize(fontSp);
        editor.setGravity(Gravity.TOP | Gravity.START);
        editor.setPadding(0, dp(10), dp(10), dp(10));
        editor.setHorizontallyScrolling(true);
        editor.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        editor.setHighlightColor(0x554FC3F7);
        editor.refreshPadding();
        root.addView(editor, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));

        // ---- output panel ----
        outputPanel = new LinearLayout(this);
        outputPanel.setOrientation(LinearLayout.VERTICAL);
        outputPanel.setBackgroundColor(PANEL);
        outputPanel.setVisibility(View.GONE);
        LinearLayout outHead = new LinearLayout(this);
        outHead.setOrientation(LinearLayout.HORIZONTAL);
        outHead.setGravity(Gravity.CENTER_VERTICAL);
        outHead.setPadding(dp(12), dp(4), dp(6), dp(4));
        outputTitle = new TextView(this);
        outputTitle.setText("Output");
        outputTitle.setTextColor(TEXT); outputTitle.setTypeface(Typeface.DEFAULT_BOLD); outputTitle.setTextSize(13);
        outHead.addView(outputTitle, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        Button outClose = smallButton("\u2715");
        outClose.setOnClickListener(v -> outputPanel.setVisibility(View.GONE));
        outHead.addView(outClose);
        outputPanel.addView(outHead);
        ScrollView outScroll = new ScrollView(this);
        outputText = new TextView(this);
        outputText.setTypeface(Typeface.MONOSPACE);
        outputText.setTextColor(0xFFC9D6E3);
        outputText.setTextSize(12.5f);
        outputText.setPadding(dp(12), dp(6), dp(12), dp(10));
        outputText.setTextIsSelectable(true);
        outScroll.addView(outputText);
        outputPanel.addView(outScroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(180)));
        root.addView(outputPanel);

        // ---- status bar ----
        statusBar = new TextView(this);
        statusBar.setTextColor(MUTED);
        statusBar.setTextSize(11.5f);
        statusBar.setBackgroundColor(PANEL);
        statusBar.setPadding(dp(12), dp(4), dp(12), dp(4));
        root.addView(statusBar);

        // ---- suggestion bar ----
        suggestionScroll = new HorizontalScrollView(this);
        suggestionScroll.setBackgroundColor(PANEL2);
        suggestionScroll.setVisibility(View.GONE);
        suggestionScroll.setHorizontalScrollBarEnabled(false);
        suggestionRow = new LinearLayout(this);
        suggestionRow.setOrientation(LinearLayout.HORIZONTAL);
        suggestionRow.setPadding(dp(6), dp(5), dp(6), dp(5));
        suggestionScroll.addView(suggestionRow);
        // fixed height so the strip can never collapse to zero height above the keyboard
        root.addView(suggestionScroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(46)));

        // ---- symbol bar ----
        HorizontalScrollView symScroll = new HorizontalScrollView(this);
        symScroll.setBackgroundColor(PANEL);
        symScroll.setHorizontalScrollBarEnabled(false);
        LinearLayout symRow = new LinearLayout(this);
        symRow.setOrientation(LinearLayout.HORIZONTAL);
        symRow.setPadding(dp(4), dp(4), dp(4), dp(4));
        String[] syms = {"Tab", "<", ">", "{", "}", "(", ")", "[", "]", ";", ":", "\"", "'", "=", "/", "\\", "_", "$", "#", "!", "&", "|", "+", "-", "*", "%", "@", "`", "~", "^", "?", ".", ","};
        for (String s : syms) {
            Button b = new Button(this);
            b.setText(s); b.setTextColor(TEXT); b.setTextSize(13.5f);
            b.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
            b.setAllCaps(false);
            b.setBackground(round(PANEL2, 6));
            b.setMinWidth(dp(38)); b.setPadding(dp(6), 0, dp(6), 0);
            LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(36));
            bp.rightMargin = dp(4);
            final String ins = s.equals("Tab") ? "    " : s;
            b.setOnClickListener(v -> insertAtCursor(ins));
            symRow.addView(b, bp);
        }
        symScroll.addView(symRow);
        root.addView(symScroll);

        // ---- hidden runner WebView (offline Python via Skulpt + JavaScript) ----
        runnerWv = new WebView(this);
        runnerWv.setVisibility(View.INVISIBLE);
        WebSettings rws = runnerWv.getSettings();
        rws.setJavaScriptEnabled(true);
        runnerWv.addJavascriptInterface(new RunBridge(), "PoragBridge");
        runnerWv.setWebViewClient(new WebViewClient() {
            @Override public void onPageFinished(WebView view, String url) { runnerReady = true; }
        });
        root.addView(runnerWv, new LinearLayout.LayoutParams(dp(1), dp(1)));
        runnerWv.loadUrl("file:///android_asset/runner.html");

        FrameLayout frame = new FrameLayout(this);
        frame.addView(root);
        splash = buildSplash();
        frame.addView(splash);
        setContentView(frame);

        attachEditorListeners();
    }

    private Button smallButton(String text) {
        Button b = new Button(this);
        b.setText(text); b.setTextColor(MUTED); b.setTextSize(13);
        b.setBackground(round(PANEL2, 6)); b.setAllCaps(false);
        b.setMinWidth(dp(36));
        return b;
    }

    private FrameLayout buildSplash() {
        FrameLayout f = new FrameLayout(this);
        f.setBackgroundColor(0xFF0A111C);
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setGravity(Gravity.CENTER_HORIZONTAL);
        ImageView logo = new ImageView(this);
        logo.setImageResource(R.mipmap.ic_launcher);
        col.addView(logo, new LinearLayout.LayoutParams(dp(120), dp(120)));
        TextView name = new TextView(this);
        name.setText("Porag Codes");
        name.setTextColor(TEXT); name.setTextSize(26); name.setTypeface(Typeface.DEFAULT_BOLD);
        name.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams np = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        np.topMargin = dp(18);
        col.addView(name, np);
        TextView tag = new TextView(this);
        tag.setText("Code editor for 25+ languages");
        tag.setTextColor(MUTED); tag.setTextSize(13); tag.setGravity(Gravity.CENTER);
        col.addView(tag);
        TextView dev = new TextView(this);
        dev.setText("Developed by Porag Apps");
        dev.setTextColor(ACCENT); dev.setTextSize(13.5f); dev.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams dvp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        dvp.topMargin = dp(26);
        col.addView(dev, dvp);
        FrameLayout.LayoutParams cp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cp.gravity = Gravity.CENTER;
        f.addView(col, cp);
        // animation: logo scales + fades in, texts fade in after
        logo.setScaleX(0.4f); logo.setScaleY(0.4f); logo.setAlpha(0f);
        name.setAlpha(0f); tag.setAlpha(0f); dev.setAlpha(0f);
        logo.animate().scaleX(1f).scaleY(1f).alpha(1f).setDuration(900).setStartDelay(100).start();
        name.animate().alpha(1f).setDuration(600).setStartDelay(500).start();
        tag.animate().alpha(1f).setDuration(600).setStartDelay(700).start();
        dev.animate().alpha(1f).setDuration(600).setStartDelay(900).start();
        return f;
    }

    private void showSplash() {
        ui.postDelayed(() -> splash.animate().alpha(0f).setDuration(450).withEndAction(() -> {
            ViewGroup parent = (ViewGroup) splash.getParent();
            if (parent != null) parent.removeView(splash);
        }).start(), 2100);
    }

    // ================= editor wiring =================
    private void attachEditorListeners() {
        editor.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {
                if (!applyingHistory && !internalChange && !applyingAutoIndent) { beforeChangeText = s.toString(); beforeChangeSel = editor.getSelectionStart(); }
            }
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {
                // v1.3: a lone '\n' commit is how Enter arrives from the
                // on-screen keyboard (and from hardware keys too). Remember
                // it here; the indent is inserted in afterTextChanged, the
                // one place where modifying the text is safe. A multi-char
                // commit (paste, autocomplete) is not an Enter.
                if (count == 1 && start >= 0 && start < s.length() && s.charAt(start) == '\n') {
                    pendingNewlinePos = start;
                } else {
                    pendingNewlinePos = -1;
                }
            }
            @Override public void afterTextChanged(Editable s) {
                if (!applyingAutoIndent && pendingNewlinePos >= 0) {
                    int np = pendingNewlinePos;
                    pendingNewlinePos = -1;
                    applyAutoIndent(s, np);
                }
                if (!applyingHistory && !internalChange && !applyingAutoIndent && beforeChangeText != null) {
                    long now = System.currentTimeMillis();
                    if (now - lastUndoPush > 700 || Math.abs(s.length() - beforeChangeText.length()) > 12) {
                        undoStack.push(new Snap(beforeChangeText, beforeChangeSel));
                        while (undoStack.size() > 60) undoStack.removeLast();
                        redoStack.clear();
                        lastUndoPush = now;
                    }
                    beforeChangeText = null;
                }
                editor.refreshPadding();
                scheduleHighlight(180);
                updateSuggestions();
                updateStatus();
                updateTitle();
            }
        });
        // Suggestions are refreshed from the text watcher only. Refreshing them from
        // selection changes too made the strip rebuild/hide at odd times (programmatic
        // selection changes, IME composing commits) — one of the v1 suggestion bugs.
        editor.onSelectionChangedCallback = () -> updateStatus();
    }

    /**
     * v1.3 smart auto-indent. Runs right after a '\n' commit lands: computes
     * the new line's indent with IndentHelper (block openers — ':' in Python,
     * '{' in brace languages — get one extra level; other lines keep their
     * indent) and inserts it as part of the SAME edit, so undo stays a
     * single step back to the pre-Enter text (the nested change is flagged
     * with applyingAutoIndent and never touches the undo snapshots).
     */
    private void applyAutoIndent(Editable s, int newlinePos) {
        try {
            if (newlinePos < 0 || newlinePos >= s.length()) return;
            if (s.charAt(newlinePos) != '\n') return;
            // Only when the cursor really is right after the newline
            // (a plain Enter), never for background/programmatic edits.
            if (editor.getSelectionStart() != newlinePos + 1
                    || editor.getSelectionEnd() != newlinePos + 1) return;
            String indent = IndentHelper.indentAfterNewline(
                    s.toString(), newlinePos, IndentHelper.modeForLanguage(lang.name));
            if (indent.isEmpty()) return;
            applyingAutoIndent = true;
            try {
                s.insert(newlinePos + 1, indent);
            } finally {
                applyingAutoIndent = false;
            }
            editor.setSelection(newlinePos + 1 + indent.length());
        } catch (Exception ignored) {
            applyingAutoIndent = false;
        }
    }

    private void scheduleHighlight(long delay) {
        if (pendingHighlight != null) ui.removeCallbacks(pendingHighlight);
        pendingHighlight = () -> {
            try {
                Highlighter.clearItalic(editor.getText());
                Highlighter.highlight(editor.getText(), lang);
            } catch (Exception ignored) { }
        };
        ui.postDelayed(pendingHighlight, delay);
    }

    private void updateTitle() {
        boolean dirty = !editor.getText().toString().equals(savedText);
        fileLabel.setText((dirty ? "\u25CF " : "") + fileName + "  \u00B7  " + lang.name);
    }

    private void updateStatus() {
        try {
            String t = editor.getText().toString();
            int sel = editor.getSelectionStart();
            int line = 0, col = 1;
            for (int i = 0; i < sel && i < t.length(); i++) {
                if (t.charAt(i) == '\n') { line++; col = 1; } else col++;
            }
            int lines = t.isEmpty() ? 1 : t.split("\n", -1).length;
            int words = t.trim().isEmpty() ? 0 : t.trim().split("\\s+").length;
            statusBar.setText("Ln " + (line + 1) + ", Col " + col + "   \u00B7   " + lines + " lines   \u00B7   " + t.length() + " chars   \u00B7   " + words + " words   \u00B7   " + lang.name);
        } catch (Exception ignored) { }
    }

    private void insertAtCursor(String ins) {
        int s = Math.min(editor.getSelectionStart(), editor.getSelectionEnd());
        int e = Math.max(editor.getSelectionStart(), editor.getSelectionEnd());
        editor.getText().replace(s, e, ins);
        editor.setSelection(s + ins.length());
        editor.requestFocus();
    }

    // ================= suggestions =================
    // v1.1 rewrite. What was wrong in v1:
    //  - chips were focusable Buttons: tapping one stole input focus (and the
    //    keyboard connection) from the editor, so inserts raced a stale/unfocused
    //    editor and taps looked dead;
    //  - the insert used a word-start offset captured when the strip was built,
    //    which goes stale as the IME commits text;
    //  - refreshes came from two racing callbacks (text watcher + selection).
    // Now: candidates come from Languages.suggest() (unit-tested), chips are
    // non-focusable TextViews, and the insert range is recomputed at tap time.
    private void updateSuggestions() {
        if (editor.getSelectionStart() != editor.getSelectionEnd()) { hideSuggestions(); return; }
        int cursor = editor.getSelectionStart();
        String t = editor.getText().toString();
        if (cursor < 0 || cursor > t.length()) { hideSuggestions(); return; }
        Languages.SuggestResult res = Languages.suggest(lang, t, cursor);
        if (res.items.isEmpty()) { hideSuggestions(); return; }

        suggestionRow.removeAllViews();
        for (Languages.Suggestion sg : res.items) {
            TextView chip = new TextView(this);
            chip.setText(sg.display);
            chip.setTextColor(TEXT); chip.setTextSize(13f);
            chip.setTypeface(Typeface.MONOSPACE);
            chip.setGravity(Gravity.CENTER);
            chip.setBackground(round(PANEL, 14));
            chip.setPadding(dp(12), 0, dp(12), 0);
            // NOT focusable: a tap must never steal focus / the keyboard from the editor
            chip.setFocusable(false);
            chip.setFocusableInTouchMode(false);
            chip.setClickable(true);
            LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(34));
            cp.rightMargin = dp(6);
            final String insert = sg.insert;
            final int back = sg.cursorBack;
            chip.setOnClickListener(v -> applySuggestion(insert, back));
            suggestionRow.addView(chip, cp);
        }
        if (suggestionScroll.getVisibility() != View.VISIBLE) suggestionScroll.setVisibility(View.VISIBLE);
        suggestionScroll.scrollTo(0, 0);
    }

    /** Replace the partial word at the cursor (recomputed now, at tap time) with the suggestion. */
    private void applySuggestion(String insert, int back) {
        int cursor = editor.getSelectionStart();
        String t = editor.getText().toString();
        if (cursor < 0) { editor.requestFocus(); return; }
        if (cursor > t.length()) cursor = t.length();
        int start = cursor;
        while (start > 0) {
            char c = t.charAt(start - 1);
            if (Character.isLetterOrDigit(c) || c == '_' || c == '$') start--; else break;
        }
        editor.getText().replace(start, cursor, insert);
        int pos = start + insert.length() - back;
        if (pos < start) pos = start;
        if (pos > editor.getText().length()) pos = editor.getText().length();
        editor.setSelection(pos);
        editor.requestFocus();
    }

    private void hideSuggestions() {
        if (suggestionScroll.getVisibility() != View.GONE) suggestionScroll.setVisibility(View.GONE);
    }

    // ================= menu =================
    private void showMainMenu(View anchor) {
        PopupMenu pm = new PopupMenu(this, anchor);
        pm.getMenu().add(0, 1, 0, "New file");
        pm.getMenu().add(0, 2, 0, "Open...");
        SharedPreferences prefs = getSharedPreferences("porag", MODE_PRIVATE);
        if (prefs.getString("recent_uri", null) != null)
            pm.getMenu().add(0, 3, 0, "Open recent: " + prefs.getString("recent_name", "file"));
        pm.getMenu().add(0, 4, 0, "Save");
        pm.getMenu().add(0, 5, 0, "Save as...");
        pm.getMenu().add(0, 6, 0, "Language...");
        pm.getMenu().add(0, 7, 0, "Preview (HTML)");
        pm.getMenu().add(0, 8, 0, "Find...");
        pm.getMenu().add(0, 9, 0, "Undo");
        pm.getMenu().add(0, 10, 0, "Redo");
        pm.getMenu().add(0, 11, 0, "Font size +");
        pm.getMenu().add(0, 12, 0, "Font size \u2212");
        pm.getMenu().add(0, 13, 0, editor.showLineNumbers ? "Hide line numbers" : "Show line numbers");
        pm.getMenu().add(0, 14, 0, "About");
        pm.setOnMenuItemClickListener(item -> {
            switch (item.getItemId()) {
                case 1: newFile(); return true;
                case 2: openFile(); return true;
                case 3: openRecent(); return true;
                case 4: saveFile(false); return true;
                case 5: saveFile(true); return true;
                case 6: showLanguagePicker(); return true;
                case 7: previewHtml(); return true;
                case 8: findText(); return true;
                case 9: doUndo(); return true;
                case 10: doRedo(); return true;
                case 11: changeFont(1.5f); return true;
                case 12: changeFont(-1.5f); return true;
                case 13:
                    editor.showLineNumbers = !editor.showLineNumbers;
                    editor.refreshPadding(); editor.invalidate(); return true;
                case 14: showAbout(); return true;
            }
            return false;
        });
        pm.show();
    }

    private void changeFont(float delta) {
        fontSp = Math.max(10f, Math.min(28f, fontSp + delta));
        editor.setTextSize(fontSp);
        editor.refreshPadding();
    }

    private void doUndo() {
        if (undoStack.isEmpty()) { toast("Nothing to undo"); return; }
        applyingHistory = true;
        redoStack.push(new Snap(editor.getText().toString(), editor.getSelectionStart()));
        Snap s = undoStack.pop();
        editor.setText(s.text);
        editor.setSelection(Math.min(s.sel, s.text.length()));
        applyingHistory = false;
        afterHistoryJump();
    }

    private void doRedo() {
        if (redoStack.isEmpty()) { toast("Nothing to redo"); return; }
        applyingHistory = true;
        undoStack.push(new Snap(editor.getText().toString(), editor.getSelectionStart()));
        Snap s = redoStack.pop();
        editor.setText(s.text);
        editor.setSelection(Math.min(s.sel, s.text.length()));
        applyingHistory = false;
        afterHistoryJump();
    }

    private void afterHistoryJump() {
        scheduleHighlight(30); updateStatus(); updateTitle(); updateSuggestions();
    }

    private void toast(String m) { Toast.makeText(this, m, Toast.LENGTH_SHORT).show(); }

    // ================= language picker =================
    private void showLanguagePicker() {
        AlertDialog.Builder b = new AlertDialog.Builder(this);
        b.setTitle("Choose language");
        ListView lv = new ListView(this);
        lv.setBackgroundColor(PANEL);
        lv.setAdapter(new BaseAdapter() {
            @Override public int getCount() { return Languages.ALL.size(); }
            @Override public Object getItem(int p) { return Languages.ALL.get(p); }
            @Override public long getItemId(int p) { return p; }
            @Override public View getView(int p, View cv, ViewGroup parent) {
                Languages.Lang L = Languages.ALL.get(p);
                LinearLayout row = new LinearLayout(MainActivity.this);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setPadding(dp(14), dp(9), dp(14), dp(9));
                TextView badge = new TextView(MainActivity.this);
                badge.setText(L.mark);
                badge.setTextColor(Color.WHITE);
                badge.setTypeface(Typeface.DEFAULT_BOLD);
                badge.setTextSize(L.mark.length() > 2 ? 11 : 13);
                badge.setGravity(Gravity.CENTER);
                GradientDrawable g = new GradientDrawable();
                g.setColor(L.badge); g.setCornerRadius(dp(9));
                badge.setBackground(g);
                LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(dp(42), dp(42));
                bp.rightMargin = dp(14);
                row.addView(badge, bp);
                TextView name = new TextView(MainActivity.this);
                name.setText(L.name + "   ." + L.ext);
                name.setTextColor(TEXT); name.setTextSize(15.5f);
                row.addView(name);
                if (L == lang) {
                    TextView check = new TextView(MainActivity.this);
                    check.setText("  \u2713");
                    check.setTextColor(ACCENT); check.setTextSize(16);
                    row.addView(check);
                }
                return row;
            }
        });
        b.setView(lv);
        AlertDialog d = b.create();
        lv.setOnItemClickListener((parent, view, pos, id) -> {
            setLanguage(Languages.ALL.get(pos));
            d.dismiss();
        });
        d.show();
    }

    private void setLanguage(Languages.Lang L) {
        lang = L;
        langLabel.setText(L.name);
        if (currentUri == null && (fileName.startsWith("untitled"))) fileName = "untitled." + L.ext;
        scheduleHighlight(30);
        updateStatus(); updateTitle();
    }

    // ================= files (SAF) =================
    private void newFile() {
        internalChange = true;
        editor.setText("");
        internalChange = false;
        currentUri = null;
        fileName = "untitled." + lang.ext;
        savedText = "";
        undoStack.clear(); redoStack.clear();
        editor.setSelection(0);
        scheduleHighlight(30); updateStatus(); updateTitle();
        editor.requestFocus();
    }

    private void openFile() {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("*/*");
        i.putExtra(Intent.EXTRA_MIME_TYPES, new String[]{"text/*", "application/json", "application/xml"});
        try { startActivityForResult(i, REQ_OPEN); }
        catch (Exception e) { toast("No file picker available"); }
    }

    private void openRecent() {
        SharedPreferences prefs = getSharedPreferences("porag", MODE_PRIVATE);
        String u = prefs.getString("recent_uri", null);
        if (u == null) { toast("No recent file"); return; }
        loadFromUri(Uri.parse(u));
    }

    private void saveFile(boolean as) {
        if (currentUri == null || as) {
            Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT);
            i.addCategory(Intent.CATEGORY_OPENABLE);
            i.setType("text/plain");
            i.putExtra(Intent.EXTRA_TITLE, fileName);
            try { startActivityForResult(i, REQ_CREATE); }
            catch (Exception e) { toast("No file picker available"); }
        } else {
            writeToUri(currentUri);
        }
    }

    private void writeToUri(Uri uri) {
        try {
            OutputStream os = getContentResolver().openOutputStream(uri, "wt");
            if (os == null) throw new Exception("no stream");
            String text = editor.getText().toString();
            os.write(text.getBytes(StandardCharsets.UTF_8));
            os.close();
            savedText = text;
            rememberRecent(uri);
            updateTitle();
            toast("Saved " + fileName);
        } catch (Exception e) {
            toast("Save failed: " + e.getMessage());
        }
    }

    private void rememberRecent(Uri uri) {
        try { getContentResolver().takePersistableUriPermission(uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION); } catch (Exception ignored) { }
        getSharedPreferences("porag", MODE_PRIVATE).edit()
                .putString("recent_uri", uri.toString())
                .putString("recent_name", fileName).apply();
    }

    private void loadFromUri(Uri uri) {
        try {
            InputStream is = getContentResolver().openInputStream(uri);
            if (is == null) throw new Exception("no stream");
            BufferedReader br = new BufferedReader(new InputStreamReader(is, StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder();
            char[] buf = new char[8192]; int r;
            while ((r = br.read(buf)) > 0) sb.append(buf, 0, r);
            br.close();
            String name = queryName(uri);
            internalChange = true;
            editor.setText(sb.toString());
            internalChange = false;
            currentUri = uri;
            fileName = name;
            savedText = sb.toString();
            undoStack.clear(); redoStack.clear();
            guessLanguage(name);
            rememberRecent(uri);
            editor.setSelection(0);
            scheduleHighlight(30); updateStatus(); updateTitle();
        } catch (Exception e) {
            toast("Open failed: " + e.getMessage());
        }
    }

    private String queryName(Uri uri) {
        try {
            Cursor c = getContentResolver().query(uri, null, null, null, null);
            if (c != null) {
                int idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                if (idx >= 0 && c.moveToFirst()) { String n = c.getString(idx); c.close(); if (n != null) return n; }
                c.close();
            }
        } catch (Exception ignored) { }
        String seg = uri.getLastPathSegment();
        if (seg != null) { int s = seg.lastIndexOf('/'); if (s >= 0) seg = seg.substring(s + 1); return seg; }
        return "file." + lang.ext;
    }

    private void guessLanguage(String name) {
        int dot = name.lastIndexOf('.');
        if (dot < 0) return;
        String ext = name.substring(dot + 1).toLowerCase(Locale.US);
        for (Languages.Lang L : Languages.ALL) if (L.ext.equals(ext)) { lang = L; langLabel.setText(L.name); return; }
        if (ext.equals("htm")) { lang = Languages.byName("HTML"); langLabel.setText(lang.name); }
        if (ext.equals("sh") ) { lang = Languages.byName("Bash"); langLabel.setText(lang.name); }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (resultCode != RESULT_OK || data == null || data.getData() == null) return;
        Uri uri = data.getData();
        if (requestCode == REQ_OPEN) loadFromUri(uri);
        else if (requestCode == REQ_CREATE) {
            currentUri = uri;
            fileName = queryName(uri);
            writeToUri(uri);
        }
    }

    // ================= find =================
    private void findText() {
        EditText input = new EditText(this);
        input.setHint("Text to find");
        input.setTextColor(TEXT);
        AlertDialog.Builder b = new AlertDialog.Builder(this);
        b.setTitle("Find");
        b.setView(input);
        b.setNegativeButton("Close", null);
        b.setPositiveButton("Find next", null);
        AlertDialog d = b.create();
        d.setOnShowListener(dlg -> d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String q = input.getText().toString();
            if (q.isEmpty()) return;
            String t = editor.getText().toString();
            int from = Math.max(0, editor.getSelectionEnd());
            int idx = t.indexOf(q, from);
            if (idx < 0) idx = t.indexOf(q);
            if (idx < 0) { toast("Not found: " + q); return; }
            editor.requestFocus();
            editor.setSelection(idx, idx + q.length());
        }));
        d.show();
    }

    // ================= preview =================
    private void previewHtml() {
        if (lang.kind != Languages.KIND_MARKUP) { toast("Preview is for HTML / XML files"); return; }
        WebView wv = new WebView(this);
        wv.getSettings().setJavaScriptEnabled(false);
        wv.loadDataWithBaseURL(null, editor.getText().toString(), "text/html", "UTF-8", null);
        AlertDialog.Builder b = new AlertDialog.Builder(this);
        b.setTitle("Preview \u00B7 " + fileName);
        b.setView(wv);
        b.setPositiveButton("Close", null);
        AlertDialog d = b.create();
        d.show();
        if (d.getWindow() != null) d.getWindow().setLayout(ViewGroup.LayoutParams.MATCH_PARENT, (int) (getResources().getDisplayMetrics().heightPixels * 0.85));
    }

    // ================= about =================
    private void showAbout() {
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setGravity(Gravity.CENTER_HORIZONTAL);
        col.setPadding(dp(24), dp(20), dp(24), dp(8));
        ImageView iv = new ImageView(this);
        iv.setImageResource(R.mipmap.ic_launcher);
        col.addView(iv, new LinearLayout.LayoutParams(dp(72), dp(72)));
        TextView n = new TextView(this);
        n.setText("Porag Codes");
        n.setTextColor(TEXT); n.setTextSize(20); n.setTypeface(Typeface.DEFAULT_BOLD); n.setGravity(Gravity.CENTER);
        col.addView(n);
        TextView v = new TextView(this);
        v.setText("Version 1.2\nA modern code editor with syntax highlighting for 25+ languages. Python (including input()) and JavaScript run offline on your phone; other languages run online.\n\nDeveloped by Porag Apps");
        v.setTextColor(MUTED); v.setTextSize(13.5f); v.setGravity(Gravity.CENTER);
        col.addView(v);
        new AlertDialog.Builder(this).setView(col).setPositiveButton("OK", null).show();
    }

    // ================= run =================
    // Python     -> OFFLINE, Skulpt inside the hidden runner WebView (no internet)
    // JavaScript -> OFFLINE, the runner WebView's JS engine (no internet)
    // HTML / XML -> Preview
    // Other languages -> Judge0 CE online API (needs internet)
    // CSS / JSON / YAML / Markdown -> cannot be executed

    private static Integer judge0Id(Languages.Lang L) {
        switch (L.name) {
            case "TypeScript": return 74;
            case "C": return 50;
            case "C++": return 54;
            case "C#": return 51;
            case "Go": return 60;
            case "Rust": return 73;
            case "Java": return 62;
            case "Kotlin": return 78;
            case "Bash": case "Shell": return 46;
            case "PHP": return 68;
            case "Ruby": return 72;
            case "Swift": return 83;
            case "Dart": return 90;
            case "Lua": return 64;
            case "Perl": return 85;
            case "R": return 80;
            case "Scala": return 81;
            case "SQL": return 82;
            default: return null;
        }
    }

    private static class JudgeHttpException extends Exception {
        final int status; final String body;
        JudgeHttpException(int status, String body) { super("HTTP " + status); this.status = status; this.body = body; }
    }

    private final Runnable runTimeout = () -> {
        if (!runBusy) return;
        runBusy = false;
        pendingInputId = -1;
        if (inputDialog != null) { try { inputDialog.dismiss(); } catch (Exception ignored) { } inputDialog = null; }
        runnerReady = false;
        try { runnerWv.stopLoading(); } catch (Exception ignored) { }
        runnerWv.loadUrl("file:///android_asset/runner.html");
        finishRunUi("Offline run timed out after 20 seconds \u2014 your code may have an infinite loop.\n(\u09E8\u09E6 \u09B8\u09C7\u0995\u09C7\u09A8\u09CD\u09A1\u09C7 \u09B6\u09C7\u09B7 \u09B9\u09AF\u09BC\u09A8\u09BF \u2014 \u0995\u09CB\u09A1\u09C7 infinite loop \u09A5\u09BE\u0995\u09A4\u09C7 \u09AA\u09BE\u09B0\u09C7\u0964)");
    };

    /** Bridge between runner.html and the app (offline run results + input()). */
    private class RunBridge {
        /** Called from Skulpt's inputfun: the Python program is asking the
         *  user for input. Show the dialog on the UI thread; the JS promise
         *  stays pending until resolveInputJs() answers it. */
        @JavascriptInterface
        public void requestInput(String prompt, int id) {
            ui.post(() -> showInputDialog(prompt, id));
        }

        @JavascriptInterface
        public void onResult(String json) {
            ui.post(() -> {
                if (!runBusy) return;
                runBusy = false;
                pendingInputId = -1;
                if (inputDialog != null) { try { inputDialog.dismiss(); } catch (Exception ignored) { } inputDialog = null; }
                ui.removeCallbacks(runTimeout);
                String out = "", err = "";
                try {
                    JSONObject o = new JSONObject(json);
                    out = o.optString("out", "");
                    err = o.optString("err", "");
                } catch (Exception e) { err = String.valueOf(json); }
                StringBuilder sb = new StringBuilder();
                if (!out.isEmpty()) sb.append(out);
                if (!err.isEmpty()) {
                    if (sb.length() > 0 && sb.charAt(sb.length() - 1) != '\n') sb.append('\n');
                    sb.append(err);
                }
                String s = sb.toString().trim();
                // v1.3: for a failed Python run, append a short Bangla hint
                // below the (unchanged) original error text.
                if (!err.isEmpty() && "Python".equals(lastRunLang)) {
                    String hint = ErrorHints.hintFor(err, lastRunCode);
                    if (hint != null && !s.isEmpty()) s = s + "\n\n" + hint;
                }
                finishRunUi(s.isEmpty() ? "(Program finished with no output)" : s);
                // reload so the next run starts from a completely clean state
                runnerReady = false;
                runnerWv.loadUrl("file:///android_asset/runner.html");
            });
        }
    }

    /** Shows the input() dialog. The run watchdog is paused while it is
     *  open: waiting for the user to type is not an infinite loop. */
    private void showInputDialog(String prompt, int id) {
        if (!runBusy) { resolveInputJs(id, ""); return; }
        ui.removeCallbacks(runTimeout);
        pendingInputId = id;
        EditText et = new EditText(this);
        et.setTextColor(TEXT);
        et.setHintTextColor(MUTED);
        et.setTextSize(16);
        et.setSingleLine(true);
        et.setInputType(InputType.TYPE_CLASS_TEXT);
        et.setPadding(dp(20), dp(8), dp(20), dp(8));
        String msg = (prompt == null || prompt.trim().isEmpty())
            ? "Enter a value:" : prompt;
        try {
            inputDialog = new AlertDialog.Builder(this)
                .setTitle("Input")
                .setMessage(msg)
                .setView(et)
                .setCancelable(false)
                .setPositiveButton("OK", (dlg, w) -> resolveInputJs(id, et.getText().toString()))
                .setNegativeButton("Cancel", (dlg, w) -> resolveInputJs(id, ""))
                .create();
            inputDialog.show();
            et.requestFocus();
        } catch (Exception e) {
            inputDialog = null;
            resolveInputJs(id, "");
        }
    }

    /** Answers the pending JS input promise and re-arms the run watchdog. */
    private void resolveInputJs(int id, String value) {
        if (pendingInputId == id) pendingInputId = -1;
        if (inputDialog != null) { try { inputDialog.dismiss(); } catch (Exception ignored) { } inputDialog = null; }
        if (runBusy) {
            ui.removeCallbacks(runTimeout);
            ui.postDelayed(runTimeout, 20000);
        }
        try {
            runnerWv.evaluateJavascript(
                "PoragRun.resolveInput(" + id + "," + JSONObject.quote(value == null ? "" : value) + ")", null);
        } catch (Exception ignored) { }
    }

    private void finishRunUi(String body) {
        outputText.setText(body);
        runButton.setEnabled(true);
        runButton.setText("\u25B6 Run");
    }

    private void runCode() {
        if (runBusy) return;
        if (lang.kind == Languages.KIND_MARKUP) { previewHtml(); return; }
        final String code = editor.getText().toString();
        lastRunCode = code;
        lastRunLang = lang.name;
        if (lang.name.equals("Python")) { runOffline("runPython", code); return; }
        if (lang.name.equals("JavaScript")) { runOffline("runJS", code); return; }
        final Integer jid = judge0Id(lang);
        if (jid == null) {
            showOutput("Run \u00B7 " + lang.name,
                lang.name + " code cannot be executed.\n(\u098F\u0987 \u09AD\u09BE\u09B7\u09BE\u09B0 \u0995\u09CB\u09A1 \u099A\u09BE\u09B2\u09BE\u09A8\u09CB \u09AF\u09BE\u09AF\u09BC \u09A8\u09BE \u2014 HTML \u09B9\u09B2\u09C7 Preview \u09AC\u09CD\u09AF\u09AC\u09B9\u09BE\u09B0 \u0995\u09B0\u09C1\u09A8\u0964)");
            return;
        }
        showOutput("Run \u00B7 " + lang.name, "Running online...\n(\u099A\u09B2\u099B\u09C7, \u0985\u09AA\u09C7\u0995\u09CD\u09B7\u09BE \u0995\u09B0\u09C1\u09A8)");
        runButton.setEnabled(false);
        runButton.setText("Running...");
        new Thread(() -> {
            String res;
            try {
                res = judge0Execute(jid, code);
            } catch (JudgeHttpException he) {
                res = "Online compiler error (HTTP " + he.status + ").\n" + he.body
                    + "\n\n(\u0985\u09A8\u09B2\u09BE\u0987\u09A8 \u0995\u09AE\u09CD\u09AA\u09BE\u0987\u09B2\u09BE\u09B0 \u09B8\u09BE\u09B0\u09CD\u09AD\u09BE\u09B0 \u098F\u0987 \u09B8\u09AE\u09B8\u09CD\u09AF\u09BE \u09A6\u09BF\u09AF\u09BC\u09C7\u099B\u09C7 \u2014 \u0995\u09BF\u099B\u09C1\u0995\u09CD\u09B7\u09A3 \u09AA\u09B0\u09C7 \u0986\u09AC\u09BE\u09B0 \u099A\u09C7\u09B7\u09CD\u099F\u09BE \u0995\u09B0\u09C1\u09A8\u0964)";
            } catch (IOException ioe) {
                res = "Could not reach the online compiler \u2014 check your internet connection and try again.\n"
                    + "(\u0987\u09A8\u09CD\u099F\u09BE\u09B0\u09A8\u09C7\u099F \u09B8\u0982\u09AF\u09CB\u0997\u09C7 \u09B8\u09AE\u09B8\u09CD\u09AF\u09BE \u2014 \u09B8\u0982\u09AF\u09CB\u0997 \u099A\u09C7\u0995 \u0995\u09B0\u09C7 \u0986\u09AC\u09BE\u09B0 \u099A\u09C7\u09B7\u09CD\u099F\u09BE \u0995\u09B0\u09C1\u09A8\u0964)\n\nDetails: " + ioe.getMessage();
            } catch (Exception e) {
                res = "Run failed: " + e.getMessage();
            }
            final String r2 = res;
            ui.post(() -> finishRunUi(r2));
        }).start();
    }

    private void runOffline(String fn, String code) {
        showOutput("Run \u00B7 " + lang.name, "Running offline...\n(\u099A\u09B2\u099B\u09C7, \u0985\u09AA\u09C7\u0995\u09CD\u09B7\u09BE \u0995\u09B0\u09C1\u09A8)");
        runButton.setEnabled(false);
        runButton.setText("Running...");
        runBusy = true;
        pendingInputId = -1;
        ui.removeCallbacks(runTimeout);
        ui.postDelayed(runTimeout, 20000);
        startOfflineRun(fn, code);
    }

    private void startOfflineRun(String fn, String code) {
        if (!runBusy) return;
        if (!runnerReady) {
            // runner page still loading (first launch / after a reset) — wait for it
            ui.postDelayed(() -> startOfflineRun(fn, code), 500);
            return;
        }
        String b64 = Base64.encodeToString(code.getBytes(StandardCharsets.UTF_8), Base64.NO_WRAP);
        runnerWv.evaluateJavascript("PoragRun." + fn + "('" + b64 + "')", null);
    }

    private void showOutput(String title, String body) {
        outputTitle.setText(title);
        outputText.setText(body);
        outputPanel.setVisibility(View.VISIBLE);
    }

    private static String field64(JSONObject o, String name) {
        try {
            if (o.isNull(name)) return "";
            String s = o.optString(name, "");
            if (s.isEmpty()) return "";
            return new String(Base64.decode(s, Base64.DEFAULT), StandardCharsets.UTF_8);
        } catch (Exception e) { return ""; }
    }

    private String judge0Execute(int languageId, String code) throws Exception {
        JSONObject payload = new JSONObject();
        payload.put("language_id", languageId);
        payload.put("source_code", Base64.encodeToString(code.getBytes(StandardCharsets.UTF_8), Base64.NO_WRAP));
        payload.put("stdin", "");

        HttpURLConnection conn = (HttpURLConnection) new URL(
            "https://ce.judge0.com/submissions?base64_encoded=true&wait=true").openConnection();
        conn.setRequestMethod("POST");
        conn.setRequestProperty("Content-Type", "application/json");
        conn.setRequestProperty("User-Agent", "PoragCodes/1.2 (Android)");
        conn.setConnectTimeout(15000);
        conn.setReadTimeout(90000);
        conn.setDoOutput(true);
        byte[] body = payload.toString().getBytes(StandardCharsets.UTF_8);
        OutputStream os = conn.getOutputStream();
        os.write(body); os.close();

        int status = conn.getResponseCode();
        InputStream is = (status >= 200 && status < 300) ? conn.getInputStream() : conn.getErrorStream();
        String respText = "";
        if (is != null) {
            BufferedReader br = new BufferedReader(new InputStreamReader(is, StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder();
            char[] buf = new char[4096]; int r;
            while ((r = br.read(buf)) > 0) sb.append(buf, 0, r);
            br.close();
            respText = sb.toString();
        }
        if (status < 200 || status >= 300) {
            String snippet = respText.length() > 400 ? respText.substring(0, 400) : respText;
            throw new JudgeHttpException(status, snippet);
        }

        JSONObject resp = new JSONObject(respText);
        StringBuilder out = new StringBuilder();
        String compileOut = field64(resp, "compile_output");
        String stdout = field64(resp, "stdout");
        String stderr = field64(resp, "stderr");
        String message = field64(resp, "message");
        if (!compileOut.isEmpty()) out.append(compileOut);
        if (!stdout.isEmpty()) {
            if (out.length() > 0 && out.charAt(out.length() - 1) != '\n') out.append('\n');
            out.append(stdout);
        }
        if (!stderr.isEmpty()) {
            if (out.length() > 0 && out.charAt(out.length() - 1) != '\n') out.append('\n');
            out.append(stderr);
        }
        if (!message.isEmpty()) {
            if (out.length() > 0 && out.charAt(out.length() - 1) != '\n') out.append('\n');
            out.append(message);
        }
        JSONObject st = resp.optJSONObject("status");
        int sid = st != null ? st.optInt("id", 3) : 3;
        String sdesc = st != null ? st.optString("description", "") : "";
        if (sid != 3 && !sdesc.isEmpty()) out.append("\n[Status: ").append(sdesc).append("]");
        String s = out.toString().trim();
        return s.isEmpty() ? "(Program finished with no output)" : s;
    }
}
