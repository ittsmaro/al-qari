#!/usr/bin/env python3
"""Builds the small sample books the emulator test imports.

Everything here is public domain or generated: no network, no downloads. The MOBI and
AZW3 samples are fetched separately by scripts/fetch-big-books.sh.
"""
import os
import zipfile

OUT = os.path.join(os.path.dirname(os.path.dirname(os.path.abspath(__file__))), "test-books")

AR_TITLE = "قصة عربية"
AR_BODY = """<p>في مدينةٍ قديمةٍ على ضفة النهر، كان رجلٌ يمشي كلَّ صباحٍ إلى سوقها،
يحمل دفترًا صغيرًا ويسأل الناس عن حكاياتهم.</p>
<p>قال له بائع الخبز: «الحكايات لا تُشترى، لكنها تُحكى لمن يستمع».</p>
<p>فجلس على حجرٍ قرب الباب، وفتح دفتره، وانتظر.</p>
<p>وجاءته الحكايات واحدةً واحدة: عن بيتٍ هُدم، وعن صديقٍ سافر، وعن شجرةٍ
ما زالت تقف بعد أن رحل من غرسها.</p>
<p>وعند الغروب، أغلق الدفتر، وقال: «غدًا أعود».</p>"""

EN_TITLE = "An English Story"
EN_BODY = """<p>The old road ran past three fields and a broken wall. Nobody used it in winter.</p>
<p>On the first warm morning of the year a boy walked it with a bag of books,
stopping now and then to read a page aloud to nobody in particular.</p>
<p>By noon he had reached the wall. He sat down, and the story begins here.</p>
<p>He read until the light went. Then he walked home, and the road was shorter
than it had ever been.</p>"""


def epub(path, title, body, lang, rtl):
    direction = "rtl" if rtl else "ltr"
    chapters = [("One", body)]
    with zipfile.ZipFile(path, "w") as z:
        z.writestr(zipfile.ZipInfo("mimetype"), "application/epub+zip", zipfile.ZIP_STORED)
        z.writestr("META-INF/container.xml", """<?xml version="1.0" encoding="UTF-8"?>
<container version="1.0" xmlns="urn:oasis:names:tc:opendocument:xmlns:container">
  <rootfiles><rootfile full-path="OEBPS/content.opf" media-type="application/oebps-package+xml"/></rootfiles>
</container>""")
        z.writestr("OEBPS/content.opf", """<?xml version="1.0" encoding="UTF-8"?>
<package xmlns="http://www.idpf.org/2007/opf" version="2.0" unique-identifier="id">
  <metadata xmlns:dc="http://purl.org/dc/elements/1.1/">
    <dc:title>%s</dc:title><dc:creator>Sample</dc:creator>
    <dc:language>%s</dc:language><dc:identifier id="id">sample-%s</dc:identifier>
  </metadata>
  <manifest>
    <item id="c1" href="c1.xhtml" media-type="application/xhtml+xml"/>
    <item id="ncx" href="toc.ncx" media-type="application/x-dtbncx+xml"/>
  </manifest>
  <spine toc="ncx"><itemref idref="c1"/></spine>
</package>""" % (title, lang, lang))
        z.writestr("OEBPS/toc.ncx", """<?xml version="1.0" encoding="UTF-8"?>
<ncx xmlns="http://www.daisy.org/z3986/2005/ncx/" version="2005-1">
  <head><meta name="dtb:uid" content="sample"/></head>
  <docTitle><text>%s</text></docTitle>
  <navMap><navPoint id="n1" playOrder="1"><navLabel><text>One</text></navLabel>
  <content src="c1.xhtml"/></navPoint></navMap>
</ncx>""" % title)
        z.writestr("OEBPS/c1.xhtml", """<?xml version="1.0" encoding="UTF-8"?>
<html xmlns="http://www.w3.org/1999/xhtml" xml:lang="%s" dir="%s">
<head><title>%s</title></head>
<body dir="%s"><h1>%s</h1>%s</body></html>""" % (lang, direction, title, direction, title, body))


def fb2(path, title, body):
    with open(path, "w", encoding="utf-8") as f:
        f.write("""<?xml version="1.0" encoding="utf-8"?>
<FictionBook xmlns="http://www.gribuser.ru/xml/fictionbook/2.0">
 <description><title-info><book-title>%s</book-title><lang>ar</lang>
 <author><first-name>كاتب</first-name><last-name>نموذج</last-name></author>
 </title-info></description>
 <body><section><title><p>%s</p></title>%s</section></body>
</FictionBook>""" % (title, title, body))


def docx(path, title, body):
    plain = body.replace("</p>", "\n").replace("<p>", "")
    with zipfile.ZipFile(path, "w") as z:
        z.writestr("[Content_Types].xml", """<?xml version="1.0" encoding="UTF-8"?>
<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
 <Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>
 <Default Extension="xml" ContentType="application/xml"/>
 <Override PartName="/word/document.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml"/>
</Types>""")
        z.writestr("_rels/.rels", """<?xml version="1.0" encoding="UTF-8"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
 <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="word/document.xml"/>
</Relationships>""")
        paras = "".join("<w:p><w:r><w:t>%s</w:t></w:r></w:p>" % line for line in plain.split("\n") if line.strip())
        z.writestr("word/document.xml", """<?xml version="1.0" encoding="UTF-8"?>
<w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main">
<w:body>%s</w:body></w:document>""" % paras)


def pdf(path, title):
    lines = [title, "", "This page exists so the PDF path of the reader has something to open.",
             "It is a one page document, written by hand."]
    text = "BT /F1 16 Tf 60 720 Td 20 TL " + " ".join(
        "(%s) Tj T*" % l.replace("(", "").replace(")", "") for l in lines) + " ET"
    objs = [
        "<< /Type /Catalog /Pages 2 0 R >>",
        "<< /Type /Pages /Kids [3 0 R] /Count 1 >>",
        "<< /Type /Page /Parent 2 0 R /MediaBox [0 0 595 842] /Contents 4 0 R "
        "/Resources << /Font << /F1 5 0 R >> >> >>",
        "<< /Length %d >>\nstream\n%s\nendstream" % (len(text), text),
        "<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica >>",
    ]
    out = "%PDF-1.4\n"
    offsets = []
    for i, o in enumerate(objs, 1):
        offsets.append(len(out))
        out += "%d 0 obj\n%s\nendobj\n" % (i, o)
    start = len(out)
    out += "xref\n0 %d\n0000000000 65535 f \n" % (len(objs) + 1)
    for off in offsets:
        out += "%010d 00000 n \n" % off
    out += "trailer\n<< /Size %d /Root 1 0 R >>\nstartxref\n%d\n%%%%EOF\n" % (len(objs) + 1, start)
    with open(path, "wb") as f:
        f.write(out.encode("latin-1"))


def main():
    os.makedirs(OUT, exist_ok=True)
    epub(os.path.join(OUT, "ar-story.epub"), AR_TITLE, AR_BODY, "ar", True)
    epub(os.path.join(OUT, "en-story.epub"), EN_TITLE, EN_BODY, "en", False)
    with open(os.path.join(OUT, "notes.txt"), "w", encoding="utf-8") as f:
        f.write("ملاحظات\n\n" + AR_BODY.replace("<p>", "").replace("</p>", "\n") + "\n" + EN_BODY.replace("<p>", "").replace("</p>", "\n"))
    with open(os.path.join(OUT, "page.html"), "w", encoding="utf-8") as f:
        f.write("""<!doctype html><html lang="ar" dir="rtl"><head><meta charset="utf-8">
<title>%s</title></head><body><h1>%s</h1>%s</body></html>""" % ("صفحة عربية", "صفحة عربية", AR_BODY))
    fb2(os.path.join(OUT, "story.fb2"), "حكاية", AR_BODY)
    docx(os.path.join(OUT, "paper.docx"), AR_TITLE, AR_BODY)
    pdf(os.path.join(OUT, "doc.pdf"), "Al-Qari sample PDF")
    for name in sorted(os.listdir(OUT)):
        print(name, os.path.getsize(os.path.join(OUT, name)))


if __name__ == "__main__":
    main()
