package com.mustafa.likho;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.widget.FrameLayout;

/** Fallback entry: select text -> selection menu (⋮) -> লিখো, or Share -> লিখো. */
public class ProcessActivity extends Activity {
    @Override
    protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        Intent intent = getIntent();
        String text = null;
        boolean readonly = true;
        if (Intent.ACTION_PROCESS_TEXT.equals(intent.getAction())) {
            CharSequence cs = intent.getCharSequenceExtra(Intent.EXTRA_PROCESS_TEXT);
            if (cs != null) text = cs.toString();
            readonly = intent.getBooleanExtra(Intent.EXTRA_PROCESS_TEXT_READONLY, true);
        } else if (Intent.ACTION_SEND.equals(intent.getAction())) {
            text = intent.getStringExtra(Intent.EXTRA_TEXT);
        }
        if (text == null || text.trim().isEmpty()) { finish(); return; }

        final boolean canReplace = !readonly;
        Panel panel = new Panel(this, text, canReplace, new Panel.Host() {
            @Override public boolean onReplace(String result) {
                Intent out = new Intent();
                out.putExtra(Intent.EXTRA_PROCESS_TEXT, result);
                setResult(RESULT_OK, out);
                return true;
            }
            @Override public void onClose() { finish(); }
        });
        FrameLayout wrap = new FrameLayout(this);
        int pad = Panel.dp(this, 12);
        wrap.setPadding(pad, pad, pad, pad);
        wrap.addView(panel, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT));
        setContentView(wrap);
    }
}
