package com.mustafa.likho;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.os.Bundle;
import android.provider.Settings;
import android.text.InputType;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

public class MainActivity extends Activity {
    private TextView status;
    private EditText keyField, modelField, testField;
    private TextView testResult;

    @Override
    protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        ScrollView scroll = new ScrollView(this);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(Panel.dp(this, 16), Panel.dp(this, 16), Panel.dp(this, 16), Panel.dp(this, 16));
        root.setBackgroundColor(Color.WHITE);
        scroll.addView(root);
        setContentView(scroll);

        root.addView(title("লিখো", 22, Panel.VIOLET));
        root.addView(body("Mac-এর মতোই: WhatsApp/Slack/যেকোনো অ্যাপে লেখা select করলেই ছোট্ট \"লিখো\" বোতাম আসবে। ট্যাপ করলেই বাংলা ⇄ English অনুবাদ, Grammar আর Rewrite। সম্পূর্ণ free, আপনার নিজের Gemini key দিয়ে।"));

        root.addView(heading("১) Gemini API key বসান"));
        root.addView(body("Mac-এ যে free key-টা ব্যবহার করেন, সেটাই এখানে বসান। Key শুধু এই ফোনেই encrypted হয়ে থাকে।"));
        keyField = field(Prefs.hasKey(this) ? "Key বসানো আছে — বদলাতে নতুনটা লিখুন" : "AIza… আপনার key paste করুন");
        keyField.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        root.addView(keyField);
        Button saveKey = Panel.primaryButton(this, "Key save করুন");
        saveKey.setOnClickListener(v -> {
            String k = keyField.getText().toString().trim();
            if (k.isEmpty()) { toast("আগে key paste করুন"); return; }
            Prefs.setKey(this, k);
            keyField.setText("");
            keyField.setHint("Key বসানো আছে — বদলাতে নতুনটা লিখুন");
            toast("Key save হয়েছে");
            refreshStatus();
        });
        root.addView(saveKey, topMargin());

        root.addView(heading("২) Accessibility চালু করুন (select করলে বোতাম আসার জন্য)"));
        root.addView(body("নিচের বোতামে ট্যাপ → Installed apps / ডাউনলোড করা অ্যাপ → লিখো → On করুন। Android সতর্কবার্তা দেখালে \"Allow\" দিন — এটা নিজের ফোনে নিজের ব্যবহারের জন্য, লিখো শুধু select করা লেখাটাই পড়ে।"));
        Button acc = Panel.primaryButton(this, "Accessibility Settings খুলুন");
        acc.setOnClickListener(v -> {
            try {
                startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));
            } catch (Exception e) {
                toast("Settings > Accessibility > Installed apps > লিখো");
            }
        });
        root.addView(acc, topMargin());
        status = body("");
        root.addView(status);

        root.addView(heading("কীভাবে ব্যবহার করবেন"));
        root.addView(body("• WhatsApp/Slack-এ লেখা লিখতে বা পড়তে গিয়ে শব্দে double-tap / long-press করে select করুন → নিচে \"লিখো\" বোতাম আসবে → ট্যাপ করুন।\n"
                + "• বাংলা select করলে English, English select করলে বাংলা অনুবাদ নিজে নিজেই আসবে।\n"
                + "• লেখার বাক্সে (editable) থাকলে Replace দিয়ে সরাসরি বসিয়ে দেওয়া যাবে; অন্যের message-এ Copy করুন।\n"
                + "• Rewrite-এ Professional / Friendly / Concise / Formal tone বেছে নেওয়া যায়।\n"
                + "• বোতাম না এলে: লেখা select করে উপরের মেনু (⋮) থেকে \"লিখো\" বাছুন — সেটাও কাজ করে।"));

        root.addView(heading("এখানেই test করুন"));
        testField = field("বাংলা বা English লেখা লিখুন…");
        testField.setMinLines(2);
        root.addView(testField);
        Button test = Panel.primaryButton(this, "অনুবাদ করুন");
        test.setOnClickListener(v -> {
            String t = testField.getText().toString().trim();
            if (t.isEmpty()) { toast("আগে কিছু লিখুন"); return; }
            testResult.setText("লিখছে…");
            Gemini.process(this, t, Gemini.Action.TRANSLATE, new Gemini.Callback() {
                @Override public void onPartial(String text) { testResult.setText(text); }
                @Override public void onDone(String text) { testResult.setText(text); }
                @Override public void onError(String message) { testResult.setText(message); }
            });
        });
        root.addView(test, topMargin());
        testResult = body("");
        testResult.setTextSize(15);
        testResult.setTextColor(Panel.INK);
        testResult.setTextIsSelectable(true);
        root.addView(testResult);

        root.addView(heading("Model (সাধারণত বদলাতে হয় না)"));
        modelField = field(Gemini.DEFAULT_MODEL);
        modelField.setText(Prefs.model(this));
        root.addView(modelField);
        Button saveModel = Panel.primaryButton(this, "Model save করুন");
        saveModel.setOnClickListener(v -> {
            Prefs.setModel(this, modelField.getText().toString());
            toast("Model save হয়েছে");
        });
        root.addView(saveModel, topMargin());
    }

    @Override
    protected void onResume() {
        super.onResume();
        refreshStatus();
    }

    private void refreshStatus() {
        if (status == null) return;
        boolean key = Prefs.hasKey(this);
        boolean acc = isAccessibilityOn();
        status.setText((key ? "✓ Key বসানো আছে" : "✗ Key বসানো হয়নি")
                + "\n" + (acc ? "✓ Accessibility চালু আছে — এখন select করলেই লিখো আসবে"
                             : "✗ Accessibility চালু হয়নি — উপরের ধাপ ২ করুন"));
        status.setTextColor(key && acc ? Color.rgb(22, 163, 74) : Color.rgb(190, 30, 30));
    }

    private boolean isAccessibilityOn() {
        String enabled = Settings.Secure.getString(
                getContentResolver(), Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
        return enabled != null && enabled.contains(getPackageName());
    }

    private LinearLayout.LayoutParams topMargin() {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = Panel.dp(this, 8);
        return lp;
    }

    private TextView title(String t, int size, int color) {
        TextView v = new TextView(this);
        v.setText(t); v.setTextSize(size); v.setTextColor(color);
        v.setTypeface(Typeface.DEFAULT_BOLD);
        return v;
    }

    private TextView heading(String t) {
        TextView v = title(t, 14, Panel.INK);
        v.setPadding(0, Panel.dp(this, 16), 0, Panel.dp(this, 4));
        return v;
    }

    private TextView body(String t) {
        TextView v = new TextView(this);
        v.setText(t); v.setTextSize(13); v.setTextColor(Panel.MUTED);
        v.setLineSpacing(0, 1.3f);
        v.setPadding(0, Panel.dp(this, 4), 0, Panel.dp(this, 4));
        return v;
    }

    private EditText field(String hint) {
        EditText e = new EditText(this);
        e.setHint(hint);
        e.setTextSize(13);
        e.setTextColor(Panel.INK);
        e.setPadding(Panel.dp(this, 10), Panel.dp(this, 7), Panel.dp(this, 10), Panel.dp(this, 7));
        return e;
    }

    private void toast(String t) {
        Toast.makeText(this, t, Toast.LENGTH_SHORT).show();
    }
}
