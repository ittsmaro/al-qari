package maro.thereader;

import android.content.Context;
import android.content.SharedPreferences;

/** Persisted reading state and preferences. Small, atomic, survives app close. */
public class Prefs {

    private static final String FILE = "waqfat_prefs";

    public static final int THEME_SYSTEM = 0, THEME_LIGHT = 1, THEME_DARK = 2;
    public static final int TURN_SLIDE = 0, TURN_FADE = 1, TURN_NONE = 2;

    public int theme = THEME_SYSTEM;
    /** Night surface for the book page itself. Independent of {@link #theme}: the reader
     *  keeps whatever the reader chose here, even when the app chrome is the other way.
     *  Until it is chosen once it follows the app theme, so nobody's reading surface
     *  changes under them the first time they open this build. */
    public boolean bookDark = false;
    public boolean keepOn = true;
    public int turn = TURN_SLIDE;
    public float brightness = 0f;      // 0 = leave the system brightness alone
    public float indexScale = 1f;      // multiplier on index type sizes
    public boolean autoResume = true;
    public int sort = 0;               // library order: recent, title, progress

    private static Prefs inst;

    public static synchronized Prefs get(Context c) {
        if (inst == null) inst = load(c.getApplicationContext());
        return inst;
    }

    private static Prefs load(Context c) {
        Prefs p = new Prefs();
        SharedPreferences s = c.getSharedPreferences(FILE, Context.MODE_PRIVATE);
        p.theme = s.getInt("theme", THEME_SYSTEM);
        boolean hasBookDark = s.contains("book_dark");
        p.bookDark = bookDarkDefault(hasBookDark, s.getBoolean("book_dark", false), p.isDark(c));
        if (!hasBookDark) {
            // The one and only time the book surface looks at the app theme: it copies it
            // once and writes it down at once, so from here the book never reads the theme
            // again - not on a theme change, not after an update.
            s.edit().putBoolean("book_dark", p.bookDark).apply();
        }
        p.keepOn = s.getBoolean("keep_on", true);
        p.turn = s.getInt("turn", TURN_SLIDE);
        p.brightness = s.getFloat("brightness", 0f);
        p.indexScale = s.getFloat("index_scale", 1f);
        p.autoResume = s.getBoolean("auto_resume", true);
        p.sort = s.getInt("sort", 0);
        return p;
    }

    public void save(Context c) {
        SharedPreferences.Editor e = c.getApplicationContext()
                .getSharedPreferences(FILE, Context.MODE_PRIVATE).edit();
        e.putInt("theme", theme);
        e.putBoolean("book_dark", bookDark);
        e.putBoolean("keep_on", keepOn);
        e.putInt("turn", turn);
        e.putFloat("brightness", brightness);
        e.putFloat("index_scale", indexScale);
        e.putBoolean("auto_resume", autoResume);
        e.putInt("sort", sort);
        e.apply();
    }

    /**
     * The book surface's starting value. A stored choice always wins; only a missing key
     * copies the app theme, which is why changing the app theme later can never move the
     * book: by then the key exists.
     */
    static boolean bookDarkDefault(boolean hasKey, boolean stored, boolean appDark) {
        return hasKey ? stored : appDark;
    }

    public boolean isDark(Context c) {
        if (theme == THEME_DARK) return true;
        if (theme == THEME_LIGHT) return false;
        int night = c.getResources().getConfiguration().uiMode
                & android.content.res.Configuration.UI_MODE_NIGHT_MASK;
        return night == android.content.res.Configuration.UI_MODE_NIGHT_YES;
    }
}
