#!/usr/bin/env python3
"""Guard for a BUILT Bitik package: fails when something the app promises is no longer true.

    python3 tests/check_package.py <apk> [<aab>] [--expect-cert <hex>] [--max-apk-mb <float>] [--release] [--no-bundletool]

Before a release (--release insists on the bundle and on the pinned key, so neither can be forgotten):

    python3 tests/check_package.py Bitik-sinov.apk Bitik.aab --release --expect-cert <first 16 hex digits>

Why it exists: any library may add permissions and components to the app through the manifest merger, and R8 may
drop code that is only called by name from JavaScript. Neither shows up in a diff of this repository, only in the
package itself. So the package is what is checked, after every CI build and before every release.

After a viewer library was changed on purpose (setup-libs.sh), its new files are accepted into tests/assets.sha256 with

    python3 tests/check_package.py Bitik-sinov.apk --write-asset-lock

It then ends with "RESULT: LOCK WRITTEN": the third-party files were taken over, not checked. Not for CI, which must compare.

Exit code: 0 every check passed (or the lock was written), 1 at least one did not, 2 wrong usage.

A check that could not run is SKIPPED, and that fails the run too: "not checked" must never look like "fine".
The one exception is what was switched off by hand with --no-bundletool. tests/test_check_package.py proves that every
check catches what it is for: run it after a change here.

Needs Python 3.9+ (standard library only), Java, git, and the Android build-tools. Reads the repository and writes nothing
there, except tests/assets.sha256 when asked to with --write-asset-lock.
"""
import argparse
import base64
import collections
import hashlib
import html.parser
import importlib.util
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

# The attributes that decide who can reach a component and as what it runs. Every component must have exactly the ones
# written in COMPONENTS: an attribute that is not written there must be absent.
REACH_ATTRS = ('android:exported', 'android:enabled', 'android:permission', 'android:readPermission', 'android:writePermission',
               'android:process', 'android:grantUriPermissions', 'android:authorities', 'android:targetActivity')

OPENED_TYPES = ('data mimeType=application/*; data mimeType=audio/*; data mimeType=image/*; data mimeType=text/*; '
                'data mimeType=video/*')

# (kind, class) -> its attributes from REACH_ATTRS, and 'children': what stands inside it, written as outline() prints it
# (a failure prints the outline that was found, so it can be compared and copied).
#
# Compose and ComponentActivity bring two more, and app/src/main/AndroidManifest.xml removes them. If one is wanted again:
# - provider androidx.startup.InitializationProvider runs start-up code of libraries, before the first screen of the app.
#   Its <meta-data> children are the list of that code: a library adds itself there without a new component, which is
#   why the children are pinned.
# - receiver androidx.profileinstaller.ProfileInstallReceiver is exported. Only its
#   android:permission="android.permission.DUMP" keeps other apps out, so that attribute must be written here too.
COMPONENTS = {
    ('activity', 'uz.bitik.muharrir.MainActivity'): {
        'android:exported': 'true',
        'children': ['intent-filter: action android.intent.action.MAIN; category android.intent.category.LAUNCHER'],
    },
    ('activity', 'uz.bitik.muharrir.OpenActivity'): {
        'android:exported': 'true',
        # content: only. With http(s) or file here Android would offer Bitik for links and for paths of other apps.
        'children': ['intent-filter: action android.intent.action.EDIT; action android.intent.action.VIEW; '
                     'category android.intent.category.BROWSABLE; category android.intent.category.DEFAULT; '
                     + OPENED_TYPES + '; data scheme=content',
                     'intent-filter: action android.intent.action.SEND; category android.intent.category.DEFAULT; ' + OPENED_TYPES],
    },
    ('activity', 'uz.bitik.muharrir.PlayerActivity'): {'android:exported': 'false', 'children': []},
    ('provider', 'uz.bitik.muharrir.FavProvider'): {
        'android:exported': 'false',
        'android:authorities': 'uz.bitik.muharrir.fav',
        'android:grantUriPermissions': 'true',   # a favourite is handed to another app one file at a time
        'children': [],
    },
}
COMPONENT_TAGS = ('activity', 'activity-alias', 'service', 'receiver', 'provider')

# Attributes: the merger copies those of a library's <application> without a word, and some of them run code
# (android:name, appComponentFactory, backupAgent) or loosen a rule (networkSecurityConfig, usesCleartextTraffic).
# ANY: the value does not matter here. Otherwise the attribute must be there and have exactly this value.
ANY = object()
MANIFEST_ATTRS = {
    'package': ANY, 'android:versionCode': ANY, 'android:versionName': ANY,   # compared by the first two checks
    'android:compileSdkVersion': ANY, 'android:compileSdkVersionCodename': ANY,
    'platformBuildVersionCode': ANY, 'platformBuildVersionName': ANY,
}
APPLICATION_ATTRS = {
    'android:theme': ANY, 'android:label': ANY, 'android:icon': ANY, 'android:roundIcon': ANY, 'android:supportsRtl': ANY,
    'android:extractNativeLibs': ANY, 'android:enableOnBackInvokedCallback': ANY,
    'android:allowBackup': 'true',   # reviewed as it is: a change either way touches the user's data
}
APPLICATION_CLASSES = ('android:name', 'android:appComponentFactory', 'android:backupAgent')   # must exist in the dex

# Every other element. This is an allow-list so that nothing has to be foreseen: <queries> (looks at which other
# apps are installed), <uses-library>, <uses-feature> (hides the app from devices on Play), <instrumentation>...
# are all reported. <meta-data> of the application is let through: it grants nothing, and bundletool adds two of them.
MANIFEST_TAGS = {'uses-sdk', 'application'}
APPLICATION_TAGS = {'meta-data'}

# Classes of libraries with @JavascriptInterface methods, such as 'com.example.web.JsApi'. Harmless while nobody
# passes them to addJavascriptInterface, but a library that brings one means to show web pages of its own.
LIBRARY_BRIDGES = set()

NATIVE_LIBRARIES = set()   # paths such as 'lib/arm64-v8a/libexample.so'

# Classes that are made from a name at run time. Nothing in the code points to them, so R8 may take them for unused, and
# the app would stop only on a phone. Each needs a public constructor.
MADE_BY_NAME = {
    'uz.bitik.data.BitikDatabase_Impl': 'Room looks for "BitikDatabase" + "_Impl", and the app would stop when it opens the store',
    'androidx.lifecycle.ReportFragment': 'Android 7-9 make it again from its name when an activity is recreated',
}

# What the build takes out of the libraries, and the sign that something in the app has come to need it after all.
PATH_WALKER = ('androidx.graphics.path.PathIteratorPreApi34Impl', '<init>')   # R8 leaves its shell; somebody makes one when this is there
RECEIVER_PERMISSION = 'DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION'              # the text is in the dex when ContextCompat.registerReceiver is

# Our packages that R8 must leave as they were written: a stack trace in the journal has the lines of the sources.
# Keep equal to what packageScope in app/build.gradle.kts leaves out.
TRUE_LINES = ('uz.bitik.muharrir.', 'uz.bitik.data.', 'uz.bitik.rules.')

TOP_LEVEL = {'AndroidManifest.xml', 'META-INF', 'assets', 'res', 'resources.arsc'}   # and classes*.dex, and lib if allowed above
AAB_TOP_LEVEL = {'BUNDLE-METADATA', 'BundleConfig.pb', 'META-INF', 'base'}   # another name is another module
AAB_BASE_LEVEL = {'assets', 'assets.pb', 'dex', 'manifest', 'res', 'resources.pb', 'root'}   # and lib, native.pb if allowed above
# bundletool copies base/root/X to X in the APK, and there it wins over base/assets/... of the same name
AAB_ROOT_FILES = {
    'base/root/META-INF/com/android/build/gradle/app-metadata.properties',
    # kotlinx-coroutines-android (it comes with :core:data): one line each, the name of its own class for Dispatchers.Main and
    # of the one that hands an uncaught exception to Android 8's handler. Java's ServiceLoader looks them up under these names.
    'base/root/META-INF/services/kotlinx.coroutines.CoroutineExceptionHandler',
    'base/root/META-INF/services/kotlinx.coroutines.internal.MainDispatcherFactory',
    # the same two, when R8 has joined an interface with the only class that has it (check_names looks into the files)
    'base/root/META-INF/services/kotlinx.coroutines.android.AndroidExceptionPreHandler',
    'base/root/META-INF/services/kotlinx.coroutines.android.AndroidDispatcherFactory',
}

# Must never be in a package (searched in the path, upper and lower case alike). The first group is what "packaging"
# in app/build.gradle.kts excludes.
LEFTOVERS = [
    (r'^kotlin/|^META-INF/[^/]*\.(kotlin_module|version)$|^DebugProbesKt\.bin$|^kotlin-tooling-metadata\.json$',
     'a Kotlin/AndroidX build leftover; see packaging.resources.excludes in app/build.gradle.kts'),
    # code that no other check looks into, and that could be loaded while the app runs
    (r'\.(dex|apk|jar|aar|class)$', 'code outside classes*.dex: nothing in Bitik loads code from files; find out which library brought it'),
    # published means leaked for good, so this is worth a line although nothing should ever put it there
    (r'\.(jks|keystore|bks|jceks|p12|pfx|pem|der|p8|key)$|(^|/)((keystore|signing|key)\.properties|parol\.txt)$',
     'KEY MATERIAL: do not publish this package'),
]

# If the web app moves, these two lines move with it:
SOURCE_ROOT = ''          # the folder of the repository with web/ and the script that builds them
ASSET_ROOT = 'assets/'    # the folder of the APK they end up in (below base/ in an AAB)

BUILD_SCRIPT = SOURCE_ROOT + 'build.sh'   # its part "--assets" is what own_asset() reproduces
BLANKER = 'tools/blank_comments.py'     # build.sh takes the comments out with it, and own_asset() too: that it changes no program is what
                                        # tests/web/comments.test.js proves with a parser of its own
APP_ORIGIN = 'https://appassets.androidplatform.net'
PAGES = ('index.html', 'editor.html', 'licenses.html')   # the only pages the app navigates to
PAGE_SUFFIXES = ('.html', '.htm', '.xhtml', '.xht', '.svg', '.xml', '.mhtml', '.mht')   # what a WebView may run scripts in
PINNED_TO_NONE = ('object-src', 'base-uri', 'form-action')   # the CSP directives that build.sh closes completely
# Which methods of the libraries are worth compiling when Play installs the app. The Android plugin makes it from the lists in the
# libraries. {in the APK: in the AAB}
SPEED_PROFILE = {'assets/dexopt/' + n: 'BUNDLE-METADATA/com.android.tools.build.profiles/' + n for n in ('baseline.prof', 'baseline.profm')}
STORED_SUFFIXES = ('.woff2', '.wasm', '.bcmap')          # keep equal to noCompress in app/build.gradle.kts

# Every file in assets/ must be accounted for: ours is compared with its source in this repository, a third-party one with
# the lock file. Ours, and the sources that build.sh --assets makes each from (several are joined). Keep equal to build.sh.
OWN_ASSETS = {
    'index.html': [SOURCE_ROOT + 'web/index.html'],
    'licenses.html': [SOURCE_ROOT + 'web/licenses.html'],
    'editor.html': [SOURCE_ROOT + 'web/editor-src.html'],   # wrapped into a page by editor_page()
    'errlog.js': [SOURCE_ROOT + 'web/errlog.js'],
    'i18n.js': [SOURCE_ROOT + 'web/i18n-dict.js', SOURCE_ROOT + 'web/i18n-core.js'],
    'imgworker.js': [SOURCE_ROOT + 'web/imgworker.js'],
    'rarunpack.js': [SOURCE_ROOT + 'web/rarunpack.js'],
    'rarworker.js': [SOURCE_ROOT + 'web/rarworker.js'],
    'safe.js': [SOURCE_ROOT + 'web/safe.js'],
    'store.js': [SOURCE_ROOT + 'web/store.js'],
    'textsize.js': [SOURCE_ROOT + 'web/textsize.js'],
    'theme.js': [SOURCE_ROOT + 'web/theme.js'],
    'thumbs.js': [SOURCE_ROOT + 'web/thumbs.js'],
    'viewerbars.js': [SOURCE_ROOT + 'web/viewerbars.js'],
    'zipworker.js': [SOURCE_ROOT + 'web/zipworker.js'],
}
STAMPED = ('errlog.js',)               # where build.sh (its sed line) replaces __VERSION__
FONTS = 'fonts/'                        # ours too: compared with the last commit, folder FONT_SOURCE
FONT_SOURCE = SOURCE_ROOT + 'web/fonts/'
ASSET_LOCK = 'tests/assets.sha256'      # everything else in assets/
CODE_SUFFIXES = ('.js', '.mjs', '.wasm', '.html')   # marked in the list of changes of the lock: read those first

# What a package is built from. A release must come from committed sources, so --release fails if one of these differs
# from the last commit (new files count, ignored ones do not).
RELEASE_SOURCES = [SOURCE_ROOT + 'web', BUILD_SCRIPT, BLANKER, 'version.properties',
                   'setup-libs.sh', ASSET_LOCK, 'app', 'gradle', 'settings.gradle.kts', 'build.gradle.kts', 'gradle.properties',
                   'tests/check_package.py']   # and this guard itself: a release is not judged by an edited copy

BUILD_TOOLS = '36.0.0'
DEFAULT_MAX_APK_MB = 8.5        # 1 MB = 1,000,000 bytes
MIN_CERT_DIGITS = 8             # a shorter --expect-cert could match a wrong key by chance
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


class ToolFailed(Failed):
    """A tool did not do its work. code: its exit code, None if it never finished."""

    def __init__(self, problem, code=None):
        super().__init__(problem)
        self.code = code


class Skipped(Exception):
    """The check could not be performed. Fails the run unless harmless."""

    def __init__(self, reason, harmless=False):
        super().__init__(reason)
        self.harmless = harmless


def fail_if(problems):
    if problems:
        raise Failed(*problems)


class once:
    """A property that is worked out once, also when that fails (functools.cached_property would try again). The first
    check that needs it reports the cause, the others only say that they could not look: still not passed."""

    def __init__(self, function):
        self.function, self.__doc__ = function, function.__doc__

    def __set_name__(self, owner, name):
        self.key = '_once_' + name

    def __get__(self, holder, owner=None):
        if self.key not in holder.__dict__:
            try:
                holder.__dict__[self.key] = self.function(holder), None
            except Exception as e:
                holder.__dict__[self.key] = None, e
                raise
        value, error = holder.__dict__[self.key]
        if isinstance(error, Skipped):
            raise Skipped('the reason is already reported above', error.harmless)
        if error:
            raise Failed('could not look: the cause is already reported above')
        return value


# ---------------------------------------------------------------------------------------------------------------
# Tools
# ---------------------------------------------------------------------------------------------------------------
def git(*arguments):
    """Asks git about this repository. GIT_DIR, GIT_INDEX_FILE and the like (set inside a git hook, for one) would make it
    answer about another one, so they are dropped. It must not write either, not even its index."""
    program = shutil.which('git')
    if not program:
        raise Skipped('git not found: it says what the last commit holds')
    environment = {k: v for k, v in os.environ.items() if not k.startswith('GIT_')}
    return run([program, '--no-optional-locks', '-C', str(REPO), *arguments], env=environment).split('\0')[:-1]


def committed(*paths):
    """{path: object id} of the files that the last commit holds there. Not what lies on the disk, and not what was only
    added: build.sh ships what it finds in the folder, so a file that nobody committed must be noticed."""
    files = {}
    for line in git('ls-tree', '-r', '-z', 'HEAD', '--', *paths):
        about, path = line.split('\t', 1)
        files[path] = about.split()[2]
    for path in paths:   # an answer without them would look like "nothing there has changed"
        if not any(f == path or f.startswith(path.rstrip('/') + '/') for f in files):
            raise Failed('the last commit in %s holds no %s' % (REPO, path))
    return files


def modified_sources():
    """The files a package is built from that differ from the last commit, as 'M path', '?? path'..."""
    held = committed(*RELEASE_SOURCES)
    for source in sorted({s for sources in OWN_ASSETS.values() for s in sources} - held.keys()):
        raise Failed('the last commit does not hold %s' % source)
    # everything that a setting of the user could hide is asked for
    status = git('status', '--porcelain', '-z', '--untracked-files=all', '--no-renames', '--ignore-submodules=none', '--', *RELEASE_SOURCES)
    found = [line[:2].strip() + ' ' + line[3:] for line in status]
    # "git update-index --assume-unchanged" (small letter) and "--skip-worktree" (S) keep a change out of git status
    flagged = [line[2:] for line in git('ls-files', '-v', '-z', '--', *RELEASE_SOURCES) if line[0].islower() or line[0] == 'S']
    return found + ['(git was told to ignore changes of it) ' + path for path in flagged]


def android_home():
    return pathlib.Path(os.environ.get('ANDROID_HOME') or os.environ.get('ANDROID_SDK_ROOT') or '/opt/android')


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


def bundletool(switched_off=False):
    if switched_off:
        raise Skipped('switched off with --no-bundletool', harmless=True)
    paths = [os.environ.get('BUNDLETOOL_JAR'), android_home() / 'bundletool' / 'bundletool-all.jar']
    for path in paths:
        if path and os.path.isfile(path):
            return [java_tool('java'), '-jar', str(path)]
    # a failure: the bundle is what gets published, and build.sh cannot have made it without bundletool
    raise Failed('bundletool not found (BUNDLETOOL_JAR, or %s), so the manifest of the bundle was not checked; '
                 '--no-bundletool skips this check on purpose' % paths[1])


def run(command, stdout=None, env=None):
    """Runs a tool and returns its output (or writes it to the open file `stdout`). Any failure is a failed check."""
    name = os.path.basename(command[0])
    try:
        done = subprocess.run(command, stdout=stdout or subprocess.PIPE, stderr=subprocess.PIPE, timeout=TOOL_TIMEOUT, env=env)
    except subprocess.TimeoutExpired:
        raise ToolFailed('%s did not finish within %s s' % (name, TOOL_TIMEOUT))
    except OSError as e:
        raise ToolFailed('%s could not be started: %s' % (name, e))
    text = lambda raw: (raw or b'').decode('utf-8', 'replace')
    if done.returncode:
        said = [l for l in (text(done.stderr) + '\n' + text(done.stdout)).splitlines() if l.strip() and not l.startswith('Picked up ')]
        raise ToolFailed('%s failed (exit code %d): %s' % (name, done.returncode, ' | '.join(said[:8]) or 'it printed nothing'), done.returncode)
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


def quoted_value(value):
    """The text of '"text" (Raw: "text")', or of '"text"'. None if the closing part is not there (yet)."""
    whole = re.match(r'"(.*)" \(Raw: ".*"\)$', value, re.S) or re.match(r'"([^\n]*)"$', value)
    return whole.group(1) if whole else None


def manifest_from_xmltree(text):
    """Parses 'aapt2 dump xmltree'. A line it does not know is an error: it could be the one that matters."""
    root, stack = None, []   # stack: (indent, element)
    lines = iter(text.split('\n'))   # not splitlines(): a value may hold other characters that it splits at
    for line in lines:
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
            if value.startswith('"'):
                whole = quoted_value(value)
                while whole is None:   # the text itself has line breaks
                    more = next(lines, None)
                    if more is None:
                        raise Failed('the aapt2 output ends inside the value of %s' % attribute.group(1))
                    # aapt2 indents these lines like the attribute; that is not part of the text
                    value += '\n' + (more[indent:] if more[:indent].isspace() else more)
                    whole = quoted_value(value)
                value = whole
            stack[-1][1].attrs[short_name(attribute.group(1))] = value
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
             ('targetSdkVersion', sdk.get('android:targetSdkVersion'), TARGET_SDK),
             ('maxSdkVersion', sdk.get('android:maxSdkVersion'), None)]   # it would hide the app from newer phones
    return ['%s is %s, expected %s (app/build.gradle.kts and the top of %s must agree)' % (what, got, want, THIS)
            for what, got, want in facts if got != want]


def version_problems(manifest, version):
    facts = [('versionCode', 'VERSION_CODE'), ('versionName', 'VERSION_NAME')]
    return ['%s is %s, but version.properties says %s: this package was built from another version'
            % (attr, manifest.attrs.get('android:' + attr), version[key])
            for attr, key in facts if manifest.attrs.get('android:' + attr) != version[key]]


def permission_problems(manifest):
    # "permission" anywhere in the tag: uses-permission, uses-permission-sdk-23, permission, permission-group, -tree
    problems, receiver = [], []
    for e in manifest.all():
        name = e.attrs.get('android:name', '(no name)')
        if 'permission' not in e.tag.lower():
            continue
        if e.tag in ('permission', 'uses-permission') and name.endswith('.' + RECEIVER_PERMISSION):
            receiver.append('<%s>' % e.tag)
        elif e.tag == 'path-permission':
            problems.append('<path-permission> in a <provider>: it opens part of that provider to other apps; it comes from whoever declares the provider')
        else:
            problems.append('<%s> %s: Bitik declares NO permissions. A library probably added it (Media3, for one, does); the '
                            'manifest-merger report names it; remove it in app/src/main/AndroidManifest.xml with tools:node="remove"' % (e.tag, name))
    if receiver:
        problems.append('%s ' % ' and '.join(receiver) + RECEIVER_PERMISSION + ': AndroidX core added it. Remove BOTH elements, <permission> and <uses-permission>, with '
                        'tools:node="remove". But first search the code and the libraries for ContextCompat.registerReceiver(..., RECEIVER_NOT_EXPORTED): '
                        'without this permission that call throws on Android 7 to 12 (API 24-32)')
    # apps that share a user id share their permissions too, so INTERNET could come from another app
    if 'android:sharedUserId' in manifest.attrs:
        problems.append('android:sharedUserId is set: the app would get the permissions of every app that shares it')
    return problems


def outline(element):
    """One line for what stands inside a component, the same for an APK and an AAB, whatever the order in the file."""
    if element.tag == 'meta-data':   # its value may be a reference, which an APK and an AAB write differently
        return 'meta-data ' + element.attrs.get('android:name', '(no name)')
    attrs = {k.replace('android:', ''): v for k, v in element.attrs.items()}
    own = [element.tag] + ([attrs['name']] if set(attrs) == {'name'} else ['%s=%s' % pair for pair in sorted(attrs.items())])
    inside = sorted(outline(c) for c in element.children)
    return ' '.join(own) + (': ' + '; '.join(inside) if inside else '')


def component_problems(manifest):
    problems, seen = [], collections.Counter()
    for e in manifest.named('application')[0].named(*COMPONENT_TAGS):
        key = (e.tag, class_name(manifest, e.attrs.get('android:name', '')))
        seen[key] += 1
        children = sorted(outline(c) for c in e.children)
        if key not in COMPONENTS:
            found = ['%s=%s' % (a, e.attrs[a]) for a in REACH_ATTRS if a in e.attrs]
            problems.append('unexpected <%s> %s with %s and inside it %s: probably added by the library that owns this class; if it is needed '
                            'after review, add it to COMPONENTS in %s (the comment there says what to know about AndroidX)'
                            % (key + (', '.join(found) or 'no attributes that matter', children or 'nothing', THIS)))
            continue
        want = COMPONENTS[key]
        for attr in [*REACH_ATTRS, *(a for a in want if a != 'children' and a not in REACH_ATTRS)]:
            if e.attrs.get(attr) != want.get(attr):
                problems.append('<%s> %s: %s is %s, expected %s (COMPONENTS in %s)' % (key + (attr, e.attrs.get(attr, 'not set'), want.get(attr, 'not set'), THIS)))
        now, before = collections.Counter(children), collections.Counter(want['children'])
        problems += ['<%s> %s holds something new: "%s" (COMPONENTS in %s)' % (key + (c, THIS)) for c in sorted((now - before).elements())]
        problems += ['<%s> %s no longer holds: "%s" (COMPONENTS in %s)' % (key + (c, THIS)) for c in sorted((before - now).elements())]
    problems += ['<%s> %s is missing from the manifest' % key for key in COMPONENTS if not seen[key]]
    problems += ['<%s> %s is declared %d times' % (key + (n,)) for key, n in seen.items() if n > 1]
    return problems


def missing_class_problems(manifest, classes):
    """Android creates these classes by name; one that R8 removed crashes the app only when it is needed."""
    application, named = manifest.named('application')[0], []
    for e in application.named(*COMPONENT_TAGS):
        # an alias is only another name: the class is the one it points to
        name = class_name(manifest, e.attrs.get('android:targetActivity' if e.tag == 'activity-alias' else 'android:name', ''))
        if (e.tag, name) in COMPONENTS or e.tag == 'activity-alias':   # an unexpected component is reported already
            named.append((e.tag, name))
    named += [(attr, class_name(manifest, application.attrs[attr])) for attr in APPLICATION_CLASSES if attr in application.attrs]
    return ['%s %s is in the manifest but not in the dex: R8 removed or renamed it' % pair for pair in named if pair[1] not in classes]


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
    for e, allowed, where in ((manifest, MANIFEST_ATTRS, 'MANIFEST_ATTRS'), (application, APPLICATION_ATTRS, 'APPLICATION_ATTRS')):
        problems += ['unexpected %s=%s on <%s>: probably added by a library; if it is needed after review, add it to %s in %s'
                     % (attr, value, e.tag, where, THIS) for attr, value in e.attrs.items()
                     if attr not in allowed and attr not in advice and attr != 'android:sharedUserId']   # the latter: see permissions
        problems += ['%s on <%s> is %s, expected %s (%s in %s)' % (attr, e.tag, e.attrs.get(attr, 'not set'), want, where, THIS)
                     for attr, want in allowed.items() if want is not ANY and e.attrs.get(attr) != want]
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
    annotations = []   # the annotations seen since the last declaration
    unsupported = {
        'JvmName': 'JavaScript would have to call the other name; give the method that name itself',
        'JvmStatic': 'the compiler makes a second copy in the outer class; leave it out, JavaScript does not need it',
    }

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
        annotations.append(word(i - 1))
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
        if token in ('{', '}', ';', 'fun', 'val', 'var'):
            annotations.clear()
        elif token == '@':
            skip_annotation(i)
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
            for other in unsupported:
                if other in annotations:
                    error(line, '@%s together with @%s is not supported: %s' % (other, JS_INTERFACE, unsupported[other]))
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
        self.methods = set()                     # (class, method or field name), public or not
        self.files = {}                          # class -> the source file that a stack trace shows
        self.lines = collections.defaultdict(list)   # (class, method name) -> the first line of each overload
        self.receiver_permission = False


def read_dex(raw, path, dex):
    """Adds one classes*.dex (its bytes, also saved as `path`) to `dex`, from the text that dexdump prints."""
    dump = path.with_suffix('.txt')
    dex.receiver_permission |= RECEIVER_PERMISSION.encode() in raw
    with open(dump, 'wb') as f:
        run([build_tool('dexdump'), '-a', str(path)], stdout=f)
    # dexdump prints "Class #7 annotations:" with method names BEFORE "Class #7 -" with the name of the class
    current, method, name, count, annotations, first = None, None, None, 0, [], None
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
                name = first = re.search(r"'(.*)'", line).group(1)
                dex.methods.add((current, name))
            elif current and first and ' line=' in line:
                dex.lines[current, first].append(int(line.rsplit('=', 1)[1]))
                first = None
            elif current and line.startswith('  source_file_idx '):
                dex.files[current] = line[line.index('(') + 1:].rstrip().rstrip(')')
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
# How every page must begin, literally as the sources and build.sh write it. A CSP tag counts for the browser only if it
# stands in <head>, and much ends the head or swallows the tag without a word: </br>, a no-break space, <style/> (for a
# browser that "/" means nothing, so the tag after it is style text), a nested <template>, <![CDATA[...>, <!-->. Python's
# parser disagrees with browsers on many of them, and differently from version to version. With nothing at all allowed
# before the tag, none of that has to be known here.
PAGE_START = re.compile('<!doctype html>\n<html lang="[a-z]+">\n?<head>\n?<meta charset="utf-8">'
                        '<meta http-equiv="Content-Security-Policy" content="([^"&<>]*)">')
# What build.sh writes into a policy. Python also splits at blanks that are none in a CSP (no-break space, vertical tab),
# and a comma begins a second policy.
POLICY_TEXT = re.compile(r"[A-Za-z0-9 :;/'.+=*_-]*")


class Page(html.parser.HTMLParser):
    """Collects the CSP tags and inline scripts of a page, and the attributes that were written twice."""

    def __init__(self, text):
        super().__init__(convert_charrefs=True)
        self.policies, self.inline, self.repeated, self.in_script = 0, [], [], False
        self.feed(text)
        self.close()

    def handle_starttag(self, tag, attrs):
        first = {}
        for name, value in attrs:
            if name in first:
                self.repeated.append('<%s> has the attribute %s twice (line %d)' % (tag, name, self.getpos()[0]))
            first.setdefault(name, value)   # as browsers do; dict(attrs) would keep the last
        # compared without strip(): with a blank around it a browser does not know the name either
        self.policies += tag == 'meta' and (first.get('http-equiv') or '').lower() == 'content-security-policy'
        if tag == 'script':
            self.in_script = 'src' not in first
            if self.in_script:
                self.inline.append('')

    def handle_data(self, data):
        if self.in_script:
            self.inline[-1] += data

    def handle_endtag(self, tag):
        if tag == 'script':
            self.in_script = False


def page_problems(text, assets):
    page, start = Page(text), PAGE_START.match(text)
    problems = [r + ': a browser takes the first and ignores the second, so the page is not what it seems' for r in page.repeated]
    if page.policies != 1:
        problems.append('%d Content-Security-Policy tags, expected exactly 1 (build.sh adds it)' % page.policies)
    if not start:
        problems.append('the page does not begin with doctype, <html>, <head>, <meta charset="utf-8"> and then the CSP tag, exactly as '
                        'build.sh writes them: with anything else before the tag, or in it, a browser may ignore the policy (PAGE_START in %s)' % THIS)
        return problems
    if not POLICY_TEXT.fullmatch(start.group(1)):
        problems.append('the CSP holds %r: a browser may split it differently there' % POLICY_TEXT.sub('', start.group(1))[:20])
    policy = {}
    for part in start.group(1).split(';'):
        name, *sources = part.split() or ['']
        if name.lower() in policy:
            problems.append('CSP names %s twice; the browser ignores the second' % name)
        elif name:
            policy[name.lower()] = sources
    # default-src is what covers every directive that is not written out
    problems += ['CSP has no %s' % name for name in ('default-src', 'script-src') if not policy.get(name)]
    problems += ["CSP %s is %s, expected 'none' as build.sh writes it" % (name, ' '.join(policy.get(name, [])) or 'missing')
                 for name in PINNED_TO_NONE if policy.get(name) != ["'none'"]]
    for name, sources in policy.items():
        for source in sources:
            low = source.lower()
            if name.startswith('script-src') or name == 'worker-src':
                # Files are named one by one. The bare origin or 'self' would also cover /__file/..., that is,
                # the document the user opened, and a hostile document must never run as code.
                file = source[len(APP_ORIGIN) + 1:] if source.startswith(APP_ORIGIN + '/') else ''
                if file.endswith('.js') and '*' not in file:
                    if file not in assets:
                        problems.append('CSP %s allows %s, but %s is not in the package' % (name, source, ASSET_ROOT + file))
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
# Where each asset comes from
# ---------------------------------------------------------------------------------------------------------------
def editor_page(source):
    """What the first Python block of build.sh makes of web/editor-src.html: the same replacements and the same wrapper. If
    that block changes, change this one too; tests/test_check_package.py runs both and compares."""
    s = re.sub(r'<link rel="preconnect"[^>]*>\n', '', source)
    s = re.sub(r'<link rel="stylesheet" href="https://fonts\.googleapis\.com[^"]*">', '<link rel="stylesheet" href="fonts/fonts.css">', s)
    s = s.replace('https://cdn.jsdelivr.net/npm/jszip@3.10.1/dist/jszip.min.js', 'jszip.min.js')
    s = s.replace('https://cdn.jsdelivr.net/npm/mammoth@1.6.0/mammoth.browser.min.js', 'mammoth.browser.min.js')
    s = s.replace('Kutubxona yuklanmadi. Internetni tek\u015firib, qayta urining.', 'I\u00e7ki kutubxona yuklanmadi. Ilovani qayta o\u00e7ing.')
    return ('<!doctype html>\n<html lang="uz"><head><meta charset="utf-8">'
            '<meta name="viewport" content="width=device-width,initial-scale=1,maximum-scale=1,viewport-fit=cover">'
            '<style>:root{padding-top:env(safe-area-inset-top);padding-bottom:env(safe-area-inset-bottom)}body{margin:0}img{max-width:100%}</style>'
            '<script src="safe.js"></script><script src="store.js"></script><script src="errlog.js"></script><script src="theme.js"></script><script src="textsize.js"></script>'
            '</head><body>\n' + s + '\n</body></html>\n')


def page_with_policy(page, scripts, name):
    """What the second Python block of build.sh makes of a page: the policy, from the names of all scripts and the hashes of
    the inline ones, behind the first charset. Where build.sh would stop, this fails. Bound to build.sh by the tests too."""
    # glob does not show hidden files, so they are not in the policy
    scripts = sorted(s for s in scripts if s.endswith('.js') and not any(part.startswith('.') for part in s.split('/')))
    workers = [s for s in scripts if 'worker' in s]
    if not scripts or not workers:
        raise Failed('no scripts are known, so the policy of %s cannot be made' % name)
    inline = re.findall(r'<script>(.*?)</script>', page, re.S)
    tags = re.findall(r'<script\b[^>]*>', page)
    if '\r' in page or len([t for t in tags if 'src=' not in t]) != len(inline):
        raise Failed('build.sh refuses the source of %s: it has a carriage return, or an inline <script> with attributes' % name)
    hashes = ' '.join("'sha256-%s'" % base64.b64encode(hashlib.sha256(m.encode('utf-8')).digest()).decode() for m in inline)
    src = lambda files: ' '.join('%s/%s' % (APP_ORIGIN, f) for f in files)
    csp = ("default-src 'self'; script-src %s %s 'wasm-unsafe-eval'; style-src 'self' 'unsafe-inline'; img-src 'self' data: blob:; "
           "media-src 'self' blob:; font-src 'self' data: blob:; connect-src 'self' data: blob:; worker-src %s; "
           "frame-src 'self'; object-src 'none'; base-uri 'none'; form-action 'none'") % (src(scripts), hashes, src(workers))
    charset = '<meta charset="utf-8">'
    if charset not in page:
        raise Failed('build.sh refuses the source of %s: it has no %s' % (name, charset))
    return page.replace(charset, charset + '<meta http-equiv="Content-Security-Policy" content="%s">' % csp, 1)


def without_comments(name, text):
    spec = importlib.util.spec_from_file_location('blank_comments', pathlib.Path(__file__).resolve().parent.parent / BLANKER)
    module = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(module)
    try:
        return module.without_comments(name, text)
    except ValueError as e:   # build.sh stops there too
        raise Failed('%s: %s' % (BLANKER, e))


def own_asset(name, version, scripts):
    """The bytes that build.sh makes of our sources. scripts: every asset there should be (it uses the *.js)."""
    data = b''.join((REPO / source).read_bytes() for source in OWN_ASSETS[name])
    if not data.strip():
        raise Failed('%s is empty: nothing to compare %s with' % (' + '.join(OWN_ASSETS[name]), name))
    if name in STAMPED:
        data = data.replace(b'__VERSION__', version.encode())
    if name == 'editor.html':   # read as text by build.sh, which turns every kind of line end into LF
        data = editor_page(data.decode('utf-8').replace('\r\n', '\n').replace('\r', '\n')).encode('utf-8')
    text = without_comments(name, data.decode('utf-8'))
    return (page_with_policy(text, scripts, name) if name in PAGES else text).encode('utf-8')


def difference(data, expected):
    """Where an asset of ours differs from what build.sh makes, or None if it does not differ in a single byte."""
    if data == expected:
        return None
    at = next((i for i, (a, b) in enumerate(zip(data, expected)) if a != b), min(len(data), len(expected)))
    tag = expected.find(b'<meta http-equiv="Content-Security-Policy"')
    where = 'in the CSP tag' if 0 <= tag <= at < expected.find(b'>', tag) + 1 else 'in line %d' % (expected.count(b'\n', 0, at) + 1)
    part = lambda text: text[max(0, at - 12):at + 28]
    return 'first difference %s: found %r, expected %r' % (where, part(data), part(expected))


def parse_lock(text):
    """{path in assets/: sha256}. Each way in which a list is not one that write_lock() writes is a failure of its own."""
    refresh = 'restore it from git, or write it with --write-asset-lock'
    lock, previous = {}, ''
    for number, line in enumerate(text.split('\n'), 1):
        if not line or line.startswith('#'):
            continue
        entry, why = re.match(r'([0-9a-f]{64})  (\S.*)$', line), None
        path = entry.group(2) if entry else ''
        if '\r' in line:
            why = 'has a carriage return'
        elif not entry:
            why = 'is not "sha256  path"'
        elif '\\' in path or any(part in ('', '.', '..') for part in path.split('/')):
            why = 'does not name the file as the package does (no "./", "//" or "\\")'
        elif path == previous:
            why = 'names %s a second time' % path
        elif path < previous:
            why = 'is not in order: %s must stand before %s (capitals come first)' % (path, previous)
        if why:
            raise Failed('%s line %d %s: %s' % (ASSET_LOCK, number, why, refresh))
        previous = path
        lock[path] = entry.group(1)
    if not lock:
        raise Failed('%s lists no file at all: %s' % (ASSET_LOCK, refresh))
    ours = [n for n in lock if n in OWN_ASSETS or n.startswith(FONTS)]
    if ours:
        raise Failed('%s lists files of our own, which are compared with their sources: %s' % (ASSET_LOCK, listed(ours)))
    return lock


def read_lock():
    path = REPO / ASSET_LOCK
    if not path.is_file():
        raise Failed('%s is missing, so the third-party files cannot be checked: restore it from git, or write it with '
                     '--write-asset-lock' % ASSET_LOCK)
    return parse_lock(path.read_bytes().decode('utf-8'))   # as bytes: line ends must not be tidied up


def write_lock(hashes):
    """Writes the lock file and returns what changed in it, one line per file."""
    try:
        before = read_lock()
    except Failed as e:
        print('[NOTE] the lock file as it was: %s' % '; '.join(e.problems))
        before = {}
    changes = []
    for n in sorted(before.keys() | hashes.keys()):
        old, new = before.get(n), hashes.get(n)
        if old != new:
            what = 'added  ' if not old else 'removed' if not new else 'changed'
            code = '   <- CODE, read it' if new and n.lower().endswith(CODE_SUFFIXES) else ''
            changes.append('%s %s  %s -> %s%s' % (what, n, old[:12] if old else 'none', new[:12] if new else 'none', code))
    path = REPO / ASSET_LOCK
    if path.is_symlink():
        raise Failed('%s is a symbolic link: it is not written through' % ASSET_LOCK)
    if not changes:
        return changes
    text = ('# SHA-256 of every third-party file in assets/: pdf.js, jszip, mammoth, xlsx, docx-preview, pptx-preview, libarchive.\n'
            '# setup-libs.sh downloads them, build.sh copies them, and %s compares each built package with this list.\n'
            '# After a library was changed on purpose: build, review the change, then write this file again with\n'
            '#     python3 %s Bitik-sinov.apk --write-asset-lock\n' % (THIS, THIS)
            + ''.join('%s  %s\n' % (hashes[n], n) for n in sorted(hashes)))
    try:
        same = parse_lock(text) == hashes   # a name with a blank in front or a line break would not be read back
    except Failed as e:
        raise Failed('a file name in the package cannot be written into the lock: ' + e.problems[0])
    if not same:
        raise Failed('a file name in the package cannot be written into the lock: it is read back as another list')
    # a new file under a name nobody can have prepared, then one step: never a half-written list, never somebody's link
    handle, half = tempfile.mkstemp(dir=path.parent, prefix='.' + path.name + '.')
    try:
        with os.fdopen(handle, 'wb') as f:
            f.write(text.encode('utf-8'))
        os.chmod(half, 0o644)
        os.replace(half, path)
    except BaseException:
        os.unlink(half)
        raise
    return changes


def asset_problems(package, folder, p):
    """Accounts for every entry below `folder` of an open APK or AAB. -> (problems, what to say if there are none)"""
    files = {n[len(folder):]: n for n in package.namelist() if n.startswith(folder)}
    lock, stale = p.lock, []
    for name in OWN_ASSETS:
        why = 'not in the package'
        if name in files:
            # A page names all scripts. After a library was renamed the lock is behind, and "the page is wrong" would hide the
            # real cause, so the scripts that are there will do too: whatever they differ in is reported below in any case.
            made = [own_asset(name, p.manifest.attrs.get('android:versionName', ''), scripts) for scripts in ({*OWN_ASSETS, *lock}, set(files))]
            data = package.read(files[name])
            why = None if data in made else difference(data, made[0])
        if why:
            stale.append('%s is not what build.sh makes of %s: %s' % (name, ' + '.join(OWN_ASSETS[name]), why))
    for name, blob in p.fonts.items():
        if name not in files:
            stale.append('%s is not in the package' % name)
            continue
        data = package.read(files[name])
        if hashlib.new('sha1' if len(blob) == 40 else 'sha256', b'blob %d\0' % len(data) + data).hexdigest() != blob:
            stale.append('%s is not the file of the last commit' % name)
    problems = []
    for text in stale:
        problems.append(text + '; rebuild: assets are stale or were edited by hand')
        if text.split()[0] in PAGES:
            problems[-1] += ' (if build.sh itself was changed, see editor_page() and page_with_policy() in %s)' % THIS
    advice = ('a library changed: if that was intended (setup-libs.sh was updated on purpose), review the change and refresh %s with '
              '--write-asset-lock' % ASSET_LOCK)
    third = {n for n in files if n not in OWN_ASSETS and not n.startswith(FONTS) and files[n] not in SPEED_PROFILE}
    changed = sorted(n for n in third & lock.keys() if hashlib.sha256(package.read(files[n])).hexdigest() != lock[n])
    for names, what in ((changed, 'not the locked file'), (sorted(lock.keys() - third), 'locked, but not in the package')):
        if names:
            problems.append('%s: %s; %s' % (listed(names), what, advice))
    everything = folder[:folder.index('assets/')] + 'assets/'   # should ASSET_ROOT ever be a folder inside assets/
    unknown = sorted(third - lock.keys()) + sorted(n for n in package.namelist() if n.startswith(everything) and not n.startswith(folder))
    if unknown:
        problems.append('unaccounted for: %s; neither ours (OWN_ASSETS in %s) nor in the lock. If it was left in assets/, rebuild; if it came '
                        'with a library that was updated on purpose (setup-libs.sh), review it and refresh %s with --write-asset-lock' % (listed(unknown), THIS, ASSET_LOCK))
    fonts = sorted(n for n in files if n.startswith(FONTS) and n not in p.fonts)
    if fonts:
        problems.append('unaccounted for: %s; not in the last commit. If the font belongs to the app, commit it; if not, remove it from %s and '
                        'rebuild' % (listed(fonts), FONT_SOURCE))
    note = '%d of ours and %d fonts are what the sources in this checkout make, ' % (len(OWN_ASSETS), len(p.fonts))
    return problems, note + ('%d third-party files NOT compared (lock being written)' if p.write_lock else
                             '%d third-party files are the locked ones, and there is nothing else') % len(third)


def web_problems(package, folder):
    """The rules that hold for every page, whatever the sources say: the second line of defence after asset_problems()."""
    names = {n[len(folder):] for n in package.namelist() if n.startswith(folder)}
    pages = {n for n in names if n.lower().endswith(PAGE_SUFFIXES)}
    problems = ['%s is not in the package' % (folder + n) for n in PAGES if n not in names]
    problems += ['%s is a page this check does not know: give it a CSP in build.sh and add it to PAGES in %s' % (folder + n, THIS) for n in sorted(pages - set(PAGES))]
    # only our own files: that text in somebody else's library would mean nothing
    problems += ['%s still holds the placeholder __VERSION__: see the sed line in build.sh' % (folder + n)
                 for n in OWN_ASSETS if n in names and b'__VERSION__' in package.read(folder + n)]
    for name in PAGES:
        if name in names:
            try:
                text = package.read(folder + name).decode('utf-8')
            except UnicodeDecodeError as e:
                problems.append('%s is not UTF-8 (byte %d): build.sh writes no such page' % (folder + name, e.start))
                continue
            problems += ['%s: %s' % (folder + name, problem) for problem in page_problems(text, names)]
    return problems


# ---------------------------------------------------------------------------------------------------------------
# The package under test; everything slow is read once
# ---------------------------------------------------------------------------------------------------------------
class Package:
    def __init__(self, options, temp):
        self.apk, self.aab = options.apk, options.aab
        self.expect_cert, self.max_apk_mb, self.no_bundletool = options.expect_cert, options.max_apk_mb, options.no_bundletool
        self.temp = pathlib.Path(temp)
        self.write_lock, self.release = options.write_asset_lock, options.release
        self.opened, self.notes = [], []

    def __enter__(self):
        return self

    def __exit__(self, *_):
        for package in self.opened:
            package.close()

    def open(self, path):
        package = zipfile.ZipFile(path)
        self.opened.append(package)
        names = package.namelist()
        # two entries with one name: one tool may check the first while Android runs the second
        twice = sorted(n for n, times in collections.Counter(names).items() if times > 1)
        if not names or twice:
            raise Failed('%s has no entries' % path if not names else '%s holds these entries more than once: %s' % (path, listed(twice)))
        return package

    @once
    def apk_zip(self):
        return self.open(self.apk)

    @once
    def aab_zip(self):
        return self.open(self.aab)

    @once
    def manifest(self):
        return manifest_from_xmltree(run([build_tool('aapt2'), 'dump', 'xmltree', '--file', 'AndroidManifest.xml', self.apk]))

    @once
    def version(self):
        lines = (REPO / 'version.properties').read_text(encoding='utf-8').splitlines()
        values = dict((part.strip() for part in line.split('=', 1)) for line in lines if '=' in line and not line.lstrip().startswith('#'))
        if not values.get('VERSION_CODE') or not values.get('VERSION_NAME'):
            raise Failed('VERSION_CODE or VERSION_NAME is missing in version.properties')
        return values

    @once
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

    @once
    def fonts(self):
        return {FONTS + path[len(FONT_SOURCE):]: blob for path, blob in committed(FONT_SOURCE).items()}

    @once
    def lock(self):
        # When the lock is about to be written, it is what this APK holds; all that is ours is checked as always.
        return self.third_party_hashes() if self.write_lock else read_lock()

    def third_party_hashes(self):
        names = [n[len(ASSET_ROOT):] for n in self.apk_zip.namelist() if n.startswith(ASSET_ROOT)]
        third = [n for n in names if n not in OWN_ASSETS and not n.startswith(FONTS) and 'assets/' + n not in SPEED_PROFILE]
        if not third:
            raise Failed('there is no third-party file in ' + ASSET_ROOT)
        return {n: hashlib.sha256(self.apk_zip.read(ASSET_ROOT + n)).hexdigest() for n in third}

    @once
    def apk_signers(self):
        out = run([build_tool('apksigner'), 'verify', '--print-certs', self.apk])
        lines = [l for l in out.splitlines() if not l.startswith('Source Stamp')]   # that is Play's own stamp, not the signer
        return found_signers('APK', [m.group(1) for m in (re.search(r'certificate SHA-256 digest: ([0-9a-fA-F]{64})\s*$', l) for l in lines) if m])

    @once
    def aab_signers(self):
        # apksigner does not read bundles; keytool does, and it also verifies the signed files
        out = run([java_tool('keytool'), '-J-Duser.language=en', '-printcert', '-jarfile', self.aab])
        # the first certificate of each signer is its own; the rest would be its issuers
        return found_signers('AAB', re.findall(r'Signer #\d+:.*?SHA-?256: ((?:[0-9A-F]{2}:){31}[0-9A-F]{2})', out, re.S))

    def asset(self, name):
        try:
            return self.apk_zip.read(name).decode('utf-8')
        except KeyError:
            raise Failed('%s is not in the package' % name)


def found_signers(what, digests):
    if not digests:
        raise Failed('the %s is not signed: no SHA-256 of a signer certificate was found' % what)
    return sorted({d.replace(':', '').lower() for d in digests})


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
    for source, asset in ((OWN_ASSETS[name][0], ASSET_ROOT + name) for name in STAMPED):
        values = version_stamps(without_comments(source, (REPO / source).read_text(encoding='utf-8')), p.asset(asset))
        if not values:
            problems.append('no __VERSION__ placeholder in %s: update STAMPED in %s' % (source, THIS))
        stamps += len(values)
        problems += ['%s shows version %s, but version.properties says %s' % (asset, v or '(stamp not found)', want) for v in values if v != want]
    fail_if(problems)
    return '%s (%s), the same in version.properties and %d stamp(s) in the web files' % (want, p.version['VERSION_CODE'], stamps)


def check_permissions(p):
    problems = permission_problems(p.manifest)
    # The promise that matters most is read twice: badging is aapt2's own reading, not ours.
    badging = run([build_tool('aapt2'), 'dump', 'badging', p.apk])
    if not badging.startswith("package: name='"):
        problems.append('aapt2 dump badging printed nothing usable: %r' % badging[:80])
    if not problems:
        problems += ['aapt2 dump badging reports: ' + l.strip() for l in badging.splitlines() if re.match(r'\s*(uses-)?(implied-)?permission', l)]
    fail_if(problems)
    return 'none declared, in particular no INTERNET'


def check_components(p):
    fail_if(component_problems(p.manifest) + missing_class_problems(p.manifest, p.dex.classes))
    return '%d known components with the expected access and intent filters, and their classes are in the dex' % len(COMPONENTS)


def check_flags(p):
    fail_if(flag_problems(p.manifest))
    return 'not debuggable, not testOnly, no cleartext traffic, no unexpected attributes or elements'


def check_bridge(p):
    promised, dex, problems, matched, absent = bridge_methods_in_sources(), p.dex, [], set(), []
    named = {m.cls for m in promised if m.exact}   # their methods must not stand in for those of an anonymous class
    # overloads share a name, so they are counted: losing one of two must be noticed
    for (cls, exact, name), n in collections.Counter((m.cls, m.exact, m.name) for m in promised).items():
        where = next(m.where for m in promised if (m.cls, m.exact, m.name) == (cls, exact, name))
        fits = lambda key: key[1] == name and (key[0] == cls if exact else key[0].startswith(cls + '$') and key[0] not in named)
        annotated = [key for key in dex.annotated if fits(key)]
        matched.update(annotated)
        label = '%s.%s() from %s' % (cls if exact else cls + '$(anonymous)', name, where)
        if sum(c for key, c in dex.public.items() if fits(key)) < n:
            absent.append((cls, name, label))
        elif sum(dex.annotated[key] for key in annotated) < n:
            problems.append('%s lost its @%s in the dex, so JavaScript cannot call it; see app/proguard-rules.pro' % (label, JS_INTERFACE))
    # the other direction proves that the source scan did not overlook anything
    unknown = sorted(key for key in set(dex.annotated) - matched if key[0] not in LIBRARY_BRIDGES)
    for cls, name, label in absent:
        # Kotlin adds '$module' to the name of an internal method and '-hash' if a parameter is a value class (UInt...)
        renamed = next((key for key in unknown if key[0] == cls and re.match(re.escape(name) + r'[$-]', key[1])), None)
        rivals = [key for key in unknown if key[0] == cls]
        if renamed:
            problems.append('%s is %s() in the dex: Kotlin renamed it, because it is internal or has a value-class parameter such as UInt. '
                            'JavaScript would have to call that name; make the method public and use plain parameter types' % (label, renamed[1]))
        elif len(rivals) == 1 and [a[0] for a in absent].count(cls) == 1:
            renamed = rivals[0]
            problems.append('%s is not a public method in the dex, but %s() is there instead: it was renamed (by R8, see app/proguard-rules.pro; '
                            'or the package was built from other sources), and every call from JavaScript would fail' % (label, renamed[1]))
        else:
            problems.append('%s is not a public method in the dex: R8 removed or renamed it, or it is not public in the sources, and every call '
                            'from JavaScript would fail; see -keepclassmembers in app/proguard-rules.pro' % label)
        unknown = [key for key in unknown if key != renamed]
    for cls, name in unknown:
        if cls.startswith(PACKAGE + '.'):
            problems.append('%s.%s() can be called from JavaScript but is not in the sources: the package is from other sources, or '
                            'bridge_methods_in() in %s overlooked it' % (cls, name, THIS))
        else:
            problems.append('%s.%s() of a library is annotated @%s: does the library show web pages of its own? After review, add the class '
                            'to LIBRARY_BRIDGES in %s' % (cls, name, JS_INTERFACE, THIS))
    fail_if(problems)
    return 'all %d @%s methods of the sources are in the dex, public and annotated' % (len(promised), JS_INTERFACE)


def line_problems(dex):
    problems = []
    own = {c: f for c, f in dex.files.items() if c.startswith(TRUE_LINES) and not re.search(r'\$\$|\.R(\$|$)', c)}   # made by R8 ($$) and by the resources (R)
    odd = sorted(c for c, f in own.items() if not re.fullmatch(r'\w+\.(java|kt)', f))
    if odd or not own:
        problems.append('the dex does not say from which source file %s is' % (listed(odd) or 'any class of ours'))
    # The bridge methods stand for all: where they are in the sources is known already
    try:
        methods = bridge_methods_in_sources()
    except Failed:      # the check of the bridge says why
        methods = []
    if methods and not any((m.cls, m.name) in dex.lines for m in methods):      # one that is missing is the business of check_bridge
        problems.append('there are no line numbers in the dex')
    for m in methods:
        start = int(m.where.rsplit(':', 1)[1])
        found = dex.lines.get((m.cls, m.name), [])
        if m.exact and found and not any(start <= line <= start + 8 for line in found):
            problems.append('%s.%s() begins at line %s in the dex, but stands at %s' % (m.cls, m.name, ', '.join(map(str, found)), m.where))
    return [listed(problems, 3) + ': stack traces in the journal would be wrong; see packageScope in app/build.gradle.kts'] if problems else []


def check_names(p):
    dex, problems = p.dex, []
    for cls, why in MADE_BY_NAME.items():
        if cls not in dex.classes:
            problems.append('%s is not in the dex: %s' % (cls, why))
        elif not dex.public[cls, '<init>']:
            problems.append('%s has no public constructor in the dex: %s' % (cls, why))
    for file in (n for n in p.apk_zip.namelist() if n.startswith('META-INF/services/')):
        for line in p.apk_zip.read(file).decode('utf-8').splitlines():
            if line.split('#')[0].strip() and line.split('#')[0].strip() not in dex.classes:
                problems.append('%s names %s, which is not in the dex' % (file, line))
    if PATH_WALKER in dex.methods and not NATIVE_LIBRARIES:
        problems.append('something walks along a Path (androidx.graphics.path), which needs libandroidx.graphics.path.so before Android 14: '
                        'do without it, or take the library back in app/build.gradle.kts (jniLibs) and add it to NATIVE_LIBRARIES in %s' % THIS)
    if dex.receiver_permission:
        problems.append('something can call ContextCompat.registerReceiver(..., RECEIVER_NOT_EXPORTED), which throws on Android 7 to 12, because '
                        'the manifest removes %s: use Context.registerReceiver' % RECEIVER_PERMISSION)
    fail_if(problems + line_problems(dex))
    return '%d classes made by name are there, nothing needs what the build leaves out, our stack traces have the lines of the sources' % len(MADE_BY_NAME)


def check_web(p, package=None, folder=ASSET_ROOT):
    fail_if(web_problems(package or p.apk_zip, folder))
    return '%d pages, each with one strict CSP; no placeholder in our %d pages and scripts' % (len(PAGES), len(OWN_ASSETS))


def check_sources(p, package=None, folder=ASSET_ROOT):
    # Most of the code that runs on the phone is in assets/, so it is compared byte by byte, not by its looks.
    problems, note = asset_problems(package or p.apk_zip, folder, p)
    fail_if(problems)
    return note


def check_committed(p):
    modified = modified_sources()
    if not modified:
        return 'what a package is built from is as in the last commit'
    if p.release:
        raise Failed('a release is built from committed sources, but these differ from the last commit: %s; commit them (or undo the '
                     'changes), build again, and check that package' % listed(modified, 20))
    p.notes.append('not committed: %s. Without --release that is allowed, but nobody can build this package again' % listed(modified, 20))
    return 'not required without --release; %d files differ from the last commit, see the note below' % len(modified)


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
    except ToolFailed as e:
        if e.code is None:   # it never finished, so it said nothing about the package
            raise
        raise Failed('stored files do not start at a multiple of 4 bytes, so Android 11+ may refuse the package; it was changed '
                     'after bundletool made it, or zipalign broke: %s' % e)
    return 'stored uncompressed: %s, resources.arsc; zipalign is satisfied' % ', '.join(counts)


def leftover_problems(names):
    """`names` as they are (or will be) inside an APK."""
    folders = [n for n in names if n.endswith('/')]
    # neither Gradle nor bundletool writes any, and such an entry can hold data that other tools pass over
    problems = ['entries that end in "/": %s; a good package has none, so it was changed after it was built' % listed(folders)] if folders else []
    rest = [n for n in names if not re.match(r'classes\d*\.dex$', n)]
    for pattern, why in LEFTOVERS:
        found = [n for n in rest if re.search(pattern, n, re.I)]
        if found:
            problems.append('%s: %s' % (listed(found), why))
    native = [n for n in rest if (n.startswith('lib/') or re.search(r'\.so(\.\d+)*$', n, re.I)) and n not in NATIVE_LIBRARIES]
    if native:
        problems.append('native code: %s; a library brought it. After review, add it to NATIVE_LIBRARIES in %s' % (listed(native), THIS))
    return problems


def check_contents(p):
    names = p.apk_zip.namelist()
    problems = leftover_problems(names)
    allowed = TOP_LEVEL | ({'lib'} if NATIVE_LIBRARIES else set())   # what is in lib/ was compared one by one just now
    strange = sorted({top for top in (n.split('/')[0] for n in names) if top not in allowed and not re.match(r'classes\d*\.dex$', top)})
    if strange:
        problems.append('unexpected at the top level: %s; a library probably brought it. Exclude it under "packaging" in '
                        'app/build.gradle.kts, or after review add it to TOP_LEVEL in %s' % (listed(strange), THIS))
    fail_if(problems)
    return '%d entries, no leftovers, %s native libraries, nothing unexpected' % (len(names), len(NATIVE_LIBRARIES) or 'no')


def signer_note(p, digests):
    """Compares the signer with --expect-cert, and says so when nobody asked for that."""
    shown = ', '.join(digests)
    if not p.expect_cert:
        return 'signer SHA-256 %s; NOT PINNED: no --expect-cert, so any key would pass' % shown
    if not all(d.startswith(p.expect_cert) for d in digests):
        raise Failed('signed with %s, which does not start with the expected %s: this is NOT the expected key, do not publish it' % (shown, p.expect_cert))
    return 'signer SHA-256 %s, starts with --expect-cert' % shown


def check_signature(p):
    return signer_note(p, p.apk_signers)


def check_size(p):
    apk = os.path.getsize(p.apk) / 1e6
    sizes = 'APK %.2f MB' % apk + (', AAB %.2f MB' % (os.path.getsize(p.aab) / 1e6) if p.aab else '')
    if not apk <= p.max_apk_mb:
        raise Failed('%s: the APK is over the limit of %.2f MB; if the growth is intended, raise the limit (--max-apk-mb or '
                     'DEFAULT_MAX_APK_MB in %s)' % (sizes, p.max_apk_mb, THIS))
    return '%s (limit for the APK %.2f MB)' % (sizes, p.max_apk_mb)


def in_apk(name):
    """Where bundletool puts an entry of the base module."""
    return re.sub(r'^base/(root/|dex/)?', '', name)


def digests(package, names):
    """{path in the APK: SHA-256}. Not the CRC of the zip: anyone can make another file with the same one."""
    return {in_apk(n): hashlib.sha256(package.read(n)).hexdigest() for n in names}


def check_aab_contents(p):
    bundle = p.aab_zip
    damaged = bundle.testzip()
    if damaged:
        raise Failed('%s is damaged in the bundle (wrong checksum)' % damaged)
    names = bundle.namelist()
    needed = ('base/manifest/AndroidManifest.xml', 'base/dex/classes.dex', 'base/%sindex.html' % ASSET_ROOT)
    fail_if(['%s is not in the bundle' % n for n in needed if n not in names])
    base = [n for n in names if n.startswith('base/')]
    problems = leftover_problems([in_apk(n) for n in base] + [n for n in names if n.endswith('/') and n not in base])
    strange = sorted({n.split('/')[0] for n in names} - AAB_TOP_LEVEL)
    if strange:
        problems.append('unexpected at the top level of the bundle: %s (another module?); see AAB_TOP_LEVEL in %s' % (listed(strange), THIS))
    allowed = AAB_BASE_LEVEL | ({'lib', 'native.pb'} if NATIVE_LIBRARIES else set())
    strange = sorted({n.split('/')[1] for n in base} - allowed)
    if strange:
        problems.append('unexpected in base/ of the bundle: %s; see AAB_BASE_LEVEL in %s' % (listed(strange), THIS))
    root = sorted(n for n in base if n.startswith('base/root/') and n not in AAB_ROOT_FILES)
    if root:
        problems.append('%s: bundletool copies base/root/ to the top of the APK, over a file of the same name. A library may bring such a file: '
                        'after review, add it to AAB_ROOT_FILES in %s' % (listed(root), THIS))
    twice = sorted(n for n, times in collections.Counter(map(in_apk, base)).items() if times > 1)
    if twice:
        problems.append('two entries of the bundle become one file of the APK: ' + listed(twice))
    # the compiled manifest keeps names as plain text, so this much is certain even without bundletool
    if b'uses-permission' in bundle.read(needed[0]):
        problems.append('the manifest in the bundle holds "uses-permission": Bitik declares NO permissions')
    # The APK is what gets tested and the AAB is what gets published: they must hold the same app.
    same = re.compile(r'assets/|dex/|[^/]*\.dex$')   # everything there, whatever it is called
    apk = digests(p.apk_zip, [n for n in p.apk_zip.namelist() if same.match(n)])
    aab = digests(bundle, [n for n in base if n.startswith('base/dex/') or same.match(in_apk(n))])
    aab.update((n, hashlib.sha256(bundle.read(at)).hexdigest()) for n, at in SPEED_PROFILE.items() if at in names)
    differ = sorted(n for n in apk.keys() | aab.keys() if apk.get(n) != aab.get(n))   # also what only one of them has
    if differ:
        problems.append('code or assets differ between the APK and the AAB, so they are not from one build: ' + listed(differ))
    fail_if(problems)
    return 'valid, no leftovers; its %d dex and asset files are identical to those in the APK (SHA-256)' % len(aab)


def check_aab_web(p):
    return check_web(p, p.aab_zip, 'base/' + ASSET_ROOT)


def check_aab_sources(p):
    return check_sources(p, p.aab_zip, 'base/' + ASSET_ROOT)


def check_aab_manifest(p):
    m = manifest_from_xml(run(bundletool(p.no_bundletool) + ['dump', 'manifest', '--bundle=' + p.aab]))
    fail_if(identity_problems(m) + version_problems(m, p.version) + permission_problems(m) + component_problems(m) + flag_problems(m))
    return 'same package, version and components as required of the APK, no permissions'


def check_aab_signature(p):
    note = signer_note(p, p.aab_signers)
    # keytool says nothing about files that were added after signing: those are not listed in the signed manifest
    signed = re.sub(r'\r?\n ', '', p.aab_zip.read('META-INF/MANIFEST.MF').decode('utf-8'))   # long lines are folded
    unsigned = sorted(set(n for n in p.aab_zip.namelist() if not n.startswith('META-INF/')) - set(re.findall(r'^Name: (.*?)\r?$', signed, re.M)))
    if unsigned:
        raise Failed('added to the bundle after it was signed: %s' % listed(unsigned))
    # build.sh signs both with one key, so two keys mean that one of the files is from somewhere else
    if p.aab_signers != p.apk_signers:
        raise Failed('the AAB is signed with %s, but the APK with %s: they are not from one build' % (', '.join(p.aab_signers), ', '.join(p.apk_signers)))
    return note + '; the same as that of the APK'


CHECKS = [
    ('identity', check_identity),
    ('version', check_version),
    ('permissions', check_permissions),
    ('components', check_components),
    ('manifest flags', check_flags),
    ('JavaScript bridge', check_bridge),
    ('code found by name', check_names),
    ('web assets', check_web),
    ('asset sources', check_sources),
    ('committed sources', check_committed),
    ('storage', check_storage),
    ('contents', check_contents),
    ('signature', check_signature),
    ('size', check_size),
]
AAB_CHECKS = [
    ('AAB contents', check_aab_contents),
    ('AAB web assets', check_aab_web),
    ('AAB asset sources', check_aab_sources),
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
    # every digest starts with an empty value (an unset variable in CI): it would switch the check off unnoticed
    if not re.match(r'[0-9a-f]{%d,64}$' % MIN_CERT_DIGITS, digits):
        raise argparse.ArgumentTypeError('expected %d to 64 hex digits of the SHA-256, got %r' % (MIN_CERT_DIGITS, text))
    return digits


def main():
    parser = argparse.ArgumentParser(description='Checks a built Bitik package before it is released.')
    parser.add_argument('apk')
    parser.add_argument('aab', nargs='?')
    parser.add_argument('--expect-cert', type=certificate_part, metavar='HEX', help='the SHA-256 of the signer certificate, or its first digits (%d or more)' % MIN_CERT_DIGITS)
    parser.add_argument('--max-apk-mb', type=float, default=DEFAULT_MAX_APK_MB, metavar='MB', help='default %(default)s')
    parser.add_argument('--release', action='store_true', help='this package will be published: insist on the AAB and on --expect-cert')
    parser.add_argument('--no-bundletool', action='store_true', help='skip the check of the manifest in the AAB')
    parser.add_argument('--write-asset-lock', action='store_true', help='accept the third-party files of this APK into %s, if every other check passes' % ASSET_LOCK)
    options = parser.parse_args()
    if options.release and not (options.aab and options.expect_cert):
        parser.error('--release needs the .aab and --expect-cert: what is published must be checked, and so must its key')
    if options.release and options.no_bundletool:
        parser.error('--release and --no-bundletool exclude each other: the manifest that is published must be checked')
    if options.release and options.write_asset_lock:
        parser.error('--release and --write-asset-lock exclude each other: a release is compared with the lock that was reviewed')
    if options.write_asset_lock and os.environ.get('CI'):
        parser.error('--write-asset-lock is not for CI (the variable CI is set): there the package is compared with the lock that was reviewed')
    for path in (options.apk, options.aab):
        if path is not None and not os.path.isfile(path):
            parser.error('no such file: %r' % path)
    # absolute, so that no tool can take a name such as "-x.apk" for an option
    options.apk, options.aab = os.path.abspath(options.apk), options.aab and os.path.abspath(options.aab)
    sys.stdout.reconfigure(errors='backslashreplace')   # a CI log is not always UTF-8

    print('Checking %s' % ' and '.join(filter(None, (options.apk, options.aab))))
    failed = skipped = 0
    checks = CHECKS + (AAB_CHECKS if options.aab else [])
    with tempfile.TemporaryDirectory(prefix='bitik-check-') as temp:
        with Package(options, temp) as package:
            for title, check in checks:
                mark, lines, fine = perform(check, package)
                if mark == 'PASS' and options.write_asset_lock and check in (check_sources, check_aab_sources):
                    mark = 'LOCK'   # what these two are for was not checked: the lock is being made from this very package
                failed += not fine
                skipped += mark == 'SKIP'
                print('[%s] %s: %s' % (mark, title, lines[0] if len(lines) == 1 else '%d problems' % len(lines)), flush=True)
                for line in lines if len(lines) > 1 else []:
                    print('       - %s' % line, flush=True)
            for note in package.notes:
                print('[NOTE] ' + note)
            if options.write_asset_lock and failed:
                print('[NOTE] %s was NOT written: the package must pass every other check first' % ASSET_LOCK)
            elif options.write_asset_lock:
                try:
                    changes = write_lock(package.lock)
                except Failed as e:
                    failed += 1
                    print('[FAIL] lock file: %s; it was NOT written' % '; '.join(e.problems))
                else:
                    print('[NOTE] %s: %s' % (ASSET_LOCK, 'review these %d changes before you commit it' % len(changes) if changes else 'no change'))
                    for change in changes:   # all of them: this list is what gets reviewed
                        print('       - ' + change)
    if not options.aab:
        print('[NOTE] AAB: not given, not checked')
    note = ', %d skipped' % skipped if skipped else ''
    if options.write_asset_lock and not failed:
        print('RESULT: LOCK WRITTEN%s' % ('' if changes else ' (no change)'))
        return 0
    print('RESULT: %s' % ('FAILED, %d of %d checks did not pass%s' % (failed, len(checks), note) if failed
                          else 'OK, %d checks passed%s' % (len(checks) - skipped, note)))
    return 1 if failed else 0


if __name__ == '__main__':
    sys.exit(main())
