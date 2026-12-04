import json, re, sys, importlib.util
EN = json.load(open('tools/l10n/en.json'))
def load(name):
    spec = importlib.util.spec_from_file_location(name, 'tools/l10n/' + name + '.py'); m = importlib.util.module_from_spec(spec); spec.loader.exec_module(m); return m.D
out, problems = {}, []
for f in ('de_ui', 'de_ui2', 'de_core', 'de_own', 'de_calls', 'de_count', 'de_111'):
    for k, v in load(f).items():
        key = k
        if k.endswith('…'):
            pre = k[:-1]
            c = [e for e in EN if e.startswith(pre)]
            if len(c) != 1: problems.append('%s prefix matches %d: %s' % (f, len(c), k[:70])); continue
            key = c[0]
        elif k not in EN:
            problems.append('%s not in sources (kept as manual): %s' % (f, k[:90]))
        ph_en = sorted(set(re.findall(r'\{\d+\}', key))); ph_de = sorted(set(re.findall(r'\{\d+\}', v)))
        if ph_en != ph_de: problems.append('%s placeholders differ: %s' % (f, key[:70]))
        if key in out and out[key] != v: problems.append('duplicate with different text: ' + key[:70])
        out[key] = v
print('\n'.join(problems))
json.dump(out, open('src/main/resources/vowkeeper/lang/de.json', 'w'), ensure_ascii=False, indent=0, sort_keys=True)
missing = [k for k in EN if k not in out]
open('tools/l10n/missing.txt', 'w').write('\n'.join('%s\t%s' % (EN[k][0].split('/')[-1], k) for k in missing))
print(len(out), 'translated;', len(missing), 'extracted but untranslated (see missing.txt)')
