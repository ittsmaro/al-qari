package maro.thereader;

import android.app.Activity;
import android.app.Dialog;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.net.Uri;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * Importing an index file for one book: read it, check it against the book's hash,
 * and only then attach it. The file is never allowed to damage an index that works.
 */
public class IndexFlow {

    public static final int REQ = 101;

    public static void pick(Activity a, Book book) {
        android.content.Intent i = new android.content.Intent(android.content.Intent.ACTION_OPEN_DOCUMENT);
        i.addCategory(android.content.Intent.CATEGORY_OPENABLE);
        i.setType("*/*");
        i.putExtra(android.content.Intent.EXTRA_MIME_TYPES,
                new String[]{"application/json", "text/plain", "application/octet-stream"});
        try {
            a.startActivityForResult(i, REQ);
        } catch (Throwable t) {
            Snack.show((ViewGroup) a.findViewById(android.R.id.content),
                    L.t("لا يوجد تطبيق لاختيار الملفات"), null, null, 40);
        }
    }

    /** Runs the whole check-and-attach conversation. onDone fires only when something was attached. */
    public static void accept(final Activity a, final Book book, Uri uri, final Runnable onDone) {
        final Import.Check c = Import.check(a, uri);
        if (c.error != null) {
            say(a, L.t("لم يُضف الفهرس"), c.error, null, null);
            return;
        }
        final boolean hash = book.id.equalsIgnoreCase(c.file.sha256);
        final boolean size = Library.get(a).file(book).length() == c.file.size;
        final Runnable attach = new Runnable() {
            public void run() {
                if (Import.attach(a, book, c)) {
                    if (onDone != null) onDone.run();
                } else {
                    say(a, L.t("لم يُضف الفهرس"), L.t("تعذّر حفظ الفهرس. لم يتغيّر الفهرس السابق."), null, null);
                }
            }
        };
        if (hash && size) { attach.run(); return; }
        String cause;
        if (hash) {
            cause = L.t("البصمة تطابق الكتاب، لكن حجمه لا يطابق الحجم في ملف الفهرس.");
        } else if (c.hashMatch != null) {
            cause = L.t("بصمة الفهرس تخص «") + c.hashMatch.title + L.t("»، وليس «") + book.title + "».";
        } else {
            cause = L.t("بصمة الفهرس لا تطابق أي كتاب في مكتبتك.");
        }
        say(a, L.t("هذا الفهرس لا يطابق الكتاب"),
                cause + L.t(" قد تشير عناوينه إلى صفحات غير صحيحة."), L.t("أضفه على أي حال"), attach);
    }

    private static void say(Activity a, String title, String body, String action, final Runnable then) {
        final Dialog d = new Dialog(a);
        d.requestWindowFeature(android.view.Window.FEATURE_NO_TITLE);
        LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setLayoutDirection(Ui.dir());
        box.setPadding(Ui.dp(22), Ui.dp(20), Ui.dp(22), Ui.dp(14));
        box.setBackground(Ui.round(Ui.surface2, Ui.dp(20), 0, 0));
        box.addView(Ui.text(a, title, Ui.T3, Ui.ink, Ui.semibold()));
        TextView b = Ui.text(a, body, Ui.T2, Ui.ink2, Ui.regular());
        b.setPadding(0, Ui.dp(8), 0, Ui.dp(16));
        box.addView(b);

        LinearLayout actions = new LinearLayout(a);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        actions.setLayoutDirection(Ui.dir());
        actions.setGravity(Gravity.CENTER_VERTICAL);
        TextView cancel = Ui.text(a, action == null ? L.t("حسنًا") : L.t("إلغاء"), Ui.T2, Ui.ink2, Ui.medium());
        cancel.setPadding(Ui.dp(16), Ui.dp(10), Ui.dp(16), Ui.dp(10));
        cancel.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { d.dismiss(); } });
        actions.addView(cancel);
        View sp = new View(a);
        actions.addView(sp, new LinearLayout.LayoutParams(0, 1, 1f));
        if (action != null) {
            TextView ok = Ui.text(a, action, Ui.T2, Ui.primary, Ui.semibold());
            ok.setPadding(Ui.dp(16), Ui.dp(10), Ui.dp(16), Ui.dp(10));
            ok.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) { d.dismiss(); if (then != null) then.run(); }
            });
            actions.addView(ok);
        }
        box.addView(actions);
        d.setContentView(box);
        if (d.getWindow() != null) {
            d.getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            d.getWindow().setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            d.getWindow().setGravity(Gravity.CENTER);
        }
        d.show();
    }
}
