package maro.thereader;

import android.content.Context;
import android.content.SharedPreferences;

/** Persisted reading state and preferences. Small, atomic, survives app close. */
public class Prefs {

    private static final String FILE = "waqfat_prefs";

    public static final int THEME_SYSTEM = 0, THEME_LIGHT = 1, THEME_DARK = 2;
    public static final int TURN_SLIDE = 0, TURN_FADE = 1, TURN_NONE = 2;
    /** Which way the reader swipes to turn a page. Applies to PDF and to text alike. */
    public static final int SWIPE_HORIZONTAL = 0, SWIPE_VERTICAL = 1;

    public int theme = THEME_SYSTEM;
    /** The paper the book itself is drawn on: light, sepia or night. Independent of
     *  {@link #theme}, so the app chrome and the page can differ. */
    public int paper = Ui.PAPER_LIGHT;
    public boolean keepOn = true;
    public int turn = TURN_SLIDE;
    public int swipe = SWIPE_HORIZONTAL;
    public float brightness = 0f;      // 0 = leave the system brightness alone
    public float indexScale = 1f;      // multiplier on index type sizes
    public boolean autoResume = true;
    public int sort = 0;               // library order: recent, title, progress
    public int palette = 0;            // which colour set the whole app wears
    public int lang = 0;               // the language the app speaks: 0 Arabic, 1 English
    public float textSize = 18f;       // sp, for reflowable books
    public int margin = 20;            // dp on every side, for reflowable books
    public float lineSpacing = 1.55f;  // line height multiplier, for reflowable books

    private static Prefs inst;

    public static synchronized Prefs get(Context c) {
        if (inst == null) inst = load(c.getApplicationContext());
        return inst;
    }

    private static Prefs load(Context c) {
        Prefs p = new Prefs();
        SharedPreferences s = c.getSharedPreferences(FILE, Context.MODE_PRIVATE);
        p.theme = s.getInt("theme", THEME_SYSTEM);
        boolean hasPaper = s.contains("paper");
        if (hasPaper) {
            p.paper = Math.max(0, Math.min(2, s.getInt("paper", Ui.PAPER_LIGHT)));
        } else if (s.contains("book_dark")) {
            // the previous build only knew light and night for the book
            p.paper = s.getBoolean("book_dark", false) ? Ui.PAPER_NIGHT : Ui.PAPER_LIGHT;
        } else {
            // the one and only time the book surface looks at the app theme: it copies it
            // once and writes it down at once, so from here the book never reads the theme
            // again - not on a theme change, not after an update.
            p.paper = p.isDark(c) ? Ui.PAPER_NIGHT : Ui.PAPER_LIGHT;
        }
        if (!hasPaper) s.edit().putInt("paper", p.paper).apply();
        p.keepOn = s.getBoolean("keep_on", true);
        p.turn = s.getInt("turn", TURN_SLIDE);
        p.swipe = s.getInt("swipe", SWIPE_HORIZONTAL);
        p.brightness = s.getFloat("brightness", 0f);
        p.indexScale = s.getFloat("index_scale", 1f);
        p.autoResume = s.getBoolean("auto_resume", true);
        p.sort = s.getInt("sort", 0);
        p.palette = s.getInt("palette", 0);
        p.lang = s.getInt("lang", 0);
        p.textSize = s.getFloat("text_size", 18f);
        p.margin = s.getInt("margin", 20);
        p.lineSpacing = s.getFloat("line_spacing", 1.55f);
        return p;
    }

    public void save(Context c) {
        SharedPreferences.Editor e = c.getApplicationContext()
                .getSharedPreferences(FILE, Context.MODE_PRIVATE).edit();
        e.putInt("theme", theme);
        e.putInt("paper", paper);
        e.putBoolean("keep_on", keepOn);
        e.putInt("turn", turn);
        e.putInt("swipe", swipe);
        e.putFloat("brightness", brightness);
        e.putFloat("index_scale", indexScale);
        e.putBoolean("auto_resume", autoResume);
        e.putInt("sort", sort);
        e.putInt("palette", palette);
        e.putInt("lang", lang);
        e.putFloat("text_size", textSize);
        e.putInt("margin", margin);
        e.putFloat("line_spacing", lineSpacing);
        e.apply();
    }

    public boolean isDark(Context c) {
        if (theme == THEME_DARK) return true;
        if (theme == THEME_LIGHT) return false;
        int night = c.getResources().getConfiguration().uiMode
                & android.content.res.Configuration.UI_MODE_NIGHT_MASK;
        return night == android.content.res.Configuration.UI_MODE_NIGHT_YES;
    }
}
