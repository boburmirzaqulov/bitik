#!/usr/bin/env python3
"""Guard for a BUILT Bitik package: fails when something the app promises is no longer true.

    python3 tests/check_package.py <apk> [<aab>] [--expect-cert <hex>] [--max-apk-mb <float>]

Why it exists: any library may add permissions and components to the app through the manifest merger, and R8 may
drop code that is only called by name from JavaScript. Neither shows up in a diff of this repository, only in the
package itself. So the package is what is checked, after every CI build and before every release.

Exit code: 0 every check passed, 1 at least one did not, 2 wrong usage.

A check that could not run is SKIPPED, and that fails the run too: "not checked" must never look like "fine".
The one exception is a missing bundletool, which only the .aab manifest check needs.

Needs Python 3.9+ (standard library only), Java, and the Android build-tools. Reads the repository, never writes to it.
"""
import argparse
import base64
import collections
import functools
import hashlib
import html.parser
import os
import pathlib
import re
import shutil
import struct
import subprocess
import sys
import tempfile
import xml.etree.ElementTree as ElementTree
import zipfile

# ---------------------------------------------------------------------------------------------------------------
# What the package may contain. Adding a line here is a REVIEWED DECISION, not a way to make CI green: first find
# out which library wants it (app/build/outputs/logs/manifest-merger-release-report.txt names it), and prefer
# removing it in app/src/main/AndroidManifest.xml with tools:node="remove".
# ---------------------------------------------------------------------------------------------------------------
PACKAGE = 'uz.bitik.muharrir'
MIN_SDK = '24'
TARGET_SDK = '36'

# There is no allow-list for permissions on purpose: Bitik promises that it has none and cannot reach the network.

# (kind, class): the attributes that decide who can reach it. Compared exactly, so "exported" must be written out.
COMPONENTS = {
    ('activity', 'uz.bitik.muharrir.MainActivity'): {'android:exported': 'true'},
    ('activity', 'uz.bitik.muharrir.OpenActivity'): {'android:exported': 'true'},
    ('activity', 'uz.bitik.muharrir.PlayerActivity'): {'android:exported': 'false'},
    ('provider', 'uz.bitik.muharrir.FavProvider'): {'android:exported': 'false', 'android:authorities': 'uz.bitik.muharrir.fav'},
}
COMPONENT_TAGS = ('activity', 'activity-alias', 'service', 'receiver', 'provider')

# Every other element. This is an allow-list so that nothing has to be foreseen: <queries> (looks at which other
# apps are installed), <uses-library>, <uses-feature> (hides the app from devices on Play), <instrumentation>...
# are all reported. <meta-data> is let through: it grants nothing, and bundletool itself adds two of them.
MANIFEST_TAGS = {'uses-sdk', 'application'}
APPLICATION_TAGS = {'meta-data'}

NATIVE_LIBRARIES = set()   # paths such as 'lib/arm64-v8a/libexample.so'

TOP_LEVEL = {'AndroidManifest.xml', 'META-INF', 'assets', 'res', 'resources.arsc'}   # and classes*.dex
AAB_TOP_LEVEL = {'BUNDLE-METADATA', 'BundleConfig.pb', 'META-INF', 'base'}   # another name is another module

# Must never be in a package. The first group is what "packaging" in app/build.gradle.kts excludes.
LEFTOVERS = [
    (r'kotlin/|META-INF/[^/]*\.(kotlin_module|version)$|DebugProbesKt\.bin$|kotlin-tooling-metadata\.json$',
     'a Kotlin/AndroidX build leftover; see packaging.resources.excludes in app/build.gradle.kts'),
    # published means leaked for good, so this is worth a line although nothing should ever put it there
    (r'(?i).*\.(jks|keystore|p12|pfx|pem)$|(?i:.*/)?parol\.txt$', 'KEY MATERIAL: do not publish this package'),
]

APP_ORIGIN = 'https://appassets.androidplatform.net'
PAGES = ('index.html', 'editor.html', 'licenses.html')   # the only pages the app navigates to
STORED_SUFFIXES = ('.woff2', '.wasm', '.bcmap')          # keep equal to noCompress in app/build.gradle.kts
# source with the __VERSION__ placeholder -> asset where build.sh (its sed line) replaces it
VERSION_STAMPS = {'web/index.html': 'assets/index.html', 'web/errlog.js': 'assets/errlog.js'}

BUILD_TOOLS = '36.0.0'
DEFAULT_MAX_APK_MB = 8.0        # 1 MB = 1,000,000 bytes
MIN_CERT_DIGITS = 8             # a shorter --expect-cert would match a wrong key by chance
TOOL_TIMEOUT = 300              # seconds; generous, a CI machine can be slow

THIS = 'tests/check_package.py'
REPO = pathlib.Path(__file__).resolve().parent.parent
ANDROID_NS = 'http://schemas.android.com/apk/res/android'
JS_INTERFACE = 'JavascriptInterface'


class Failed(Exception):
    """The invariant is broken, or a tool failed. Carries one message per problem."""

    def __init__(self, *problems):
        super().__init__(*problems)
        self.problems = [str(p) for p in problems]


class Skipped(Exception):
    """The check could not be performed. Fails the run unless harmless."""

    def __init__(self, reason, harmless=False):
        super().__init__(reason)
        self.harmless = harmless


def fail_if(problems):
    if problems:
        raise Failed(*problems)


# ---------------------------------------------------------------------------------------------------------------
# Tools
# ---------------------------------------------------------------------------------------------------------------
def android_home():
    return pathlib.Path(os.environ.get('ANDROID_HOME') or '/opt/android')


def build_tool(name):
    root = android_home() / 'build-tools'
    numbers = lambda p: [int(n) for n in re.findall(r'\d+', p.name)]
    installed = sorted((p for p in root.glob('*') if p.is_dir()), key=numbers, reverse=True)
    for folder in [root / BUILD_TOOLS] + installed:
        if (folder / name).is_file():
            return str(folder / name)
    raise Skipped('%s not found under %s: install build-tools %s or set ANDROID_HOME' % (name, root, BUILD_TOOLS))


def java_tool(name):
    home = os.environ.get('JAVA_HOME')
    found = (home and shutil.which(name, path=os.path.join(home, 'bin'))) or shutil.which(name)
    if not found:
        raise Skipped('%s not found: install a JDK or set JAVA_HOME' % name)
    return found


def bundletool():
    paths = [os.environ.get('BUNDLETOOL_JAR'), android_home() / 'bundletool' / 'bundletool-all.jar']
    for path in paths:
        if path and os.path.isfile(path):
            return [java_tool('java'), '-jar', str(path)]
    raise Skipped('bundletool not found (BUNDLETOOL_JAR, or %s)' % paths[1], harmless=True)


def run(command, stdout=None):
    """Runs a tool and returns its output (or writes it to the open file `stdout`). Any failure is a failed check."""
    name = os.path.basename(command[0])
    try:
        done = subprocess.run(command, stdout=stdout or subprocess.PIPE, stderr=subprocess.PIPE, timeout=TOOL_TIMEOUT)
    except subprocess.TimeoutExpired:
        raise Failed('%s did not finish within %d s' % (name, TOOL_TIMEOUT))
    except OSError as e:
        raise Failed('%s could not be started: %s' % (name, e))
    text = lambda raw: (raw or b'').decode('utf-8', 'replace')
    if done.returncode:
        said = [l for l in (text(done.stderr) + '\n' + text(done.stdout)).splitlines() if l.strip() and not l.startswith('Picked up ')]
        raise Failed('%s failed (exit code %d): %s' % (name, done.returncode, ' | '.join(said[:8]) or 'it printed nothing'))
    return text(done.stdout)


# ---------------------------------------------------------------------------------------------------------------
# Manifest: the same small tree from an APK (binary XML, through aapt2) and an AAB (through bundletool)
# ---------------------------------------------------------------------------------------------------------------
class Element:
    def __init__(self, tag):
        self.tag, self.attrs, self.children = tag, {}, []

    def all(self):
        yield self
        for child in self.children:
            yield from child.all()

    def named(self, *tags):
        return [c for c in self.children if c.tag in tags]


def short_name(attribute):
    return attribute.replace('{%s}' % ANDROID_NS, 'android:').replace(ANDROID_NS + ':', 'android:')


def manifest_from_xmltree(text):
    """Parses 'aapt2 dump xmltree'. A line it does not know is an error: it could be the one that matters."""
    root, stack = None, []   # stack: (indent, element)
    for line in text.splitlines():
        indent, body = len(line) - len(line.lstrip()), line.strip()
        if not body or body.startswith(('N: ', 'T: ')):
            continue
        element = re.match(r'E: (\S+) \(line=\d+\)$', body)
        attribute = re.match(r'A: ([^=]+?)(?:\(0x[0-9a-f]+\))?=(.*)$', body)
        if element:
            node = Element(element.group(1))
            while stack and stack[-1][0] >= indent:
                stack.pop()
            if stack:
                stack[-1][1].children.append(node)
            elif root is None:
                root = node
            else:
                raise Failed('aapt2 printed two root elements: its format changed, fix manifest_from_xmltree() in ' + THIS)
            stack.append((indent, node))
        elif attribute and stack:
            value = attribute.group(2)
            quoted = re.match(r'"(.*)" \(Raw: ".*"\)$', value) or re.match(r'"(.*)"$', value)
            stack[-1][1].attrs[short_name(attribute.group(1))] = quoted.group(1) if quoted else value
        else:
            raise Failed('unknown line in the aapt2 output: %r; its format changed, fix manifest_from_xmltree() in %s' % (body[:120], THIS))
    return checked_manifest(root)


def manifest_from_xml(text):
    def convert(source):
        node = Element(source.tag)
        node.attrs = {short_name(k): v for k, v in source.attrib.items()}
        node.children = [convert(c) for c in source]
        return node
    try:
        return checked_manifest(convert(ElementTree.fromstring(text.strip())))
    except ElementTree.ParseError as e:
        raise Failed('bundletool did not print a readable manifest: %s' % e)


def checked_manifest(root):
    """An empty or half-read manifest has no permissions either, so make sure that this is a whole one."""
    if root is None or root.tag != 'manifest' or len(root.named('application')) != 1 or len(root.named('uses-sdk')) != 1:
        raise Failed('the manifest could not be read: expected <manifest> with one <application> and one <uses-sdk>')
    return root


def class_name(manifest, name):
    """android:name may be short: '.MainActivity' or 'MainActivity' (the pipeline before 3.10.0 kept it that way)."""
    package = manifest.attrs.get('package', '')
    return package + name if name.startswith('.') else name if '.' in name else package + '.' + name


# These return a list of problems, so the APK and the AAB are held to the same rules.
def identity_problems(manifest):
    sdk = manifest.named('uses-sdk')[0].attrs
    facts = [('package', manifest.attrs.get('package'), PACKAGE),
             ('minSdkVersion', sdk.get('android:minSdkVersion'), MIN_SDK),
             ('targetSdkVersion', sdk.get('android:targetSdkVersion'), TARGET_SDK)]
    return ['%s is %s, expected %s (app/build.gradle.kts and the top of %s must agree)' % (what, got, want, THIS)
            for what, got, want in facts if got != want]


def version_problems(manifest, version):
    facts = [('versionCode', 'VERSION_CODE'), ('versionName', 'VERSION_NAME')]
    return ['%s is %s, but version.properties says %s: this package was built from another version'
            % (attr, manifest.attrs.get('android:' + attr), version[key])
            for attr, key in facts if manifest.attrs.get('android:' + attr) != version[key]]


def permission_problems(manifest):
    # "permission" anywhere in the tag: uses-permission, uses-permission-sdk-23, permission, permission-group, -tree
    problems = ['<%s> %s: Bitik declares NO permissions. A library probably added it (AndroidX core, which Compose needs, '
                'and Media3 do); the manifest-merger report names it; remove it with tools:node="remove"'
                % (e.tag, e.attrs.get('android:name', '(no name)')) for e in manifest.all() if 'permission' in e.tag.lower()]
    # apps that share a user id share their permissions too, so INTERNET could come from another app
    if 'android:sharedUserId' in manifest.attrs:
        problems.append('android:sharedUserId is set: the app would get the permissions of every app that shares it')
    return problems


def component_problems(manifest):
    problems, seen = [], collections.Counter()
    for e in manifest.named('application')[0].named(*COMPONENT_TAGS):
        key = (e.tag, class_name(manifest, e.attrs.get('android:name', '')))
        seen[key] += 1
        if key not in COMPONENTS:
            problems.append('unexpected <%s> %s (exported=%s): probably added by the library that owns this class; if it is needed '
                            'after review, add it to COMPONENTS in %s' % (key + (e.attrs.get('android:exported', 'not set'), THIS)))
            continue
        problems += ['<%s> %s: %s is %s, expected %s (COMPONENTS in %s)' % (key + (attr, e.attrs.get(attr, 'not set'), want, THIS))
                     for attr, want in COMPONENTS[key].items() if e.attrs.get(attr) != want]
    problems += ['<%s> %s is missing from the manifest' % key for key in COMPONENTS if not seen[key]]
    problems += ['<%s> %s is declared %d times' % (key + (n,)) for key, n in seen.items() if n > 1]
    return problems


def flag_problems(manifest):
    application = manifest.named('application')[0]
    advice = {
        'android:debuggable': 'anyone with a cable could read the app\'s data; build the release variant',
        'android:testOnly': 'Play refuses it and phones do not install it',
        'android:usesCleartextTraffic': 'nothing in Bitik loads from the network',
    }
    # only "absent" and "false" are fine: a resource reference (@0x7f...) could be true on some phones
    problems = ['%s is %s: %s' % (attr, application.attrs[attr], why) for attr, why in advice.items()
                if application.attrs.get(attr, 'false') != 'false']
    for parent, allowed, where in ((manifest, MANIFEST_TAGS, 'MANIFEST_TAGS'), (application, APPLICATION_TAGS, 'APPLICATION_TAGS')):
        for e in parent.children:
            # permissions, and components inside <application>, have their own checks with better advice
            elsewhere = 'permission' in e.tag.lower() or (parent is application and e.tag in COMPONENT_TAGS)
            if e.tag not in allowed and not elsewhere:
                problems.append('unexpected <%s> %s in <%s>: probably added by a library; if it is needed after review, add it to %s in %s'
                                % (e.tag, e.attrs.get('android:name', ''), parent.tag, where, THIS))
    return problems


# ---------------------------------------------------------------------------------------------------------------
# JavaScript bridge: what the sources promise
# ---------------------------------------------------------------------------------------------------------------
# cls: the class as named in the dex. exact is False for an anonymous or local class: its name is the compiler's
# choice ('Outer$1', 'Outer$onCreate$1'), so then cls is only the named class around it.
BridgeMethod = collections.namedtuple('BridgeMethod', 'cls exact name where')


def blank_comments_and_strings(text, kotlin):
    """Replaces comments, strings and characters by blanks (line breaks stay), so braces and names can be trusted."""
    out, n = [], len(text)

    def drop(start, end, show):
        if show:
            out.append(re.sub(r'[^\n]', ' ', text[start:end]))
        return end

    def string_end(i):
        quote = '"""' if text.startswith('"""', i) else '"'
        i += len(quote)
        while i < n:
            if text[i] == '\\' and not (kotlin and quote == '"""'):
                i += 2
            elif kotlin and text.startswith('${', i):
                i = code(i + 2, inside_string=True)
            elif text.startswith(quote, i):
                i += len(quote)
                while quote == '"""' and i < n and text[i] == '"':   # """a"""" ends with a quote of its own
                    i += 1
                return i
            else:
                i += 1
        return n

    def comment_end(i):
        depth, i = 1, i + 2
        while i < n and depth:
            if kotlin and text.startswith('/*', i):   # Kotlin nests them, Java does not
                depth, i = depth + 1, i + 2
            elif text.startswith('*/', i):
                depth, i = depth - 1, i + 2
            else:
                i += 1
        return i

    def code(i, inside_string=False):
        show, depth = not inside_string, 0
        while i < n:
            c = text[i]
            if text.startswith('//', i):
                end = text.find('\n', i)
                i = drop(i, n if end < 0 else end, show)
            elif text.startswith('/*', i):
                i = drop(i, comment_end(i), show)
            elif c == '"':
                i = drop(i, string_end(i), show)
            elif c == "'":
                literal = re.compile(r"'(\\.[^'\n]*|[^'\\\n]+)'").match(text, i)
                i = drop(i, literal.end() if literal else i + 1, show)
            else:
                if inside_string and c == '}' and depth == 0:
                    return i + 1
                depth += (c == '{') - (c == '}')
                if show:
                    out.append(c)
                i += 1
        return n

    code(0)
    return ''.join(out)


def bridge_methods_in(text, path):
    """All @JavascriptInterface methods of one source file. An annotation it cannot attach to a method is an error."""
    kotlin = path.endswith('.kt')
    clean = blank_comments_and_strings(text, kotlin)
    tokens = [(m.group().strip('`'), clean.count('\n', 0, m.start()) + 1) for m in re.finditer(r'`[^`\n]+`|[A-Za-z_$][\w$]*|[^\s\w]', clean)]
    word = lambda i: tokens[i][0] if 0 <= i < len(tokens) else ''
    is_name = lambda i: re.match(r'[A-Za-z_$]', word(i)) is not None
    package = re.search(r'^\s*package\s+([\w.]+)', clean, re.M)
    prefix = package.group(1) + '.' if package else ''
    methods, scopes, pending = [], [], None   # scopes: '(' or ('{', class name or None); pending: (class name, depth)

    def error(line, why):
        raise Failed('%s:%d: %s' % (path, line, why))

    def skip_brackets(i, opening, closing):
        depth = 0
        while i < len(tokens):
            depth += (word(i) == opening) - (word(i) == closing)
            i += 1
            if not depth:
                break
        return i

    def skip_annotation(i):   # @a.b.C(...), i at the '@'
        i += 2
        while word(i) == '.':
            i += 2
        return skip_brackets(i, '(', ')') if word(i) == '(' else i

    def method_after(i):
        """The name of the method declared from token i on, or None if that is not an ordinary method."""
        if word(i) == '(':
            i = skip_brackets(i, '(', ')')
        while i < len(tokens):
            if word(i) == '@':
                i = skip_annotation(i)
            elif kotlin and word(i) == 'fun':
                i = skip_brackets(i + 1, '<', '>') if word(i + 1) == '<' else i + 1
                return word(i) if is_name(i) and word(i + 1) == '(' else None
            elif not kotlin and word(i) == '(':
                return word(i - 1) if is_name(i - 1) else None
            elif word(i) in ('{', '}', ';', '=', '(') or (kotlin and not is_name(i)):
                return None
            else:
                i += 1
        return None

    for i, (token, line) in enumerate(tokens):
        if token in ('(', '['):
            scopes.append('(')
        elif token == '{':
            body = pending is not None and pending[1] == len(scopes)
            scopes.append(('{', pending[0] if body else None))
            pending = None if body else pending
        elif token in (')', ']', '}'):
            if not scopes or (token == '}') != (scopes[-1] != '('):
                error(line, 'brackets do not match; bridge_methods_in() in %s cannot read this file' % THIS)
            scopes.pop()
            if pending and pending[1] > len(scopes):   # the block around a class without a body has ended
                pending = None
        elif token == ';' or (kotlin and token in ('fun', 'val', 'var', 'typealias')):
            # a Kotlin class may have no body: the next '{' is not its own
            pending = None if pending and pending[1] == len(scopes) else pending
        elif token in ('class', 'interface') and word(i - 1) not in ('.', ':') or token == ('object' if kotlin else 'enum') or (
                not kotlin and token == 'record' and is_name(i + 1) and word(i + 2) in ('(', '<')):
            if word(i + 1) in (':', '{'):   # object : Listener { }, companion object { }
                pending = ('Companion', len(scopes)) if word(i - 1) == 'companion' else None
            elif is_name(i + 1) and word(i + 1) not in ('class', 'interface'):
                pending = (word(i + 1), len(scopes))
        elif token == JS_INTERFACE:
            start = i
            while word(start - 1) == '.':
                start -= 2
            if word(start - 1) == 'import':
                if word(i + 1) == 'as':
                    error(line, 'import it under its own name, this check does not follow aliases')
                continue
            name = method_after(i + 1) if word(start - 1) == '@' else None
            if name is None:
                error(line, 'cannot tell which method this @%s belongs to; put it directly on a method, or teach '
                            'bridge_methods_in() in %s this form' % (JS_INTERFACE, THIS))
            classes = []
            for scope in scopes:
                if scope == '(' or scope[1] is None:
                    break
                classes.append(scope[1])
            if not classes:
                error(line, '@%s outside a named class' % JS_INTERFACE)
            methods.append(BridgeMethod(prefix + '$'.join(classes), len(classes) == len(scopes), name, '%s:%d' % (path, line)))
    if scopes:
        error(tokens[-1][1], 'brackets do not match; bridge_methods_in() in %s cannot read this file' % THIS)
    return methods


def bridge_methods_in_sources():
    root = REPO / 'app' / 'src' / 'main'
    files = sorted(p for p in root.rglob('*') if p.suffix in ('.java', '.kt') and p.is_file())
    methods, problems = [], []
    for path in files:
        text = path.read_text(encoding='utf-8')
        if JS_INTERFACE in text:
            try:
                methods += bridge_methods_in(text, path.relative_to(REPO).as_posix())
            except Failed as e:
                problems += e.problems
    fail_if(problems)
    if not methods:
        raise Failed('found no @%s method in %d source file(s) under %s: the page could not talk to the app at all, '
                     'or bridge_methods_in() in %s is broken' % (JS_INTERFACE, len(files), root, THIS))
    return methods


# ---------------------------------------------------------------------------------------------------------------
# Dex: what is really in the package
# ---------------------------------------------------------------------------------------------------------------
class Dex:
    def __init__(self):
        self.classes = set()
        self.public = collections.Counter()      # (class, method name) -> how many overloads are public
        self.annotated = collections.Counter()   # ... and how many carry @JavascriptInterface


def read_dex(raw, path, dex):
    """Adds one classes*.dex (its bytes, also saved as `path`) to `dex`, from the text that dexdump prints."""
    dump = path.with_suffix('.txt')
    with open(dump, 'wb') as f:
        run([build_tool('dexdump'), '-a', '-n', str(path)], stdout=f)
    # dexdump prints "Class #7 annotations:" with method names BEFORE "Class #7 -" with the name of the class
    current, method, name, count, annotations = None, None, None, 0, []
    with open(dump, encoding='utf-8', errors='replace') as lines:
        for line in lines:
            if line.startswith('Class #'):
                if line.rstrip().endswith('annotations:'):
                    annotations = []
                current = method = name = None
            elif line.startswith('Annotations on '):
                found = re.match(r"Annotations on method #\d+ '(.*)'$", line.rstrip())   # not "... parameters"
                method = found.group(1) if found else None
            elif method and re.match(r'\s+VISIBILITY_RUNTIME Landroid/webkit/%s;' % JS_INTERFACE, line):
                annotations.append(method)
            elif line.startswith('  Class descriptor '):
                current = re.search(r"'L(.*);'", line).group(1).replace('/', '.')
                dex.classes.add(current)
                dex.annotated.update((current, m) for m in annotations)
                count, annotations = count + 1, []
            elif current and line.startswith('      name '):
                name = re.search(r"'(.*)'", line).group(1)
            elif current and name and line.startswith('      access '):
                if re.search(r'\bPUBLIC\b', line):   # fields are counted too, which does no harm
                    dex.public[current, name] += 1
                name = None
    expected = struct.unpack_from('<I', raw, 96)[0]   # class_defs_size in the dex header
    if not count or count != expected:
        raise Failed('dexdump listed %d classes of %s, its header says %d: read_dex() in %s cannot be trusted' % (count, path.name, expected, THIS))


# ---------------------------------------------------------------------------------------------------------------
# Web pages
# ---------------------------------------------------------------------------------------------------------------
class Page(html.parser.HTMLParser):
    """Collects the CSP tags and scripts of a page. A real parser, so a commented-out CSP does not count."""

    def __init__(self, text):
        super().__init__(convert_charrefs=True)
        self.policies, self.inline, self.scripts_before_policy, self.in_script = [], [], 0, False
        self.feed(text)
        self.close()

    def handle_starttag(self, tag, attrs):
        attrs = dict(attrs)
        if tag == 'meta' and (attrs.get('http-equiv') or '').strip().lower() == 'content-security-policy':
            self.policies.append(attrs.get('content') or '')
        elif tag == 'script':
            self.scripts_before_policy += not self.policies
            self.in_script = 'src' not in attrs
            if self.in_script:
                self.inline.append('')

    def handle_data(self, data):
        if self.in_script:
            self.inline[-1] += data

    def handle_endtag(self, tag):
        if tag == 'script':
            self.in_script = False


def page_problems(text, assets):
    page = Page(text)
    if len(page.policies) != 1:
        return ['%d Content-Security-Policy tags, expected exactly 1 (build.sh adds it)' % len(page.policies)]
    problems, policy = [], {}
    if page.scripts_before_policy:
        problems.append('%d <script> before the CSP tag: the policy does not apply to them' % page.scripts_before_policy)
    for part in page.policies[0].split(';'):
        name, *sources = part.split() or ['']
        if name.lower() in policy:
            problems.append('CSP names %s twice; the browser ignores the second' % name)
        elif name:
            policy[name.lower()] = sources
    # default-src is what covers every directive that is not written out
    problems += ['CSP has no %s' % name for name in ('default-src', 'script-src') if not policy.get(name)]
    for name, sources in policy.items():
        for source in sources:
            low = source.lower()
            if name.startswith('script-src') or name == 'worker-src':
                # Files are named one by one. The bare origin or 'self' would also cover /__file/..., that is,
                # the document the user opened, and a hostile document must never run as code.
                file = source[len(APP_ORIGIN) + 1:] if source.startswith(APP_ORIGIN + '/') else ''
                if file.endswith('.js') and '*' not in file:
                    if file not in assets:
                        problems.append('CSP %s allows %s, but assets/%s is not in the package' % (name, source, file))
                elif not (low == "'wasm-unsafe-eval'" or re.match(r"'sha(256|384|512)-[\w+/=-]+'$", low)):
                    problems.append("CSP %s has %s: only the app's own .js files, hashes and 'wasm-unsafe-eval' are allowed" % (name, source))
            elif not (low.startswith("'") or low in ('data:', 'blob:') or low == APP_ORIGIN or low.startswith(APP_ORIGIN + '/')) or '*' in low:
                problems.append('CSP %s has %s: a page of Bitik loads nothing from outside the app' % (name, source))
    for script in page.inline:
        digest = "'sha256-%s'" % base64.b64encode(hashlib.sha256(script.encode('utf-8')).digest()).decode()
        if digest not in policy.get('script-src', []):
            problems.append('an inline <script> has no hash in the CSP, so it will not run: %r...' % script.strip()[:50])
    return problems


def version_stamps(source, stamped):
    """The values that replaced __VERSION__ in an asset, found by the text around each placeholder in its source."""
    values = []
    for m in re.finditer(r'([^\n]{0,30})__VERSION__([^\n]{0,15})', source):
        found = re.findall(re.escape(m.group(1)) + r'([^\s\'"<>]+?)' + re.escape(m.group(2)), stamped)
        values.append(found[0] if len(found) == 1 else None)
    return values


# ---------------------------------------------------------------------------------------------------------------
# The package under test; everything slow is read once
# ---------------------------------------------------------------------------------------------------------------
class Package:
    def __init__(self, options, temp):
        self.apk, self.aab = options.apk, options.aab
        self.expect_cert, self.max_apk_mb = options.expect_cert, options.max_apk_mb
        self.temp = pathlib.Path(temp)

    @functools.cached_property
    def apk_zip(self):
        return open_zip(self.apk)

    @functools.cached_property
    def aab_zip(self):
        return open_zip(self.aab)

    @functools.cached_property
    def manifest(self):
        return manifest_from_xmltree(run([build_tool('aapt2'), 'dump', 'xmltree', '--file', 'AndroidManifest.xml', self.apk]))

    @functools.cached_property
    def version(self):
        lines = (REPO / 'version.properties').read_text(encoding='utf-8').splitlines()
        values = dict((part.strip() for part in line.split('=', 1)) for line in lines if '=' in line and not line.lstrip().startswith('#'))
        if not values.get('VERSION_CODE') or not values.get('VERSION_NAME'):
            raise Failed('VERSION_CODE or VERSION_NAME is missing in version.properties')
        return values

    @functools.cached_property
    def dex(self):
        names = sorted(n for n in self.apk_zip.namelist() if re.match(r'classes\d*\.dex$', n))
        # Android stops at the first gap, so code in a later file would silently not exist
        if set(names) != {'classes%s.dex' % (i or '') for i in [0, *range(2, len(names) + 1)]}:
            raise Failed('dex files are %s, expected classes.dex, classes2.dex, ... without gaps' % (names or 'missing'))
        dex = Dex()
        for name in names:
            raw = self.apk_zip.read(name)
            (self.temp / name).write_bytes(raw)
            read_dex(raw, self.temp / name, dex)
        return dex

    def asset(self, name):
        try:
            return self.apk_zip.read(name).decode('utf-8')
        except KeyError:
            raise Failed('%s is not in the package' % name)


def open_zip(path):
    package = zipfile.ZipFile(path)
    names = package.namelist()
    # two entries with one name: one tool may check the first while Android runs the second
    twice = sorted(n for n, times in collections.Counter(names).items() if times > 1)
    if not names or twice:
        raise Failed('%s has no entries' % path if not names else '%s holds these entries more than once: %s' % (path, listed(twice)))
    return package


def listed(names, most=6):
    names = list(names)
    return ', '.join(names[:most]) + (' and %d more' % (len(names) - most) if len(names) > most else '')


# ---------------------------------------------------------------------------------------------------------------
# The checks: each returns one line about what it saw, or raises Failed / Skipped
# ---------------------------------------------------------------------------------------------------------------
def check_identity(p):
    fail_if(identity_problems(p.manifest))
    return '%s, minSdk %s, targetSdk %s' % (PACKAGE, MIN_SDK, TARGET_SDK)


def check_version(p):
    want = p.version['VERSION_NAME']
    problems, stamps = version_problems(p.manifest, p.version), 0
    for source, asset in VERSION_STAMPS.items():
        values = version_stamps((REPO / source).read_text(encoding='utf-8'), p.asset(asset))
        if not values:
            problems.append('no __VERSION__ placeholder in %s: update VERSION_STAMPS in %s' % (source, THIS))
        stamps += len(values)
        problems += ['%s shows version %s, but version.properties says %s' % (asset, v or '(stamp not found)', want) for v in values if v != want]
    fail_if(problems)
    return '%s (%s), the same in version.properties and %d stamps in the web pages' % (want, p.version['VERSION_CODE'], stamps)


def check_permissions(p):
    problems = permission_problems(p.manifest)
    # The promise that matters most is read twice: badging is aapt2's own reading, not ours.
    badging = run([build_tool('aapt2'), 'dump', 'badging', p.apk])
    if not badging.startswith("package: name='"):
        problems.append('aapt2 dump badging printed nothing usable: %r' % badging[:80])
    if not problems:
        problems += ['aapt2 dump badging reports: ' + l for l in badging.splitlines() if re.match(r'\s*(uses-)?(implied-)?permission', l)]
    fail_if(problems)
    return 'none declared, so no INTERNET: the app cannot reach the network'


def check_components(p):
    problems = component_problems(p.manifest)
    # Android creates these by name; a class that R8 removed crashes only when the user gets there
    problems += ['%s is in the manifest but not in the dex: R8 removed or renamed it' % name for _, name in COMPONENTS if name not in p.dex.classes]
    fail_if(problems)
    return '%d known components with the expected access, and their classes are in the dex' % len(COMPONENTS)


def check_flags(p):
    fail_if(flag_problems(p.manifest))
    return 'not debuggable, not testOnly, no cleartext traffic, no unexpected elements'


def check_bridge(p):
    promised, dex, problems, matched = bridge_methods_in_sources(), p.dex, [], set()
    named = {m.cls for m in promised if m.exact}   # their methods must not stand in for those of an anonymous class
    # overloads share a name, so they are counted: losing one of two must be noticed
    for (cls, exact, name), n in collections.Counter((m.cls, m.exact, m.name) for m in promised).items():
        where = next(m.where for m in promised if (m.cls, m.exact, m.name) == (cls, exact, name))
        fits = lambda key: key[1] == name and (key[0] == cls if exact else key[0].startswith(cls + '$') and key[0] not in named)
        public = sum(c for key, c in dex.public.items() if fits(key))
        annotated = [key for key in dex.annotated if fits(key)]
        matched.update(annotated)
        label = '%s.%s() from %s' % (cls if exact else cls + '$(anonymous)', name, where)
        if public < n:
            problems.append('%s is not a public method in the dex: R8 removed or renamed it, and every call from JavaScript '
                            'would fail; see -keepclassmembers in app/proguard-rules.pro' % label)
        elif sum(dex.annotated[key] for key in annotated) < n:
            problems.append('%s lost its @%s in the dex, so JavaScript cannot call it; see app/proguard-rules.pro' % (label, JS_INTERFACE))
    # the other direction proves that the source scan did not overlook anything
    problems += ['%s.%s() can be called from JavaScript but is not in the sources: the package is from other sources, or '
                 'bridge_methods_in() in %s overlooked it' % (key + (THIS,)) for key in sorted(set(dex.annotated) - matched) if key[0].startswith(PACKAGE + '.')]
    fail_if(problems)
    return 'all %d @%s methods of the sources are in the dex, public and annotated' % (len(promised), JS_INTERFACE)


def check_web(p):
    names = [n for n in p.apk_zip.namelist() if n.startswith('assets/') and not n.endswith('/')]
    pages = {n for n in names if n.endswith(('.html', '.htm', '.xhtml'))}
    expected = {'assets/' + page for page in PAGES}
    problems = ['%s is not in the package' % n for n in sorted(expected - pages)]
    problems += ['%s is a page this check does not know: give it a CSP in build.sh and add it to PAGES in %s' % (n, THIS) for n in sorted(pages - expected)]
    problems += ['%s still holds the placeholder __VERSION__: see the sed line in build.sh' % n for n in names if b'__VERSION__' in p.apk_zip.read(n)]
    assets = {n[len('assets/'):] for n in names}
    for name in sorted(expected & pages):
        problems += ['%s: %s' % (name, problem) for problem in page_problems(p.asset(name), assets)]
    fail_if(problems)
    return '%d pages, each with one strict CSP; no placeholder in %d assets' % (len(expected), len(names))


def check_storage(p):
    problems, counts = [], []
    for suffix in STORED_SUFFIXES:
        entries = [i for i in p.apk_zip.infolist() if i.filename.endswith(suffix)]
        packed = [i.filename for i in entries if i.compress_type != zipfile.ZIP_STORED]
        if not entries:
            problems.append('no *%s in the package; if it was dropped on purpose, remove it from STORED_SUFFIXES in %s' % (suffix, THIS))
        if packed:
            problems.append('%d of %d *%s compressed, the WebView reads them straight from the package: %s; see noCompress in '
                            'app/build.gradle.kts' % (len(packed), len(entries), suffix, listed(packed)))
        counts.append('%d %s' % (len(entries), suffix))
    # From targetSdk 30 on Android refuses to install a package whose resources.arsc is compressed or unaligned
    table = [i for i in p.apk_zip.infolist() if i.filename == 'resources.arsc']
    if not table or table[0].compress_type != zipfile.ZIP_STORED:
        problems.append('resources.arsc is %s: Android 11+ refuses to install the package' % ('compressed' if table else 'missing'))
    fail_if(problems)
    try:
        run([build_tool('zipalign'), '-c', '4', p.apk])
    except Failed as e:
        raise Failed('stored files do not start at a multiple of 4 bytes, so Android 11+ may refuse the package; it was changed '
                     'after bundletool made it, or zipalign broke: %s' % e)
    return 'stored uncompressed: %s, resources.arsc; zipalign is satisfied' % ', '.join(counts)


def leftover_problems(names):
    """`names` as they are (or will be) inside an APK."""
    problems = []
    for pattern, why in LEFTOVERS:
        found = [n for n in names if re.match(pattern, n)]
        if found:
            problems.append('%s: %s' % (listed(found), why))
    native = [n for n in names if (n.startswith('lib/') or n.endswith('.so')) and n not in NATIVE_LIBRARIES]
    if native:
        problems.append('native code: %s; a library brought it. After review, add it to NATIVE_LIBRARIES in %s' % (listed(native), THIS))
    return problems


def check_contents(p):
    names = p.apk_zip.namelist()
    problems = leftover_problems(names)
    strange = sorted({top for top in (n.split('/')[0] for n in names) if top not in TOP_LEVEL and not re.match(r'classes\d*\.dex$', top)})
    if strange:
        problems.append('unexpected at the top level: %s; a library probably brought it. Exclude it under "packaging" in '
                        'app/build.gradle.kts, or after review add it to TOP_LEVEL in %s' % (listed(strange), THIS))
    fail_if(problems)
    return '%d entries, no leftovers, no native code, nothing unexpected' % len(names)


def signer_note(p, digests, what):
    """Compares the signer with --expect-cert, and says so when nobody asked for that."""
    if not digests:
        raise Failed('no SHA-256 of a signer certificate was found for the %s' % what)
    shown = ', '.join(digests)
    if not p.expect_cert:
        return 'signer SHA-256 %s; NOT PINNED: no --expect-cert, so any key would pass (CI uses a throwaway key)' % shown
    if not all(p.expect_cert in d for d in digests):
        raise Failed('signed with %s, which does not contain the expected %s: this is NOT the expected key, do not publish it' % (shown, p.expect_cert))
    return 'signer SHA-256 %s, matches --expect-cert' % shown


def check_signature(p):
    out = run([build_tool('apksigner'), 'verify', '--print-certs', p.apk])
    lines = [l for l in out.splitlines() if not l.startswith('Source Stamp')]   # that is Play's own stamp, not the signer
    digests = sorted({m.group(1).lower() for m in (re.search(r'certificate SHA-256 digest: ([0-9a-fA-F]{64})\s*$', l) for l in lines) if m})
    return signer_note(p, digests, 'APK')


def check_size(p):
    apk = os.path.getsize(p.apk) / 1e6
    sizes = 'APK %.2f MB' % apk + (', AAB %.2f MB' % (os.path.getsize(p.aab) / 1e6) if p.aab else '')
    if not apk <= p.max_apk_mb:
        raise Failed('%s: the APK is over the limit of %.2f MB; if the growth is intended, raise the limit (--max-apk-mb or '
                     'DEFAULT_MAX_APK_MB in %s)' % (sizes, p.max_apk_mb, THIS))
    return '%s (limit for the APK %.2f MB)' % (sizes, p.max_apk_mb)


def check_aab_contents(p):
    bundle = p.aab_zip
    damaged = bundle.testzip()
    if damaged:
        raise Failed('%s is damaged in the bundle (wrong checksum)' % damaged)
    names = bundle.namelist()
    needed = ('base/manifest/AndroidManifest.xml', 'base/dex/classes.dex', 'base/assets/index.html')
    fail_if(['%s is not in the bundle' % n for n in needed if n not in names])
    strange = sorted({n.split('/')[0] for n in names} - AAB_TOP_LEVEL)
    problems = ['unexpected at the top level of the bundle: %s (another module?); see AAB_TOP_LEVEL in %s' % (listed(strange), THIS)] if strange else []
    problems += leftover_problems([re.sub(r'^base/(root/)?', '', n) for n in names if n.startswith('base/')])
    # the compiled manifest keeps names as plain text, so this much is certain even without bundletool
    if b'uses-permission' in bundle.read(needed[0]):
        problems.append('the manifest in the bundle holds "uses-permission": Bitik declares NO permissions')
    # The APK is what gets tested and the AAB is what gets published: they must hold the same app.
    def content(package, folders):
        return {re.sub(r'^base/(dex/)?', '', i.filename): i.CRC for i in package.infolist() if re.match(folders, i.filename) and not i.is_dir()}
    apk, aab = content(p.apk_zip, r'assets/|classes\d*\.dex$'), content(bundle, r'base/(assets|dex)/')
    differ = sorted(n for n in apk.keys() | aab.keys() if apk.get(n) != aab.get(n))
    if differ:
        problems.append('code or assets differ between the APK and the AAB, so they are not from one build: ' + listed(differ))
    fail_if(problems)
    return 'valid, no leftovers; its %d dex and asset files are identical to those in the APK' % len(aab)


def check_aab_manifest(p):
    m = manifest_from_xml(run(bundletool() + ['dump', 'manifest', '--bundle=' + p.aab]))
    fail_if(identity_problems(m) + version_problems(m, p.version) + permission_problems(m) + component_problems(m) + flag_problems(m))
    return 'same package, version and components as required of the APK, no permissions'


def check_aab_signature(p):
    # Play accepts only the upload key, and apksigner does not read bundles. keytool also verifies the signed files.
    out = run([java_tool('keytool'), '-J-Duser.language=en', '-printcert', '-jarfile', p.aab])
    # the first certificate of each signer is its own; the rest would be its issuers
    digests = {m.group(1).replace(':', '').lower() for m in re.finditer(r'Signer #\d+:.*?SHA-?256: ((?:[0-9A-F]{2}:){31}[0-9A-F]{2})', out, re.S)}
    note = signer_note(p, sorted(digests), 'AAB (is it signed?)')
    # keytool says nothing about files that were added after signing: those are not listed in the signed manifest
    signed = re.sub(r'\r?\n ', '', p.aab_zip.read('META-INF/MANIFEST.MF').decode('utf-8'))   # long lines are folded
    unsigned = sorted(set(n for n in p.aab_zip.namelist() if not n.startswith('META-INF/')) - set(re.findall(r'^Name: (.*?)\r?$', signed, re.M)))
    if unsigned:
        raise Failed('added to the bundle after it was signed: %s' % listed(unsigned))
    return note


CHECKS = [
    ('identity', check_identity),
    ('version', check_version),
    ('permissions', check_permissions),
    ('components', check_components),
    ('manifest flags', check_flags),
    ('JavaScript bridge', check_bridge),
    ('web assets', check_web),
    ('storage', check_storage),
    ('contents', check_contents),
    ('signature', check_signature),
    ('size', check_size),
]
AAB_CHECKS = [
    ('AAB contents', check_aab_contents),
    ('AAB manifest', check_aab_manifest),
    ('AAB signature', check_aab_signature),
]


def perform(check, package):
    """-> (mark, lines, whether the run may still succeed)"""
    try:
        return 'PASS', [check(package)], True
    except Skipped as e:
        return 'SKIP', ['SKIPPED, not checked: %s' % e], e.harmless
    except Failed as e:
        return 'FAIL', e.problems, False
    except Exception as e:   # a surprise (damaged zip, missing file, a bug here) is never a pass
        return 'FAIL', ['the check itself broke: %s: %s' % (type(e).__name__, e)], False


def certificate_part(text):
    digits = re.sub(r'[\s:]', '', text).lower()
    # an empty value (an unset variable in CI) is part of every digest: it would switch the check off unnoticed
    if not re.match(r'[0-9a-f]{%d,64}$' % MIN_CERT_DIGITS, digits):
        raise argparse.ArgumentTypeError('expected %d to 64 hex digits of the SHA-256, got %r' % (MIN_CERT_DIGITS, text))
    return digits


def main():
    parser = argparse.ArgumentParser(description='Checks a built Bitik package before it is released.')
    parser.add_argument('apk')
    parser.add_argument('aab', nargs='?')
    parser.add_argument('--expect-cert', type=certificate_part, metavar='HEX', help='part of the SHA-256 of the signer certificate')
    parser.add_argument('--max-apk-mb', type=float, default=DEFAULT_MAX_APK_MB, metavar='MB', help='default %(default)s')
    options = parser.parse_args()
    for path in (options.apk, options.aab):
        if path is not None and not os.path.isfile(path):
            parser.error('no such file: %r' % path)
    sys.stdout.reconfigure(errors='backslashreplace')   # a CI log is not always UTF-8

    print('Checking %s' % ' and '.join(filter(None, (options.apk, options.aab))))
    failed = skipped = 0
    checks = CHECKS + (AAB_CHECKS if options.aab else [])
    with tempfile.TemporaryDirectory(prefix='bitik-check-') as temp:
        package = Package(options, temp)
        for title, check in checks:
            mark, lines, fine = perform(check, package)
            failed += not fine
            skipped += mark == 'SKIP'
            print('[%s] %s: %s' % (mark, title, lines[0] if len(lines) == 1 else '%d problems' % len(lines)), flush=True)
            for line in lines if len(lines) > 1 else []:
                print('       - %s' % line, flush=True)
    note = ', %d skipped' % skipped if skipped else ''
    print('RESULT: %s' % ('FAILED, %d of %d checks did not pass%s' % (failed, len(checks), note) if failed
                          else 'OK, %d checks passed%s' % (len(checks) - skipped, note)))
    return 1 if failed else 0


if __name__ == '__main__':
    sys.exit(main())
