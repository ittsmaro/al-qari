package maro.thereader;

import android.app.Activity;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.List;

/** Search inside a reflowable book: every hit is a sentence you can jump to. */
public class SearchPanel {

    public interface OnHit {
        void onHit(TextSession.Hit hit);
    }

    public static View build(final Activity a, final TextSession session, final OnHit pick) {
        LinearLayout box = (LinearLayout) Sheet.frame(a, false);
        final Handler ui = new Handler(Looper.getMainLooper());

        LinearLayout head = new LinearLayout(a);
        head.setOrientation(LinearLayout.VERTICAL);
        head.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        head.setPadding(Ui.dp(a, 20), Ui.dp(a, 18), Ui.dp(a, 20), Ui.dp(a, 8));
        head.addView(Ui.text(a, "البحث في الكتاب", Ui.T3, Ui.ink, Ui.bold()));

        final EditText in = new EditText(a);
        in.setHint("اكتب كلمة أو جملة");
        in.setSingleLine(true);
        in.setTypeface(Ui.regular());
        in.setTextSize(Ui.T2);
        in.setTextColor(Ui.ink);
        in.setHintTextColor(Ui.withAlpha(Ui.ink2, 150));
        in.setTextDirection(View.TEXT_DIRECTION_RTL);
        in.setGravity(Gravity.CENTER_VERTICAL | Gravity.END);
        in.setBackground(Ui.round(Ui.surface3, Ui.dp(a, 12),
                Ui.withAlpha(Ui.outline, 200), Math.max(1, Ui.dp(a, 1))));
        in.setPadding(Ui.dp(a, 12), Ui.dp(a, 9), Ui.dp(a, 12), Ui.dp(a, 9));
        LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        ilp.topMargin = Ui.dp(a, 12);
        head.addView(in, ilp);
        box.addView(head);

        final TextView status = Ui.text(a, "", Ui.T1, Ui.ink2, Ui.medium());
        status.setPadding(Ui.dp(a, 22), Ui.dp(a, 4), Ui.dp(a, 22), Ui.dp(a, 6));
        box.addView(status);

        ScrollView sc = new ScrollView(a);
        sc.setClipToPadding(false);
        final LinearLayout list = new LinearLayout(a);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        list.setPadding(0, 0, 0, Ui.dp(a, 24));
        sc.addView(list, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT));
        box.addView(sc, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        final Runnable[] pending = new Runnable[1];
        in.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int st, int c, int af) {}
            public void onTextChanged(CharSequence s, int st, int b, int c) {}
            public void afterTextChanged(Editable s) {
                final String q = s.toString().trim();
                if (pending[0] != null) ui.removeCallbacks(pending[0]);
                pending[0] = new Runnable() {
                    public void run() { search(a, session, q, ui, status, list, pick); }
                };
                ui.postDelayed(pending[0], 260);
            }
        });
        in.requestFocus();
        return box;
    }

    private static void search(final Activity a, final TextSession session, final String q,
                               final Handler ui, final TextView status,
                               final LinearLayout list, final OnHit pick) {
        if (q.length() == 0) {
            status.setText("");
            list.removeAllViews();
            return;
        }
        status.setText("جارٍ البحث…");
        list.removeAllViews();
        new Thread(new Runnable() {
            public void run() {
                final List<TextSession.Hit> hits;
                try {
                    hits = session.search(q);
                } catch (Throwable t) {
                    ui.post(new Runnable() {
                        public void run() { status.setText("تعذّر البحث في هذا الكتاب."); }
                    });
                    return;
                }
                ui.post(new Runnable() {
                    public void run() {
                        if (a.isDestroyed()) return;
                        status.setText(hits.isEmpty()
                                ? "لا نتائج لـ«" + q + "»"
                                : hits.size() + " نتيجة");
                        for (final TextSession.Hit h : hits) list.addView(row(a, session, h, q, pick));
                    }
                });
            }
        }).start();
    }

    private static View row(final Activity a, final TextSession session, final TextSession.Hit h,
                            String q, final OnHit pick) {
        LinearLayout card = new LinearLayout(a);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        card.setPadding(Ui.dp(a, 18), Ui.dp(a, 12), Ui.dp(a, 18), Ui.dp(a, 12));
        card.setBackground(Ui.ripple(0x00000000, Ui.dp(a, 12), Ui.withAlpha(Ui.primary, 24), 0, 0));

        String chapter = session.book == null ? "" : session.book.chapterName(h.chapter);
        TextView where = Ui.text(a, chapter.length() > 0 ? chapter : "مقطع " + (h.chapter + 1),
                Ui.T1, Ui.primary, Ui.semibold());
        card.addView(where);

        TextView body = Ui.text(a, h.snippet, Ui.T2, Ui.ink, Ui.regular());
        body.setMaxLines(3);
        body.setLineSpacing(Ui.dp(a, 2f), 1f);
        body.setPadding(0, Ui.dp(a, 5), 0, 0);
        card.addView(body);

        card.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { if (pick != null) pick.onHit(h); }
        });
        View holder = card;
        LinearLayout wrap = new LinearLayout(a);
        wrap.setOrientation(LinearLayout.VERTICAL);
        wrap.addView(holder, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT));
        View line = new View(a);
        line.setBackgroundColor(Ui.withAlpha(Ui.outline, 80));
        wrap.addView(line, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT,
                Math.max(1, Ui.dp(a, 0.5f))));
        return wrap;
    }
}
