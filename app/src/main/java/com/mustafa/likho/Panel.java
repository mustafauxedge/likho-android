package com.mustafa.likho;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.BackgroundColorSpan;
import android.text.style.ForegroundColorSpan;
import android.text.style.StyleSpan;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Minimal panel (v1.2, Mustafa: "minimal UI/UX, ছোট ছোট chips, সব বড় লাগতেছে").
 * Feature parity with Mac Likho: Grammar / বাংলা⇄English translate (both
 * directions) / Rewrite with Professional·Friendly·Concise·Formal tone chips,
 * changed-word highlight + change count, word count, editable suggestion,
 * Copy / Replace. Solid opaque, high contrast — never translucent.
 */
public class Panel extends LinearLayout {
    public interface Host {
        boolean onReplace(String result);
        void onClose();
        /** Host closes panel and toasts replace result itself (accessibility). */
        default boolean asyncReplace() { return false; }
        /** Overlay host: make panel focusable only while editing suggestion. */
        default void setPanelFocusable(boolean focusable) {}
    }

    static final int INK = Color.rgb(20, 16, 30);
    static final int MUTED = Color.rgb(90, 86, 110);
    static final int VIOLET = Color.rgb(109, 40, 217);
    static final int ORANGE = Color.rgb(245, 124, 0);
    // Mac LikhoTheme colours
    static final int GREEN = Color.rgb(10, 184, 107);
    static final int TEAL = Color.rgb(5, 173, 184);
    static final int PINK = Color.rgb(235, 82, 158);
    static final int CHANGED_TEXT = Color.rgb(11, 107, 58);      // #0B6B3A
    static final int CHANGED_BG = Color.rgb(199, 245, 148);

    private final String original;
    private final Host host;
    private final boolean canReplace;
    private final boolean bangla;
    private final TextView resultView;
    private final ScrollView resultScroll;
    private final EditText editView;
    private final TextView statusView;
    private final TextView metaView;
    private final TextView editChip;
    private final LinearLayout toneRow;
    private final TextView[] actionChips = new TextView[4];
    private TextView dirChip;
    private boolean translateToEnglish;
    private final TextView[] toneChips = new TextView[4];
    private final Gemini.Action[] actions = {
            Gemini.Action.GRAMMAR, Gemini.Action.TRANSLATE,
            Gemini.Action.TRANSLATE, Gemini.Action.REWRITE};
    /** Per-chip translate direction; null for grammar/rewrite. */
    private final Boolean[] chipToEnglish = {null, true, false, null};
    private Gemini.Action currentAction = Gemini.Action.TRANSLATE;
    private Gemini.Tone tone;
    private String result = "";
    private boolean editing = false;
    private int requestSeq = 0;

    public static int dp(Context c, int v) {
        return (int) (v * c.getResources().getDisplayMetrics().density);
    }

    public Panel(Context ctx, String original, boolean canReplace, Host host) {
        super(ctx);
        this.original = original.trim();
        this.canReplace = canReplace;
        this.host = host;
        this.bangla = Gemini.isBangla(this.original);
        this.translateToEnglish = this.bangla;
        this.tone = Prefs.tone(ctx);
        setOrientation(VERTICAL);
        setPadding(dp(ctx, 12), dp(ctx, 10), dp(ctx, 12), dp(ctx, 10));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Color.WHITE);
        bg.setCornerRadius(dp(ctx, 14));
        bg.setStroke(dp(ctx, 1), Color.rgb(225, 220, 240));
        setBackground(bg);
        setElevation(dp(ctx, 6));

        // Header one line: লিখো · direction chip · ✕
        LinearLayout header = row(ctx);
        TextView title = text(ctx, "লিখো", 15, VIOLET, true);
        header.addView(title);
        dirChip = chip(ctx, bangla ? "বাংলা → English ⇄" : "English → বাংলা ⇄", 10.5f);
        styleChip(dirChip, false, TEAL);
        dirChip.setClickable(true);
        // v1.2 bug: this chip looked tappable but had no handler. Now it
        // flips direction and re-translates immediately.
        dirChip.setOnClickListener(v -> run(Gemini.Action.TRANSLATE, !translateToEnglish));
        LayoutParams dlp = wrap();
        dlp.leftMargin = dp(ctx, 6);
        header.addView(dirChip, dlp);
        header.addView(new View(ctx), new LayoutParams(0, 1, 1));
        TextView close = chip(ctx, "✕", 12);
        styleChip(close, false, MUTED);
        close.setOnClickListener(v -> host.onClose());
        header.addView(close);
        addView(header);

        // Original, quiet, max 2 lines
        TextView orig = text(ctx, this.original, 12, MUTED, false);
        orig.setMaxLines(2);
        orig.setEllipsize(android.text.TextUtils.TruncateAt.END);
        orig.setPadding(0, dp(ctx, 5), 0, dp(ctx, 7));
        addView(orig);

        // Action chips: Grammar · বাংলা→EN · EN→বাংলা · Rewrite.
        // v1.2 had only the auto-detected direction, so the other direction
        // could never be chosen; both are explicit tappable chips now.
        LinearLayout actionRow = row(ctx);
        String[] labels = {"Grammar", "বাংলা → EN", "EN → বাংলা", "Rewrite"};
        int[] colors = {GREEN, TEAL, TEAL, VIOLET};
        for (int i = 0; i < 4; i++) {
            final int idx = i;
            actionChips[i] = chip(ctx, labels[i], 11.5f);
            actionChips[i].setClickable(true);
            actionChips[i].setOnClickListener(v -> {
                Boolean toEn = chipToEnglish[idx];
                if (toEn != null) run(Gemini.Action.TRANSLATE, toEn);
                else run(actions[idx]);
            });
            LayoutParams lp = new LayoutParams(0, LayoutParams.WRAP_CONTENT, 1);
            if (i > 0) lp.leftMargin = dp(ctx, 5);
            actionRow.addView(actionChips[i], lp);
            actionChips[i].setTag(colors[i]);
        }
        addView(actionRow);

        // Tone chips — only for Rewrite, like Mac
        toneRow = row(ctx);
        toneRow.setPadding(0, dp(ctx, 5), 0, 0);
        Gemini.Tone[] tones = Gemini.Tone.values();
        int[] toneColors = {TEAL, GREEN, PINK, VIOLET}; // Mac toneColor
        for (int i = 0; i < tones.length; i++) {
            final Gemini.Tone t = tones[i];
            toneChips[i] = chip(ctx, t.title, 11);
            toneChips[i].setTag(toneColors[i]);
            toneChips[i].setOnClickListener(v -> {
                tone = t;
                Prefs.setTone(getContext(), t);
                run(Gemini.Action.REWRITE);
            });
            LayoutParams lp = new LayoutParams(0, LayoutParams.WRAP_CONTENT, 1);
            if (i > 0) lp.leftMargin = dp(ctx, 4);
            toneRow.addView(toneChips[i], lp);
        }
        toneRow.setVisibility(GONE);
        addView(toneRow);

        // Meta line: changes · words · edit toggle
        LinearLayout metaRow = row(ctx);
        metaRow.setPadding(0, dp(ctx, 7), 0, dp(ctx, 3));
        metaView = text(ctx, "", 10.5f, MUTED, false);
        metaRow.addView(metaView, new LayoutParams(0, LayoutParams.WRAP_CONTENT, 1));
        editChip = chip(ctx, "✎ Edit", 10.5f);
        styleChip(editChip, false, VIOLET);
        editChip.setVisibility(INVISIBLE);
        editChip.setOnClickListener(v -> setEditing(!editing));
        metaRow.addView(editChip);
        addView(metaRow);

        // Result box
        LinearLayout box = new LinearLayout(ctx);
        box.setOrientation(VERTICAL);
        GradientDrawable boxBg = new GradientDrawable();
        boxBg.setColor(Color.rgb(250, 249, 253));
        boxBg.setCornerRadius(dp(ctx, 10));
        boxBg.setStroke(dp(ctx, 1), Color.rgb(232, 228, 244));
        box.setBackground(boxBg);
        box.setPadding(dp(ctx, 10), dp(ctx, 7), dp(ctx, 10), dp(ctx, 7));

        ScrollView scroll = new ScrollView(ctx);
        resultScroll = scroll;
        resultView = text(ctx, "", 14.5f, INK, false);
        resultView.setLineSpacing(0, 1.25f);
        resultView.setTextIsSelectable(true);
        scroll.addView(resultView);
        box.addView(scroll, new LayoutParams(
                LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));

        editView = new EditText(ctx);
        editView.setTextSize(14.5f);
        editView.setTextColor(INK);
        editView.setBackground(null);
        editView.setPadding(0, 0, 0, 0);
        editView.setVisibility(GONE);
        box.addView(editView, new LayoutParams(
                LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
        addView(box);

        statusView = text(ctx, "", 11, MUTED, false);
        statusView.setPadding(0, dp(ctx, 4), 0, 0);
        addView(statusView);

        // Footer: Replace (gradient) + Copy (quiet), small
        LinearLayout footer = row(ctx);
        footer.setPadding(0, dp(ctx, 6), 0, 0);
        if (canReplace) {
            TextView replace = chip(ctx, "✓ Replace", 12.5f);
            GradientDrawable g = new GradientDrawable(
                    GradientDrawable.Orientation.LEFT_RIGHT, new int[]{VIOLET, ORANGE});
            g.setCornerRadius(dp(ctx, 16));
            replace.setBackground(g);
            replace.setTextColor(Color.WHITE);
            replace.setTypeface(Typeface.DEFAULT_BOLD);
            replace.setOnClickListener(v -> {
                String out = currentResult();
                if (out.isEmpty()) return;
                if (host.onReplace(out)) {
                    // Accessibility host verifies + toasts itself after the
                    // panel closes and WhatsApp regains focus.
                    if (!host.asyncReplace())
                        Toast.makeText(ctx, "বসিয়ে দেওয়া হয়েছে", Toast.LENGTH_SHORT).show();
                    host.onClose();
                } else {
                    Toast.makeText(ctx, "এখানে Replace হলো না — Copy করে বসান",
                            Toast.LENGTH_LONG).show();
                }
            });
            footer.addView(replace, new LayoutParams(0, LayoutParams.WRAP_CONTENT, 1));
        }
        TextView copy = chip(ctx, "Copy", 12.5f);
        styleChip(copy, false, INK);
        copy.setOnClickListener(v -> {
            String out = currentResult();
            if (out.isEmpty()) return;
            ClipboardManager cm = (ClipboardManager)
                    ctx.getSystemService(Context.CLIPBOARD_SERVICE);
            cm.setPrimaryClip(ClipData.newPlainText("likho", out));
            Toast.makeText(ctx, "Copy হয়েছে", Toast.LENGTH_SHORT).show();
            host.onClose();
        });
        LayoutParams clp = new LayoutParams(0, LayoutParams.WRAP_CONTENT, 1);
        if (canReplace) clp.leftMargin = dp(ctx, 6);
        footer.addView(copy, clp);
        addView(footer);

        run(Gemini.Action.TRANSLATE); // auto-translate on open, like Mac toast
    }

    private String currentResult() {
        return (editing ? editView.getText().toString() : result).trim();
    }

    private void setEditing(boolean on) {
        editing = on;
        host.setPanelFocusable(on);
        if (on) editView.setText(result);
        else result = editView.getText().toString().trim();
        editView.setVisibility(on ? VISIBLE : GONE);
        resultView.setVisibility(on ? GONE : VISIBLE);
        editChip.setText(on ? "👁 View" : "✎ Edit");
        if (!on) showResult(result);
    }

    private void run(Gemini.Action action) {
        run(action, translateToEnglish);
    }

    private void run(Gemini.Action action, boolean toEnglish) {
        currentAction = action;
        if (action == Gemini.Action.TRANSLATE) translateToEnglish = toEnglish;
        dirChip.setText(translateToEnglish ? "বাংলা → English ⇄" : "English → বাংলা ⇄");
        final int seq = ++requestSeq;
        for (int i = 0; i < 4; i++) {
            boolean active = actions[i] == action
                    && (chipToEnglish[i] == null
                        || chipToEnglish[i] == translateToEnglish);
            styleChip(actionChips[i], active, (Integer) actionChips[i].getTag());
        }
        toneRow.setVisibility(action == Gemini.Action.REWRITE ? VISIBLE : GONE);
        Gemini.Tone[] tones = Gemini.Tone.values();
        for (int i = 0; i < tones.length; i++)
            styleChip(toneChips[i], tones[i] == tone, (Integer) toneChips[i].getTag());
        if (editing) setEditing(false);
        result = "";
        resultView.setText("");
        metaView.setText("");
        editChip.setVisibility(INVISIBLE);
        statusView.setTextColor(MUTED);
        statusView.setText("ভাবছি…");
        Gemini.process(getContext(), original, action, tone,
                translateToEnglish ? Gemini.Direction.BN_TO_EN : Gemini.Direction.EN_TO_BN,
                new Gemini.Callback() {
            @Override public void onPartial(String text) {
                if (seq != requestSeq) return;
                result = text;
                showResult(text);
            }
            @Override public void onDone(String text) {
                if (seq != requestSeq) return;
                result = text;
                showResult(text);
                // Visible confirmation even when result came from cache —
                // otherwise re-tapping a chip looks like nothing happened.
                statusView.setTextColor(MUTED);
                statusView.setText("হয়ে গেছে ✓");
                editChip.setVisibility(VISIBLE);
            }
            @Override public void onError(String message) {
                if (seq != requestSeq) return;
                statusView.setTextColor(Color.rgb(190, 30, 30));
                statusView.setText(message);
            }
        });
    }

    /** Result with Mac-style changed-word highlight (not for translate). */
    private void showResult(String text) {
        // Box height follows content (no dead space), capped with scroll.
        int lines = Math.max(1, (int) Math.ceil(text.length() / 38.0));
        int h = Math.min(150, Math.max(34, lines * 21 + 6));
        LayoutParams lp = (LayoutParams) resultScroll.getLayoutParams();
        if (lp.height != dp(getContext(), h)) {
            lp.height = dp(getContext(), h);
            resultScroll.setLayoutParams(lp);
        }
        if (currentAction == Gemini.Action.TRANSLATE || text.isEmpty()) {
            resultView.setText(text);
            metaView.setText(text.isEmpty() ? "" : wordMeta(text, 0));
            return;
        }
        Set<Integer> changed = changedIndices(original, text);
        String[] words = tokenize(text);
        SpannableStringBuilder sb = new SpannableStringBuilder();
        for (int i = 0; i < words.length; i++) {
            if (i > 0) sb.append(' ');
            int start = sb.length();
            sb.append(words[i]);
            if (changed.contains(i)) {
                sb.setSpan(new ForegroundColorSpan(CHANGED_TEXT),
                        start, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                sb.setSpan(new BackgroundColorSpan(CHANGED_BG),
                        start, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                sb.setSpan(new StyleSpan(Typeface.BOLD),
                        start, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            }
        }
        resultView.setText(sb);
        metaView.setText(wordMeta(text, changed.size()));
    }

    private String wordMeta(String text, int changes) {
        int words = tokenize(text).length;
        String m = words + " words · " + text.length() + " chars";
        return changes > 0 ? changes + "টি পরিবর্তন ✓  ·  " + m : m;
    }

    // ---- WordDiff, ported from Mac Theme.swift (LCS) ----
    static String[] tokenize(String text) {
        String t = text.trim();
        return t.isEmpty() ? new String[0] : t.split("\\s+");
    }

    private static String normalize(String w) {
        return w.toLowerCase().replaceAll("^\\p{P}+|\\p{P}+$", "");
    }

    static Set<Integer> changedIndices(String original, String suggestion) {
        String[] oldW = tokenize(original), newW = tokenize(suggestion);
        Set<Integer> changed = new HashSet<>();
        if (newW.length == 0) return changed;
        if (oldW.length * newW.length > 40_000) {
            Set<String> oldSet = new HashSet<>();
            for (String w : oldW) oldSet.add(normalize(w));
            for (int i = 0; i < newW.length; i++)
                if (!oldSet.contains(normalize(newW[i]))) changed.add(i);
            return changed;
        }
        int n = oldW.length, m = newW.length;
        int[][] dp = new int[n + 1][m + 1];
        for (int i = n - 1; i >= 0; i--)
            for (int j = m - 1; j >= 0; j--)
                dp[i][j] = normalize(oldW[i]).equals(normalize(newW[j]))
                        ? dp[i + 1][j + 1] + 1
                        : Math.max(dp[i + 1][j], dp[i][j + 1]);
        Set<Integer> unchanged = new HashSet<>();
        int i = 0, j = 0;
        while (i < n && j < m) {
            if (normalize(oldW[i]).equals(normalize(newW[j]))) {
                unchanged.add(j); i++; j++;
            } else if (dp[i + 1][j] >= dp[i][j + 1]) i++;
            else j++;
        }
        for (int k = 0; k < m; k++) if (!unchanged.contains(k)) changed.add(k);
        return changed;
    }

    // ---- small view helpers ----
    private LinearLayout row(Context ctx) {
        LinearLayout l = new LinearLayout(ctx);
        l.setOrientation(HORIZONTAL);
        l.setGravity(Gravity.CENTER_VERTICAL);
        return l;
    }

    private LayoutParams wrap() {
        return new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
    }

    private TextView text(Context ctx, String t, float size, int color, boolean bold) {
        TextView v = new TextView(ctx);
        v.setText(t);
        v.setTextSize(size);
        v.setTextColor(color);
        if (bold) v.setTypeface(Typeface.DEFAULT_BOLD);
        return v;
    }

    /** Small compact chip — TextView, not Button, so no bulky min-height. */
    private TextView chip(Context ctx, String label, float size) {
        TextView v = text(ctx, label, size, INK, false);
        v.setGravity(Gravity.CENTER);
        v.setSingleLine(true);
        v.setPadding(dp(ctx, 10), dp(ctx, 5), dp(ctx, 10), dp(ctx, 5));
        return v;
    }

    private void styleChip(TextView v, boolean active, int color) {
        GradientDrawable d = new GradientDrawable();
        d.setCornerRadius(dp(getContext(), 16));
        if (active) {
            d.setColor(color);
            v.setTextColor(Color.WHITE);
            v.setTypeface(Typeface.DEFAULT_BOLD);
        } else {
            d.setColor(Color.argb(28, Color.red(color), Color.green(color), Color.blue(color)));
            v.setTextColor(INK);
            v.setTypeface(Typeface.DEFAULT);
        }
        v.setBackground(d);
    }

    // Kept for MainActivity compatibility, now compact.
    static android.widget.Button smallButton(Context ctx, String text) {
        android.widget.Button b = new android.widget.Button(ctx);
        b.setText(text);
        b.setTextSize(13);
        b.setAllCaps(false);
        b.setMinHeight(dp(ctx, 36));
        b.setMinimumHeight(dp(ctx, 36));
        b.setPadding(dp(ctx, 10), dp(ctx, 4), dp(ctx, 10), dp(ctx, 4));
        return b;
    }

    static android.widget.Button primaryButton(Context ctx, String text) {
        android.widget.Button b = smallButton(ctx, text);
        GradientDrawable d = new GradientDrawable(
                GradientDrawable.Orientation.LEFT_RIGHT, new int[]{VIOLET, ORANGE});
        d.setCornerRadius(dp(ctx, 10));
        b.setBackground(d);
        b.setTextColor(Color.WHITE);
        b.setTypeface(Typeface.DEFAULT_BOLD);
        return b;
    }
}
