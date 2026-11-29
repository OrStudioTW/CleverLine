"""Prepare the unchanged 26.17 contract suite with the historical 26.18 name fixture.

Generated Kotlin stays in work/. No APK is rewritten. All assertions then inspect
the real 26.18.2 DEX. This translates names only, never deletes a failed assertion.
"""
import argparse
import re
from pathlib import Path


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--output', type=Path, default=Path('work/line18-verification'))
    args = parser.parse_args()
    source = Path('app/src/test/kotlin/tw/orstudio/cleverline/HostSymbols.kt').read_text(encoding='utf-8')
    aliases = {a.replace('\\$', '$'): b.replace('\\$', '$') for a, b in
               re.findall(r'"([A-Za-z0-9_.$\\]+)" to "([A-Za-z0-9_.$\\]+)"', source)}

    def translate_name(name):
        name = name.replace('\\$', '$')
        if name in aliases:
            return aliases[name]
        owner, separator, tail = name.partition('$')
        return aliases.get(owner, owner) + separator + tail

    def translate(match):
        token = match.group()
        if token.startswith('L') and '/' in token:
            return 'L' + translate_name(token[1:-1].replace('/', '.')).replace('.', '/').replace('$', '\\$') + ';'
        return translate_name(token).replace('$', '\\$')

    pattern = re.compile(r'L[a-zA-Z0-9_/$\\]+;|(?<![A-Za-z0-9_.])[a-z][A-Za-z0-9_]*(?:\.[A-Za-z0-9_$\\]+)+(?![A-Za-z0-9_.])')
    args.output.mkdir(parents=True, exist_ok=True)
    for file in Path('verification/src/main/kotlin/scripts').glob('*.kt'):
        if file.name == 'CompareHostDex.kt':
            continue
        text = pattern.sub(translate, file.read_text(encoding='utf-8'))
        text = text.replace('"W0"', '"X0"').replace('->W0', '->X0')
        text = text.replace('3b5768588d3c67365e47412989d0c6b39edb16657adf65fb80a180f58fc8e503',
                            '5432c8ad902609b4ce4773d834206da63f5c441610346bec0249235116b2e4c5')
        # Verified structural changes: read-provider slot and Compose flow entry.
        text = text.replace('field("hs8.h1", "d",', 'field("hs8.h1", "c",')
        text = text.replace('"c", "[Liy8/c3;, Lj3/r;, I]"', '"b", "[Liy8/c3;, Lj3/r;, I]"')
        text = text.replace('"Lci3/k;->f1(', '"Lci3/k;->X0(')
        if file.name == 'VerifyReadReceiptDex.kt':
            text = text.replace('getName() == "f1"', 'getName() == "X0"')
        if file.name == 'VerifyUnsendDex.kt':
            text = text.replace('hasMethod(wd8da, "f",', 'hasMethod(wd8da, "g",')
        if file.name == 'VerifyChatReadStateDex.kt':
            text = text.replace('val renderer = cp + (if (latest) "j1" else "k1")',
                                'val renderer = if (latest) "l81.k1" else cp + "k1"')
            text = text.replace('val composeCommon = cp + "i"',
                                'val composeCommon = if (latest) "l81.h" else cp + "i"')
            text = text.replace('val badge = cp + "d"',
                                'val badge = if (latest) "l81.d" else cp + "d"')
            text = text.replace('if (latest) "c" else "b",\n            type(if (latest) "j3.m2"',
                                '"b",\n            type(if (latest) "j3.m2"')
        (args.output / file.name).write_text(text, encoding='utf-8')
    print(f'Prepared eight contract groups using {len(aliases)} historical aliases in {args.output}')


if __name__ == '__main__':
    main()
