#!/usr/bin/env python3
"""Takes the comments out of our own web files on their way into the package: build.sh --assets calls it for assets/, tests/check_package.py makes
the same of the sources. They are for whoever reads web/, and a phone has no use for the hundred and more kilobytes of them.

A comment becomes blanks of the same length, and nothing at the end of a line, so every line and column stays: the error journal names both. It is a blank and
never nothing, because a comment separates the words around it.

A regular expression over the text cannot do that: "//" and "/*" stand in strings, templates and regular expressions too. So a script is read here token by
token. The one thing that this cannot know for certain, as a parser does, is whether a "/" divides or begins a regular expression. Therefore
tests/web/comments.test.js gives every file, before and after, to a real parser: the comments have to be the same ones and the programs equal. What is not
understood here (a string without an end, a bracket too many) is an error and stops the build, and so is a line end that is not LF: CR, U+2028 and U+2029 end a
"//" for a script too.

Style sheets are read with less care, and two things that ours do not have would be changed: ".a/* x */.b" gets a blank and with it another meaning, and in
"url(//x/*y*/z)" without quotes there is no comment. The browser in the same test would see both.

    python3 -I tools/blank_comments.py FILE...        rewrites the files; .html: also the comments of the page, of <style> and of <script>
"""
import re
import sys

WORD = re.compile(r'[\w$\u0080-\U0010ffff]+')
# after these a "/" begins a regular expression, although they are words
BEFORE_REGEX = {'return', 'typeof', 'case', 'in', 'of', 'delete', 'void', 'throw', 'new', 'else', 'do', 'instanceof', 'yield', 'await'}
HEADS = {'if', 'while', 'for', 'with'}          # if (...) /x/.test(y): the bracket closes a head, not a value


def js_comments(s):
    """[(start, end)] of the comments in a script."""
    found, stack, at, n = [], [], 0, len(s)          # stack: the open brackets, as [bracket, does what follows its end begin an expression]
    regex = True                                     # would a "/" here begin a regular expression?
    before = ''                                      # the last word, if nothing came after it

    def fail(what):
        raise ValueError('line %d: %s' % (s.count('\n', 0, at) + 1, what))

    def quoted(i, end):          # behind the end of a string
        while i < n:
            if s[i] == '\\':
                i += 2
            elif s[i] == end:
                return i + 1
            elif s[i] == '\n':
                break
            else:
                i += 1
        fail('a string without an end')

    def template(i):          # to the end of a template, or into the ${ that comes first: (behind it, is it the end)
        while i < n:
            if s[i] == '\\':
                i += 2
            elif s[i] == '`':
                return i + 1, True
            elif s.startswith('${', i):
                return i + 2, False
            else:
                i += 1
        fail('a template without an end')

    while at < n:
        c = s[at]
        if c.isspace():
            at += 1
            continue
        if s.startswith('//', at):
            end = s.find('\n', at)
            end = n if end < 0 else end
            found.append((at, end))
            at = end
            continue
        if s.startswith('/*', at):
            end = s.find('*/', at + 2)
            if end < 0:
                fail('a comment without an end')
            found.append((at, end + 2))
            at = end + 2
            continue
        word, before = before, ''
        if c in '"\'':
            at, regex = quoted(at + 1, c), False
        elif c == '`':
            at, whole = template(at + 1)
            if not whole:
                stack.append(['${', False])
            regex = not whole
        elif c == '/' and regex:
            i, inside = at + 1, False          # inside [...] a "/" ends nothing
            while True:
                if i >= n or s[i] == '\n':
                    fail('a regular expression without an end')
                if s[i] == '\\':
                    i += 1
                elif s[i] == '[':
                    inside = True
                elif s[i] == ']':
                    inside = False
                elif s[i] == '/' and not inside:
                    break
                i += 1
            at, regex = i + 1, False          # its flags are a word, and after a word comes no regular expression
        elif WORD.match(c):
            m = WORD.match(s, at)
            at, before = m.end(), m.group()
            after_dot = m.start() and s[m.start() - 1] == '.' and s[max(0, m.start() - 3):m.start()] != '...'
            regex = before in BEFORE_REGEX and not after_dot
            if after_dot:
                before = ''
        elif c in '([{':
            stack.append([c, c == '(' and word in HEADS or c == '{'])
            at, regex = at + 1, True
        elif c in ')]}':
            if not stack or {'(': ')', '[': ']', '{': '}', '${': '}'}[stack[-1][0]] != c:
                fail('"%s" closes nothing' % c)
            opened, regex = stack.pop()
            at += 1
            if opened == '${':
                at, whole = template(at)
                if not whole:
                    stack.append(['${', False])
                regex = not whole
        else:
            regex = not s.startswith(('++', '--'), at) or regex          # x++ / 2
            at += 2 if s.startswith(('++', '--'), at) else 1
    if stack:
        fail('"%s" is never closed' % stack[-1][0])
    return found


def css_comments(s):
    return [m.span() for m in re.finditer(r'"(?:\\.|[^"\\])*"|\'(?:\\.|[^\'\\])*\'|/\*.*?\*/', s, re.S) if m.group().startswith('/*')]


def html_comments(s):
    """Those of the page itself, and those inside <style> and <script>. Between two tags there is a blank already."""
    found = []
    for m in re.finditer(r'<style>(.*?)</style>|<script>(.*?)</script>|(?<=\s)<!--.*?-->(?=\s)', s, re.S):
        for group, comments in ((1, css_comments), (2, js_comments)):
            if m.group(group) is not None:
                found += [(m.start(group) + a, m.start(group) + b) for a, b in comments(m.group(group))]
        if m.group().startswith('<!--'):
            found.append(m.span())
    return found


def blanked(s, comments):
    if '\0' in s:
        raise ValueError('line %d: a NUL' % (s.count('\n', 0, s.index('\0')) + 1))
    out, at = [], 0
    for a, b in comments:          # \0: here was a comment. A letter outside the first plane is two columns for a script
        out += s[at:a], re.sub(r'[^\n]', lambda m: '\0\0' if m.group() > '\uffff' else '\0', s[a:b])
        at = b
    # blanks at the end of a line go only where a comment was among them: others may stand in a template
    return re.sub(r'(?m)[ \t]*\0[ \t\0]*$', '', ''.join(out) + s[at:]).replace('\0', ' ')


def without_comments(name, text):
    """What becomes of one of our files. name: its ending tells what it is."""
    try:
        end = re.search('[\r\u2028\u2029]', text)
        if end:
            raise ValueError('line %d: a line end that is not LF' % (text.count('\n', 0, end.start()) + 1))
        return blanked(text, (html_comments if name.endswith('.html') else js_comments)(text))
    except ValueError as e:
        raise ValueError('%s, %s' % (name, e)) from None


if __name__ == '__main__':
    for path in sys.argv[1:]:
        with open(path, encoding='utf-8', newline='') as f:
            made = without_comments(path, f.read())          # before the file is opened for writing: an error must not leave it empty
        with open(path, 'w', encoding='utf-8', newline='') as f:
            f.write(made)
