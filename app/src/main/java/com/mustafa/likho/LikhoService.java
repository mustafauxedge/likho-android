package com.mustafa.likho;

import android.accessibilityservice.AccessibilityService;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.TextView;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;

/**
 * Mac-style flow on Android: user selects text in WhatsApp/Slack/anywhere,
 * a small floating "লিখো" pill appears near the bottom, tap expands the panel.
 * Uses TYPE_ACCESSIBILITY_OVERLAY so no separate "draw over apps" permission.
 * Pill position is approximate (Android doesn't give selection coordinates
 * reliably across apps) — bottom-centre, above the keyboard area.
 */
public class LikhoService extends AccessibilityService {
    /** Pill stays at least this long after the last valid selection. */
    private static final long PILL_TIMEOUT_MS = 20_000;
    /** Transient empty/cleared selection events are ignored for this long. */
    private static final long HIDE_DEBOUNCE_MS = 1_500;

    private WindowManager wm;
    private View pill;
    private TextView quickBtn;
    private View pillDivider;
    private boolean pillEditable = false;
    private boolean quickBusy = false;
    private View panelWrap;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable hidePill = this::removePill;
    private final Runnable debouncedHide = this::removePill;
    /** Package where the current selection was made (e.g. WhatsApp). */
    private String selectionPackage;

    private String selectedText;
    private String fullText;
    private int selStart, selEnd;
    private AccessibilityNodeInfo sourceNode;
    private String sourceViewId;
    private String sourceClass;
    private WindowManager.LayoutParams panelParams;
    private boolean panelOpen = false;

    @Override
    protected void onServiceConnected() {
        wm = (WindowManager) getSystemService(WINDOW_SERVICE);
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
        if (event.getPackageName() != null
                && event.getPackageName().toString().equals(getPackageName())) return;

        if (event.getEventType() == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            // WhatsApp/Slack raise their selection toolbar (copy/paste popup)
            // as a window-state change from the SAME package right after a
            // selection. Hiding here made the pill blink and vanish before it
            // could be tapped. Only consider hiding when a genuinely
            // different app comes to the front, and even then debounce it.
            if (panelOpen || pill == null) return;
            String pkg = event.getPackageName() == null
                    ? null : event.getPackageName().toString();
            if (pkg == null || pkg.equals(selectionPackage)
                    || pkg.equals("com.android.systemui")
                    || pkg.contains("inputmethod") || pkg.contains("keyboard")) {
                return;
            }
            scheduleDebouncedHide();
            return;
        }
        if (panelOpen || quickBusy) return;

        // v1.5: pill+icon appear ONLY after text selection (double-tap/
        // long-press), never while typing or on focus (Mustafa).
        if (event.getEventType() != AccessibilityEvent.TYPE_VIEW_TEXT_SELECTION_CHANGED) return;

        AccessibilityNodeInfo node = event.getSource();
        if (node == null) { scheduleDebouncedHide(); return; }
        CharSequence text = node.getText();
        int start = event.getFromIndex();
        int end = event.getToIndex();
        // Fall back to node selection if event indices are missing.
        if ((start < 0 || end <= start) && text != null) {
            start = node.getTextSelectionStart();
            end = node.getTextSelectionEnd();
        }
        if (start > end) { int t = start; start = end; end = t; }
        if (text == null || start < 0 || end <= start || end > text.length()) {
            // Double-tap selection fires transient empty/cleared events
            // (start == end, or text momentarily null) between the real
            // selection events. Never hide instantly on those — debounce,
            // and a following valid selection cancels the pending hide.
            node.recycle();
            scheduleDebouncedHide();
            return;
        }
        String sel = text.subSequence(start, end).toString().trim();
        if (sel.isEmpty()) {
            node.recycle();
            scheduleDebouncedHide();
            return;
        }

        // Valid selection: cancel any pending hide and (re)show/update pill.
        handler.removeCallbacks(debouncedHide);
        selectionPackage = event.getPackageName() == null
                ? selectionPackage : event.getPackageName().toString();
        selectedText = text.subSequence(start, end).toString();
        fullText = text.toString();
        selStart = start;
        selEnd = end;
        if (sourceNode != null) sourceNode.recycle();
        sourceNode = AccessibilityNodeInfo.obtain(node);
        sourceViewId = node.getViewIdResourceName();
        sourceClass = node.getClassName() == null ? null : node.getClassName().toString();
        boolean editable = node.isEditable() && !node.isPassword();
        node.recycle();
        showPill(editable);
    }

    private WindowManager.LayoutParams overlayParams(int w, int h, int gravity, int y) {
        WindowManager.LayoutParams p = new WindowManager.LayoutParams(
                w, h,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT);
        p.gravity = gravity;
        p.y = y;
        return p;
    }

    private void showPill(boolean editable) {
        pillEditable = editable;
        if (pill != null) {
            // Already visible: keep the same view (removing/re-adding it on
            // every event caused visible blinking), just update the quick
            // icon and push the auto-hide deadline out.
            updateQuickBtn();
            handler.removeCallbacks(hidePill);
            handler.removeCallbacks(debouncedHide);
            handler.postDelayed(hidePill, PILL_TIMEOUT_MS);
            return;
        }
        // v1.6 (Mustafa): ONE single pill, not two separate buttons.
        // Left zone "লিখো" opens panel, thin divider in the middle,
        // right zone ⇄ EN/বাং one-tap translate-replace. Same gradient
        // background on the container; zones are transparent TextViews.
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        GradientDrawable d = new GradientDrawable(
                GradientDrawable.Orientation.LEFT_RIGHT,
                new int[]{Panel.VIOLET, Panel.ORANGE});
        d.setCornerRadius(Panel.dp(this, 24));
        row.setBackground(d);
        row.setElevation(Panel.dp(this, 8));
        row.setClipToOutline(true);

        TextView b = new TextView(this);
        b.setText("লিখো");
        b.setTextSize(13);
        b.setTypeface(Typeface.DEFAULT_BOLD);
        b.setTextColor(Color.WHITE);
        b.setGravity(Gravity.CENTER);
        b.setPadding(Panel.dp(this, 16), Panel.dp(this, 7),
                Panel.dp(this, 13), Panel.dp(this, 7));
        b.setOnClickListener(v -> openPanel());
        row.addView(b);

        pillDivider = new View(this);
        pillDivider.setBackgroundColor(Color.argb(140, 255, 255, 255));
        row.addView(pillDivider, new LinearLayout.LayoutParams(
                Math.max(1, Panel.dp(this, 1)), Panel.dp(this, 18)));

        quickBtn = new TextView(this);
        quickBtn.setTextSize(12);
        quickBtn.setTypeface(Typeface.DEFAULT_BOLD);
        quickBtn.setTextColor(Color.WHITE);
        quickBtn.setGravity(Gravity.CENTER);
        quickBtn.setPadding(Panel.dp(this, 13), Panel.dp(this, 7),
                Panel.dp(this, 16), Panel.dp(this, 7));
        quickBtn.setOnClickListener(v -> quickTranslate());
        row.addView(quickBtn);

        pill = row;
        updateQuickBtn();
        try {
            wm.addView(pill, overlayParams(
                    WindowManager.LayoutParams.WRAP_CONTENT,
                    WindowManager.LayoutParams.WRAP_CONTENT,
                    Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL,
                    Panel.dp(this, 120)));
        } catch (Exception e) {
            pill = null;
            quickBtn = null;
            pillDivider = null;
            return;
        }
        handler.removeCallbacks(hidePill);
        handler.removeCallbacks(debouncedHide);
        handler.postDelayed(hidePill, PILL_TIMEOUT_MS);
    }

    /** Icon shows target language; hidden when text isn't editable. */
    private void updateQuickBtn() {
        if (quickBtn == null) return;
        quickBtn.setVisibility(pillEditable ? View.VISIBLE : View.GONE);
        if (pillDivider != null)
            pillDivider.setVisibility(pillEditable ? View.VISIBLE : View.GONE);
        if (!quickBusy) {
            String basis = selectedText != null ? selectedText : "";
            quickBtn.setText(Gemini.isBangla(basis) ? "⇄ EN" : "⇄ বাং");
            quickBtn.setEnabled(true);
        }
    }

    /**
     * v1.4: one tap on ⇄ — translate the text written in the chat input
     * (or the selected part of it) and replace it in place. No panel.
     * Direction by script: Bangla -> English, English -> Bangla.
     * Original text is untouched until a verified replace succeeds.
     */
    private void quickTranslate() {
        if (quickBusy || selectedText == null || selectedText.trim().isEmpty()) return;
        final String original = selectedText;
        final Gemini.Direction dir = Gemini.isBangla(original)
                ? Gemini.Direction.BN_TO_EN : Gemini.Direction.EN_TO_BN;
        quickBusy = true;
        handler.removeCallbacks(hidePill);
        handler.removeCallbacks(debouncedHide);
        if (quickBtn != null) { quickBtn.setText("…"); quickBtn.setEnabled(false); }
        Gemini.process(this, original, Gemini.Action.TRANSLATE,
                Gemini.Tone.PROFESSIONAL, dir, new Gemini.Callback() {
            @Override public void onPartial(String text) {}
            @Override public void onDone(String result) {
                // Small delay so the chat input keeps/regains focus, then
                // reuse the v1.3 verified replace (merge/paste/set-text).
                handler.postDelayed(() -> {
                    boolean ok = replaceInSource(result);
                    quickBusy = false;
                    if (ok) {
                        // State now holds the translated text; icon flips.
                        if (fullText != null && selectedText != null
                                && fullText.contains(selectedText)) {
                            int i = fullText.indexOf(selectedText);
                            fullText = fullText.substring(0, i) + result
                                    + fullText.substring(i + selectedText.length());
                            selStart = i;
                            selEnd = i + result.length();
                        } else {
                            fullText = result; selStart = 0; selEnd = result.length();
                        }
                        selectedText = result;
                        Toast.makeText(LikhoService.this,
                                dir == Gemini.Direction.BN_TO_EN
                                        ? "English হয়ে গেছে ✓" : "বাংলা হয়ে গেছে ✓",
                                Toast.LENGTH_SHORT).show();
                        if (pill != null) showPill(true);
                    } else {
                        Toast.makeText(LikhoService.this,
                                "Replace হলো না — লেখা আগের মতোই আছে",
                                Toast.LENGTH_LONG).show();
                        updateQuickBtn();
                        if (pill != null) {
                            handler.postDelayed(hidePill, PILL_TIMEOUT_MS);
                        }
                    }
                }, 200);
            }
            @Override public void onError(String message) {
                quickBusy = false;
                Toast.makeText(LikhoService.this, message, Toast.LENGTH_LONG).show();
                updateQuickBtn();
                if (pill != null) handler.postDelayed(hidePill, PILL_TIMEOUT_MS);
            }
        });
    }

    /** Hide only if no valid selection reappears within the debounce window. */
    private void scheduleDebouncedHide() {
        if (pill == null || panelOpen) return;
        handler.removeCallbacks(debouncedHide);
        handler.postDelayed(debouncedHide, HIDE_DEBOUNCE_MS);
    }

    private void removePill() {
        handler.removeCallbacks(hidePill);
        handler.removeCallbacks(debouncedHide);
        if (pill != null) {
            try { wm.removeView(pill); } catch (Exception ignored) {}
            pill = null;
            quickBtn = null;
            pillDivider = null;
        }
    }

    private void openPanel() {
        removePill();
        if (selectedText == null) return;
        panelOpen = true;
        final boolean editable = sourceNode != null && sourceNode.isEditable();
        Panel panel = new Panel(this, selectedText, editable, new Panel.Host() {
            @Override public boolean onReplace(String result) {
                // Close first so WhatsApp's input regains window focus and
                // its selection, then replace and toast the verified result.
                closePanel();
                handler.postDelayed(() -> {
                    boolean ok = replaceInSource(result);
                    Toast.makeText(LikhoService.this,
                            ok ? "বসিয়ে দেওয়া হয়েছে ✓"
                               : "এখানে Replace হলো না — Copy করে বসান",
                            ok ? Toast.LENGTH_SHORT : Toast.LENGTH_LONG).show();
                }, 250);
                return true;
            }
            @Override public boolean asyncReplace() { return true; }
            @Override public void setPanelFocusable(boolean focusable) {
                if (panelWrap == null || panelParams == null) return;
                panelParams.flags = focusable
                        ? WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                        : WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                                | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN;
                panelParams.softInputMode = focusable
                        ? WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE
                                | WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
                        : WindowManager.LayoutParams.SOFT_INPUT_STATE_UNSPECIFIED;
                try { wm.updateViewLayout(panelWrap, panelParams); }
                catch (Exception ignored) {}
            }
            @Override public void onClose() { closePanel(); }
        });
        FrameLayout wrap = new FrameLayout(this);
        wrap.setPadding(Panel.dp(this, 10), 0, Panel.dp(this, 10), 0);
        wrap.addView(panel, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT));
        panelWrap = wrap;
        WindowManager.LayoutParams p = overlayParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL,
                Panel.dp(this, 24));
        // v1.3: keep FLAG_NOT_FOCUSABLE (from overlayParams) so WhatsApp's
        // input keeps focus + selection while the panel is up. v1.2 made
        // the panel focusable, which stale-dated the input node and made
        // Replace silently fail. Focus is requested only for ✎ Edit.
        panelParams = p;
        try {
            wm.addView(panelWrap, p);
        } catch (Exception e) {
            panelOpen = false;
            panelWrap = null;
        }
    }

    private void closePanel() {
        panelParams = null;
        if (panelWrap != null) {
            try { wm.removeView(panelWrap); } catch (Exception ignored) {}
            panelWrap = null;
        }
        panelOpen = false;
    }

    /**
     * Robust replace (v1.3). v1.2 reused the node captured at selection
     * time and required the field text to be byte-identical; after the
     * panel took focus, refresh() failed / WhatsApp ignored the action.
     * Now: re-find the live editable node, merge into its current text,
     * try focus+select+paste, then ACTION_SET_TEXT, then select-all+paste,
     * verifying the field content after each attempt.
     */
    private boolean replaceInSource(String result) {
        AccessibilityNodeInfo node = findTargetNode();
        if (node == null) return false;
        try {
            String current = textOf(node);
            if (current == null) current = "";
            // Locate the selected part inside the field's current text.
            int start = -1, end = -1;
            String merged = null;
            if (current.equals(fullText) && selStart >= 0 && selEnd <= current.length()) {
                start = selStart; end = selEnd;
            } else if (selectedText != null && current.contains(selectedText)) {
                start = current.indexOf(selectedText);
                end = start + selectedText.length();
            } else if (selectedText != null
                    && current.trim().equals(selectedText.trim())) {
                start = 0; end = current.length();
            }
            if (start >= 0) merged = current.substring(0, start) + result + current.substring(end);

            node.performAction(AccessibilityNodeInfo.ACTION_FOCUS);

            // 1) Select the original range and paste over it (most native
            //    path for WhatsApp's EditText).
            if (start >= 0 && pasteOver(node, start, end, result)
                    && merged != null && merged.equals(textOf(node))) {
                setCursor(node, start + result.length());
                return true;
            }
            // 2) Set the whole merged text directly.
            if (merged != null) {
                Bundle args = new Bundle();
                args.putCharSequence(
                        AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, merged);
                if (node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
                        && merged.equals(textOf(node))) {
                    setCursor(node, start + result.length());
                    return true;
                }
            }
            // 3) Select all and paste the merged text.
            if (merged != null && pasteOver(node, 0, current.length(), merged)
                    && merged.equals(textOf(node))) {
                setCursor(node, merged.length());
                return true;
            }
            // 4) Could not locate the selection inside the field: if the
            //    field is empty/only the selection, set result outright.
            if (merged == null && (current.trim().isEmpty()
                    || (selectedText != null && current.contains(selectedText.trim())))) {
                Bundle args = new Bundle();
                args.putCharSequence(
                        AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, result);
                return node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
                        && result.equals(textOf(node));
            }
            return false;
        } catch (Exception e) {
            return false;
        } finally {
            node.recycle();
        }
    }

    private String textOf(AccessibilityNodeInfo node) {
        try {
            node.refresh();
            CharSequence t = node.getText();
            return t == null ? null : t.toString();
        } catch (Exception e) {
            return null;
        }
    }

    private void setCursor(AccessibilityNodeInfo node, int pos) {
        try {
            Bundle b = new Bundle();
            b.putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_START_INT, pos);
            b.putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_END_INT, pos);
            node.performAction(AccessibilityNodeInfo.ACTION_SET_SELECTION, b);
        } catch (Exception ignored) {}
    }

    /** Put text on the clipboard, select [start,end), paste over it. */
    private boolean pasteOver(AccessibilityNodeInfo node, int start, int end, String text) {
        ClipboardManager cm = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
        ClipData old = null;
        try { old = cm.getPrimaryClip(); } catch (Exception ignored) {}
        try {
            Bundle sel = new Bundle();
            sel.putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_START_INT, start);
            sel.putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_END_INT, end);
            if (!node.performAction(AccessibilityNodeInfo.ACTION_SET_SELECTION, sel))
                return false;
            cm.setPrimaryClip(ClipData.newPlainText("likho", text));
            boolean ok = node.performAction(AccessibilityNodeInfo.ACTION_PASTE);
            // Restore the user's clipboard shortly after the paste lands.
            final ClipData restore = old;
            if (restore != null) handler.postDelayed(() -> {
                try { cm.setPrimaryClip(restore); } catch (Exception ignored) {}
            }, 800);
            return ok;
        } catch (Exception e) {
            return false;
        }
    }

    /**
     * Re-find the live editable node at replace time: focused input first,
     * then every editable node in the active window, scored by matching
     * text / view id / package / focus. Falls back to the captured node.
     */
    private AccessibilityNodeInfo findTargetNode() {
        List<AccessibilityNodeInfo> candidates = new ArrayList<>();
        AccessibilityNodeInfo root = null;
        try { root = getRootInActiveWindow(); } catch (Exception ignored) {}
        if (root != null) {
            try {
                AccessibilityNodeInfo focused =
                        root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT);
                if (focused != null && focused.isEditable()) candidates.add(focused);
                else if (focused != null) focused.recycle();
            } catch (Exception ignored) {}
            collectEditable(root, candidates, 0);
            root.recycle();
        }
        AccessibilityNodeInfo best = null;
        int bestScore = 0;
        for (AccessibilityNodeInfo n : candidates) {
            int score = scoreNode(n);
            if (score > bestScore) {
                if (best != null) best.recycle();
                best = n; bestScore = score;
            } else {
                n.recycle();
            }
        }
        if (best != null) return best;
        if (sourceNode != null) {
            try {
                if (sourceNode.refresh() && sourceNode.isEditable())
                    return AccessibilityNodeInfo.obtain(sourceNode);
            } catch (Exception ignored) {}
        }
        return null;
    }

    private void collectEditable(AccessibilityNodeInfo node,
                                 List<AccessibilityNodeInfo> out, int depth) {
        if (node == null || depth > 40 || out.size() > 60) return;
        for (int i = 0; i < node.getChildCount(); i++) {
            AccessibilityNodeInfo child = node.getChild(i);
            if (child == null) continue;
            if (child.isEditable()) out.add(AccessibilityNodeInfo.obtain(child));
            collectEditable(child, out, depth + 1);
            child.recycle();
        }
    }

    private int scoreNode(AccessibilityNodeInfo n) {
        int score = 1;
        try {
            String t = textOf(n);
            if (t != null && fullText != null && t.equals(fullText)) score += 100;
            else if (t != null && selectedText != null && t.contains(selectedText)) score += 50;
            if (sourceViewId != null && sourceViewId.equals(n.getViewIdResourceName()))
                score += 40;
            if (n.isFocused()) score += 30;
            if (selectionPackage != null && n.getPackageName() != null
                    && selectionPackage.equals(n.getPackageName().toString())) score += 20;
            if (sourceClass != null && n.getClassName() != null
                    && sourceClass.equals(n.getClassName().toString())) score += 10;
        } catch (Exception ignored) {}
        return score;
    }

    @Override
    public void onInterrupt() {
        removePill();
        closePanel();
    }

    @Override
    public void onDestroy() {
        removePill();
        closePanel();
        if (sourceNode != null) sourceNode.recycle();
        super.onDestroy();
    }
}
