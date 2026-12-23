package maro.thereader;

import android.content.Context;

import java.util.HashMap;


/**
 * The app's own words. Every visible string goes through {@link #t(String)} with the Arabic
 * as its key, so the English is a table and not a second set of screens: a missing entry
 * falls back to the Arabic rather than showing nothing.
 */
public final class L {

    public static final int AR = 0, EN = 1;

    private static final HashMap<String, String> WORDS = new HashMap<String, String>();
    public static boolean en;

    static {
        WORDS.put(" إشارة", " bookmark");
        WORDS.put(" قد تشير عناوينه إلى صفحات غير صحيحة.", " Its headings may point at the wrong pages.");
        WORDS.put(" من ", " of ");
        WORDS.put(" نتيجة", " result");
        WORDS.put(" نقطة", " pt");
        WORDS.put("»، وليس «", "», not «");
        WORDS.put("أثناء القراءة", "While reading");
        WORDS.put("أخضر هادئ", "Calm green");
        WORDS.put("أزرق رمادي", "Slate");
        WORDS.put("أضف كتابًا", "Add a book");
        WORDS.put("أضفه على أي حال", "Add it anyway");
        WORDS.put("أفقي", "Horizontal");
        WORDS.put("أكبر", "Largest");
        WORDS.put("ألوان التطبيق", "App colours");
        WORDS.put("أُضيف الفهرس", "Index added");
        WORDS.put("إبقاء الشاشة مضاءة", "Keep the screen awake");
        WORDS.put("إشارة", "Bookmark");
        WORDS.put("إعدادات القراءة", "Reading settings");
        WORDS.put("إلغاء", "Cancel");
        WORDS.put("إنجليزي (من الشمال)", "English (from the left)");
        WORDS.put("ابحث بالاسم أو المؤلف", "Search by title or author");
        WORDS.put("ابحث في المكتبة", "Search the library");
        WORDS.put("اتجاه السحب", "Swipe direction");
        WORDS.put("اتجاه الكتاب", "Book direction");
        WORDS.put("استخدام سطوع النظام", "Use the system brightness");
        WORDS.put("افتح كل كتاب من الصفحة التي وقفت عندها", "Open every book where you left it");
        WORDS.put("اكتب كلمة أو جملة", "Type a word or a phrase");
        WORDS.put("ال", "The");
        WORDS.put("الإعدادات", "Settings");
        WORDS.put("البحث في الكتاب", "Search in the book");
        WORDS.put("البصمة تطابق الكتاب، لكن حجمه لا يطابق الحجم في ملف الفهرس.", "The fingerprint matches the book, but its size does not match the size in the index file.");
        WORDS.put("التالي", "Next");
        WORDS.put("السابق", "Previous");
        WORDS.put("الفهرس", "Contents");
        WORDS.put("الفهرس لا يحتوي أي عنوان بصفحة صحيحة.", "The index has no heading with a valid page.");
        WORDS.put("القارئ", "Al-Qari");
        WORDS.put("القراءة", "Reading");
        WORDS.put("الكتاب أكبر من أن يُفتح على هذا الجهاز.", "The book is too large to open on this device.");
        WORDS.put("الكتاب لا يحتوي صفحات نصية.", "The book has no text pages.");
        WORDS.put("المحفوظ", "Saved");
        WORDS.put("المظهر", "Appearance");
        WORDS.put("المكتبة فاضية", "Your library is empty");
        WORDS.put("الملف أكبر من 24 ميغابايت.", "The file is larger than 24 MB.");
        WORDS.put("الملف أكبر من الحد المسموح.", "The file is larger than the allowed limit.");
        WORDS.put("الملف فارغ.", "The file is empty.");
        WORDS.put("الملف لا يحتوي نصًا يمكن قراءته.", "The file has no readable text.");
        WORDS.put("الملف ليس JSON صالحًا.", "The file is not valid JSON.");
        WORDS.put("الملف ليس كتاب EPUB صالحًا.", "The file is not a valid EPUB book.");
        WORDS.put("الملف ليس كتاب FB2 صالحًا.", "The file is not a valid FB2 book.");
        WORDS.put("الملف ليس مستند Word صالحًا.", "The file is not a valid Word document.");
        WORDS.put("النصوص", "Text");
        WORDS.put("الهوامش", "Margins");
        WORDS.put("انتهت مهلة قراءة الملف.", "Reading the file timed out.");
        WORDS.put("انزلاق", "Slide");
        WORDS.put("بدون", "None");
        WORDS.put("بصمة الفهرس تخص «", "The index fingerprint belongs to «");
        WORDS.put("بصمة الفهرس لا تطابق أي كتاب في مكتبتك.", "The index fingerprint does not match any book in your library.");
        WORDS.put("بنفسجي", "Violet");
        WORDS.put("ترتيب المكتبة", "Library order");
        WORDS.put("تعذّر البحث في هذا الكتاب.", "Could not search this book.");
        WORDS.put("تعذّر حفظ الفهرس. لم يتغيّر الفهرس السابق.", "Could not save the index. The previous one is untouched.");
        WORDS.put("تعذّر حفظ الكتاب في المكتبة.", "Could not save the book in the library.");
        WORDS.put("تعذّر فتح الكتاب", "Could not open the book");
        WORDS.put("تعذّر فتح الكتاب. قد يكون الملف تالفًا أو غير مدعوم.", "Could not open the book. The file may be damaged or unsupported.");
        WORDS.put("تعذّر فتح الكتاب: ", "Could not open the book: ");
        WORDS.put("تعذّر فتح ملف PDF. قد يكون تالفًا أو محميًا بكلمة مرور.", "Could not open the PDF. It may be damaged or password protected.");
        WORDS.put("تعذّر قراءة الملف.", "Could not read the file.");
        WORDS.put("تعذّر قراءة هذا الملف. قد يكون تالفًا أو ليس كتاب EPUB صالحًا.", "Could not read this file. It may be damaged or not a valid EPUB book.");
        WORDS.put("تعذّر نسخ الملف إلى المكتبة.", "Could not copy the file into the library.");
        WORDS.put("تلاشي", "Fade");
        WORDS.put("تلقائي", "Automatic");
        WORDS.put("جارٍ البحث…", "Searching…");
        WORDS.put("جارٍ ترتيب الصفحات…", "Laying out the pages…");
        WORDS.put("جارٍ فتح الكتاب…", "Opening the book…");
        WORDS.put("جرّب كلمة أخرى من اسم الكتاب أو المؤلف.", "Try another word from the title or the author.");
        WORDS.put("حجري", "Stone");
        WORDS.put("حجم الخط", "Type size");
        WORDS.put("حجم خط الفهرس", "Contents type size");
        WORDS.put("حركة التقليب", "Page turn");
        WORDS.put("حسب النظام", "System");
        WORDS.put("حسنًا", "OK");
        WORDS.put("رأسي", "Vertical");
        WORDS.put("رملي", "Sand");
        WORDS.put("سطوع الشاشة", "Screen brightness");
        WORDS.put("سيبيا", "Sepia");
        WORDS.put("صغير", "Small");
        WORDS.put("صفحة ", "Page ");
        WORDS.put("صيغة الفهرس غير معروفة. المتوقع ", "Unknown index format. Expected ");
        WORDS.put("ضيقة", "Narrow");
        WORDS.put("طيني", "Clay");
        WORDS.put("عادي", "Normal");
        WORDS.put("عادية", "Normal");
        WORDS.put("عربي (من اليمين)", "Arabic (from the right)");
        WORDS.put("عن التطبيق", "About");
        WORDS.put("غامق", "Dark");
        WORDS.put("فاتح", "Light");
        WORDS.put("كبير", "Large");
        WORDS.put("كتاب", "Book");
        WORDS.put("كتبك", "Your books");
        WORDS.put("لا إشارات بعد", "No bookmarks yet");
        WORDS.put("لا تنطفئ الشاشة وأنت تقرأ", "The screen stays on while you read");
        WORDS.put("لا فهرس لهذا الكتاب بعد", "No contents for this book yet");
        WORDS.put("لا نتائج", "No results");
        WORDS.put("لا نتائج لـ«", "No results for «");
        WORDS.put("لا يحتوي الكتاب على نص يمكن قراءته.", "The book has no readable text.");
        WORDS.put("لا يحتوي المستند على نص يمكن قراءته.", "The document has no readable text.");
        WORDS.put("لا يحتوي الملف على صفحات للقراءة.", "The file has no pages to read.");
        WORDS.put("لا يوجد تطبيق لاختيار الملفات", "No app is available to pick files");
        WORDS.put("لا يوجد في الملف قائمة عناوين (entries).", "The file has no list of headings (entries).");
        WORDS.put("لم تبدأ القراءة بعد", "Not started yet");
        WORDS.put("لم يصل ملف الكتاب", "The book file did not arrive");
        WORDS.put("لم يُضف الفهرس", "The index was not added");
        WORDS.put("ليلي", "Night");
        WORDS.put("متابعة القراءة", "Continue reading");
        WORDS.put("متابعة من آخر صفحة", "Continue from the last page");
        WORDS.put("مقطع ", "Section ");
        WORDS.put("ملف الفهرس أكبر من 2 ميغابايت.", "The index file is larger than 2 MB.");
        WORDS.put("من القارئ، اضغط أيقونة الإشارة أسفل الشاشة لتحفظ صفحتك.", "In the reader, tap the bookmark icon at the bottom to save your page.");
        WORDS.put("نتائج البحث", "Search results");
        WORDS.put("هذا الفهرس لا يطابق الكتاب", "This index does not match the book");
        WORDS.put("هذا الملف لا يحمل فهرسًا داخليًا. يمكنك التنقل بالسحب أو بشريط التقدم.", "This file carries no contents of its own. Move with a swipe or the progress bar.");
        WORDS.put("واسعة", "Wide");
        WORDS.put("ورق الكتاب", "Book paper");
        WORDS.put("وضع القراءة", "Reading mode");
        WORDS.put("٪", "%");
        WORDS.put("اللغة", "Language");
        WORDS.put("العربية", "Arabic");
        WORDS.put("واجهة التطبيق", "App language");        WORDS.put("الفهرس ملف منفصل عن الكتاب. استورد ملف الفهرس الخاص بهذا الكتاب\n", "The index is a separate file. Import the index file made for this book.\n");
        WORDS.put("وسيُربط به من بصمته، ولن يتأثر الكتاب نفسه.", "It is matched to the book by its fingerprint, and the book itself is left untouched.");
        WORDS.put("استيراد فهرس", "Import index");
        WORDS.put("أضف كتابك الأول: PDF أو EPUB أو MOBI أو AZW3 أو Word أو FB2 أو نص أو صفحة HTML،\nوسيبقى في التطبيق مع إشاراتك وملاحظاتك.", "Add your first book: PDF, EPUB, MOBI, AZW3, Word, FB2, text or an HTML page.\nIt stays in the app with your bookmarks and notes.");
        WORDS.put("خيارات «", "Options for ");
        WORDS.put("؟", "?");
        WORDS.put("جارٍ استيراد الكتاب…", "Importing the book…");
        WORDS.put("في المكتبة: ", "In the library: ");
        WORDS.put(" صفحة", " pages");
        WORDS.put("كتاب نصي", "Text book");
        WORDS.put("فتح", "Open");
        WORDS.put("استبدال الفهرس", "Replace index");
        WORDS.put("إزالة من المكتبة", "Remove from library");
        WORDS.put("إزالة «", "Remove ");
        WORDS.put("»؟", "?");
        WORDS.put("سيُحذف الكتاب من المكتبة مع فهرسه وعلاماته. لا يمكن التراجع.", "The book will be removed from the library with its index and bookmarks. This cannot be undone.");
        WORDS.put("أزل الكتاب", "Remove book");
        WORDS.put("أُزيل «", "Removed ");
        WORDS.put("الأحدث قراءة", "Recently read");
        WORDS.put("الاسم", "Name");
        WORDS.put("التقدم في القراءة", "Reading progress");
        WORDS.put("كتاب واحد", "1 book");
        WORDS.put("كتابان", "2 books");
        WORDS.put(" كتب", " books");
        WORDS.put("اضغط رجوع مرة أخرى للخروج", "Press back again to exit");
        WORDS.put("البحث داخل كتب PDF غير متاح في هذا الإصدار", "Searching inside PDF books is not available in this version");
        WORDS.put("الكتاب ما زال يُفتح، جرّب بعد لحظة", "The book is still opening, try again in a moment");
        WORDS.put("رجوع", "Back");
        WORDS.put("هذا الرابط خارج الكتاب، ولا يمكن فتحه من هنا", "This link points outside the book and cannot be opened here");
        WORDS.put("إشارة في صفحة ", "Bookmark on page ");
        WORDS.put("ملاحظة", "Note");
        WORDS.put("حُذفت إشارة صفحة ", "Removed the bookmark on page ");
        WORDS.put("ملاحظة على صفحة ", "Note on page ");
        WORDS.put("اكتب ملاحظتك هنا", "Write your note here");
        WORDS.put("حفظ", "Save");
        WORDS.put("حُفظت الملاحظة", "Note saved");
        WORDS.put("الملف تالف أو غير مدعوم.", "The file is damaged or not supported.");
        WORDS.put("هذا ليس ملف MOBI.", "This is not a MOBI file.");
        WORDS.put("هذا الكتاب محمي بحقوق رقمية، ولا يمكن فتحه هنا.", "This book is DRM-protected and cannot be opened here.");
        WORDS.put("هذا الملف مضغوط بطريقة لا يدعمها التطبيق.", "This file uses a compression method the app does not support.");
        WORDS.put("طريقة ضغط هذا الملف غير معروفة.", "This file's compression method is unknown.");
        WORDS.put("قارئ كتب: PDF وEPUB وMOBI وAZW3 والنصوص وصفحات HTML. مكتبتك الخاصة،\n", "A book reader for PDF, EPUB, MOBI, AZW3, Word, FB2, text and HTML pages. Your own library,\n");
        WORDS.put("وفهرس وإشارات وملاحظات لكل كتاب. كل شيء في الجهاز، بلا صلاحيات ولا اتصال.", "with an index, bookmarks and notes for every book. Everything stays on the device, with no permissions and no connection.");
        WORDS.put("الإصدار ", "Version ");
        WORDS.put(" · بلا أي صلاحيات · يعمل دون إنترنت", " · no permissions · works offline");
    }

    private L() {}

    public static void load(Context c) {
        try {
            en = Prefs.get(c).lang == EN;
        } catch (Throwable t) {
            en = false;
        }
    }

    /** The same sentence in the reader's language. */
    public static String t(String arabic) {
        if (!en || arabic == null) return arabic;
        String v = WORDS.get(arabic);
        return v == null ? arabic : v;

    }
}
