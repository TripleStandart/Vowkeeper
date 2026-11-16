"""Collect player-visible English text templates from the Java sources.
A string concatenation becomes one template: literal parts stay, other operands become {0}, {1}, ...
A parenthesised `cond ? A : B` operand is expanded into alternatives (whole sentences per branch)."""
import re, os, sys, json, itertools

TOK = re.compile(r'''
 (?P<ws>\s+) | (?P<lc>//[^\n]*) | (?P<bc>/\*.*?\*/) |
 (?P<tb>"""(?:.|\n)*?""") |
 (?P<str>"(?:\\.|[^"\\\n])*") | (?P<chr>'(?:\\.|[^'\\\n])+') |
 (?P<num>\d[\w.]*) | (?P<id>[A-Za-z_$][\w$]*) |
 (?P<op>->|::|\+\+|--|&&|\|\||[=!<>+\-*/%&|^]=?|[(){}\[\];,.?:@~])
''', re.X | re.S)

def unescape(s):
    body = s[1:-1]
    if '\\' not in body: return body
    return re.sub(r'\\(u[0-9a-fA-F]{4}|.)', lambda m: chr(int(m.group(1)[1:], 16)) if m.group(1)[0] == 'u' and len(m.group(1)) == 5
                  else {'n': '\n', 't': '\t', '"': '"', "'": "'", '\\': '\\'}.get(m.group(1), m.group(1)), body)

def tokens(src):
    out = []
    pos = 0
    line = 1
    for m in TOK.finditer(src):
        k = m.lastgroup
        v = m.group()
        if k not in ('ws', 'lc', 'bc'):
            out.append((k, v, line))
        line += v.count('\n')
    return out

OPEN = {'(': ')', '[': ']', '{': '}'}

def skip_group(t, i):
    """t[i] is an opener; return index after its matching closer"""
    depth = 0
    while i < len(t):
        v = t[i][1]
        if t[i][0] == 'op' and v in OPEN: depth += 1
        elif t[i][0] == 'op' and v in (')', ']', '}'):
            depth -= 1
            if depth == 0: return i + 1
        i += 1
    return i

PH = object()  # placeholder marker

def parse_operand(t, i):
    """returns (alternatives, next index). alternatives = list of part-lists; parts are str or PH"""
    if i >= len(t): return None, i
    k, v, _ = t[i]
    if k == 'str': return [[unescape(v)]], i + 1
    if k == 'chr':
        c = unescape(v)
        return [[c]], i + 1
    if k == 'op' and v == '(':
        j = skip_group(t, i)
        inner = t[i + 1:j - 1]
        alts = ternary_alts(inner)
        if alts is not None: return alts, j
        # cast like (int) x : treat the cast and the following operand as one placeholder
        if len(inner) == 1 and inner[0][0] == 'id' and j < len(t) and t[j][0] in ('id', 'num', 'op') and t[j][1] not in ('+', ')', ',', ';', ':', '?'):
            _, j2 = parse_operand(t, j)
            return [[PH]], j2
        # a parenthesised concatenation
        chain = parse_chain(inner, 0)
        if chain and chain[1] == len(inner) and any(isinstance(p, str) for a in chain[0] for p in a):
            return chain[0], j
        return [[PH]], j
    if k in ('id', 'num') or (k == 'op' and v in ('-', '!')):
        j = i + 1
        if k == 'op':
            _, j = parse_operand(t, j)
            return [[PH]], j
        if v == 'new':
            j += 1
            while j < len(t) and (t[j][0] == 'id' or t[j][1] == '.'): j += 1
        while j < len(t):
            kv = t[j][1]
            if t[j][0] == 'op' and kv in ('(', '['): j = skip_group(t, j); continue
            if t[j][0] == 'op' and kv == '.' and j + 1 < len(t) and t[j + 1][0] in ('id',): j += 2; continue
            if t[j][0] == 'op' and kv == '{' and v == 'new': j = skip_group(t, j); continue
            break
        return [[PH]], j
    return None, i

def ternary_alts(inner):
    """inner tokens of a parenthesised expression `cond ? a : b` (b may nest). Returns list of alternatives or None."""
    depth = 0
    q = None
    for idx, (k, v, _) in enumerate(inner):
        if k == 'op' and v in OPEN: depth += 1
        elif k == 'op' and v in (')', ']', '}'): depth -= 1
        elif depth == 0 and k == 'op' and v == '?' : q = idx; break
    if q is None: return None
    depth = 0
    c = None
    nest = 0
    for idx in range(q + 1, len(inner)):
        k, v, _ = inner[idx]
        if k == 'op' and v in OPEN: depth += 1
        elif k == 'op' and v in (')', ']', '}'): depth -= 1
        elif depth == 0 and k == 'op' and v == '?': nest += 1
        elif depth == 0 and k == 'op' and v == ':':
            if nest == 0: c = idx; break
            nest -= 1
    if c is None: return None
    a = branch(inner[q + 1:c])
    b = branch(inner[c + 1:])
    if a is None or b is None: return None
    if not any(isinstance(p, str) for alt in a + b for p in alt): return None
    return a + b

def branch(toks):
    if not toks: return None
    alts = ternary_alts(toks)
    if alts is not None: return alts
    ch = parse_chain(toks, 0)
    if ch and ch[1] == len(toks): return ch[0]
    return [[PH]]

def parse_chain(t, i):
    alts, j = parse_operand(t, i)
    if alts is None: return None
    # higher-precedence operators bind into the operand: a / 1024, n * 2
    while j < len(t) and t[j][0] == 'op' and t[j][1] in ('*', '/', '%') and j + 1 < len(t):
        _, j2 = parse_operand(t, j + 1)
        if _ is None: break
        alts, j = [[PH]], j2
    while j < len(t) and t[j][0] == 'op' and t[j][1] == '+' and j + 1 < len(t):
        nxt, j2 = parse_operand(t, j + 1)
        if nxt is None: break
        while j2 < len(t) and t[j2][0] == 'op' and t[j2][1] in ('*', '/', '%') and j2 + 1 < len(t):
            x, j3 = parse_operand(t, j2 + 1)
            if x is None: break
            nxt, j2 = [[PH]], j3
        if len(alts) * len(nxt) > 16:
            nxt = [[PH]]
        alts = [a + b for a in alts for b in nxt]
        j = j2
    return alts, j

def template(parts):
    out = []
    n = 0
    prev_ph = False
    for p in parts:
        if p is PH:
            if not prev_ph:
                out.append('{%d}' % n); n += 1
            prev_ph = True
        else:
            out.append(p.replace('{', '{{').replace('}', '}}') if False else p)
            prev_ph = False
    return ''.join(out)

SKIP_CTX = {'case', 'equals', 'equalsIgnoreCase', 'LOG', 'play', 'sound', 'getAsString', 'has', 'startsWith', 'endsWith', 'contains',
            'split', 'replace', 'replaceAll', 'replaceFirst', 'matches', 'ofPattern', 'format', 'resolve', 'getConfigDir', 'id', 'item',
            'plateIcon', 'stack', 'parse', 'add_tag', 'action', 'register', 'literal_key', 'get', 'put', 'getOrDefault', 'containsKey',
            'remove', 'getAsJsonObject', 'getAsJsonArray', 'error', 'warn', 'info', 'create', 'deedById', 'icon', 'Toast', 'GOOD',
            'Deed', 'pref', 'ofItem', 'json', 'parseInt', 'put_key'}

def visible(s):
    if not re.search(r'[A-Za-z]', s): return False
    if re.fullmatch(r'[a-z0-9_]+:[a-z0-9_/.]+', s.strip()): return False   # ids
    if re.fullmatch(r'[a-z][a-zA-Z0-9_]*', s.strip()): return False        # keys
    if re.fullmatch(r'[a-z_.\-/]+\.(json|txt|png|jar)', s.strip()): return False
    if re.fullmatch(r'[0-9A-F]{6,8}', s.strip()) or re.fullmatch(r'(coin|chip|chipfx|lucky|cache|p|m|w)\{0\}', s): return False
    if s.startswith('http') or '%' in s and re.search(r'%[0-9.]*[dsf]', s): return False
    if re.fullmatch(r'[A-Z_]{2,}[a-z]*', s.strip()) and '_' in s: return False
    return True

def extract(path):
    src = open(path, encoding='utf-8').read()
    t = tokens(src)
    out = []
    for i in range(len(t)):
        k, v, line = t[i]
        if not (k in ('str', 'chr', 'id', 'num') or (k == 'op' and v == '(')): continue
        prev = t[i - 1][1] if i else ''
        prevprev = t[i - 2][1] if i > 1 else ''
        if prev in ('+', '.', 'new', '*', '/', '%'): continue
        if k == 'op' and v == '(' and i and (t[i - 1][0] == 'id' or prev in (')', ']')): continue  # a call's or cast's parentheses
        ch = parse_chain(t, i)
        if ch is None: continue
        alts, j = ch
        if k != 'str' and j == i + 1: continue
        if not any(isinstance(p, str) for a in alts for p in a): continue
        if k == 'id' and not any(t[x][1] == '+' for x in range(i, j)): continue
        skip = prev == 'case' or (prev == '(' and prevprev in SKIP_CTX)
        if skip: continue
        for a in alts:
            tpl = template(a)
            if visible(tpl) and tpl.strip() != '{0}':
                out.append((tpl, line))
    return out

if __name__ == '__main__':
    root = sys.argv[1]
    res = {}
    for d, _, fs in sorted(os.walk(root)):
        if '/test/' in d: continue
        for f in sorted(fs):
            if not f.endswith('.java') or f == 'L10n.java': continue
            p = os.path.join(d, f)
            for tpl, line in extract(p):
                res.setdefault(tpl, []).append('%s:%d' % (os.path.relpath(p, root), line))
    json.dump(res, open(sys.argv[2], 'w'), indent=1, ensure_ascii=False)
    print(len(res))
