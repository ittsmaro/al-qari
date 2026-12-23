package maro.thereader;

import java.io.UnsupportedEncodingException;
import java.nio.charset.Charset;

/** Small text helpers shared by the import path and the reflowable reader. */
public final class Text {

    private Text() {}

    private static final char[] TASHKEEL = {
            0x0610, 0x0611, 0x0612, 0x0613, 0x0614, 0x0615, 0x0616, 0x0617, 0x0618, 0x0619,
            0x061A, 0x064B, 0x064C, 0x064D, 0x064E, 0x064F, 0x0650, 0x0651, 0x0652, 0x0653,
            0x0654, 0x0655, 0x0656, 0x0657, 0x0658, 0x0670, 0x06D6, 0x06D7, 0x06D8, 0x06D9,
            0x06DA, 0x06DB, 0x06DC, 0x06DF, 0x06E0, 0x06E1, 0x06E2, 0x06E3, 0x06E4, 0x06E7,
            0x06E8, 0x06EA, 0x06EB, 0x06EC, 0x06ED, 0x0640};

    /** Folded form used for searching and for the library filter: no diacritics, one alef,
     *  one yeh, one teh-marbuta, no tatweel, single spaces. */
    public static String norm(String s) {
        if (s == null) return "";
        StringBuilder b = new StringBuilder(s.length());
        boolean space = true;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            boolean drop = false;
            for (char d : TASHKEEL) if (c == d) { drop = true; break; }
            if (drop) continue;
            if (c == 0x0623 || c == 0x0625 || c == 0x0622 || c == 0x0671) c = 0x0627; // أ إ آ ٱ -> ا
            else if (c == 0x0649) c = 0x064A;                                          // ى -> ي
            else if (c == 0x0629) c = 0x0647;                                          // ة -> ه
            if (c == 0x200C || c == 0x200D || c == 0x200E || c == 0x200F || c == 0xFEFF) continue;
            if (Character.isWhitespace(c)) {
                if (!space) b.append(' ');
                space = true;
                continue;
            }
            space = false;
            b.append(Character.toLowerCase(c));
        }
        String out = b.toString().trim();
        return out;
    }

    /** True for scripts that read right to left. */
    public static boolean rtlLang(String lang) {
        if (lang == null) return false;
        String l = lang.toLowerCase(java.util.Locale.ROOT);
        return l.startsWith("ar") || l.startsWith("he") || l.startsWith("fa")
                || l.startsWith("ur") || l.startsWith("ps") || l.startsWith("sd");
    }

    /** Guesses the direction of a text with no language tag: first strong letter wins. */
    public static boolean looksRtl(CharSequence s) {
        if (s == null) return false;
        int n = Math.min(s.length(), 4000);
        for (int i = 0; i < n; i++) {
            char c = s.charAt(i);
            if (Character.isLetter(c)) {
                byte d = Character.getDirectionality(c);
                return d == Character.DIRECTIONALITY_RIGHT_TO_LEFT
                        || d == Character.DIRECTIONALITY_RIGHT_TO_LEFT_ARABIC;
            }
        }
        return false;
    }

    /**
     * Decodes a file that may be UTF-8, UTF-16 or a legacy Arabic code page. EPUB files
     * declare their encoding in the XML prolog; plain HTML often does too; TXT rarely does,
     * so a failed UTF-8 decode falls back to Windows-1256 before giving up.
     */
    public static String decode(byte[] b) {
        if (b == null) return "";
        if (b.length >= 3 && (b[0] & 0xFF) == 0xEF && (b[1] & 0xFF) == 0xBB && (b[2] & 0xFF) == 0xBF) {
            return new String(b, 3, b.length - 3, Charset.forName("UTF-8"));
        }
        if (b.length >= 2 && (b[0] & 0xFF) == 0xFF && (b[1] & 0xFF) == 0xFE) {
            return new String(b, 2, b.length - 2, Charset.forName("UTF-16LE"));
        }
        if (b.length >= 2 && (b[0] & 0xFF) == 0xFE && (b[1] & 0xFF) == 0xFF) {
            return new String(b, 2, b.length - 2, Charset.forName("UTF-16BE"));
        }
        String declared = declaredCharset(b);
        if (declared != null) {
            try { return new String(b, Charset.forName(declared)); } catch (Throwable ignored) {}
        }
        String utf8 = new String(b, Charset.forName("UTF-8"));
        int bad = 0;
        for (int i = 0; i < utf8.length(); i++) if (utf8.charAt(i) == 0xFFFD) bad++;
        if (bad > 0 && bad * 200 > utf8.length()) {
            try { return new String(b, Charset.forName("windows-1256")); } catch (Throwable ignored) {}
            try { return new String(b, Charset.forName("ISO-8859-6")); } catch (Throwable ignored) {}
        }
        return utf8;
    }

    private static String declaredCharset(byte[] b) {
        int n = Math.min(b.length, 2048);
        StringBuilder head = new StringBuilder(n);
        for (int i = 0; i < n; i++) {
            char c = (char) (b[i] & 0xFF);
            head.append(c);
        }
        String h = head.toString().toLowerCase(java.util.Locale.ROOT);
        int at = h.indexOf("charset=");
        if (at < 0) return null;
        int i = at + 8;
        while (i < h.length() && (h.charAt(i) == '"' || h.charAt(i) == '\'' || h.charAt(i) == ' ')) i++;
        int j = i;
        while (j < h.length()) {
            char c = h.charAt(j);
            if (c == '"' || c == '\'' || c == ' ' || c == '>' || c == ';' || c == '/') break;
            j++;
        }
        if (j <= i || j - i > 24) return null;
        String name = h.substring(i, j).trim();
        if (name.length() == 0) return null;
        if (name.equals("utf8")) name = "UTF-8";
        return name;
    }

    /** A short single-line excerpt around {@code at}, for search results. */
    public static String snippet(CharSequence s, int at, int len) {
        if (s == null || s.length() == 0) return "";
        int from = Math.max(0, at - 40);
        int to = Math.min(s.length(), at + Math.max(40, len) + 60);
        String cut = s.subSequence(from, to).toString();
        cut = cut.replace('\n', ' ').replace('\r', ' ').trim();
        while (cut.indexOf("  ") >= 0) cut = cut.replace("  ", " ");
        return cut;
    }

    public static String join(String a, String b) {
        if (a == null || a.length() == 0) return b == null ? "" : b;
        if (b == null || b.length() == 0) return a;
        return a + " " + b;
    }

    public static byte[] bytes(String s) {
        try { return s.getBytes("UTF-8"); } catch (UnsupportedEncodingException e) { return new byte[0]; }
    }
}
