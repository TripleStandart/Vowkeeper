# Translations

The code writes English. `src/main/resources/vowkeeper/lang/de.json` maps finished English text to German; `L10n.java` applies it when text is drawn (client) or sent to chat (server). Templates use `{0}`, `{1}` for parts that change. Missing lines simply stay English.

After changing text in the code, from the project folder:

1. `python3 tools/l10n/extract.py src tools/l10n/en.json` collects every English template.
2. Add German for new lines in `tools/l10n/de_*.py` (long lines can be keyed by a unique start ending in `…`).
3. `python3 tools/l10n/build.py` writes `de.json`, checks that placeholders match, and lists untranslated lines in `tools/l10n/missing.txt` (fragments, ids and the English-only check report are expected there).

Another language: copy the `de_*.py` files, translate, point `build.py` at `<lang>.json`, and add the code to `L10n.LANGS` and the Setup option.
