#!/usr/bin/env python3
"""Generates the files the browser tests open: hostile documents and ordinary ones.

The hostile files are harmless probes: every payload only sets window.PWNED = <number>, and the
tests fail if that ever happens. Nothing here targets a real system.

Usage: python3 tests/make_samples.py   (writes tests/.samples/)
Needs: pip install -r tests/requirements.txt
"""
import io
import json
import os
import tarfile
import zipfile

import docx
import openpyxl
from docx.opc.constants import RELATIONSHIP_TYPE as RT
from docx.oxml.shared import OxmlElement, qn
from pptx import Presentation
from pptx.util import Inches
from reportlab.lib.pdfencrypt import StandardEncryption
from reportlab.pdfgen import canvas

import make_media

OUT = os.path.join(os.path.dirname(os.path.abspath(__file__)), '.samples')
os.makedirs(OUT, exist_ok=True)
APP = 'https://appassets.androidplatform.net/'
GIF = 'data:image/gif;base64,R0lGODlhAQABAAAAACw='


def js(n):
    """A javascript: address that reports itself and returns nothing (so the page is not replaced)."""
    return 'javascript:window.PWNED=%d;void 0' % n


def out(name):
    return os.path.join(OUT, name)


def add_link(paragraph, url, text):
    r_id = paragraph.part.relate_to(url, RT.HYPERLINK, is_external=True)
    link = OxmlElement('w:hyperlink')
    link.set(qn('r:id'), r_id)
    run = OxmlElement('w:r')
    t = OxmlElement('w:t')
    t.text = text
    run.append(t)
    link.append(run)
    paragraph._p.append(link)


def write_docx(name, title, links):
    d = docx.Document()
    d.add_paragraph(title)
    for url, text in links:
        add_link(d.add_paragraph(), url, text)
    d.save(out(name))


# --- Word: script links in several spellings, an Android intent link, one honest link
write_docx('evil.docx', 'Zararli hujjat sinovi', [
    (js(1), 'EVIL1'),
    ('java\tscript:window.PWNED=2;void 0', 'EVIL2'),
    ('JaVaScRiPt:window.PWNED=3;void 0', 'EVIL3'),
    ('intent://x#Intent;scheme=http;end', 'EVIL4'),
    ('https://example.com/ok', 'GOOD'),
])

# --- Word: links that point back into the app (they must not navigate; the editor draft must survive)
PLANT = 'editor.html?open=data:text/html,%3Ch1%3EHACK%3C/h1%3E&name=Tolov.html'
write_docx('self.docx', 'Ichki havola sinovi', [
    (PLANT, 'SELF1'),
    (APP + PLANT, 'SELF2'),
    ('', 'SELF3'),
    ('index.html', 'SELF4'),
])

# --- PowerPoint
p = Presentation()
s = p.slides.add_slide(p.slide_layouts[5])
s.shapes.title.text = 'Slayd'
for top, text, url in ((2, 'EVILP', js(5)), (3, 'GOODP', 'https://example.com/pptx')):
    box = s.shapes.add_textbox(Inches(1), Inches(top), Inches(6), Inches(1))
    run = box.text_frame.paragraphs[0].add_run()
    run.text = text
    run.hyperlink.address = url
p.save(out('evil.pptx'))

# --- Word-HTML saved as .doc (the lex.uz kind) with markup tricks
with open(out('evil.doc'), 'w', encoding='utf-8') as f:
    f.write('''<html xmlns:w="urn:schemas-microsoft-com:office:word"><head><meta charset="utf-8"><style>p{color:#000}</style></head><body>
<p>Word-HTML sinov matni</p>
<p><a href="%s">EVILH1</a></p>
<p><img src="x" onerror="window.PWNED=11"></p>
<svg width="200" height="40"><a xlink:href="%s" href="%s"><text x="5" y="20">EVILH2</text></a>
<a><animate attributeName="href" values="%s"/><text x="100" y="20">EVILH3</text></a></svg>
<p><a href="java&#9;script:window.PWNED=14;void 0">EVILH4</a></p>
<details open ontoggle="window.PWNED=15"><summary>d</summary></details>
<p><a href="https://example.com/html">GOODH</a></p>
</body></html>''' % (js(10), js(12), js(12), js(13)))

# --- Word-HTML: a full-screen invisible link into the app, a name= that shadows document.createElement,
#     a meta refresh and a form whose controls shadow the cleaner's DOM methods
with open(out('self.doc'), 'w', encoding='utf-8') as f:
    f.write('''<html xmlns:w="urn:schemas-microsoft-com:office:word"><head><meta charset="utf-8"></head><body><p>Matn</p>
<a href="%s%s" style="position:fixed;inset:0;opacity:.01;display:block">OVERLAY</a>
<a href="%s">REL</a><img name="createElement" src="%s">
<meta http-equiv="refresh" content="0;url=editor.html?open=data:text/html,x">
<form name="head"><input name="attributes"><input name="matches"><input name="nodeType"></form>
</body></html>''' % (APP, PLANT, PLANT, GIF))

# --- plain HTML and SVG files (shown in a script-less sandbox / as an image)
with open(out('evil.html'), 'w') as f:
    f.write("<html><body><h1>HTML fayl</h1><script>parent.PWNED=20;top.PWNED=20</script>"
            "<a href='javascript:top.PWNED=21;void 0'>EVILF</a></body></html>")
with open(out('evil.svg'), 'w') as f:
    f.write('<svg xmlns="http://www.w3.org/2000/svg" xmlns:xlink="http://www.w3.org/1999/xlink" width="200" height="60">'
            '<script>top.PWNED=30</script><a xlink:href="javascript:top.PWNED=31;void 0"><text x="5" y="30">EVILS</text></a></svg>')

# --- markup the editor imports: must not break the editor after a reload
with open(out('brick.html'), 'w') as f:
    f.write('<p>brick</p><img name="createElement" src="%s"><form name="head"><input name="attributes"><input name="matches"></form>'
            '<img id="x" name="getElementById" src="%s"><p onclick="window.PWNED=40">x</p>' % (GIF, GIF))

# --- ordinary files
wb = openpyxl.Workbook()
ws = wb.active
ws['A1'], ws['B1'] = 'Nomi', 'Narxi'
ws['A2'], ws['B2'] = 'Olma', 12000
ws['B3'] = '=B2*2'
ws['A4'] = 'havola'
ws['A4'].hyperlink = js(50)
# The app shows this file's size, and tests/parity compares the words "5,1 KB" with the native side's: the time of saving,
# packed, made it 5273 or 5274 bytes, which is "5,1" one minute and "5,2" another. Without the author it is well below.
wb.properties.creator = None
wb.save(out('normal.xlsx'))

c = canvas.Canvas(out('normal.pdf'))
c.drawString(100, 750, 'PDF sinov sahifasi')
c.linkURL(js(51), (100, 700, 300, 720))
c.save()

c = canvas.Canvas(out('parol.pdf'), encrypt=StandardEncryption('1234', canPrint=0))
c.drawString(100, 750, 'Parolli PDF')
c.save()

with open(out('data.json'), 'w') as f:
    json.dump({'a': 1, 'b': [1, 2, {'c': '<img src=x onerror=top.PWNED=60>'}]}, f)

with zipfile.ZipFile(out('arxiv.zip'), 'w') as z:
    z.write(out('evil.docx'), 'ichki/evil.docx')
    z.writestr('readme.txt', 'salom')

# an archive inside an archive (restore tests: a file two levels deep is shown again after the app was stopped)
with zipfile.ZipFile(out('ichma-ich.zip'), 'w') as z:
    z.write(out('arxiv.zip'), 'ich/arxiv.zip')
    z.writestr('boshqa.txt', 'boshqa fayl')

with tarfile.open(out('arxiv.tar'), 'w') as t:
    t.add(out('evil.docx'), 'papka/evil.docx')
    t.add(out('data.json'), 'data.json')
# the same one, ended in the middle of a block: the list is there, and a long message says that something may be missing
with open(out('arxiv.tar'), 'rb') as whole, open(out('arxiv-kesik.tar'), 'wb') as f:
    f.write(whole.read()[:-100])

# an archive with a folder, for the phone (tests/device/places.test.js): what is in it is told apart by a word of its own; "belgi.bin" is nothing that can be shown
with zipfile.ZipFile(out('jildli.zip'), 'w') as z:
    z.writestr('xatlar/xat.txt', 'Jild ichidagi xat')
    z.writestr('xatlar/belgi.bin', bytes(range(256)) * 8)
    z.writestr('hisob.txt', 'Jilddan tashqaridagi hisob')

# --- a video, the same as .ts, one whose end is missing, and a sound
make_media.write_all(out)

# --- files for the find-in-document tests
d = docx.Document()
d.add_paragraph('Toshkent shahri hokimligi qarori')
par = d.add_paragraph()                                   # one word split over two runs, as Word often stores it
par.add_run('Hiso').bold = True
par.add_run('bot 2026-yil uchun')
d.add_paragraph('Yangi alifbo: Özbekiston şaharlari va çöllari')
d.add_paragraph('Eski alifbo: Oʻzbekiston shaharlari va choʻllari')
for i in range(1, 61):
    d.add_paragraph('Band %d. Tomonlar oʻz majburiyatlarini bajaradi.' % i)
d.add_paragraph('Yakuniy kelishuv imzolandi. Kelishuv ikki nusxada.')
t = d.add_table(rows=2, cols=2)
t.cell(0, 0).text, t.cell(0, 1).text, t.cell(1, 0).text, t.cell(1, 1).text = 'Viloyat', 'Reja', 'Navoiy', 'kelishuv'
d.save(out('qidiruv.docx'))

c = canvas.Canvas(out('qidiruv.pdf'))
c.setFont('Helvetica', 14)
c.drawString(72, 760, 'Shartnoma matni: birinchi sahifa')
c.drawString(72, 730, 'Tomonlar shahar markazida uchrashdi')
c.showPage()
c.setFont('Helvetica', 14)
c.drawString(72, 760, 'Ikkinchi sahifa. Bu yerda izlangan narsa yozilmagan.')
c.showPage()
c.setFont('Helvetica', 14)
c.drawString(72, 760, 'Uchinchi sahifa: yakuniy kelishuv imzolandi')
c.drawString(72, 400, 'Kelishuv ikki nusxada tuzildi')
c.drawString(72, 370, 'Shahar hokimi')
c.save()

c = canvas.Canvas(out('kitob.pdf'))                        # a book: most of its pages are far from the screen
for i in range(300):
    c.drawString(72, 760, f'{i + 1}-sahifa'); c.showPage()
c.save()

c = canvas.Canvas(out('skaner.pdf'))                       # a "scan": a drawing only, no text
c.rect(72, 600, 300, 120, fill=1)
c.save()

with open(out('qidiruv.txt'), 'w', encoding='utf-8') as f:
    f.write('\n'.join(['Qator %d: oddiy matn' % i for i in range(1, 201)] + ['Oxirgi qator: KELISHUV shu yerda', 'kelishuv yana bir marta']))

# --- a workbook with two long sheets (reading-position tests)
wb = openpyxl.Workbook()
for title in ('Yanvar', 'Fevral'):
    ws = wb.active if title == 'Yanvar' else wb.create_sheet(title)
    ws.title = title
    for r in range(1, 201):
        ws.cell(r, 1, '%s %d-qator' % (title, r))
        ws.cell(r, 2, r * 1000)
wb.save(out('kop-varaq.xlsx'))

# more sheets than a phone shows beside each other, one of them with the longest name Excel allows (31 letters)
wb = openpyxl.Workbook(); wb.remove(wb.active)
for name in ('Yanvar', 'Fevral', 'Birinçi çorak yakunlari (2026)', 'Aprel', 'Hisob-kitob va jami xarajatlar', 'Izoh'):
    wb.create_sheet(name)['A1'] = name
wb.save(out('varaqlar.xlsx'))

# --- big camera-size photos (image viewer tests): a page of text with a red box in the top-left corner
def photo(name, w, h, orientation=None):
    from PIL import Image, ImageDraw
    im = Image.new('RGB', (w, h), (214, 208, 196))
    d = ImageDraw.Draw(im)
    m = w // 12
    d.rectangle([m, m, w - m, h - m], fill=(246, 244, 238))
    y = m + w // 40
    while y < h - m - w // 50:
        d.rectangle([m + w // 30, y, w - m - w // 30, y + w // 160], fill=(40, 40, 40))     # a "line of text"
        y += w // 50
    d.rectangle([m, m, m + w // 8, m + w // 8], outline=(220, 0, 0), width=max(6, w // 300))
    exif = Image.Exif()
    if orientation:
        exif[274] = orientation          # phones store the sensor picture and note how to turn it
    im.save(out(name), 'JPEG', quality=85, exif=exif.tobytes())

photo('foto-katta.jpg', 6000, 4500)              # 27 MP
photo('foto-burilgan.jpg', 6000, 4500, 6)         # stored landscape, shown portrait
with zipfile.ZipFile(out('rasmlar.zip'), 'w') as z:
    z.write(out('foto-burilgan.jpg'), 'foto-burilgan.jpg')

# --- a sheet much wider than a phone screen (zoom floor tests)
wb = openpyxl.Workbook()
ws = wb.active
for c in range(1, 31):
    ws.cell(1, c, 'Ustun %d' % c)
    for r in range(2, 41):
        ws.cell(r, c, r * c)
wb.save(out('keng.xlsx'))


# --- Word reading view (reading.test.js): one synthetic document with every construct that fights a phone screen
def rich_docx():
    from docx.enum.section import WD_ORIENT, WD_SECTION
    from docx.enum.table import WD_TABLE_ALIGNMENT
    from docx.enum.text import WD_ALIGN_PARAGRAPH, WD_TAB_ALIGNMENT, WD_BREAK
    from docx.opc.constants import CONTENT_TYPE as CT
    from docx.opc.packuri import PackURI
    from docx.opc.part import Part
    from docx.oxml import parse_xml
    from docx.shared import Cm, Pt, RGBColor
    from PIL import Image, ImageDraw

    d = docx.Document()
    st = d.styles['Normal']
    st.font.name, st.font.size = 'Times New Roman', Pt(12)
    sec = d.sections[0]
    sec.page_width, sec.page_height = Cm(21), Cm(29.7)
    sec.left_margin = sec.right_margin = Cm(2.5)

    def field(par, instr):             # a PAGE field, as Word stores page numbers
        for kind in ('begin', None, 'end'):
            r = OxmlElement('w:r')
            if kind:
                fc = OxmlElement('w:fldChar'); fc.set(qn('w:fldCharType'), kind); r.append(fc)
            else:
                it = OxmlElement('w:instrText'); it.set(qn('xml:space'), 'preserve'); it.text = instr; r.append(it)
            par._p.append(r)
    hp = sec.header.paragraphs[0]; hp.text = 'HEADERMARK Bitik sinov idorasi — sahifa '; field(hp, ' PAGE ')
    fp = sec.footer.paragraphs[0]; fp.text = 'FOOTERMARK '; field(fp, ' PAGE '); fp.alignment = WD_ALIGN_PARAGRAPH.CENTER

    p = d.add_paragraph('Tuman kommunal xizmatlar bölimiga'); p.paragraph_format.left_indent = Cm(9)      # the addressee block: a huge indent
    p = d.add_paragraph('[F.I.Ş.] tomonidan'); p.alignment = WD_ALIGN_PARAGRAPH.RIGHT
    p = d.add_paragraph(); p.alignment = WD_ALIGN_PARAGRAPH.CENTER
    r = p.add_run('ARIZA'); r.bold = True; r.font.size = Pt(16)
    d.add_heading('1. Umumiy qoidalar', level=1)
    p = d.add_paragraph(); p.alignment = WD_ALIGN_PARAGRAPH.JUSTIFY
    p.add_run('Men yuqorida körsatilgan manzilda yaşayman. ')
    r = p.add_run('Sönggi uç oy davomida '); r.bold = True
    r = p.add_run('issiq suv taminotida '); r.italic = True
    r = p.add_run('uzilişlar kuzatilmoqda'); r.font.color.rgb = RGBColor(0xC0, 0x00, 0x00)
    p.add_run(', şu sababli tölovni qayta hisoblab berişingizni söragan edim. ' * 3)
    fn_par = p
    d.add_heading('1.1. Ilova qilingan hujjatlar', level=2)
    for t in ('Pasport nusxasi', 'Sönggi tölov kvitansiyalari', 'Uy-joy mulkdorlari şirkati malumotnomasi'):
        d.add_paragraph(t, style='List Number')
    for t in ('Birinçi band', 'Ikkinçi band'):
        d.add_paragraph(t, style='List Bullet')
    p = d.add_paragraph('Katta xatboşi çekinişi: bu matn birinçi qatorda juda katta çekiniş bilan boşlanadi va telefon ekranidan çiqib ketmasligi kerak.')
    p.paragraph_format.first_line_indent = Cm(8)
    p = d.add_paragraph('Çapdan katta çekiniş: INDENTMARK bu xatboşi çapdan 12 santimetr surilgan, lekin öqiş rejimida ekranga sigişi kerak.')
    p.paragraph_format.left_indent = Cm(12)
    p = d.add_paragraph('Sana: [SANA]\tImzo: __________'); p.paragraph_format.tab_stops.add_tab_stop(Cm(16), WD_TAB_ALIGNMENT.RIGHT)
    d.add_paragraph('LONGMARK ' + 'Uzunsözbölinmaydigan' * 16 + ' https://example.uz/' + 'a' * 120)
    p = d.add_paragraph('Öngga tekislangan xatboşi: RIGHTMARK'); p.alignment = WD_ALIGN_PARAGRAPH.RIGHT
    p = d.add_paragraph('Örtaga tekislangan xatboşi: CENTERMARK'); p.alignment = WD_ALIGN_PARAGRAPH.CENTER

    # a fixed-width table much wider than the page (12 columns x 3 cm)
    t = d.add_table(rows=4, cols=12); t.style = 'Table Grid'; t.autofit = False; t.alignment = WD_TABLE_ALIGNMENT.LEFT
    for ri, row in enumerate(t.rows):
        for ci, cell in enumerate(row.cells):
            cell.width = Cm(3); cell.text = ('Ustun %d' % (ci + 1)) if ri == 0 else '%d,%d WIDECELL' % (ri, ci)
    tw = t._tbl.tblPr.find(qn('w:tblW'))
    if tw is None:
        tw = OxmlElement('w:tblW'); t._tbl.tblPr.append(tw)
    tw.set(qn('w:w'), str(int(36 / 2.54 * 1440))); tw.set(qn('w:type'), 'dxa')
    d.add_paragraph('Jadvaldan keyingi matn.')
    t = d.add_table(rows=2, cols=3); t.style = 'Table Grid'
    for ci, s in enumerate(('Viloyat', 'Reja', 'Ijro')): t.cell(0, ci).text = s
    for ci, s in enumerate(('Navoiy', '120', '98%')): t.cell(1, ci).text = s

    # a picture wider than a phone (15 cm), and one anchored (floating) picture
    im = Image.new('RGB', (900, 300), (30, 110, 122)); g = ImageDraw.Draw(im)
    g.rectangle([20, 20, 880, 280], outline=(255, 255, 255), width=8)
    buf = io.BytesIO(); im.save(buf, 'PNG'); buf.seek(0)
    d.add_paragraph('Rasm IMGMARK:')
    d.add_picture(buf, width=Cm(15))
    buf.seek(0)
    d.add_paragraph().add_run().add_picture(buf, width=Cm(14))
    inline = d.paragraphs[-1]._p.xpath('.//wp:inline')[0]
    anchor = parse_xml(
        '<wp:anchor xmlns:wp="http://schemas.openxmlformats.org/drawingml/2006/wordprocessingDrawing" distT="0" distB="0" distL="114300" distR="114300" '
        'simplePos="0" relativeHeight="2" behindDoc="0" locked="0" layoutInCell="1" allowOverlap="1"><wp:simplePos x="0" y="0"/>'
        '<wp:positionH relativeFrom="column"><wp:align>left</wp:align></wp:positionH><wp:positionV relativeFrom="paragraph"><wp:posOffset>0</wp:posOffset></wp:positionV>'
        '</wp:anchor>')
    for child in list(inline):
        anchor.append(child)
    sq = OxmlElement('wp:wrapSquare'); sq.set('wrapText', 'bothSides')
    ext = anchor.find(qn('wp:effectExtent'))
    (ext if ext is not None else anchor.find(qn('wp:extent'))).addnext(sq)       # the schema wants the wrap right after the extents
    inline.getparent().replace(inline, anchor)
    d.add_paragraph('Suzib yuruvçi rasm atrofidagi matn. ' * 6)

    # a VML text box (what many older documents and templates contain)
    p = d.add_paragraph()
    p._p.append(parse_xml(
        '<w:r xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main" xmlns:v="urn:schemas-microsoft-com:vml"><w:pict>'
        '<v:shape style="position:absolute;margin-left:300pt;margin-top:0;width:380pt;height:60pt" fillcolor="#EEF5F6"><v:textbox>'
        '<w:txbxContent><w:p><w:r><w:t>TEXTBOXMARK matn qutisi içidagi yozuv</w:t></w:r></w:p></w:txbxContent></v:textbox></v:shape></w:pict></w:r>'))

    # a footnote (python-docx has no API for it: add the part by hand)
    W = 'http://schemas.openxmlformats.org/wordprocessingml/2006/main'
    fxml = ('<w:footnotes xmlns:w="%s"><w:footnote w:type="separator" w:id="-1"><w:p><w:r><w:separator/></w:r></w:p></w:footnote>'
            '<w:footnote w:type="continuationSeparator" w:id="0"><w:p><w:r><w:continuationSeparator/></w:r></w:p></w:footnote>'
            '<w:footnote w:id="1"><w:p><w:r><w:t xml:space="preserve">FOOTNOTEMARK izoh matni.</w:t></w:r></w:p></w:footnote></w:footnotes>' % W)
    fpart = Part(PackURI('/word/footnotes.xml'), 'application/vnd.openxmlformats-officedocument.wordprocessingml.footnotes+xml', fxml.encode(), d.part.package)
    d.part.relate_to(fpart, 'http://schemas.openxmlformats.org/officeDocument/2006/relationships/footnotes')
    fn_par._p.append(parse_xml('<w:r xmlns:w="%s"><w:rPr><w:vertAlign w:val="superscript"/></w:rPr><w:footnoteReference w:id="1"/></w:r>' % W))

    for i in range(1, 21):
        d.add_paragraph('Asosiy matn %d-xatboşi: tomonlar öz majburiyatlarini öz vaqtida bajaradi va hisobot beradi.' % i)

    # a landscape section, then a two-column section
    s2 = d.add_section(WD_SECTION.NEW_PAGE)
    s2.orientation = WD_ORIENT.LANDSCAPE; s2.page_width, s2.page_height = Cm(29.7), Cm(21)
    d.add_paragraph('LANDSCAPEMARK Albom sahifadagi matn. ' * 8)
    s3 = d.add_section(WD_SECTION.NEW_PAGE)
    s3.orientation = WD_ORIENT.PORTRAIT; s3.page_width, s3.page_height = Cm(21), Cm(29.7)
    cols = OxmlElement('w:cols'); cols.set(qn('w:num'), '2'); cols.set(qn('w:space'), '720'); s3._sectPr.append(cols)
    for i in range(1, 9):
        d.add_paragraph('COLUMNMARK %d. Ikki ustunli bölimdagi matn, gazeta kabi terilgan.' % i)
    d.add_paragraph().add_run().add_break(WD_BREAK.PAGE)
    d.add_paragraph('Oxirgi sahifa ENDMARK.')
    d.save(out('oqish.docx'))


def outdent_docx():
    """Text and a table pulled left of the page margin with a negative indent, the way wide tables are often fitted on a
    sheet: the paragraph starts 1.25 cm outside the text area, and so does the table (which is wider than the text area)."""
    from docx.enum.text import WD_ALIGN_PARAGRAPH
    from docx.shared import Cm, Twips
    d = docx.Document()
    sec = d.sections[0]; sec.page_width, sec.page_height = Twips(11906), Twips(16838)
    sec.left_margin, sec.right_margin, sec.top_margin, sec.bottom_margin = Twips(1701), Twips(850), Twips(1134), Twips(1134)
    p = d.add_paragraph('NEGMARK boşlanişi: bu xatboşi sahifa hoşiyasidan çapga çiqarilgan, lekin öqiş körinişida birinçi harflari ekranda turişi kerak. ' * 2)
    p.paragraph_format.left_indent = Twips(-709)
    p = d.add_paragraph('ÖNGMARK holatiga'); p.paragraph_format.left_indent = Twips(-709); p.alignment = WD_ALIGN_PARAGRAPH.RIGHT
    p = d.add_paragraph('Oxiri hoşiyadan öngga çiqqan xatboşi, soʻnggi sözi ENDNEG. ' * 3); p.paragraph_format.right_indent = Twips(-600)
    p = d.add_paragraph('Osma xatboşi HANGMARK: birinçi qatori çapga çiqqan, qolgani içkarida. ' * 2); p.paragraph_format.first_line_indent = Twips(-500)
    widths = (387, 1699, 828, 701, 1123, 1403, 841, 842, 2665)
    t = d.add_table(rows=3, cols=len(widths)); t.style = 'Table Grid'; t.autofit = False
    for ri, row in enumerate(t.rows):
        for ci, cell in enumerate(row.cells):
            cell.width = Twips(widths[ci]); cell.text = ('T%d' % (ci + 1)) if ri == 0 else ('LASTCOL %d' % ri if ci == len(widths) - 1 else '%d.%d' % (ri, ci))
    pr = t._tbl.tblPr
    for tag, attrs in (('w:tblW', {'w:w': '10489', 'w:type': 'dxa'}), ('w:tblInd', {'w:w': '-709', 'w:type': 'dxa'}), ('w:tblLayout', {'w:type': 'fixed'})):
        el = pr.find(qn(tag))
        if el is None:
            el = OxmlElement(tag); pr.append(el)
        for k, v in attrs.items(): el.set(qn(k), v)
    d.add_paragraph('Jadvaldan keyin.')
    d.save(out('manfiy.docx'))


def long_docx():
    """Thousands of paragraphs (mode switch speed, reading place in a long text)."""
    from docx.shared import Pt
    d = docx.Document()
    d.styles['Normal'].font.size = Pt(11)
    for b in range(1, 81):
        d.add_heading('%d-bob' % b, level=1)
        for k in range(1, 51):
            n = (b - 1) * 50 + k
            d.add_paragraph('XB%05d. Bu uzun hujjatning %d-xatboşi: tomonlar kelişuv şartlarini bajaradi, hisobot beradi va natijani tekşiradi.' % (n, n))
    d.save(out('uzun.docx'))


rich_docx()
outdent_docx()
long_docx()

# a broken .docx: a zip with a cut-off document part (the viewer must fall back to its error card)
with zipfile.ZipFile(out('buzuq.docx'), 'w') as z:
    z.writestr('[Content_Types].xml', '<?xml version="1.0"?><Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types"/>')
    z.writestr('word/document.xml', '<w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main"><w:body><w:p><w:r><w:t>yar')

# --- Word 97-2003 binary .doc is not generated (no free writer); the Word-HTML .doc kind is: a lex.uz-like page
with open(out('lex.doc'), 'w', encoding='utf-8') as f:
    f.write('<html xmlns:w="urn:schemas-microsoft-com:office:word"><head><meta charset="utf-8"><style>p.MsoNormal{font-size:12.0pt;font-family:"Times New Roman"}'
            'h1{font-size:16pt;text-align:center}</style></head><body><div class="WordSection1"><h1>QONUN</h1>'
            + ''.join('<p class="MsoNormal">%d-modda. LEXMARK%d Fuqarolar öz huquqlaridan foydalanadi va qonunga rioya qiladi.</p>' % (i, i) for i in range(1, 121))
            + '</div></body></html>')

# --- Word-HTML that uses the app's own names (textsize.test.js): the classes of its notes and buttons, its CSS variables for
#     text sizes, an id of one of its elements and the names of its hooks. None of it may change how the document looks,
#     let the document's text follow the phone's font size, or switch a part of the app off.
with open(out('taqlid.doc'), 'w', encoding='utf-8') as f:
    f.write('<html xmlns:w="urn:schemas-microsoft-com:office:word"><head><meta charset="utf-8"><style>'
            'p.MsoNormal{font-size:12pt}.mine{font-size:var(--sp20,11px)}.wide{width:calc(100px*var(--x30,1));background:#ddd}'
            'body{--own:19px}.own{font-size:var(--own,5px)}#vTag{font-size:13px}#boshqa{color:#333}</style></head><body>'
            '<p class="MsoNormal">TAQLID oddiy matn</p>'
            '<p class="note" data-t="note">note sinfi</p><p><span class="btn primary" data-t="btn">btn primary</span> <span class="tag" data-t="tag">tag</span></p>'
            '<p style="font-size:var(--sp30,12px)" data-t="style">style ichida --sp30</p>'
            '<p class="mine" data-t="mine">öz qoidasi --sp20</p><div class="wide" data-t="wide">keng</div><p class="own" data-t="own">öz özgaruvçisi</p>'
            '<p id="vTag" data-t="id">ilova id-si</p><p><a href="#vTag" data-t="toApp">ilova id-siga</a> <a href="#boshqa" data-t="toOwn">öz id-siga</a></p><p id="boshqa">öz id-si</p>'
            '<p id="bitikTextSizes">bitikTextSizes</p><p id="BitikText">BitikText</p><p id="logErr">logErr</p><p id="BitikAndroid">BitikAndroid</p>'
            + ''.join('<p class="MsoNormal">%d-band. Tomonlar öz majburiyatlarini bajaradi.</p>' % i for i in range(1, 31))
            + '</body></html>')

# --- Word-HTML whose own rules ask in ways that a renaming of the file's names must not break, or try to get at the app's text
#     sizes round it (textsize.test.js): a class asked for by attribute in every way CSS has, a variable declared behind a
#     comment, var() spelt with a comment or an escape in it, the app's names inherited on purpose, a variable of the file's
#     that has one of the app's names, and a length in parts of a container. The file must look as it did in 3.11.0, which
#     knew none of these names, and the same at every font size of the phone.
with open(out('qoida.doc'), 'w', encoding='utf-8') as f:
    f.write('<html xmlns:w="urn:schemas-microsoft-com:office:word"><head><meta charset="utf-8"><style>'
            'p{font-size:10px;margin:0 0 4px}'
            '[class^="Mso"]{font-size:20px}[class~="keep"]{font-size:22px}p[class="exact"]{font-size:24px}[class*="art"]{letter-spacing:3px}'
            '[class$="oxirgi"]{font-size:26px}[class|="til"]{font-size:28px}[class="ikki  soz"]{font-size:30px}[class="KATTA" i]{font-size:32px}'
            # letters of the prefix that the classes are given (bd-): one class of the file has a b in it, none a d- or an -x
            '[class*="b"]{font-size:34px}[class*="d-"]{font-size:35px}[class$="-x"]{font-size:36px}[class^="bd-"]{font-size:37px}'
            'p:not([class]){font-style:italic}p[class]{font-weight:700}[class=""]{font-size:38px}'
            '.x8{/*c*/--pc:23px;font-size:var(--pc,12px)}'
            '.v1{font-size:var(/**/--sp30,12px)}.v2{font-size:\\76 ar(--sp30,12px)}.v3{font-size:VAR( --sp30 , 12px)}'
            '.v4{--q:var(--sp30,12px);font-size:var(--q)}.v5{width:calc(100px * var(--x10,1));background:#ddd}.v6{font:var(--sp30,12px) serif}'
            'body{--sp20:inherit;--sp24:21px}.inh{font-size:var(--sp20,12px)}.own24{font-size:var(--sp24,12px)}'
            '.v7{--sp16:inherit;font-size:var(--sp16,12px)}.v8{--x16:unset;width:calc(50px * var(--x16,1));background:#ddd}'
            '.cq{width:50cqw;background:#eee}@media screen{.m1{font-size:var(--sp30,12px)}}'
            '</style></head><body>'
            '<p class="MsoNormal" data-k="starts">Mso bilan boşlanadi</p><p class="a keep z2" data-k="word">keep sözi bor</p>'
            '<p class="exact" data-k="exact">aynan exact</p><p class="particle" data-k="part">içida art bor</p>'
            '<p class="soz oxirgi" data-k="ends">oxirgi bilan tugaydi</p><p class="til-uz" data-k="dash">til-uz</p>'
            '<p class="ikki  soz" data-k="two">ikki boşliq</p><p class="katta" data-k="case">katta-kiçik harf</p>'
            '<p class="zzz" data-k="none">hec qaysi qoida</p><p class="bob" data-k="letter">b harfi bor</p><p data-k="bare">sinfsiz</p><p class="" data-k="empty">boş sinf</p>'
            '<p class="x8" data-k="x8">izohdan keyingi özgaruvçi</p>'
            '<p class="v1" data-k="v1">izohli var</p><p class="v2" data-k="v2">qoçirilgan var</p><p class="v3" data-k="v3">VAR</p>'
            '<p class="v4" data-k="v4">özgaruvçi orqali</p><p class="v5" data-k="v5">eni</p><p class="v6" data-k="v6">font</p>'
            '<p class="inh" data-k="inh">meros</p><p class="own24" data-k="own24">özining --sp24</p>'
            '<p class="v7" data-k="v7">meros, elementda</p><p class="v8" data-k="v8">unset</p>'
            '<p style="font-size:var(/**/--sp30,12px)" data-k="i1">style: izohli var</p><p style="font-size:\\76 ar(--sp30,12px)" data-k="i2">style: qoçirilgan var</p>'
            '<p style="--sp18:inherit;font-size:var(--sp18,12px)" data-k="i3">style: meros</p>'
            '<p style="--mine:13px;font-size:var(--mine)" data-k="i4">style: öz özgaruvçisi</p>'
            '<p class="cq" data-k="cq">konteyner ölçovi</p><p class="m1" data-k="m1">media</p>'
            + ''.join('<p class="MsoNormal">%d-band. Tomonlar öz majburiyatlarini bajaradi.</p>' % i for i in range(1, 21))
            + '</body></html>')

# --- home page pictures (thumbs.test.js): a first page with a coloured picture, an ordinary deck, a small photo
# stored on its side (EXIF 6, under the size the viewer shows as a plain <img>), an RTF letter
def thumb_samples():
    from PIL import Image, ImageDraw
    from docx.shared import Inches as DIn
    im = Image.new('RGB', (400, 240), (30, 90, 200))
    ImageDraw.Draw(im).rectangle([40, 40, 200, 200], fill=(240, 180, 20))
    buf = io.BytesIO(); im.save(buf, 'PNG'); buf.seek(0)
    d = docx.Document()
    d.add_heading('Muqova sinovi', level=1)
    d.add_paragraph('Birinchi sahifada rasm bor: tanlangan faylning muqovasida u ham körinadi.')
    d.add_picture(buf, width=DIn(4))
    for i in range(1, 30):
        d.add_paragraph('Xatboşi %d. Oddiy matn.' % i)
    d.save(out('muqova.docx'))

    pr = Presentation()
    for k in range(1, 4):
        sl = pr.slides.add_slide(pr.slide_layouts[1])
        sl.shapes.title.text = 'Taqdimot %d-slayd' % k
        sl.placeholders[1].text = 'Bitta band\nIkkinchi band'
    pr.save(out('taqdimot.pptx'))

    w, h = 1200, 900                     # 1.08 MP: shown as it is, not through the worker
    im = Image.new('RGB', (w, h), (214, 208, 196))
    dr = ImageDraw.Draw(im)
    dr.rectangle([60, 60, w - 60, h - 60], fill=(246, 244, 238))
    for y in range(120, h - 120, 30):
        dr.rectangle([100, y, w - 100, y + 8], fill=(40, 40, 40))
    dr.rectangle([60, 60, 260, 260], fill=(220, 0, 0))
    exif = Image.Exif(); exif[274] = 6
    im.save(out('foto-kichik.jpg'), 'JPEG', quality=85, exif=exif.tobytes())

    with open(out('xat.rtf'), 'w', encoding='latin1') as f:
        f.write('{\\rtf1\\ansi {\\b Rasmiy xat}\\par ' + ' '.join('Qator %d: matn.\\par' % i for i in range(1, 60)) + '}')


thumb_samples()

print('samples:', ', '.join(sorted(os.listdir(OUT))))
