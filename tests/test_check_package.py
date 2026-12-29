#!/usr/bin/env python3
"""Tests of tests/check_package.py: does the guard catch what it is there for, and nothing else?

    python3 tests/test_check_package.py <good.apk> <good.aab>     everything (CI runs this right after the build)
    python3 tests/test_check_package.py --fast                    only the tests that need no package and no tools

1. Fast tests call the parsers of the guard directly.
2. Package tests damage a copy of the two good packages in one way each, run the guard on it, and compare which checks
   failed, and why, with what the case expects. EXACTLY the expected checks may fail.

A tampering that did not take effect would make a test worthless, so every build function looks into the finished
package and stops if its change is not there. No case depends on who signed the good packages: the copies are signed
with a throwaway key made here. Everything happens in a temporary folder, nothing is written into the repository.

Needs what the guard needs (git too), bundletool, a JDK (javac, jarsigner) and platforms/android-36 (its android.jar).
Exit code: 0 every expectation held, 1 at least one did not, 2 wrong usage.
"""
import argparse
import concurrent.futures
import hashlib
import io
import os
import pathlib
import re
import shutil
import struct
import subprocess
import sys
import tempfile
import time
import types
import warnings
import xml.etree.ElementTree as ElementTree
import zipfile
import zlib

sys.dont_write_bytecode = True   # importing the guard must not leave a __pycache__ in the repository
sys.path.insert(0, str(pathlib.Path(__file__).resolve().parent))
import check_package as guard   # noqa: E402

GUARD = pathlib.Path(guard.__file__).resolve()
PKG = guard.PACKAGE
APP = 'uz/bitik/muharrir'
CHECKS_APK, CHECKS_BOTH = len(guard.CHECKS), len(guard.CHECKS) + len(guard.AAB_CHECKS)
SOURCE_ROOT, ASSET_ROOT = guard.SOURCE_ROOT, guard.ASSET_ROOT
LATER = 'already reported above'   # what the 2nd, 3rd... check says when the same thing stops it


# ---------------------------------------------------------------------------------------------------------------
# 1. Fast tests
# ---------------------------------------------------------------------------------------------------------------
KOTLIN = r'''package a.b
import android.webkit.JavascriptInterface
/* outer /* nested @JavascriptInterface fun no() */ still } comment */
val s = "text ${ if (x) "a}" else """b{"""  } @JavascriptInterface fun no2() {"
data class NoBody(val f: () -> Unit = { })
class Host @Inject constructor(private val a: Int, val b: () -> Unit = { }) : Base(a), Iface {
  val c = '{'
  val raw = """ { "quoted""""
  @android.webkit.JavascriptInterface
  fun one(x: String = "(") = x
  @JavascriptInterface @Suppress("a", "b") override fun <T : Any> two(t: T) { listOf(1).map { it } }
  class Marker
  inner class In { @JavascriptInterface() public fun `three`() {} }
  companion object { @JavascriptInterface fun four() {} }
  object Named { @JavascriptInterface fun five() {} }
  enum class E { A, B; @JavascriptInterface fun six() {} }
  fun go() { web.addJavascriptInterface(object : Any() { @JavascriptInterface fun seven() {} }, "X"); val k = Host::class.java
     class Local { @JavascriptInterface fun eight() {} } }
  // @JavascriptInterface fun no3()
  @JvmName("other") fun notABridge() {}
  @JavascriptInterface fun one(x: Int) {}
}
interface I { @JavascriptInterface fun nine() }
'''
KOTLIN_METHODS = [
    ('a.b.Host', True, 'one', 9), ('a.b.Host', True, 'two', 11), ('a.b.Host$In', True, 'three', 13), ('a.b.Host$Companion', True, 'four', 14),
    ('a.b.Host$Named', True, 'five', 15), ('a.b.Host$E', True, 'six', 16), ('a.b.Host', False, 'seven', 17), ('a.b.Host', False, 'eight', 18),
    ('a.b.Host', True, 'one', 21), ('a.b.I', True, 'nine', 23)]
JAVA = r'''package a.b;
import android.webkit.*;
class H<T extends Comparable<T>> { char q='"', b='\'', d='{'; String t = """
   } " \""" @JavascriptInterface void no() { """; Class<?> k = H.class;
 @JavascriptInterface @RequiresApi(api = 26) public static synchronized java.util.Map<String, int[]> one(final String a) throws X { new Thread(() -> { }); }
 enum E { A { @JavascriptInterface public void two(){} }; @JavascriptInterface public void three(){} }
 record R(int a) { @JavascriptInterface public int four(){return 1;} }
 void f() { x.add(new Object() { @JavascriptInterface public void five(){} }); }
 @interface An { }
}
'''
JAVA_METHODS = [('a.b.H', True, 'one', 5), ('a.b.H$E', False, 'two', 6), ('a.b.H$E', True, 'three', 6), ('a.b.H$R', True, 'four', 7), ('a.b.H', False, 'five', 8)]
REFUSED = {   # forms the source scan does not understand must stop it: (file name, source) -> the reason it gives
    ('getter.kt', 'class A { @get:JavascriptInterface val x = 1 }'): 'cannot tell which method',
    ('list.kt', 'class A { @[JavascriptInterface Foo] fun x() {} }'): 'cannot tell which method',
    ('extension.kt', 'class A { @JavascriptInterface fun String.x() {} }'): 'cannot tell which method',
    ('field.java', 'class A { @JavascriptInterface int x = f(); }'): 'cannot tell which method',
    ('alias.kt', 'import android.webkit.JavascriptInterface as J\nclass A { @J fun x() {} }'): 'does not follow aliases',
    ('toplevel.kt', '@JavascriptInterface fun x() {}'): 'outside a named class',
    ('brace.kt', 'class A { @JavascriptInterface fun x() {} '): 'brackets do not match',
    # review B1, B3: legitimate Kotlin, but the dex then holds another name or a second copy
    ('jvmname1.kt', 'class A { @JvmName("renamed") @JavascriptInterface fun x() {} }'): 'JavaScript would have to call the other name',
    ('jvmname2.kt', 'class A { @JavascriptInterface @kotlin.jvm.JvmName("renamed") fun x() {} }'): 'JavaScript would have to call the other name',
    ('jvmstatic.kt', 'class A { companion object { @JvmStatic @JavascriptInterface fun x() {} } }'): 'second copy in the outer class',
}


def failure_of(call, *args):
    """The text of the guard's Failed, or None if there was none."""
    try:
        call(*args)
    except guard.Failed as e:
        return ' / '.join(e.problems)
    return None


def equal(got, want):
    assert got == want, 'got %r, expected %r' % (got, want)


def holds(text, part):
    assert text is not None and part in text, 'expected %r in %r' % (part, text)


def fast_sources():
    for source, name, want in ((KOTLIN, 'x.kt', KOTLIN_METHODS), (JAVA, 'x.java', JAVA_METHODS)):
        got = [(m.cls, m.exact, m.name, int(m.where.split(':')[1])) for m in guard.bridge_methods_in(source, name)]
        equal(got, want)


def fast_refused():
    for (name, source), reason in REFUSED.items():
        holds(failure_of(guard.bridge_methods_in, source, name), reason)


def fast_repository():
    assert guard.bridge_methods_in_sources(), 'no bridge method found in the real sources'


TREE = '''N: android=http://schemas.android.com/apk/res/android (line=2)
  E: manifest (line=2)
    A: package="a.b" (Raw: "a.b")
      E: uses-sdk (line=3)
        A: http://schemas.android.com/apk/res/android:minSdkVersion(0x0101020c)=24
      E: application (line=4)
          E: meta-data (line=5)
            A: http://schemas.android.com/apk/res/android:value(0x01010024)="one
            E: service (line=9)
              two" (Raw: "one
            E: service (line=9)
              two")
            A: http://schemas.android.com/apk/res/android:name(0x01010003)="" (Raw: "")
      E: uses-permission (line=6)
        A: http://schemas.android.com/apk/res/android:name(0x01010003)="android.permission.INTERNET" (Raw: "android.permission.INTERNET")
'''


def fast_manifest_text():
    root = guard.manifest_from_xmltree(TREE)
    equal([e.tag for e in root.all()], ['manifest', 'uses-sdk', 'application', 'meta-data', 'uses-permission'])
    data = root.named('application')[0].children[0].attrs
    equal(data, {'android:value': 'one\nE: service (line=9)\n  two', 'android:name': ''})
    holds(failure_of(guard.manifest_from_xmltree, TREE.split('two" (Raw')[0]), 'the aapt2 output ends inside the value')
    holds(failure_of(guard.manifest_from_xmltree, TREE.replace('E: uses-permission', 'X: uses-permission')), 'unknown line')
    holds(failure_of(guard.manifest_from_xmltree, ''), 'could not be read')
    holds(failure_of(guard.manifest_from_xml, '<manifest/>'), 'could not be read')


def fast_misplaced_component():
    # aapt2 would not link this, so only the rule itself can be tested
    xml = '<manifest xmlns:android="%s" package="a.b"><uses-sdk/>%%s<application android:allowBackup="true"/></manifest>' % guard.ANDROID_NS
    equal(guard.flag_problems(guard.manifest_from_xml(xml % '')), [])
    holds(' '.join(guard.flag_problems(guard.manifest_from_xml(xml % '<service android:name="x.y"/>'))), 'unexpected <service> x.y in <manifest>')


START = '<!doctype html>\n<html lang="uz">\n<head>\n<meta charset="utf-8">'
RULES = "default-src 'self'; script-src 'wasm-unsafe-eval'; object-src 'none'; base-uri 'none'; form-action 'none'"
POLICY = '<meta http-equiv="Content-Security-Policy" content="%s">' % RULES
TWICE = 'has the attribute %s twice'
OTHER_START = 'the page does not begin with'

# Pages with a whole, strict policy in them, for which a browser would nevertheless do something else than it seems. Each
# follows from the HTML standard (the part of it is named); Python's html.parser, or an earlier version of the guard, took
# at least some of them for good. (page, a part of what the guard must say)
NOT_AS_IT_SEEMS = {
    # "attribute name state": of two attributes with one name the tokenizer drops the second
    'content twice': (START + POLICY.replace('content="', 'content="default-src * \'unsafe-inline\'" content="'), TWICE % 'content'),
    'http-equiv twice': (START + POLICY.replace('http-equiv', 'http-equiv="x-nothing" http-equiv'), TWICE % 'http-equiv'),
    'the same, in capitals': (START + POLICY.replace('http-equiv', 'HTTP-EQUIV="x-nothing" http-equiv'), TWICE % 'http-equiv'),
    'twice in another tag': (START + POLICY + '<script src="a.js" src="b.js"></script>', '<script> ' + TWICE % 'src'),
    # "keywords and enumerated attributes": the value has no blanks around it
    'a blank in the value of http-equiv': (START + POLICY.replace('"Content-S', '" Content-S'), '0 Content-Security-Policy tags'),
    # insertion mode "in head": only TAB, LF, FF, CR and SPACE are blanks; any other text ends the head
    'a no-break space before the tag': (START + '\xa0' + POLICY, OTHER_START),
    'a vertical tab before the tag': (START + '\x0b' + POLICY, OTHER_START),
    'a NUL before the tag': (START + '\0' + POLICY, OTHER_START),
    # the same: these end tags count as "anything else" and end the head
    '</br> before the tag': (START + '</br>' + POLICY, OTHER_START),
    '</body> before the tag': (START + '</body>' + POLICY, OTHER_START),
    '</html> before the tag': (START + '</html>' + POLICY, OTHER_START),
    'an element of the body before the tag': (START + '<div hidden></div>' + POLICY, OTHER_START),
    '<svg> before the tag': (START + '<svg></svg>' + POLICY, OTHER_START),
    # "parsing elements that contain only text": these are no void elements, so "/" is ignored and what follows is their text (or inert content)
    '<style/> before the tag': (START + '<style/>' + POLICY + '</style>', OTHER_START),
    '<title/> before the tag': (START + '<title/>' + POLICY + '</title>', OTHER_START),
    '<noscript/> before the tag': (START + '<noscript/>' + POLICY + '</noscript>', OTHER_START),
    '<template/> before the tag': (START + '<template/>' + POLICY + '</template>', OTHER_START),
    'a nested <template>': (START + '<template><template></template>' + POLICY + '</template>', OTHER_START),
    # "markup declaration open state": outside <svg> and <math> a CDATA section is a comment that ends at the first ">"
    'a script in CDATA, before the tag': (START + '<![CDATA[><script>1</script>]]>' + POLICY, OTHER_START),
    # "comment start state" and "comment end bang state": "<!-->" and "--!>" end a comment
    'a script after <!-->': (START + '<!--><script>1</script>-->' + POLICY, OTHER_START),
    'a script after --!>': (START + '<!-- --!><script>1</script><!-- -->' + POLICY, OTHER_START),
    # "tag name state" and "attribute value (unquoted) state": a NUL, or a blank that is none, is part of the name or of the value
    'a NUL in the tag': (START + POLICY.replace('<meta ', '<meta\0 '), OTHER_START),
    'a no-break space between attributes': (START + POLICY.replace('"Content-Security-Policy" ', 'Content-Security-Policy\xa0'), OTHER_START),
    # CSP, "parse a serialized CSP": directives are split at ASCII blanks, so this is an unknown directive and script-src is missing
    'a no-break space in the policy': (START + POLICY.replace('script-src ', 'script-src\xa0'), 'a browser may split it differently'),
}


def fast_pages():
    problems = lambda text: ' / '.join(guard.page_problems(text, set()))
    for good in (START + POLICY + '</head><body><p>x</p></body></html>', START.replace('\n<head>\n', '<head>') + POLICY + '<title>T</title>'):
        equal(problems(good), '')
    for name, (text, part) in NOT_AS_IT_SEEMS.items():
        assert part in problems(text), '%s: expected %r in %r' % (name, part, problems(text))
    holds(problems(START + '<!-- %s -->' % POLICY), '0 Content-Security-Policy tags')
    holds(problems(START + POLICY + POLICY), '2 Content-Security-Policy tags')


def python_blocks():
    """The two Python blocks of "build.sh --assets": the first makes editor.html, the second adds the policies."""
    script = (guard.REPO / guard.BUILD_SCRIPT).read_text(encoding='utf-8')
    blocks = re.findall(r"<<'PY'\n(.*?)\nPY\n", script, re.S)
    # the comments go out after the pages are made and stamped, before the policy, of our own scripts and pages and of nothing else
    step = re.findall(r'(?m)^python3 %s ((?:.*\\\n)*.*)$' % re.escape(guard.BLANKER), script)
    equal([sorted(s.replace('\\\n', ' ').split()) for s in step], [sorted('assets/' + name for name in guard.OWN_ASSETS)])
    order = [script.index(s) for s in ('sed -i.bak', blocks[0], 'python3 ' + guard.BLANKER, blocks[1])]
    equal(order, sorted(order))
    equal([('web/editor-src.html' in b, 'Content-Security-Policy' in b) for b in blocks], [(True, False), (False, True)])
    # what is copied, joined and stamped around them
    part = script[:script.index('echo "assets ready"')]
    copied = {guard.SOURCE_ROOT + name for name in re.findall(r'(?<![\w/])web/[\w.-]+', part)}
    equal(copied, {source for sources in guard.OWN_ASSETS.values() for source in sources} | {guard.FONT_SOURCE.rstrip('/')})
    stamped = re.findall(r'(?m)^sed .*__VERSION__\S* (.*)$', part)
    equal([line.split() for line in stamped], [['assets/' + name for name in guard.STAMPED]])
    return blocks


def fast_asset_sources():
    # Our pages are made here a second time, by build.sh's own two blocks, so that what the guard reproduces cannot drift.
    blocks, scripts, saved = python_blocks(), {*guard.OWN_ASSETS, *guard.read_lock(), 'x/.hidden.js'}, guard.REPO
    real = saved / guard.SOURCE_ROOT
    try:
        for ends in ('\n', '\r\n', '\r'):   # the first block reads text, so it takes every kind of line end
            with tempfile.TemporaryDirectory() as temp:
                guard.REPO, build = pathlib.Path(temp) / 'repo', pathlib.Path(temp) / 'build'
                sources = guard.REPO / guard.SOURCE_ROOT
                sources.mkdir(parents=True)
                shutil.copytree(real / 'web', sources / 'web')
                text = (real / 'web/editor-src.html').read_text(encoding='utf-8')
                for folder in (sources, build):
                    (folder / 'web').mkdir(parents=True, exist_ok=True)
                    (folder / 'web/editor-src.html').write_bytes(text.replace('\n', ends).encode('utf-8'))
                for name in scripts:
                    (build / 'assets' / name).parent.mkdir(parents=True, exist_ok=True)
                    (build / 'assets' / name).write_bytes(b'')
                (build / 'assets/index.html').write_bytes((real / 'web/index.html').read_bytes())
                shutil.copy(real / 'web/licenses.html', build / 'assets')
                for name in set(guard.OWN_ASSETS) - set(guard.PAGES):
                    whole = b''.join((sources / s[len(guard.SOURCE_ROOT):]).read_bytes() for s in guard.OWN_ASSETS[name])
                    (build / 'assets' / name).write_bytes(whole.replace(b'__VERSION__', b'1.2.3') if name in guard.STAMPED else whole)
                blank = [sys.executable, str(saved / guard.BLANKER), *('assets/' + name for name in guard.OWN_ASSETS)]
                for command in ([sys.executable, '-c', blocks[0]], blank, [sys.executable, '-c', blocks[1]]):
                    subprocess.run(command, cwd=build, check=True, stdout=subprocess.DEVNULL)
                for name in set(guard.OWN_ASSETS) - set(guard.PAGES):
                    equal(guard.difference((build / 'assets' / name).read_bytes(), guard.own_asset(name, '1.2.3', scripts)), None)
                for name in guard.PAGES:
                    made = (build / 'assets' / name).read_bytes()
                    equal(made.count(b'http-equiv="Content-Security-Policy"'), 1)
                    equal(guard.difference(made, guard.own_asset(name, '1.2.3', scripts)), None)
                    equal(guard.page_problems(made.decode('utf-8'), scripts), [])
    finally:
        guard.REPO = saved


def fast_policy_refused():
    # where build.sh stops, the guard must not go on with a page that has no policy, or half of one
    page, scripts = '<meta charset="utf-8"><script>1</script>', {'a.js', 'worker.js'}
    make = lambda text, names: failure_of(guard.page_with_policy, text, names, 'x.html')
    equal(make(page, scripts), None)
    holds(make(page, set()), 'no scripts are known')
    holds(make(page, {'a.js'}), 'no scripts are known')
    holds(make(page + '\r', scripts), 'build.sh refuses')
    holds(make(page + '<script type="module">2</script>', scripts), 'build.sh refuses')
    holds(make('<script>1</script>', scripts), 'it has no <meta charset')


def fast_difference():
    page = b'<head>\n<meta charset="utf-8">%s<p>x\n' % POLICY.encode()
    equal(guard.difference(page, page), None)
    holds(guard.difference(page.replace(b"object-src 'none'", b"object-src 'self'"), page), 'in the CSP tag')
    holds(guard.difference(page.replace(b'<p>', b'<b>'), page), 'in line 2')
    for data, where in ((page + b' ', 'line 3'), (page[:-1], 'line 2'), (b'', 'line 1')):
        holds(guard.difference(data, page), where)


def fast_lock():
    line = '0' * 64 + '  '
    equal(guard.parse_lock('# x\n%sa/b.js\n%sc d.js\n' % (line, line)), {'a/b.js': '0' * 64, 'c d.js': '0' * 64})
    for text, why in {
        '': 'lists no file', '# only this\n': 'lists no file', line + './a.js\n': 'line 1 does not name the file as the package does',
        line + 'a//b.js\n': 'as the package does', line + 'a\\b.js\n': 'as the package does', line + 'a/../b.js\n': 'as the package does',
        line + 'b.js\n' + line + 'B.js\n': 'line 2 is not in order: B.js must stand before b.js', line + 'a\n' + line + 'a\n': 'names a a second time',
        line + 'a.js\r\n': 'carriage return', line + ' a.js\n': 'is not "sha256  path"', line.replace('  ', '\t') + 'a\n': 'is not "sha256  path"',
        line.replace('0', 'A') + 'a\n': 'is not "sha256  path"', '\ufeff' + line + 'a\n': 'is not "sha256  path"', line + 'safe.js\n': 'files of our own',
        line + 'fonts/a.woff2\n': 'files of our own',
    }.items():
        holds(failure_of(guard.parse_lock, text), why)


def fast_names():
    bad = ['kotlin/a.kotlin_builtins', 'META-INF/a.kotlin_module', 'META-INF/androidx.core.version', 'DebugProbesKt.bin', 'assets/payload.dex',
           'assets/Plugin.APK', 'META-INF/x.jar', 'assets/x.aar', 'assets/bin/libfoo.so.1', 'assets/libfoo.so', 'lib/x86/run', 'assets/a.jks',
           'assets/keystore.properties', 'upload.bks', 'assets/key.der', 'assets/parol.txt', 'res/raw/upload.p12']
    for name in bad:
        assert guard.leftover_problems(['classes.dex', name]), name + ' was accepted'
    equal(guard.leftover_problems(['classes.dex', 'classes12.dex', 'assets/monkey.js', 'assets/pdfjs/standard_fonts/FoxitFixed.pfb',
                                   'META-INF/services/kotlinx.coroutines.X', 'assets/so.txt']), [])


def fast_once_and_timeouts():
    calls = []

    class Holder:
        @guard.once
        def broken(self):
            calls.append(1)
            raise guard.Failed('the cause')
    holder = Holder()
    holds(failure_of(lambda: holder.broken), 'the cause')
    holds(failure_of(lambda: holder.broken), LATER)
    equal(len(calls), 1)
    # a tool that never finished says nothing about the package, so the guard must not talk about alignment then
    data = io.BytesIO()
    with zipfile.ZipFile(data, 'w') as z:
        for name in ['resources.arsc'] + ['assets/x' + s for s in guard.STORED_SUFFIXES]:
            z.writestr(name, b'x')
    package = types.SimpleNamespace(apk='x', apk_zip=zipfile.ZipFile(data))
    saved = guard.run, guard.build_tool, guard.TOOL_TIMEOUT
    try:
        guard.TOOL_TIMEOUT = 0.2
        guard.build_tool = lambda name: sys.executable
        real = guard.run
        guard.run = lambda command: real([sys.executable, '-c', 'import time; time.sleep(20)'])
        text = failure_of(guard.check_storage, package)
        holds(text, 'did not finish')
        assert 'multiple of 4' not in text, text
        guard.TOOL_TIMEOUT = 60
        guard.run = lambda command: real([sys.executable, '-c', 'raise SystemExit(1)'])
        holds(failure_of(guard.check_storage, package), 'multiple of 4')
    finally:
        guard.run, guard.build_tool, guard.TOOL_TIMEOUT = saved


FAST = [
    ('bridge methods of Java and Kotlin sources', fast_sources),
    ('source forms that must be refused (review B1, B3)', fast_refused),
    ('bridge methods of the real sources', fast_repository),
    ('aapt2 text: line breaks in values, unknown lines (review K4)', fast_manifest_text),
    ('a component outside <application>', fast_misplaced_component),
    ('%d pages that a browser reads differently (review W1)' % len(NOT_AS_IT_SEEMS), fast_pages),
    ('our pages, policy included, are made as build.sh makes them', fast_asset_sources),
    ('a policy that build.sh would not make', fast_policy_refused),
    ('where a file differs', fast_difference),
    ('lock file: every wrong form is named (review N5)', fast_lock),
    ('names that must not be in a package (review C1, C3)', fast_names),
    ('a failure is worked out once; a timeout is not misalignment', fast_once_and_timeouts),
]


# ---------------------------------------------------------------------------------------------------------------
# 2. Package tests: the workshop
# ---------------------------------------------------------------------------------------------------------------
def place(name):
    """The cases below say "assets/..." and "web/...": where that is today, if the web app was moved."""
    for prefix in ('base/', 'base/root/', ''):
        if name.startswith(prefix + 'assets/'):
            return prefix + ASSET_ROOT + name[len(prefix + 'assets/'):]
    return name


def source_place(name):
    return SOURCE_ROOT + name if name.startswith('web/') else name


def tool(*command, ok=True, **options):
    done = subprocess.run([str(c) for c in command], stdout=subprocess.PIPE, stderr=subprocess.PIPE, timeout=300, **options)
    if ok and done.returncode:
        raise AssertionError('%s failed: %s' % (os.path.basename(str(command[0])), (done.stderr + done.stdout).decode('utf-8', 'replace')[-600:]))
    return done


ANDROID = '{%s}' % guard.ANDROID_NS
PASSWORD = 'throwaway'
# names of libraries that do not exist, so that these cases stay valid when real ones are allowed one day
STARTUP, INSTALLER = 'com.lib.startup.InitializationProvider', 'com.lib.InstallReceiver'
STARTUP_XML = ('<provider android:name="%s" android:exported="false" android:authorities="%s.startup">'
               '<meta-data android:name="com.lib.First" android:value="startup"/>%%s</provider>' % (STARTUP, PKG))
INSTALLER_XML = '<receiver android:name="%s" android:exported="true"%%s/>' % INSTALLER
DUMP = ' android:permission="android.permission.DUMP"'
ALLOW_STARTUP = '''
COMPONENTS[('provider', %r)] = {'android:exported': 'false', 'android:authorities': '%s.startup', 'children': ['meta-data com.lib.First']}
COMPONENTS[('receiver', %r)] = {'android:exported': 'true', 'android:permission': 'android.permission.DUMP', 'children': []}
''' % (STARTUP, PKG, INSTALLER)


class Workshop:
    def __init__(self, temp, apk, aab):
        self.temp, self.good_apk, self.good_aab = pathlib.Path(temp), apk, aab
        self.count = 0
        self.keys = {name: self.new_key(name) for name in ('first', 'second')}
        with zipfile.ZipFile(apk) as z:
            self.entries = z.namelist()
            self.dex = {n: z.read(n) for n in self.entries if re.match(r'classes\d*\.dex$', n)}
        assert self.dex, 'no dex in ' + apk
        self.font = next(n for n in self.entries if n.endswith('.woff2'))
        self.repository = self.clean_repository()
        # the manifest as text, from the bundle: so the tests follow the app when it changes
        text = tool(*guard.bundletool(), 'dump', 'manifest', '--bundle=' + aab).stdout.decode('utf-8')
        # the resources are not here when it is linked again, and no check looks at where these point
        self.manifest_text = re.sub(r'"@(?!android:)[^"/]+/[^"]+"', '"@android:style/Theme"', text)
        self.version = re.search(r'android:versionName="([^"]+)"', text).group(1)
        self.unlinkable = set()
        self.same_binary, self.same_proto, self.same_tree = self.link(lambda root: None)
        # both copies are re-signed with one key: the starting point of every case
        self.apk = self.build_apk()
        self.aab = self.build_aab()

    def folder(self):
        return pathlib.Path(tempfile.mkdtemp(dir=self.temp))

    def new_key(self, name):
        path = self.temp / (name + '.p12')
        common = ['-keystore', path, '-storetype', 'PKCS12', '-storepass', PASSWORD, '-alias', 'a']
        tool(guard.java_tool('keytool'), '-genkeypair', *common, '-keyalg', 'RSA', '-keysize', '2048', '-validity', '99', '-dname', 'CN=Throwaway ' + name)
        certificate = tool(guard.java_tool('keytool'), '-exportcert', *common).stdout
        return path, hashlib.sha256(certificate).hexdigest()   # not read by way of the guard

    # -- packages
    def repack(self, source, target, change=None, add=None, drop=(), method=None, stored=()):
        """Copies a package with changes, and returns what must be found in the finished one."""
        change, add, method = ({place(n): v for n, v in (d or {}).items()} for d in (change, add, method))
        drop, wanted = [place(n) for n in drop], {}
        with zipfile.ZipFile(source) as old, zipfile.ZipFile(target, 'w') as new:
            names = old.namelist()
            for name in [*change, *drop, *method]:
                assert name in names, 'cannot tamper with %s: it is not in the package' % name
            for info in old.infolist():
                name = info.filename
                if name in drop or re.match(r'META-INF/[^/]+\.(SF|RSA|DSA|EC|MF)$', name):
                    continue
                data = old.read(name)
                if name in change:
                    before, data = data, change[name](data) if callable(change[name]) else change[name]
                    assert data != before, 'the change of %s changed nothing' % name
                    wanted[name] = data
                how = method.get(name, info.compress_type)
                assert name not in method or how != info.compress_type, name + ' was stored that way already'
                new.writestr(name, data, how)
            for name, data in add.items():
                assert name not in names, name + ' is in the package already'
                new.writestr(name, data, zipfile.ZIP_STORED if name in map(place, stored) else zipfile.ZIP_DEFLATED)
                wanted[name] = data
        return wanted, drop, method

    @staticmethod
    def verify(path, wanted, drop, method):
        with zipfile.ZipFile(path) as z:
            names = z.namelist()
            for name, data in wanted.items():
                assert z.read(name) == data, 'the tampering of %s is not in the finished package' % name
            assert not set(drop) & set(names), 'a dropped file is still in the finished package'
            for name, how in method.items():
                assert z.getinfo(name).compress_type == how, 'the finished package stores %s as before' % name

    def build_apk(self, key='first', aligned=True, **changes):
        folder = self.folder()
        raw, done = folder / 'raw.apk', folder / 'app.apk'
        what = self.repack(self.good_apk, raw, **changes)
        if aligned:
            tool(guard.build_tool('zipalign'), '-f', '4', raw, done)
        else:
            shutil.copy(raw, done)
        if key:
            tool(guard.build_tool('apksigner'), 'sign', '--v1-signing-enabled', 'false', '--ks', self.keys[key][0], '--ks-pass', 'pass:' + PASSWORD,
                 *([] if aligned else ['--alignment-preserved', 'true']), done)
        else:
            assert tool(guard.build_tool('apksigner'), 'verify', done, ok=False).returncode, 'the APK should be unsigned'
        self.verify(done, *what)
        assert aligned or tool(guard.build_tool('zipalign'), '-c', '4', done, ok=False).returncode, 'the package is aligned by chance'
        raw.unlink()
        return str(done)

    def build_aab(self, key='first', **changes):
        done = self.folder() / 'app.aab'
        what = self.repack(self.good_aab, done, **changes)
        if key:
            tool(guard.java_tool('jarsigner'), '-keystore', self.keys[key][0], '-storepass', PASSWORD, done, 'a')
        with zipfile.ZipFile(done) as z:
            assert bool(key) == any(re.match(r'META-INF/[^/]+\.SF$', n) for n in z.namelist()), 'signed or not: not as wanted'
        self.verify(done, *what)
        return str(done)

    def after_signing(self, source, change=None, add=None):
        """The signature files stay as they are, so they no longer fit."""
        done = self.folder() / os.path.basename(source)
        change, add = ({place(n): v for n, v in (d or {}).items()} for d in (change, add))
        with zipfile.ZipFile(source) as old, zipfile.ZipFile(done, 'w') as new:
            for info in old.infolist():
                data = old.read(info.filename)
                new.writestr(info.filename, change[info.filename](data) if info.filename in change else data, info.compress_type)
            for name, data in add.items():
                new.writestr(zipfile.ZipInfo(name), data)   # as ZipInfo: data is kept even if the name ends in "/"
        if source.endswith('.apk'):   # aligned again, so that only the signature is wrong
            loose = done.with_suffix('.raw')
            done.rename(loose)
            tool(guard.build_tool('zipalign'), '-f', '4', loose, done)
        with zipfile.ZipFile(source) as old, zipfile.ZipFile(done) as new:
            assert change or add
            assert all(old.read(n) != new.read(n) for n in change) and all(n not in old.namelist() and new.read(n) == data for n, data in add.items())
        return str(done)

    def flipped(self):
        """One bit of a stored file is different."""
        done = self.folder() / 'app.apk'
        data = bytearray(pathlib.Path(self.apk).read_bytes())
        with zipfile.ZipFile(self.apk) as z:
            info = z.getinfo(self.font)
        start = info.header_offset + 30 + sum(struct.unpack_from('<HH', data, info.header_offset + 26))
        data[start + 100] ^= 1
        done.write_bytes(data)
        try:
            zipfile.ZipFile(done).read(self.font)
        except zipfile.BadZipFile:
            return str(done)
        raise AssertionError('the flipped bit is not in ' + self.font)

    def doubled(self):
        done = self.folder() / 'app.apk'
        shutil.copy(self.apk, done)
        with zipfile.ZipFile(done, 'a') as z:
            z.writestr('classes.dex', b'another')
            assert z.namelist().count('classes.dex') == 2
        return str(done)

    # -- manifests
    def link(self, edit, more=(), fewer=()):
        """The manifest of the good bundle, changed by edit(root), in both binary forms: for an APK and for an AAB.

        `more`/`fewer`: texts that must occur more/less often in both than in the unchanged one."""
        folder = self.folder()
        root = ElementTree.fromstring(self.manifest_text.strip())
        edit(root)
        apk, proto = folder / 'linked.apk', folder / 'proto.apk'
        jar = guard.android_home() / 'platforms' / ('android-' + guard.TARGET_SDK) / 'android.jar'
        assert jar.is_file(), 'not installed: %s' % jar
        for attempt in range(2):
            for e in root.iter():
                for name in self.unlinkable:
                    e.attrib.pop(ANDROID + name, None)
            (folder / 'AndroidManifest.xml').write_bytes(ElementTree.tostring(root, encoding='utf-8'))
            done = tool(guard.build_tool('aapt2'), 'link', '-I', jar, '--manifest', folder / 'AndroidManifest.xml', '-o', apk, ok=bool(attempt))
            if not done.returncode:
                break
            # bundletool prints flags and enums as numbers (launchMode="2"), which aapt2 does not read back. The guard
            # does not look at those attributes, so leave them out, after making sure that it really does not.
            found = set(re.findall(r"error: '(?:0x)?[0-9a-f]+' is incompatible with attribute (\w+)", done.stderr.decode('utf-8', 'replace')))
            looked_at = {a.split(':')[-1] for a in [*guard.REACH_ATTRS, *guard.APPLICATION_ATTRS, *guard.APPLICATION_CLASSES]}
            assert found and not found & looked_at, 'aapt2 link: ' + done.stderr.decode('utf-8', 'replace')[-600:]
            self.unlinkable |= found
        tool(guard.build_tool('aapt2'), 'convert', '--output-format', 'proto', '-o', proto, apk)
        trees, binaries = [], []
        for path in (apk, proto):
            trees.append(tool(guard.build_tool('aapt2'), 'dump', 'xmltree', '--file', 'AndroidManifest.xml', path).stdout.decode('utf-8'))
            with zipfile.ZipFile(path) as z:
                binaries.append(z.read('AndroidManifest.xml'))
        if more or fewer:
            for tree, same in zip(trees, self.same_tree):
                for text in more:
                    assert tree.count(text) > same.count(text), '%r did not get into the manifest' % text
                for text in fewer:
                    assert tree.count(text) < same.count(text), '%r is still in the manifest' % text
        return binaries[0], binaries[1], trees

    def with_manifest(self, edit, more=(), fewer=(), aab=True, dex=None):
        """An APK, and an AAB if wanted, with a changed manifest (and one more dex file)."""
        assert more or fewer, 'say how to recognise the change'
        binary, proto, _ = self.link(edit, more, fewer)
        extra = {self.next_dex(): dex} if dex else {}
        packages = [self.build_apk(change={'AndroidManifest.xml': binary}, add=extra)]
        if aab:
            packages.append(self.build_aab(change={'base/manifest/AndroidManifest.xml': proto}, add={'base/dex/' + n: d for n, d in extra.items()}))
        return packages

    # -- code
    def next_dex(self):
        return 'classes%d.dex' % (len(self.dex) + 1)

    def is_dex(self, data):
        path = self.folder() / 'classes.dex'
        path.write_bytes(data)
        return tool(guard.build_tool('dexdump'), path, ok=False).returncode == 0

    def rename(self, raw, old, new):
        """Renames one string of a dex, as R8 or Kotlin would have named it, and repairs the checksums."""
        old, new = old.encode(), new.encode()
        entry = lambda s: bytes([len(s)]) + s + b'\0'
        assert len(old) == len(new) < 128 and raw.count(entry(old)) == 1 and raw.count(entry(new)) == 0, 'cannot rename %r' % old
        data = bytearray(raw.replace(entry(old), entry(new)))
        data[12:32] = hashlib.sha1(data[32:]).digest()
        data[8:12] = struct.pack('<I', zlib.adler32(bytes(data[12:])))
        return bytes(data)

    def renamed(self, old):
        """-> ({dex file: new bytes}, the new name). The strings of a dex are sorted, so not every new name fits."""
        for name, raw in self.dex.items():
            if raw.count(bytes([len(old)]) + old.encode() + b'\0') != 1:
                continue
            at = len(old) - (2 if old.endswith(';') else 1)
            for step in (1, -1, 2, -2, 3, -3):
                new = old[:at] + chr(ord(old[at]) + step) + old[at + 1:]
                if new[at].isalnum() and new.encode() not in raw:
                    data = self.rename(raw, old, new)
                    if self.is_dex(data):
                        return {name: data}, new
        raise AssertionError('found no way to rename %r in the dex' % old)

    def renamed_method(self):
        for method in guard.bridge_methods_in_sources():
            try:
                return method.name, *self.renamed(method.name)
            except AssertionError:
                continue
        raise AssertionError('no bridge method could be renamed')

    def compile(self, sources):
        """A small dex from Java sources: {'com/lib/A.java': '...'}. There is no Kotlin compiler here, so what Kotlin
        would produce is written in Java, or renamed afterwards."""
        folder = self.folder()
        stub = {'android/webkit/JavascriptInterface.java': 'package android.webkit; import java.lang.annotation.*;'
                '@Retention(RetentionPolicy.RUNTIME) @Target(ElementType.METHOD) public @interface JavascriptInterface {}'}
        for name, text in {**stub, **sources}.items():
            (folder / 'src' / name).parent.mkdir(parents=True, exist_ok=True)
            (folder / 'src' / name).write_text(text, encoding='utf-8')
        tool(guard.java_tool('javac'), '-Xlint:-options', '--release', '11', '-d', folder / 'out', *(folder / 'src' / n for n in [*stub, *sources]))
        classes = [folder / 'out' / n.replace('.java', '.class') for n in sources]
        tool(guard.build_tool('d8'), '--min-api', '24', '--output', folder, *classes)
        return (folder / 'classes.dex').read_bytes()

    # -- guards and tools
    def clean_repository(self):
        """Every file of the repository that the guard reads or asks git about, as it lies here, in one commit."""
        root = self.folder() / 'repository'
        names = guard.git('ls-files', '-z', '--', *guard.RELEASE_SOURCES, '.gitattributes', '.gitignore')
        for name in names:
            if (guard.REPO / name).is_file():   # one that was deleted here is deleted there
                (root / name).parent.mkdir(parents=True, exist_ok=True)
                shutil.copy(guard.REPO / name, root / name)
        assert (root / guard.ASSET_LOCK).is_file() and (root / guard.BUILD_SCRIPT).is_file(), 'the copy of the repository is not whole'
        self.git(root, 'init', '-q')
        self.git(root, 'add', '-A')
        self.git(root, 'commit', '-q', '-m', 'all')
        return root

    @staticmethod
    def git(root, *arguments):
        environment = {k: v for k, v in os.environ.items() if not k.startswith('GIT_')}
        return tool('git', '-C', root, '-c', 'user.name=Test', '-c', 'user.email=test@example.com', '-c', 'commit.gpgsign=false', *arguments,
                    env=environment).stdout.decode('utf-8')

    def other_guard(self, allow='', sources=None, files=None, then=()):
        """The guard in a clean copy of the repository: with more in its allow-lists, other app sources, or other files (path:
        new content, a change, or None to delete it). Only the guard's own copy is committed; `then` is a git command to end with."""
        root = self.folder() / 'repository'
        shutil.copytree(self.repository, root)
        text = GUARD.read_text(encoding='utf-8')
        assert text.count('\nTHIS = ') == 1
        (root / 'tests' / GUARD.name).write_text(text.replace('\nTHIS = ', '\n%s\nTHIS = ' % allow), encoding='utf-8')
        # the guard counts itself among the sources of a release: its changed copy is committed, the rest below is not
        self.git(root, 'add', 'tests/' + GUARD.name)
        self.git(root, 'commit', '-q', '--allow-empty', '-m', 'the guard under test')
        for name, change in [*(('app/src/main/' + n, c) for n, c in (sources or {}).items()), *(files or {}).items()]:
            path = root / source_place(name)
            if change is None:
                path.unlink()
                continue
            before = path.read_bytes() if path.exists() else b''
            after = change(before.decode('utf-8')) if callable(change) else change
            after = after.encode('utf-8') if isinstance(after, str) else after
            assert after != before or not path.exists(), 'the sources did not change'
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_bytes(after)
        if then:
            self.git(root, *then)
        return root / 'tests' / GUARD.name

    def sdk(self, **fakes):
        """An SDK without bundletool, in which some tools are replaced by shell scripts."""
        root = self.folder()
        real, tools = pathlib.Path(guard.build_tool('aapt2')).parent, root / 'build-tools' / guard.BUILD_TOOLS
        tools.mkdir(parents=True)
        for path in real.iterdir():
            if path.name not in fakes:
                (tools / path.name).symlink_to(path)
        for name, script in fakes.items():
            assert (real / name).exists(), name
            (tools / name).write_text('#!/bin/sh\n%s\n' % script)
            (tools / name).chmod(0o755)
        return str(root)


def element(xml):
    return ElementTree.fromstring('<x xmlns:android="%s">%s</x>' % (guard.ANDROID_NS, xml))


def add(xml, to='application'):
    """An edit for Workshop.link(): puts elements into <application>, <manifest>, or the component of that name."""
    def edit(root):
        place = root if to == 'manifest' else root.find('application') if to == 'application' else component(root, to)
        place.extend(list(element(xml)))
    return edit


def component(root, name):
    found = [e for e in root.find('application') if e.get(ANDROID + 'name') == name]
    assert len(found) == 1, '%s is not in the manifest' % name
    return found[0]


def put(to, **attrs):
    """An edit that sets android: attributes (None removes one)."""
    def edit(root):
        place = root if to == 'manifest' else root.find('application') if to == 'application' else component(root, to)
        for name, value in attrs.items():
            if value is None:
                del place.attrib[ANDROID + name]
            else:
                place.set(ANDROID + name, value)
    return edit


def both(*edits):
    return lambda root: [e(root) for e in edits] and None


def replaced(old, new):
    """A change for one file: the first `old` becomes `new`; an error if there is none."""
    old, new = (t.encode() if isinstance(t, str) else t for t in (old, new))

    def change(data):
        assert old in data, '%r not found' % old
        return data.replace(old, new, 1)
    return change


# ---------------------------------------------------------------------------------------------------------------
# 2. Package tests: the cases
# ---------------------------------------------------------------------------------------------------------------
class Case:
    """expect: {title of a check: a text that its lines must hold}; no other check may fail or be skipped.
    build(workshop): -> the arguments of the guard, or (arguments, options) with options guard=, env=, cwd=, and after=:
    a function that looks at what the run left behind and returns what is wrong with it."""

    def __init__(self, name, expect, build, code=None, shows=()):
        titles = {t for t, _ in guard.CHECKS + guard.AAB_CHECKS} | {'lock file'}
        assert all(expect.values()) and set(expect) <= titles, 'bad expectation in ' + name
        self.name, self.expect, self.build = name, expect, build
        self.code = (1 if expect else 0) if code is None else code
        self.shows = [shows] if isinstance(shows, str) else shows

    def run(self, workshop):
        """-> list of what is wrong, empty if the expectation held"""
        try:
            built = self.build(workshop)
            arguments, options = built if isinstance(built, tuple) else (built, {})
        except Exception as e:
            return ['could not be built: %s: %s' % (type(e).__name__, e)]
        # CI runs this suite too, and there the guard refuses to write a lock
        environment = {**{k: v for k, v in os.environ.items() if k != 'CI'}, **options.get('env', {})}
        done = subprocess.run([sys.executable, str(options.get('guard', GUARD)), *map(str, arguments)], stdout=subprocess.PIPE,
                              stderr=subprocess.STDOUT, env=environment, cwd=options.get('cwd', workshop.temp), timeout=600)
        output = done.stdout.decode('utf-8', 'replace')
        for moved, name in ((SOURCE_ROOT + 'web/', 'web/'), (ASSET_ROOT, 'assets/')):
            output = output.replace(moved, name)   # see place()
        found, current, marks = {}, None, 0
        for line in output.splitlines():
            m = re.match(r'\[(PASS|LOCK|FAIL|SKIP)\] ([^:]+): ', line)
            if m:
                marks += m.group(2) != 'lock file'   # that one is a step after the checks
                current = m.group(2) if m.group(1) in ('FAIL', 'SKIP') else None
                if current:
                    found[current] = line
            elif current and line.startswith('  '):
                found[current] += '\n' + line
        wrong = []
        if done.returncode != self.code:
            wrong.append('exit code %d, expected %d' % (done.returncode, self.code))
        if self.code != 2 and marks not in (CHECKS_APK, CHECKS_BOTH):
            wrong.append('%d checks were reported, expected %d or %d' % (marks, CHECKS_APK, CHECKS_BOTH))
        wrong += ['"%s" did not fail' % t for t in self.expect if t not in found]
        wrong += ['unexpected: ' + text for t, text in found.items() if t not in self.expect]
        wrong += ['"%s" failed for another reason than %r: %s' % (t, text, found[t]) for t, text in self.expect.items() if t in found and text not in found[t]]
        if self.code == 0 and '--write-asset-lock' in arguments and ('RESULT: LOCK WRITTEN' not in output or '[LOCK] asset sources' not in output):
            wrong.append('the output looks as if the lock had been compared')
        wrong += ['the output does not show %r' % text for text in self.shows if text not in output]
        wrong += options['after']() if 'after' in options else []
        return wrong + (['output: ' + output[-3000:]] if wrong and self.code == 2 else [])


INTERNET = '<uses-permission android:name="android.permission.INTERNET"/>'
MANIFEST_CHECKS = ('version', 'permissions', 'components', 'manifest flags', 'asset sources')   # that need the manifest, after "identity"
INDEX, EDITOR = 'assets/index.html', 'assets/editor.html'
BRIDGE_JAVA = 'kotlin/%s/Bridge.java' % APP
WEBHOST_JAVA = 'kotlin/%s/WebHost.java' % APP
NEW_KOTLIN = 'kotlin/%s/New.kt' % APP
MAIN, OPEN, PLAYER, FAV = (PKG + '.' + n for n in ('MainActivity', 'OpenActivity', 'PlayerActivity', 'FavProvider'))
OBJECT = 'package %s; public class %s { %s }'


def frozen_page(w):
    """tests/parity/reference/index.html as build.sh would make it: with a CSP that is right, so that nothing but its being there can be wrong."""
    with zipfile.ZipFile(w.apk) as package:
        scripts = {n[len('assets/'):] for n in package.namelist() if n.startswith('assets/')}
    text = (guard.REPO / 'tests/parity/reference/index.html').read_text(encoding='utf-8').replace('__VERSION__', '')          # build.sh no longer writes one into a page
    return guard.page_with_policy(guard.without_comments('index.html', text), scripts, 'index.html').encode('utf-8')


def renamed_method_case(w):
    name, changed, new = w.renamed_method()
    return [w.build_apk(change=changed)], {}


def two_dex(w, first):
    """`first` becomes classes.dex and the app's own files move up by one: as if the bridge were in classes2.dex."""
    files = [first, *(w.dex[n] for n in sorted(w.dex, key=lambda n: int(re.sub(r'\D', '', n) or 1)))]
    named = {'classes%s.dex' % (i or ''): data for i, data in zip([0, *range(2, len(files) + 1)], files)}
    return w.build_apk(change={n: d for n, d in named.items() if n in w.dex}, add={n: d for n, d in named.items() if n not in w.dex})


def kotlin_names(w):
    # What Kotlin makes of "internal fun hidden()" and "fun size(n: UInt)". Java cannot write '-', so that is renamed.
    body = '@android.webkit.JavascriptInterface public void hidden$app_release() {} @android.webkit.JavascriptInterface public void size_WZ4Q5Ns(int n) {}'
    dex = w.rename(w.compile({APP + '/New.java': OBJECT % (PKG, 'New', body)}), 'size_WZ4Q5Ns', 'size-WZ4Q5Ns')
    assert w.is_dex(dex)
    source = 'package %s\nclass New {\n  @JavascriptInterface internal fun hidden() {}\n  @JavascriptInterface fun size(n: UInt) {}\n}\n' % PKG
    return [w.build_apk(add={w.next_dex(): dex})], {'guard': w.other_guard(sources={NEW_KOTLIN: source})}


def library_bridge(w, allow=''):
    body = '@android.webkit.JavascriptInterface public void postMessage(String s) {}'
    apk = w.build_apk(add={w.next_dex(): w.compile({'com/adsdk/web/JsApi.java': OBJECT % ('com.adsdk.web', 'JsApi', body)})})
    return [apk], {'guard': w.other_guard(allow)}


def more_code(w, name, body):
    """One more class in a dex of its own, as if a library or a new line of code had brought it."""
    package, cls = name.rsplit('.', 1)
    return [w.build_apk(add={w.next_dex(): w.compile({name.replace('.', '/') + '.java': OBJECT % (package, cls, body)})})]


def startup(w, provider_extra, receiver_extra, more):
    dex = w.compile({n.replace('.', '/') + '.java': OBJECT % (*n.rsplit('.', 1), '') for n in (STARTUP, INSTALLER)})
    packages = w.with_manifest(add(STARTUP_XML % provider_extra + INSTALLER_XML % receiver_extra), more=[STARTUP, INSTALLER, *more], dex=dex)
    return packages, {'guard': w.other_guard(ALLOW_STARTUP)}


def dashed(w):
    folder = w.folder()
    shutil.copy(w.apk, folder / '-dash.apk')
    return ['--', '-dash.apk'], {'cwd': folder}


def not_a_zip(w):
    path = w.folder() / 'app.aab'
    path.write_bytes(b'not a zip')
    return [w.apk, path]


def cut_csp(old, new, page=INDEX):
    return lambda w: [w.build_apk(change={page: replaced(old, new)})]


def bad_bundle_manifest(w):
    """A clean APK with a bundle whose manifest is not (review K6b)."""
    edit = both(add('<permission android:name="x.DYN"/><queries><package android:name="x.y"/></queries>', 'manifest'),
                put('application', debuggable='true'), add('<service android:name="com.lib.Sync" android:exported="true"/>'))
    _, proto, _ = w.link(edit, more=['x.DYN', 'E: queries', 'debuggable', 'com.lib.Sync'])
    return [w.apk, w.build_aab(change={'base/manifest/AndroidManifest.xml': proto})]


def without_bundletool(w):
    return {'env': {'ANDROID_HOME': w.sdk(), 'BUNDLETOOL_JAR': ''}}


def with_extra(files):
    return lambda w: [w.build_apk(add=files)]


def one_byte(data):
    return data[:1000] + bytes([data[1000] ^ 1]) + data[1001:]


def with_lock(change):
    """The good APK, in a repository with another lock file."""
    return lambda w: ([w.apk], {'guard': w.other_guard(files={guard.ASSET_LOCK: change})})


def new_lock(w, apk, accepted, before=None, more=(), script=None):
    """Runs --write-asset-lock in a copy of the repository, then looks whether the lock was written, or left alone."""
    script = script or w.other_guard(files={guard.ASSET_LOCK: before} if before else {})
    lock = script.parent.parent / guard.ASSET_LOCK
    old = lock.read_bytes()

    def after():
        if not accepted:
            return [] if lock.read_bytes() == old else ['the lock file was written although it must not be']
        again = tool(sys.executable, script, apk, *more, ok=False)
        return ([] if lock.read_bytes() != old else ['the lock file did not change']) + (
            [] if again.returncode == 0 else ['the package does not pass with its new lock: ' + again.stdout.decode()[-1500:]]) + (
            [] if len(list(lock.parent.iterdir())) == 2 else ['something else was left in tests/'])
    return [apk, *more, '--write-asset-lock'], {'guard': script, 'after': after}


CERTIFICATE = lambda w: ['--release', '--expect-cert', w.keys['first'][1][:16]]


def release(w, code=None, then=(), **files):
    """--release in a copy of the repository, with packages of which nothing is wrong unless `code` gives another safe.js."""
    changed = {'assets/safe.js': code} if code else None
    packages = [w.build_apk(change=changed), w.build_aab(change={'base/' + n: d for n, d in changed.items()})] if code else [w.apk, w.aab]
    return [*packages, *CERTIFICATE(w)], {'guard': w.other_guard(then=then, **files)}


def without_git_answers(w):
    script = w.other_guard()
    shutil.rmtree(script.parent.parent / '.git')
    return script


def changed_policy(data):
    """Review T3: a looser policy that breaks none of the rules in the guard."""
    for old, new in ((rb"worker-src [^;]*; ", b""), (rb"frame-src 'self'", b"frame-src 'self' data: blob:"),
                     (rb"default-src 'self'", b"default-src 'self' data: blob: 'unsafe-inline' 'unsafe-eval'"),
                     (rb" 'wasm-unsafe-eval'", b" 'sha256-%s=' 'wasm-unsafe-eval'" % (b'A' * 43)),
                     (rb"connect-src 'self' data: blob:", b"connect-src 'self' data: blob: " + guard.APP_ORIGIN.encode())):
        data, times = re.subn(old, new, data, count=1)
        assert times == 1, old
    return data


def same_crc(data):
    """Review T20: a page with a wide-open policy and the CRC-32 of the real one. CRC-32 is linear, so four free bytes are
    enough to reach any value; a counter in front of them is raised until they are plain letters."""
    policy = re.search(rb'content="([^"]*)">', data)
    head, tail = data[:policy.start(1)] + b"default-src * 'unsafe-inline' 'unsafe-eval'; script-src * 'unsafe-inline' 'unsafe-eval'; x-", data[policy.end(1):]
    page = lambda count, free: head + b'%06d' % count + free + tail
    zero = zlib.crc32(page(0, bytes(4)))
    basis = {}   # highest bit -> (value, which of the 32 free bits make it)
    for bit in range(32):
        value, bits = zlib.crc32(page(0, (1 << bit).to_bytes(4, 'little'))) ^ zero, 1 << bit
        while value:
            top = value.bit_length()
            if top not in basis:
                basis[top] = value, bits
                break
            value, bits = value ^ basis[top][0], bits ^ basis[top][1]
    for count in range(1000000):
        missing, free = zlib.crc32(data) ^ zlib.crc32(page(count, bytes(4))), 0
        while missing:
            value, bits = basis[missing.bit_length()]
            missing, free = missing ^ value, free ^ bits
        free = free.to_bytes(4, 'little')
        if free.isalnum():
            forged = page(count, free)
            assert zlib.crc32(forged) == zlib.crc32(data) and forged != data
            return forged
    raise AssertionError('no plain letters found')


def planted_link(w, name):
    """A symbolic link in tests/, to a file outside that must stay as it is. -> (arguments, options)"""
    script = w.other_guard()
    lock, outside = script.parent.parent / guard.ASSET_LOCK, w.folder() / 'precious.txt'
    planted = lock.with_name(name)
    text = lock.read_bytes()
    outside.write_bytes(text)
    planted.unlink(missing_ok=True)
    planted.symlink_to(outside)
    apk = w.build_apk(change={PDF: one_byte})

    def after():
        wrong = [] if outside.read_bytes() == text else ['the file outside was written']
        wrong += [] if planted.is_symlink() else ['the planted link is gone']
        return wrong + ([] if planted == lock or (not lock.is_symlink() and lock.read_bytes() != text) else ['the lock was not written as a file'])
    return [apk, '--write-asset-lock'], {'guard': script, 'after': after}


def staged_elsewhere(w, variable):
    """Review T18: the environment points git at another repository, in which the changed font is known."""
    new = b'/* other */'
    other = w.other_guard(files={'web/fonts/fonts.css': new}, then=['commit', '-q', '-a', '-m', 'x'] if variable == 'GIT_DIR' else ['add', '-A']).parent.parent
    value = other / '.git' / ('index' if variable == 'GIT_INDEX_FILE' else '')
    return [w.build_apk(change={'assets/fonts/fonts.css': new})], {'guard': w.other_guard(), 'env': {variable: str(value)}}


def dropped_lines(text):
    lines = text.split('\n')
    return '\n'.join(l for l in lines if not l.endswith('  jszip.min.js'))


REBUILD, REVIEW = 'rebuild: assets are stale or were edited by hand', 'review the change and refresh tests/assets.sha256 with --write-asset-lock'
PDF = 'assets/pdfjs/pdf.min.js'
SCRIPT = b'<svg xmlns="http://www.w3.org/2000/svg"><script>1</script></svg>'

IN_POLICY = 'index.html is not what build.sh makes of web/index.html: first difference in the CSP tag'


def with_new_script(w):
    """Review T15: a library file more, and the pages as build.sh would make them with it. -> (APK, accepted)"""
    names = {n[len(ASSET_ROOT):] for n in w.entries if n.startswith(ASSET_ROOT)} | {'pdfjs/x.js'}
    pages = {'assets/' + page: guard.own_asset(page, w.version, names) for page in guard.PAGES}
    return w.build_apk(add={'assets/pdfjs/x.js': b'x()'}, change=pages), True


CASES = [
    # -- what must pass. The re-packed copies prove that the workshop itself breaks nothing.
    Case('the good packages as given', {}, lambda w: [w.good_apk, w.good_aab], shows='NOT PINNED'),
    Case('re-packed and re-signed, unchanged', {}, lambda w: [w.apk, w.aab]),
    Case('manifest linked again, unchanged', {}, lambda w: [w.build_apk(change={'AndroidManifest.xml': w.same_binary}),
                                                           w.build_aab(change={'base/manifest/AndroidManifest.xml': w.same_proto})]),
    Case('APK alone, and the output says that the AAB was not checked', {}, lambda w: [w.apk], shows='[NOTE] AAB: not given, not checked'),
    Case('a file name that looks like an option', {}, dashed),

    # -- permissions, components, attributes
    Case('INTERNET and an exported service, APK and AAB',
         {'permissions': 'android.permission.INTERNET', 'components': 'com.lib.Sync', 'AAB manifest': 'android.permission.INTERNET', 'AAB contents': 'uses-permission'},
         lambda w: w.with_manifest(both(add(INTERNET, 'manifest'), add('<service android:name="com.lib.Sync" android:exported="true"/>')),
                                   more=['android.permission.INTERNET', 'com.lib.Sync'])),
    Case('uses-permission-sdk-23 and a new <permission>', {'permissions': 'uses-permission-sdk-23'},
         lambda w: w.with_manifest(add('<uses-permission-sdk-23 android:name="android.permission.CAMERA"/><permission android:name="x.DYN"/>', 'manifest'),
                                   more=['E: uses-permission-sdk-23', 'E: permission', 'x.DYN'], aab=False), shows='<permission> x.DYN'),
    Case('both AndroidX receiver permission elements: one line, with the warning', {'permissions': '<permission> and <uses-permission> DYNAMIC_RECEIVER'},
         lambda w: w.with_manifest(add('<permission android:name="{0}"/><uses-permission android:name="{0}"/>'.format(PKG + '.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION'), 'manifest'),
                                   more=['E: permission', 'E: uses-permission'], aab=False), shows=['Remove BOTH', 'API 24-32']),
    Case('<path-permission> in the known provider', {'permissions': 'opens part of that provider', 'components': 'path-permission'},
         lambda w: w.with_manifest(add('<path-permission android:pathPrefix="/x" android:readPermission="a.b"/>', FAV), more=['E: path-permission'], aab=False)),
    Case('sharedUserId', {'permissions': 'sharedUserId'},
         lambda w: w.with_manifest(put('manifest', sharedUserId='com.x.y'), more=['sharedUserId'], aab=False)),
    Case('a permission that only "aapt2 dump badging" sees', {'permissions': 'dump badging reports'},
         lambda w: (w.with_manifest(add(INTERNET, 'manifest'), more=['android.permission.INTERNET'], aab=False),
                    {'env': {'ANDROID_HOME': w.sdk(aapt2='[ "$2" = xmltree ] && { "{0}" "$@" | grep -v "uses-permission\\|permission.INTERNET"; exit 0; }; exec "{0}" "$@"'
                                                   .replace('{0}', guard.build_tool('aapt2')))}})),
    Case('a component renamed', {'components': 'PlayerActivity is missing from the manifest'},
         lambda w: w.with_manifest(put(PLAYER, name=PLAYER + 'X'), more=['PlayerActivityX'], aab=False)),
    Case('player exported, another provider authority', {'components': 'PlayerActivity: android:exported is true'},
         lambda w: w.with_manifest(both(put(PLAYER, exported='true'), put(FAV, authorities='x.fav')), more=['exported(0x01010010)=true', '"x.fav"'], aab=False),
         shows='android:authorities is x.fav'),
    Case('exported not written out', {'components': 'PlayerActivity: android:exported is not set'},
         lambda w: w.with_manifest(put(PLAYER, exported=None), fewer=['exported(0x01010010)=false'], aab=False)),
    Case('unexpected receiver: the message shows what guards it', {'components': 'android:permission=android.permission.DUMP'},
         lambda w: w.with_manifest(add(INSTALLER_XML % DUMP), more=[INSTALLER], aab=False)),
    Case('uses-feature and queries', {'manifest flags': 'unexpected <uses-feature>'},
         lambda w: w.with_manifest(add('<uses-feature android:name="android.hardware.camera"/><queries><package android:name="x.y"/></queries>', 'manifest'),
                                   more=['E: uses-feature', 'E: queries'], aab=False), shows='unexpected <queries>'),
    Case('debuggable, testOnly, cleartext, uses-library', {'manifest flags': 'android:debuggable is true'},
         lambda w: w.with_manifest(both(put('application', debuggable='true', testOnly='true', usesCleartextTraffic='true'),
                                        add('<uses-library android:name="org.apache.http.legacy"/>')),
                                   more=['debuggable', 'testOnly', 'usesCleartextTraffic', 'E: uses-library'], aab=False),
         shows=['android:testOnly is true', 'android:usesCleartextTraffic is true', 'unexpected <uses-library>']),
    Case('review K1: attributes a library puts on <application>',
         {'manifest flags': 'unexpected android:networkSecurityConfig', 'components': 'com.lib.LibApplication is in the manifest but not in the dex',
          'AAB manifest': 'unexpected android:networkSecurityConfig'},
         lambda w: w.with_manifest(put('application', name='com.lib.LibApplication', networkSecurityConfig='@android:style/Theme', backupAgent='com.lib.Agent',
                                       appComponentFactory='com.lib.Factory', largeHeap='true', requestLegacyExternalStorage='true'),
                                   more=['com.lib.LibApplication', 'networkSecurityConfig', 'com.lib.Agent', 'com.lib.Factory', 'largeHeap', 'requestLegacyExternalStorage']),
         shows=['unexpected android:%s=' % a for a in ('name', 'backupAgent', 'appComponentFactory', 'largeHeap', 'requestLegacyExternalStorage')]
         + ['android:backupAgent com.lib.Agent is in the manifest but', 'android:appComponentFactory com.lib.Factory is in the manifest but']),
    Case('K1, allowed after review, but R8 removed the class', {'components': 'com.lib.LibApplication is in the manifest but not in the dex'},
         lambda w: (w.with_manifest(put('application', name='com.lib.LibApplication'), more=['com.lib.LibApplication'], aab=False),
                    {'guard': w.other_guard("APPLICATION_ATTRS['android:name'] = ANY")})),
    Case('allowBackup changed', {'manifest flags': 'android:allowBackup on <application> is false, expected true'},
         lambda w: w.with_manifest(put('application', allowBackup='false'), more=['allowBackup(0x01010280)=false'], aab=False)),
    Case('allowBackup gone', {'manifest flags': 'android:allowBackup on <application> is not set, expected true'},
         lambda w: w.with_manifest(put('application', allowBackup=None), fewer=['allowBackup'], aab=False)),
    Case('an attribute on <manifest>', {'manifest flags': 'unexpected android:installLocation'},
         lambda w: w.with_manifest(put('manifest', installLocation='preferExternal'), more=['installLocation'], aab=False)),
    Case('review K2: known components switched off, moved to another process, opened for links',
         {'components': 'MainActivity: android:enabled is false, expected not set', 'AAB manifest': 'MainActivity: android:enabled is false, expected not set'},
         lambda w: w.with_manifest(both(put(MAIN, enabled='false', process=':remote'), put(FAV, enabled='false'),
                                        add('<intent-filter><action android:name="android.intent.action.VIEW"/><category android:name="android.intent.category.BROWSABLE"/>'
                                            '<data android:scheme="https"/><data android:scheme="file"/></intent-filter>', OPEN)),
                                   more=['enabled(', ':remote', '"https"', '"file"']),
         shows=['android:process is :remote', 'FavProvider: android:enabled is false', 'data scheme=file; data scheme=https']),
    Case('K2: one more scheme in an existing filter', {'components': 'data scheme=http'},
         lambda w: w.with_manifest(lambda root: component(root, OPEN).find('intent-filter').extend(list(element('<data android:scheme="http"/>'))), more=['"http"'], aab=False),
         shows=['holds something new', 'no longer holds']),
    Case('K2: the provider no longer grants single files', {'components': 'android:grantUriPermissions is not set, expected true'},
         lambda w: w.with_manifest(put(FAV, grantUriPermissions=None), fewer=['grantUriPermissions'], aab=False)),
    Case('startup provider and installer, exactly as allowed', {}, lambda w: startup(w, '', DUMP, ['android.permission.DUMP'])),
    Case('review G2b: allowed, but without its permission and with more start-up code',
         {'components': 'android:permission is not set, expected android.permission.DUMP', 'AAB manifest': 'holds something new: "meta-data com.lib.Second"'},
         lambda w: startup(w, '<meta-data android:name="com.lib.Second" android:value="startup"/><meta-data android:name="com.lib.Third" android:value="startup"/>', '',
                           ['com.lib.Second', 'com.lib.Third']), shows='meta-data com.lib.Third'),
    Case('review K4: a value with a line break is fine', {},
         lambda w: w.with_manifest(add('<meta-data android:name="x.note" android:value="line one&#10;line two"/>'), more=['"line one\n'])),
    Case('K4: a permission after such a value is still seen', {'permissions': 'android.permission.INTERNET'},
         lambda w: w.with_manifest(both(add('<meta-data android:name="x.note" android:value="line one&#10;line two"/>'), add(INTERNET, 'manifest')),
                                   more=['"line one\n', 'android.permission.INTERNET'], aab=False)),

    # -- the JavaScript bridge
    Case('a bridge method renamed in the dex', {'JavaScript bridge': 'is there instead: it was renamed'}, renamed_method_case),
    Case('the annotation gone from the dex', {'JavaScript bridge': 'lost its @JavascriptInterface'},
         lambda w: [w.build_apk(change=w.renamed('Landroid/webkit/JavascriptInterface;')[0])]),
    Case('the class of a component renamed in the dex', {'components': 'PlayerActivity is in the manifest but not in the dex'},
         lambda w: [w.build_apk(change=w.renamed('L%s/PlayerActivity;' % APP)[0])]),
    Case('a new Kotlin bridge method that is not in the dex', {'JavaScript bridge': PKG + '.New.fresh() from'},
         lambda w: ([w.apk], {'guard': w.other_guard(sources={NEW_KOTLIN: 'package %s\nclass New {\n  @JavascriptInterface\n  fun fresh(a: String) {}\n}\n' % PKG})})),
    Case('sources without any bridge method', {'JavaScript bridge': 'found no @JavascriptInterface method'},
         lambda w: ([w.apk], {'guard': w.other_guard(sources={BRIDGE_JAVA: lambda s: s.replace('@JavascriptInterface', '')})})),
    Case('a method in the dex that the sources do not have', {'JavaScript bridge': 'is not in the sources'},
         lambda w: ([w.apk], {'guard': w.other_guard(sources={BRIDGE_JAVA: lambda s: s.replace('@JavascriptInterface', '', 1)})})),
    Case('one overload missing', {'JavaScript bridge': 'Bridge.ready() from', 'code found by name': 'Bridge.ready() begins at line'},
         lambda w: ([w.apk], {'guard': w.other_guard(sources={BRIDGE_JAVA: lambda s: s.replace(
             '@JavascriptInterface\n', '@JavascriptInterface public void ready(int x) {}\n@JavascriptInterface\n', 1)})})),
    Case('an anonymous bridge missing, though Bridge has a method of that name', {'JavaScript bridge': '(anonymous).ready()'},
         lambda w: ([w.apk], {'guard': w.other_guard(sources={WEBHOST_JAVA: lambda s: s.replace(
             'web.addJavascriptInterface(', 'web.addJavascriptInterface(new Object() { @JavascriptInterface public void ready() {} }, "Y"); web.addJavascriptInterface(', 1)})})),
    Case('review B1: @JvmName on a bridge method', {'JavaScript bridge': '@JvmName together with @JavascriptInterface is not supported'},
         lambda w: ([w.apk], {'guard': w.other_guard(sources={NEW_KOTLIN: 'package %s\nclass New {\n  @JvmName("renamed") @JavascriptInterface fun x() {}\n}\n' % PKG})})),
    Case('review B3: @JvmStatic on a bridge method', {'JavaScript bridge': '@JvmStatic together with @JavascriptInterface is not supported'},
         lambda w: ([w.apk], {'guard': w.other_guard(sources={NEW_KOTLIN: 'package %s\nclass New { companion object {\n  @JvmStatic @JavascriptInterface fun stat() {}\n} }\n' % PKG})})),
    Case('names that Kotlin changed: internal, value class', {'JavaScript bridge': 'is hidden$app_release() in the dex: Kotlin renamed it'}, kotlin_names,
         shows='is size-WZ4Q5Ns() in the dex: Kotlin renamed it'),
    Case('review B6: a library with a bridge of its own', {'JavaScript bridge': 'com.adsdk.web.JsApi.postMessage() of a library'}, library_bridge),
    Case('B6: allowed after review', {}, lambda w: library_bridge(w, "LIBRARY_BRIDGES.add('com.adsdk.web.JsApi')")),

    # -- code found by name, and what the build leaves out of the libraries
    Case('the class that Room makes from its name is gone', {'code found by name': 'uz.bitik.data.BitikDatabase_Impl is not in the dex'},
         lambda w: [w.build_apk(change=w.renamed('Luz/bitik/data/BitikDatabase_Impl;')[0])]),
    Case('... or its constructor is', {'code found by name': 'com.lib.Hidden has no public constructor in the dex'},
         lambda w: (more_code(w, 'com.lib.Hidden', 'private Hidden() {}'), {'guard': w.other_guard("MADE_BY_NAME['com.lib.Hidden'] = 'x'")})),
    Case('a list of services with a class that is not there', {'code found by name': 'META-INF/services/com.lib.Service names com.lib.Gone, which is not in the dex'},
         lambda w: [w.build_apk(add={'META-INF/services/com.lib.Service': b'# a note\ncom.lib.Gone\n'})]),
    Case('code that walks along a Path, without its native library', {'code found by name': 'needs libandroidx.graphics.path.so'},
         lambda w: more_code(w, guard.PATH_WALKER[0], '')),
    Case('code that needs the permission AndroidX would have declared', {'code found by name': 'throws on Android 7 to 12'},
         lambda w: more_code(w, 'com.lib.Receivers', 'public String of(String p) { return p + ".%s"; }' % guard.RECEIVER_PERMISSION)),
    Case('R8 has replaced the name of a source file', {'code found by name': 'does not say from which source file uz.bitik.muharrir.MainActivity'},
         lambda w: [w.build_apk(change=w.renamed('MainActivity.java')[0])]),
    Case('other line numbers than in the sources', {'code found by name': 'stack traces in the journal would be wrong'},
         lambda w: ([w.apk], {'guard': w.other_guard(sources={BRIDGE_JAVA: lambda s: '\n' * 40 + s})}), shows='begins at line'),
    Case('the speed profile is not that of the AAB', {'AAB contents': 'not from one build: assets/dexopt/baseline.prof'},
         lambda w: [w.build_apk(change={'assets/dexopt/baseline.prof': b'x'}), w.aab]),
    Case('the bridge in a later dex file', {}, lambda w: [two_dex(w, w.compile({'com/lib/Tiny.java': OBJECT % ('com.lib', 'Tiny', '')}))]),
    Case('a gap between the dex files', {'components': 'without gaps', 'code found by name': LATER, 'JavaScript bridge': LATER},
         lambda w: [w.build_apk(add={'classes%d.dex' % (len(w.dex) + 2): w.compile({'com/lib/Tiny.java': OBJECT % ('com.lib', 'Tiny', '')})})]),

    # -- storage and contents
    Case('one font compressed', {'storage': '1 of '}, lambda w: [w.build_apk(method={w.font: zipfile.ZIP_DEFLATED})], shows='*.woff2 compressed'),
    Case('resources.arsc compressed', {'storage': 'resources.arsc is compressed'}, lambda w: [w.build_apk(method={'resources.arsc': zipfile.ZIP_DEFLATED})]),
    Case('not aligned', {'storage': 'do not start at a multiple of 4'}, lambda w: [w.build_apk(aligned=False, add={'res/raw/a.txt': b'x'})]),
    Case('kotlin/ left over', {'contents': 'kotlin/kotlin.kotlin_builtins: a Kotlin/AndroidX build leftover'}, with_extra({'kotlin/kotlin.kotlin_builtins': b'x'})),
    Case('kotlin_module, DebugProbesKt, a stray folder', {'contents': 'META-INF/a.kotlin_module, DebugProbesKt.bin'},
         with_extra({'META-INF/a.kotlin_module': b'x', 'DebugProbesKt.bin': b'x', 'okhttp3/x.txt': b'x'}), shows='okhttp3'),
    Case('a native library', {'contents': 'native code: lib/arm64-v8a/libx.so'}, with_extra({'lib/arm64-v8a/libx.so': b'x'})),
    Case('review G1: a native library, allowed after review', {},
         lambda w: ([w.build_apk(add={'lib/arm64-v8a/libx.so': b'x'}), w.build_aab(add={'base/lib/arm64-v8a/libx.so': b'x'})],
                    {'guard': w.other_guard("NATIVE_LIBRARIES.add('lib/arm64-v8a/libx.so')")})),
    Case('G1: next to an allowed library, another one', {'contents': 'native code: lib/arm64-v8a/liby.so;'},
         lambda w: ([w.build_apk(add={'lib/arm64-v8a/libx.so': b'x', 'lib/arm64-v8a/liby.so': b'x'})], {'guard': w.other_guard("NATIVE_LIBRARIES.add('lib/arm64-v8a/libx.so')")})),
    Case('review C1: code in other places', {'contents': 'assets/payload.dex, assets/plugin.apk, META-INF/x.jar: code outside classes*.dex',
                                             'asset sources': 'unaccounted for', 'AAB asset sources': 'unaccounted for: payload.dex',
                                             'AAB contents': 'assets/payload.dex: code outside classes*.dex'},
         lambda w: [w.build_apk(add={'assets/payload.dex': b'x', 'assets/plugin.apk': b'x', 'META-INF/x.jar': b'x', 'assets/bin/libfoo.so.1': b'x'}),
                    w.build_aab(add={'base/assets/payload.dex': b'x'})], shows='native code: assets/bin/libfoo.so.1'),
    Case('review C3: key material', {'contents': 'KEY MATERIAL', 'asset sources': 'unaccounted for'},
         with_extra({n: b'x' for n in ('assets/upload.jks', 'assets/keystore.properties', 'assets/upload.bks', 'assets/key.der', 'assets/parol.txt')}),
         shows='assets/upload.jks, assets/keystore.properties, assets/upload.bks, assets/key.der, assets/parol.txt: KEY MATERIAL'),
    Case('two entries with one name', {'identity': 'Duplicate entries', 'code found by name': LATER, 'JavaScript bridge': 'more than once: classes.dex', 'signature': 'apksigner failed',
                                       **{t: LATER for t in (*MANIFEST_CHECKS, 'web assets', 'storage', 'contents')}}, lambda w: [w.doubled()]),
    Case('the size limit', {'size': 'over the limit'}, lambda w: [w.apk, '--max-apk-mb', '0.1']),

    # -- web pages
    Case('CSP loosened in five ways', {'web assets': "CSP script-src has 'unsafe-inline'", 'asset sources': 'index.html is not what build.sh makes of web/index.html: first difference in the CSP tag'},
         cut_csp("'wasm-unsafe-eval'", "'unsafe-inline' 'unsafe-eval' 'self' https://cdn.x.com/a.js *"),
         shows=['script-src has %s:' % s for s in ("'unsafe-eval'", "'self'", 'https://cdn.x.com/a.js', '*')]),
    Case('no CSP in one page, two in another', {'web assets': 'editor.html: 0 Content-Security-Policy tags', 'asset sources': 'editor.html is not what build.sh makes of web/editor-src.html: first difference in the CSP tag'},
         lambda w: [w.build_apk(change={EDITOR: replaced('Content-Security-Policy', 'X'),
                                        'assets/licenses.html': replaced('<meta http-equiv', '<meta http-equiv="content-security-policy" content="script-src *"><meta http-equiv')})],
         shows='licenses.html: 2 Content-Security-Policy tags'),
    Case('the CSP in a comment', {'web assets': 'index.html: 0 Content-Security-Policy tags', 'asset sources': 'index.html is not what build.sh makes of web/index.html: first difference in'},
         lambda w: [w.build_apk(change={INDEX: lambda d: re.sub(rb'(<meta http-equiv[^>]*>)', rb'<!--\1-->', d, count=1)})]),
    Case('review W1: an element before the CSP ends <head>', {'web assets': 'index.html: the page does not begin with', 'asset sources': 'index.html is not what build.sh makes of web/index.html: first difference in'}, cut_csp('<meta http-equiv', '<div hidden></div><meta http-equiv')),
    Case('review W2: other kinds of pages', {'web assets': 'assets/Extra.HTML is a page this check does not know', 'asset sources': 'unaccounted for: Extra.HTML, x.svg, y.xht'},
         with_extra({'assets/Extra.HTML': b'<p>', 'assets/x.svg': SCRIPT, 'assets/y.xht': b'<p/>'}), shows=['assets/x.svg is a page', 'assets/y.xht is a page']),
    Case("review W3: object-src and base-uri 'self'", {'web assets': "CSP object-src is 'self', expected 'none'", 'asset sources': 'index.html is not what build.sh makes of web/index.html: first difference in the CSP tag'},
         lambda w: [w.build_apk(change={INDEX: lambda d: replaced("base-uri 'none'", "base-uri 'self'")(replaced("object-src 'none'", "object-src 'self'")(d))})],
         shows="CSP base-uri is 'self', expected 'none'"),
    Case('W3: form-action gone', {'web assets': "CSP form-action is missing, expected 'none'", 'asset sources': 'index.html is not what build.sh makes of web/index.html: first difference in the CSP tag'}, cut_csp("; form-action 'none'", '')),
    Case('no default-src', {'web assets': 'CSP has no default-src', 'asset sources': 'index.html is not what build.sh makes of web/index.html: first difference in the CSP tag'}, cut_csp("default-src 'self'; ", '')),
    Case('an inline script changed after the CSP was made', {'web assets': 'an inline <script> has no hash', 'asset sources': 'index.html is not what'}, cut_csp('<script>', '<script> ')),
    Case('a script of the CSP is not in the package', {'web assets': 'assets/thumbs.js is not in the package', 'asset sources': 'thumbs.js is not what build.sh makes of web/thumbs.js: not in the package'}, lambda w: [w.build_apk(drop=['assets/thumbs.js'])]),
    Case('placeholder left in one file, wrong version in another', {'web assets': 'assets/theme.js still holds the placeholder', 'version': 'shows version 9.9.9', 'asset sources': 'errlog.js is not what'},
         lambda w: [w.build_apk(change={'assets/theme.js': lambda d: d + b'//__VERSION__',
                                        'assets/errlog.js': lambda d: re.sub(rb"(const VERSION = ')[^']+", rb'\g<1>9.9.9', d, count=1)})]),
    Case('that text in the file of a library is only another file than the locked one', {'asset sources': 'jszip.min.js: not the locked file'}, lambda w: [w.build_apk(change={'assets/jszip.min.js': lambda d: d + b'//__VERSION__'})]),

    Case('content written twice in the CSP tag', {'web assets': '<meta> has the attribute content twice', 'asset sources': 'index.html is not what build.sh makes of web/index.html: first difference in'},
         cut_csp('Content-Security-Policy" ', 'Content-Security-Policy" content="default-src * \'unsafe-inline\' \'unsafe-eval\' data: blob:" ')),
    Case('http-equiv written twice in the CSP tag', {'web assets': '<meta> has the attribute http-equiv twice', 'asset sources': 'index.html is not what build.sh makes of web/index.html: first difference in'},
         cut_csp('<meta http-equiv', '<meta http-equiv="x-nothing" http-equiv')),
    Case('an attribute written twice somewhere else', {'web assets': 'licenses.html: <script> has the attribute src twice', 'asset sources': 'licenses.html is not what'},
         cut_csp('<script src="theme.js"', '<script src="theme.js" src="thumbs.js"', 'assets/licenses.html')),

    # -- where each asset comes from
    Case('safe.js emptied, APK and AAB', {'asset sources': 'safe.js is not what build.sh makes of web/safe.js: first difference in line 1: found',
                                          'AAB asset sources': 'safe.js is not what build.sh makes of web/safe.js'},
         lambda w: [w.build_apk(change={'assets/safe.js': b'/* emptied */'}), w.build_aab(change={'base/assets/safe.js': b'/* emptied */'})], shows=REBUILD),
    Case('i18n.js without its second half', {'asset sources': 'i18n.js is not what build.sh makes of web/i18n-dict.js + web/i18n-core.js'},
         lambda w: [w.build_apk(change={'assets/i18n.js': (guard.REPO / SOURCE_ROOT / 'web/i18n-dict.js').read_bytes()})]),
    Case('one byte of index.html, not in the CSP', {'asset sources': 'index.html is not what build.sh makes of web/index.html: first difference in line'},
         cut_csp('<title>Bitik', '<title>Bitjk'), shows=REBUILD),
    Case('the frozen page of the tests with the old home page, in place of ours', {'asset sources': 'index.html is not what build.sh makes of web/index.html: first difference in the CSP tag'},
         lambda w: [w.build_apk(change={INDEX: frozen_page(w)})], shows=REBUILD),
    Case('the frozen page beside ours', {'web assets': 'reference/index.html is a page this check does not know', 'asset sources': 'unaccounted for: reference/index.html'},
         lambda w: [w.build_apk(add={'assets/reference/index.html': frozen_page(w)}), '--max-apk-mb', '9']),
    Case('editor.html changed', {'asset sources': 'editor.html is not what build.sh makes of web/editor-src.html: first difference in line'},
         cut_csp('initial-scale=1', 'initial-scale=2', EDITOR), shows='see editor_page()'),
    Case('one byte of pdf.min.js', {'asset sources': 'pdfjs/pdf.min.js: not the locked file; a library changed'}, lambda w: [w.build_apk(change={PDF: one_byte})], shows=REVIEW),
    Case('a font changed', {'asset sources': 'is not the file of the last commit; ' + REBUILD}, lambda w: [w.build_apk(change={w.font: one_byte})]),
    Case('a font missing', {'asset sources': '.woff2 is not in the package; ' + REBUILD}, lambda w: [w.build_apk(drop=[w.font])]),
    Case('an unknown file, APK and AAB', {'asset sources': 'unaccounted for: extra.bin', 'AAB asset sources': 'unaccounted for: extra.bin'},
         lambda w: [w.build_apk(add={'assets/extra.bin': b'x'}), w.build_aab(add={'base/assets/extra.bin': b'x'})]),
    Case('a file next to the fonts that git does not track', {'asset sources': 'unaccounted for: fonts/new.txt; not in the last commit. If the font belongs to the app, commit it'},
         lambda w: ([w.build_apk(add={'assets/fonts/new.txt': b'x'})], {'guard': w.other_guard(files={'web/fonts/new.txt': b'x'})})),
    Case('our source is newer than the package', {'asset sources': 'theme.js is not what'}, lambda w: ([w.apk], {'guard': w.other_guard(files={'web/theme.js': lambda t: t + ';'})})),
    Case('our source is missing', {'asset sources': 'FileNotFoundError'}, lambda w: ([w.apk], {'guard': w.other_guard(files={'web/safe.js': None})})),
    Case('source and asset both empty', {'asset sources': 'web/safe.js is empty: nothing to compare'},
         lambda w: ([w.build_apk(change={'assets/safe.js': b''})], {'guard': w.other_guard(files={'web/safe.js': b''})})),
    Case('lock with a stale entry', {'asset sources': 'zzz.js: locked, but not in the package; a library changed'}, with_lock(lambda t: t + '0' * 64 + '  zzz.js\n')),
    Case('lock without an entry', {'asset sources': 'unaccounted for: jszip.min.js'}, with_lock(dropped_lines)),
    Case('lock with a comment and nothing else', {'asset sources': 'lists no file at all'}, with_lock('# nothing\n')),
    Case('lock empty', {'asset sources': 'lists no file at all'}, with_lock(b'')),
    Case('lock missing', {'asset sources': 'tests/assets.sha256 is missing'}, with_lock(None)),
    Case('lock with a damaged line', {'asset sources': 'is not "sha256  path"'}, with_lock(lambda t: t + 'abc  zzz.js\n')),
    Case('lock that answers for a file of our own', {'asset sources': 'lists files of our own'}, with_lock(
        lambda t: re.sub(r'(?m)^(.{64}  xlsx)', '0' * 64 + r'  safe.js\n\1', t))),
    Case('--write-asset-lock accepts a changed library', {}, lambda w: new_lock(w, w.build_apk(change={PDF: one_byte}, drop=['assets/pdfjs/cmaps/LICENSE']), True),
         shows=['changed pdfjs/pdf.min.js  ', '<- CODE, read it', 'removed pdfjs/cmaps/LICENSE  ', 'review these 2 changes', 'NOT compared (lock being written)']),
    Case('--write-asset-lock makes a lock where there is none', {}, lambda w: new_lock(w, w.apk, True, before='# nothing\n'), shows=['added   jszip.min.js', 'lists no file at all']),
    Case('--write-asset-lock refuses: a file of our own is wrong', {'asset sources': 'safe.js is not what'},
         lambda w: new_lock(w, w.build_apk(change={'assets/safe.js': b'x', PDF: one_byte}), False), shows='was NOT written'),
    Case('--write-asset-lock refuses: another check failed', {'size': 'over the limit'},
         lambda w: (lambda built: ([*built[0], '--max-apk-mb', '0.1'], built[1]))(new_lock(w, w.build_apk(change={PDF: one_byte}), False)), shows='was NOT written'),

    Case('review T15: --write-asset-lock and a new script', {}, lambda w: new_lock(w, *with_new_script(w)),
         shows=['added   pdfjs/x.js  none -> ', '<- CODE, read it', 'NOT compared (lock being written)']),
    Case('review T6b: a file name that the lock cannot hold', {'lock file': 'cannot be written into the lock'},
         lambda w: new_lock(w, w.build_apk(add={'assets/ lead.bin': b'x'}), False), shows='it was NOT written'),
    Case('T6b: a line break in a file name', {'lock file': 'cannot be written into the lock'},
         lambda w: new_lock(w, w.build_apk(add={'assets/zz\n%s  zzz.bin' % ('0' * 64): b'x'}), False)),
    Case('review T17: a link planted beside the lock', {}, lambda w: planted_link(w, 'assets.sha256.new')),
    Case('T17: the lock itself is a link', {'lock file': 'is a symbolic link'}, lambda w: planted_link(w, 'assets.sha256')),
    Case('--write-asset-lock in CI', {}, lambda w: ([w.apk, '--write-asset-lock'], {'env': {'CI': 'true'}}), code=2, shows='is not for CI'),
    Case('--write-asset-lock without a change', {}, lambda w: ([w.apk, '--write-asset-lock'], {'guard': w.other_guard()}), shows=['no change', 'LOCK WRITTEN (no change)']),

    # -- what is only true of the bundle (reviews T2, T20), or was hidden from one of the two
    Case('review T3: another policy that breaks no rule, APK and AAB', {'asset sources': IN_POLICY, 'AAB asset sources': IN_POLICY},
         lambda w: [w.build_apk(change={INDEX: changed_policy}), w.build_aab(change={'base/' + INDEX: changed_policy})]),
    Case('review T20: a page in the AAB with an open policy and the right CRC-32',
         {'AAB contents': 'differ between the APK and the AAB', 'AAB asset sources': IN_POLICY, 'AAB web assets': 'CSP script-src has *'},
         lambda w: [w.apk, w.build_aab(change={'base/' + INDEX: same_crc})], shows='not from one build: assets/index.html'),
    Case('review T2: base/root/assets/ in the AAB', {'AAB contents': 'base/root/assets/evil.js: bundletool copies base/root/ to the top of the APK'},
         lambda w: [w.apk, w.build_aab(add={'base/root/assets/evil.js': b'x'})], shows='not from one build: assets/evil.js'),
    Case('review T2b: a page and a second safe.js there', {'AAB contents': 'two entries of the bundle become one file of the APK: assets/safe.js'},
         lambda w: [w.apk, w.build_aab(add={'base/root/assets/frame.html': b'<script>1</script>', 'base/root/assets/safe.js': b'/*other*/'})],
         shows='base/root/assets/frame.html, base/root/assets/safe.js: bundletool copies'),
    Case('an asset under base/dex/, and an unknown folder in base/', {'AAB contents': 'unexpected in base/ of the bundle: apex'},
         lambda w: [w.apk, w.build_aab(add={'base/dex/assets/x.txt': b'x', 'base/apex/y': b'x'})], shows='not from one build: assets/x.txt'),
    Case('a dex file that only the AAB has', {'AAB contents': 'not from one build: classes'}, lambda w: [w.apk, w.build_aab(add={'base/dex/' + w.next_dex(): b'x'})]),
    Case('a dex file that only the APK has', {'AAB contents': 'not from one build: classes'},
         lambda w: [w.build_apk(add={w.next_dex(): w.compile({'com/lib/Tiny.java': OBJECT % ('com.lib', 'Tiny', '')})}), w.aab]),
    Case('review T1: entries of the APK that end in "/" and hold data',
         {'contents': 'entries that end in "/": assets/evil.js/', 'asset sources': 'unaccounted for: evil.js/', 'signature': 'apksigner failed'},
         lambda w: [w.after_signing(w.apk, add={'assets/evil.js/': b'evil()'})]),
    Case('review T1b: the same in the AAB', {'AAB contents': 'entries that end in "/": assets/evil.js/', 'AAB asset sources': 'unaccounted for: evil.js/',
                                             'AAB signature': 'added to the bundle after it was signed'},
         lambda w: [w.apk, w.after_signing(w.aab, add={'base/assets/evil.js/': b'evil()'})]),
    Case('T1b: outside base/', {'AAB contents': 'entries that end in "/": BUNDLE-METADATA/x/', 'AAB signature': 'added to the bundle after it was signed'},
         lambda w: [w.apk, w.after_signing(w.aab, add={'BUNDLE-METADATA/x/': b''})]),

    # -- committed or not
    Case('review T5: a font that was only added, and shipped', {'asset sources': 'unaccounted for: fonts/evil.woff2; not in the last commit'},
         lambda w: ([w.build_apk(add={'assets/fonts/evil.woff2': b'x'}, stored=['assets/fonts/evil.woff2'])], {'guard': w.other_guard(files={'web/fonts/evil.woff2': b'x'}, then=['add', '-A'])}),
         shows='[NOTE] not committed: A web/fonts/evil.woff2'),
    Case('review T5b: a font file changed and added, and shipped', {'asset sources': 'fonts/fonts.css is not the file of the last commit'},
         lambda w: ([w.build_apk(change={'assets/fonts/fonts.css': b'/* new */'})], {'guard': w.other_guard(files={'web/fonts/fonts.css': b'/* new */'}, then=['add', '-A'])})),
    Case('review T7: --release from a source that was not committed', {'committed sources': 'these differ from the last commit: M web/safe.js'},
         lambda w: release(w, code=b'void 0;', files={'web/safe.js': b'void 0;'})),
    Case('T7: without --release a note', {}, lambda w: ([w.build_apk(change={'assets/safe.js': b'void 0;'})], {'guard': w.other_guard(files={'web/safe.js': b'void 0;'})}),
         shows=['[NOTE] not committed: M web/safe.js', 'the sources in this checkout']),
    Case('--release: a new file in the app', {'committed sources': '?? app/src/main/kotlin/New.java'}, lambda w: release(w, files={'app/src/main/kotlin/New.java': b'x'})),
    Case('--release: a file that git ignores does not count', {}, lambda w: release(w, files={'app/build/x.txt': b'x'})),
    Case('--release: a change that git was told to hide', {'committed sources': 'git was told to ignore changes of it) gradle.properties'},
         lambda w: release(w, then=['update-index', '--assume-unchanged', 'gradle.properties'])),
    Case('git cannot answer', {'asset sources': 'git failed', 'committed sources': 'git failed'}, lambda w: ([w.apk], {'guard': without_git_answers(w)})),
    Case('a source that the last commit does not have', {'committed sources': 'holds no setup-libs.sh'},
         lambda w: ([w.apk], {'guard': w.other_guard(files={'setup-libs.sh': None}, then=['commit', '-q', '-a', '-m', 'x'])})),
    Case('review T18: GIT_INDEX_FILE of another repository', {'asset sources': 'fonts/fonts.css is not the file of the last commit'}, lambda w: staged_elsewhere(w, 'GIT_INDEX_FILE')),
    Case('T18: GIT_DIR of another repository', {'asset sources': 'fonts/fonts.css is not the file of the last commit'}, lambda w: staged_elsewhere(w, 'GIT_DIR')),
    Case('T18: GIT_DIR that does not exist', {}, lambda w: ([w.apk], {'env': {'GIT_DIR': '/nonexistent'}})),

    # -- signatures and releases
    Case('--release with --write-asset-lock', {}, lambda w: [w.apk, w.aab, '--release', '--expect-cert', w.keys['first'][1][:16], '--write-asset-lock'], code=2, shows='exclude each other'),
    Case('--release with everything it needs, 16 digits', {}, release, shows=['starts with --expect-cert', 'is as in the last commit']),
    Case('--expect-cert in capitals with colons', {}, lambda w: [w.apk, w.aab, '--expect-cert', ':'.join(re.findall('..', w.keys['first'][1][:16].upper()))]),
    Case('--expect-cert of another key', {'signature': 'NOT the expected key', 'AAB signature': 'NOT the expected key'}, lambda w: [w.apk, w.aab, '--expect-cert', w.keys['second'][1][:16]]),
    Case('review S4: digits from the middle of the digest', {'signature': 'does not start with', 'AAB signature': 'does not start with'},
         lambda w: [w.apk, w.aab, '--expect-cert', w.keys['first'][1][8:16]]),
    Case('review S2: APK and AAB signed with different keys', {'AAB signature': 'they are not from one build'}, lambda w: [w.apk, w.build_aab(key='second')]),
    Case('--expect-cert empty', {}, lambda w: [w.apk, '--expect-cert', ''], code=2, shows='expected 8 to 64 hex digits'),
    Case('--expect-cert with 7 digits', {}, lambda w: [w.apk, '--expect-cert', w.keys['first'][1][:7]], code=2, shows='expected 8 to 64 hex digits'),
    Case('--release without the AAB', {}, lambda w: [w.apk, '--release', '--expect-cert', w.keys['first'][1][:16]], code=2, shows='--release needs'),
    Case('--release without --expect-cert', {}, lambda w: [w.apk, w.aab, '--release'], code=2, shows='--release needs'),
    Case('--release with --no-bundletool', {}, lambda w: [w.apk, w.aab, '--release', '--expect-cert', w.keys['first'][1][:16], '--no-bundletool'], code=2, shows='exclude each other'),
    Case('neither is signed', {'signature': 'apksigner failed', 'AAB signature': 'the AAB is not signed'}, lambda w: [w.build_apk(key=None), w.build_aab(key=None)]),
    Case('one bit changed after signing', {'signature': 'apksigner failed', 'asset sources': 'Bad CRC-32'}, lambda w: [w.flipped()]),
    Case('AAB: a file changed after signing', {'AAB signature': 'keytool failed'}, lambda w: [w.apk, w.after_signing(w.aab, change={'base/resources.pb': lambda d: d + b'\0'})]),
    Case('AAB: a file added after signing', {'AAB signature': 'added to the bundle after it was signed'}, lambda w: [w.apk, w.after_signing(w.aab, add={'base/res/raw/x.txt': b'x'})]),

    # -- the bundle
    Case('AAB from another build, with a second module', {'AAB contents': 'differ between the APK and the AAB', 'AAB asset sources': 'theme.js is not what build.sh makes of web/theme.js'},
         lambda w: [w.apk, w.build_aab(change={'base/assets/theme.js': lambda d: d + b' '}, add={'feature1/x': b'x'})], shows='another module?'),
    Case('AAB without code', {'AAB contents': 'base/dex/classes.dex is not in the bundle'}, lambda w: [w.apk, w.build_aab(drop=['base/dex/classes.dex'])]),
    Case('AAB that is no zip', {'AAB contents': 'BadZipFile', 'AAB web assets': LATER, 'AAB asset sources': LATER, 'AAB manifest': 'java failed', 'AAB signature': 'keytool failed'}, not_a_zip),

    # -- tools that are missing or broken: never a pass
    Case('review K6b: bad bundle manifest, no bundletool', {'AAB manifest': 'bundletool not found'},
         lambda w: (bad_bundle_manifest(w), without_bundletool(w))),
    Case('K6b: with bundletool', {'AAB manifest': 'x.DYN'}, bad_bundle_manifest, shows=['com.lib.Sync', 'debuggable is true', 'unexpected <queries>']),
    Case('good bundle, no bundletool', {'AAB manifest': '--no-bundletool skips this check on purpose'}, lambda w: ([w.apk, w.aab], without_bundletool(w))),
    Case('--no-bundletool: skipped and said so', {'AAB manifest': 'SKIPPED, not checked: switched off'}, lambda w: ([w.apk, w.aab, '--no-bundletool'], without_bundletool(w)),
         code=0, shows='1 skipped'),
    Case('no Android SDK', {'identity': 'aapt2 not found', 'code found by name': LATER, 'JavaScript bridge': 'dexdump not found', 'components': LATER, 'version': LATER, 'permissions': LATER,
                            'manifest flags': LATER, 'asset sources': LATER, 'storage': 'zipalign not found', 'signature': 'apksigner not found'}, lambda w: ([w.apk], {'env': {'ANDROID_HOME': '/nonexistent'}})),
    Case('aapt2 prints nothing (SDK found by ANDROID_SDK_ROOT)', {'identity': 'could not be read', **{t: LATER for t in MANIFEST_CHECKS}},
         lambda w: ([w.apk], {'env': {'ANDROID_HOME': '', 'ANDROID_SDK_ROOT': w.sdk(aapt2='exit 0')}})),
    Case('dexdump prints nothing', {'components': 'its header says', 'code found by name': LATER, 'JavaScript bridge': LATER}, lambda w: ([w.apk], {'env': {'ANDROID_HOME': w.sdk(dexdump='exit 0')}})),
    Case('dexdump fails', {'components': 'boom', 'code found by name': LATER, 'JavaScript bridge': LATER}, lambda w: ([w.apk], {'env': {'ANDROID_HOME': w.sdk(dexdump='echo boom >&2; exit 3')}})),
    Case('apksigner prints nothing', {'signature': 'the APK is not signed'}, lambda w: ([w.apk], {'env': {'ANDROID_HOME': w.sdk(apksigner='exit 0')}})),
    Case('no Java and no git', {'asset sources': 'git not found', 'AAB asset sources': LATER, 'committed sources': 'git not found', 'signature': 'apksigner failed', 'AAB manifest': 'java not found', 'AAB signature': 'keytool not found'},
         lambda w: ([w.apk, w.aab], {'env': {'PATH': '/nonexistent', 'JAVA_HOME': ''}})),
]


# ---------------------------------------------------------------------------------------------------------------
def main():
    parser = argparse.ArgumentParser(description='Tests of tests/check_package.py.')
    parser.add_argument('apk', nargs='?')
    parser.add_argument('aab', nargs='?')
    parser.add_argument('--fast', action='store_true', help='only the tests that need no package and no tools')
    parser.add_argument('--only', default='', metavar='TEXT', help='only the package tests with this text in the name')
    parser.add_argument('--jobs', type=int, default=os.cpu_count() or 2)
    options = parser.parse_args()
    if options.fast == bool(options.aab):
        parser.error('give the good .apk and .aab, or --fast')
    sys.stdout.reconfigure(errors='backslashreplace')
    # some 300 short runs of Java tools: starting quickly matters more than running fast
    os.environ['JAVA_TOOL_OPTIONS'] = os.environ.get('JAVA_TOOL_OPTIONS', '') + ' -XX:TieredStopAtLevel=1 -XX:+UseSerialGC'
    warnings.simplefilter('ignore')   # zipfile warns about the double entry that one case is about
    started, results = time.monotonic(), []

    def report(name, wrong):
        results.append(not wrong)
        print('[%s] %s' % ('ok' if not wrong else 'WRONG', name), flush=True)
        for line in wrong:
            print('        ' + line.replace('\n', '\n        '), flush=True)

    for name, test in FAST:
        try:
            test()
            report(name, [])
        except Exception as e:
            report(name, ['%s: %s' % (type(e).__name__, e)])
    if not options.fast:
        cases = [c for c in CASES if options.only in c.name]
        if not cases:
            parser.error('no case has %r in its name' % options.only)
        with tempfile.TemporaryDirectory(prefix='bitik guard test ') as temp:   # with blanks, on purpose
            try:
                workshop = Workshop(temp, os.path.abspath(options.apk), os.path.abspath(options.aab))
            except (Exception, guard.Skipped) as e:
                print('The good packages cannot be used: %s: %s' % (type(e).__name__, e))
                return 1
            with concurrent.futures.ThreadPoolExecutor(max(1, options.jobs)) as pool:
                for case, wrong in zip(cases, pool.map(lambda c: c.run(workshop), cases)):
                    report(case.name, wrong)
    print('RESULT: %s, %d of %d cases as expected, %.0f s' % ('OK' if all(results) else 'FAILED', sum(results), len(results), time.monotonic() - started))
    return 0 if all(results) else 1


if __name__ == '__main__':
    sys.exit(main())
