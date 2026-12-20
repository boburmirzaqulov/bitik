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

print('samples:', ', '.join(sorted(os.listdir(OUT))))
