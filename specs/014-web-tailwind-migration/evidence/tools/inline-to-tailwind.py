#!/usr/bin/env python3
"""Convert static JSX style objects to Tailwind utilities (T099).

Only literal-only style objects are converted. Dynamic objects (identifiers, ternaries,
template strings, spread props) are left inline. When the target already has a plain
className, generated utilities get Tailwind v4's trailing `!` so they keep the precedence
inline styles had. Files are only written when at least one object converts.

Usage:
  python3 inline-to-tailwind.py --dry-run src/web/src
  python3 inline-to-tailwind.py src/web/src
"""
import re
import sys
from pathlib import Path

SPACE = {
    '0': '0', '0.125rem': '0.5', '0.1875rem': '0.75', '0.25rem': '1', '0.3125rem': '1.25',
    '0.375rem': '1.5', '0.4375rem': '1.75', '0.5rem': '2', '0.5625rem': '2.25',
    '0.625rem': '2.5', '0.6875rem': '2.75', '0.75rem': '3', '0.8125rem': '3.25',
    '0.875rem': '3.5', '1rem': '4', '1.125rem': '4.5', '1.25rem': '5', '1.375rem': '5.5',
    '1.5rem': '6', '1.75rem': '7', '2rem': '8', '2.25rem': '9', '2.5rem': '10',
    '2.75rem': '11', '3rem': '12', '3.5rem': '14', '4rem': '16', '5rem': '20',
}

COLOR = {
    'var(--color-ink-muted)': 'text-ink-muted',
    'var(--color-ink-secondary)': 'text-ink-secondary',
    'var(--color-ink)': 'text-ink',
    'var(--color-accent)': 'text-accent',
    'var(--color-accent-strong)': 'text-accent-strong',
    'var(--color-danger)': 'text-danger',
    'var(--color-success)': 'text-success',
    'var(--color-warning, #b45309)': 'text-warning',
    '#fff': 'text-white',
    '#ffffff': 'text-white',
    'inherit': 'text-[color:inherit]',
}

BG = {
    'var(--color-surface)': 'bg-surface',
    'var(--color-surface-muted)': 'bg-surface-muted',
    'var(--color-page)': 'bg-page',
    'var(--color-line)': 'bg-line',
    'var(--color-accent-strong)': 'bg-accent-strong',
    'var(--color-accent)': 'bg-accent',
    'transparent': 'bg-transparent',
    'none': 'bg-none',
    '#fff': 'bg-white',
    '#ffffff': 'bg-white',
}

FONT_SIZE = {
    '0.75rem': 'text-xs', '0.875rem': 'text-sm', '1rem': 'text-base', '1.125rem': 'text-lg',
    '1.25rem': 'text-xl', '1.5rem': 'text-2xl', '1.875rem': 'text-3xl', '2.25rem': 'text-4xl',
}


def unquote(value: str) -> str:
    value = value.strip()
    if len(value) >= 2 and value[0] == value[-1] and value[0] in "'\"":
        return value[1:-1]
    return value


def arb(value: str) -> str:
    """Make a CSS value safe inside a Tailwind arbitrary utility."""
    value = value.replace('\\n', ' ')
    value = re.sub(r',\s+', ',', value)
    return re.sub(r'\s+', '_', value.strip())


def spacing(prefix: str, value: str) -> str:
    if value in SPACE:
        return f'{prefix}-{SPACE[value]}'
    return f'{prefix}-[{arb(value)}]'


def px_size(prefix: str, value: str, axis: str) -> str:
    if value == '100%':
        return f'{prefix}-full'
    if value in SPACE:
        return f'{prefix}-{SPACE[value]}'
    if re.fullmatch(r'-?\d+(\.\d+)?', value):
        return f'{prefix}-[{value}px]'
    return f'{prefix}-[{arb(value)}]'


def color_class(value: str) -> str:
    if value in COLOR:
        return COLOR[value]
    if value.startswith('#'):
        return f'text-[{value}]'
    return f'text-[color:{arb(value)}]'


def bg_class(value: str) -> str:
    if value in BG:
        return BG[value]
    return f'bg-[{arb(value)}]'


def border_classes(prop: str, value: str):
    side = {'borderTop': 't', 'borderBottom': 'b', 'borderLeft': 'l', 'borderRight': 'r'}.get(prop)
    prefix = f'border-{side}' if side else 'border'
    width_prefix = f'border-{side}' if side else 'border'
    if value in ('none', '0'):
        return [f'{width_prefix}-0']
    match = re.match(r'^(\d+)px\s+solid\s+(.+)$', value)
    if not match:
        return None
    width, color = match.groups()
    classes = [width_prefix if width == '1' else f'{width_prefix}-{width}']
    if color == 'var(--color-line)':
        classes.append('border-line')
    elif color in ('#fff', '#ffffff'):
        classes.append(f'border-{side + "-" if side else ""}white')
    elif color.startswith('#'):
        classes.append(f'border-[{color}]')
    else:
        classes.append(f'border-[color:{arb(color)}]')
    return classes


def map_decl(prop: str, raw: str):
    value = unquote(raw)
    if prop == 'color':
        return [color_class(value)]
    if prop in ('background', 'backgroundColor'):
        return [bg_class(value)]
    if prop == 'fontSize':
        return [FONT_SIZE.get(value, f'text-[{arb(value)}]')]
    if prop == 'fontWeight':
        return [{'400': 'font-normal', '500': 'font-medium', '600': 'font-semibold', '700': 'font-bold'}.get(value, f'font-[{value}]')]
    if prop == 'fontStyle':
        return ['italic'] if value == 'italic' else [f'[font-style:{arb(value)}]']
    if prop == 'fontFamily':
        return [f'font-[{arb(value)}]']
    if prop == 'display':
        return [{'flex': 'flex', 'grid': 'grid', 'block': 'block', 'inline-block': 'inline-block',
                 'inline-flex': 'inline-flex', 'contents': 'contents', 'none': 'hidden'}.get(value, f'[display:{arb(value)}]')]
    if prop == 'position':
        return [value] if value in ('relative', 'absolute', 'fixed', 'sticky', 'static') else [f'[position:{arb(value)}]']
    if prop == 'alignItems':
        return [{'center': 'items-center', 'flex-start': 'items-start', 'flex-end': 'items-end',
                 'stretch': 'items-stretch', 'baseline': 'items-baseline'}.get(value, f'[align-items:{arb(value)}]')]
    if prop == 'justifyContent':
        return [{'center': 'justify-center', 'flex-end': 'justify-end', 'flex-start': 'justify-start',
                 'space-between': 'justify-between', 'space-around': 'justify-around'}.get(value, f'[justify-content:{arb(value)}]')]
    if prop == 'flexDirection':
        return [{'column': 'flex-col', 'row': 'flex-row'}.get(value, f'[flex-direction:{arb(value)}]')]
    if prop == 'flexWrap':
        return ['flex-wrap'] if value == 'wrap' else [f'[flex-wrap:{arb(value)}]']
    if prop == 'flex':
        return ['flex-1'] if value == '1' else [f'[flex:{arb(value)}]']
    if prop == 'flexShrink':
        return ['shrink-0'] if value == '0' else [f'[flex-shrink:{arb(value)}]']
    if prop == 'gap':
        return [spacing('gap', value)]
    if prop == 'padding':
        if value in SPACE:
            return [spacing('p', value)]
        parts = value.split()
        if len(parts) == 2:
            return [spacing('px', parts[1]), spacing('py', parts[0])]
        if len(parts) == 4:
            classes = []
            if parts[0] in SPACE: classes.append(spacing('pt', parts[0]))
            if parts[1] in SPACE: classes.append(spacing('pr', parts[1]))
            if parts[2] in SPACE: classes.append(spacing('pb', parts[2]))
            if parts[3] in SPACE: classes.append(spacing('pl', parts[3]))
            if len(classes) == 4:
                return classes
        return [f'p-[{arb(value)}]']
    if prop in ('paddingLeft', 'paddingRight', 'paddingTop', 'paddingBottom'):
        return [spacing({'paddingLeft': 'pl', 'paddingRight': 'pr', 'paddingTop': 'pt', 'paddingBottom': 'pb'}[prop], value)]
    if prop == 'margin':
        if value == '0':
            return ['m-0']
        if value == '0 auto':
            return ['mx-auto']
        if value == '0 auto 0.75rem':
            return ['mx-auto', 'mt-0', 'mb-3']
        parts = value.split()
        if len(parts) == 2:
            return [spacing('my', parts[0]), spacing('mx', parts[1])]
        if len(parts) == 4:
            classes = []
            if parts[0] in SPACE: classes.append(spacing('mt', parts[0]))
            if parts[1] in SPACE: classes.append('mx-auto')
            if parts[2] in SPACE: classes.append(spacing('mb', parts[2]))
            if parts[3] in SPACE: classes.append('mx-auto')
            if len(classes) >= 3:
                return classes
        return [f'm-[{arb(value)}]']
    if prop in ('marginLeft', 'marginRight', 'marginTop', 'marginBottom'):
        prefix = {'marginLeft': 'ml', 'marginRight': 'mr', 'marginTop': 'mt', 'marginBottom': 'mb'}[prop]
        return ['ml-auto' if prefix == 'ml' and value == 'auto' else spacing(prefix, value)]
    if prop in ('width', 'height'):
        return [px_size('w' if prop == 'width' else 'h', value, prop)]
    if prop in ('minWidth', 'minHeight', 'maxWidth', 'maxHeight'):
        prefix = {'minWidth': 'min-w', 'minHeight': 'min-h', 'maxWidth': 'max-w', 'maxHeight': 'max-h'}[prop]
        return [px_size(prefix, value, prop)]
    if prop in ('top', 'left', 'right', 'bottom'):
        if value == '50%':
            return [f'{prop}-1/2']
        if value in SPACE:
            return [spacing(prop, value)]
        if re.fullmatch(r'-?\d+(\.\d+)?', value):
            return [f'{prop}-[{value}px]']
        return [f'{prop}-[{arb(value)}]']
    if prop == 'transform':
        if value == 'translateY(-50%)':
            return ['-translate-y-1/2']
        if value == 'translateX(-50%)':
            return ['-translate-x-1/2']
        return [f'[transform:{arb(value)}]']
    if prop == 'borderRadius':
        if value in ('50%', '999', '9999'):
            return ['rounded-full']
        if re.fullmatch(r'\d+', value):
            return [f'rounded-[{value}px]']
        return [f'rounded-[{arb(value)}]']
    if prop in ('border', 'borderTop', 'borderBottom', 'borderLeft', 'borderRight'):
        result = border_classes(prop, value)
        return result
    if prop == 'borderTopColor':
        return ['border-t-white' if value in ('#fff', '#ffffff') else f'border-t-[{arb(value)}]']
    if prop == 'boxShadow':
        known = {
            '0 12px 32px rgba(0,0,0,0.18)': 'shadow-overlay',
            '0 8px 24px rgba(0,0,0,0.12)': 'shadow-raised',
            '0 2px 6px rgba(139,26,26,0.2)': 'shadow-card',
        }
        return [known.get(value, f'shadow-[{arb(value)}]')]
    if prop == 'overflow':
        return [f'overflow-{value}'] if value in ('hidden', 'auto', 'visible', 'scroll') else [f'[overflow:{arb(value)}]']
    if prop == 'overflowX':
        return [f'overflow-x-{value}'] if value in ('auto', 'hidden', 'visible', 'scroll') else [f'[overflow-x:{arb(value)}]']
    if prop == 'overflowY':
        return [f'overflow-y-{value}'] if value in ('auto', 'hidden', 'visible', 'scroll') else [f'[overflow-y:{arb(value)}]']
    if prop == 'textAlign':
        return [f'text-{value}'] if value in ('center', 'left', 'right', 'justify') else [f'[text-align:{arb(value)}]']
    if prop == 'whiteSpace':
        return ['whitespace-nowrap'] if value == 'nowrap' else [f'[white-space:{arb(value)}]']
    if prop == 'textTransform':
        return [value] if value in ('uppercase', 'lowercase', 'capitalize') else [f'[text-transform:{arb(value)}]']
    if prop == 'textOverflow':
        return ['text-ellipsis'] if value == 'ellipsis' else [f'[text-overflow:{arb(value)}]']
    if prop == 'textDecoration':
        return ['no-underline'] if value == 'none' else [f'[text-decoration:{arb(value)}]']
    if prop == 'cursor':
        return [f'cursor-{value}'] if value in ('pointer', 'default', 'text', 'not-allowed', 'wait', 'move') else [f'[cursor:{arb(value)}]']
    if prop == 'pointerEvents':
        return ['pointer-events-none'] if value == 'none' else [f'[pointer-events:{arb(value)}]']
    if prop == 'letterSpacing':
        return [f'tracking-[{arb(value)}]']
    if prop == 'lineHeight':
        return ['leading-none'] if value == '1' else [f'leading-[{arb(value)}]']
    if prop == 'zIndex':
        return [f'z-[{value}]']
    if prop == 'outline':
        return ['outline-none'] if value == 'none' else [f'[outline:{arb(value)}]']
    if prop == 'transition':
        mapped = {
            'background 0.12s': ['transition-colors', 'duration-[120ms]'],
            'background 0.12s, color 0.12s': ['transition-colors', 'duration-[120ms]'],
            'border-color 0.15s': ['transition-colors', 'duration-150'],
            'box-shadow 0.2s, transform 0.2s': ['transition-[box-shadow,transform]', 'duration-200'],
        }
        return mapped.get(value, [f'[transition:{arb(value)}]'])
    if prop == 'animation':
        return [f'animate-[{arb(value)}]']
    if prop == 'gridTemplateColumns':
        if value == '1fr 1fr':
            return ['grid-cols-2']
        return [f'grid-cols-[{arb(value)}]']
    if prop == 'gridColumn':
        return ['col-span-full'] if value == '1 / -1' else [f'[grid-column:{arb(value)}]']
    if prop == 'clip':
        return [f'[clip:{arb(value)}]']
    if prop == 'resize':
        return [f'resize-{"y" if value == "vertical" else value}']
    return None


def scan_style(s: str, start: int):
    """Return (end_exclusive, body) for style={{...}} starting at `start`."""
    expr = start + len('style=')
    depth = 0
    k = expr
    quote = None
    while k < len(s):
        c = s[k]
        if quote:
            if c == '\\':
                k += 2
                continue
            if c == quote:
                quote = None
        else:
            if c in "'\"`":
                quote = c
            elif c in '{([':
                depth += 1
            elif c in '})]':
                depth -= 1
                if depth == 0:
                    return k + 1, s[expr:k + 1]
        k += 1
    return None, None


def literal_decls(body: str):
    inner = body.strip()
    if not (inner.startswith('{{') and inner.endswith('}}')):
        return None
    inner = inner[2:-2].strip()
    if not inner:
        return []
    parts, buf, depth, quote = [], '', 0, None
    for c in inner:
        if quote:
            buf += c
            if c == quote:
                quote = None
        else:
            if c in "'\"`":
                quote = c
                buf += c
            elif c in '([{':
                depth += 1
                buf += c
            elif c in ')]}':
                depth -= 1
                buf += c
            elif c == ',' and depth == 0:
                parts.append(buf)
                buf = ''
            else:
                buf += c
    if buf.strip():
        parts.append(buf)
    decls = []
    for part in parts:
        if ':' not in part:
            return None
        key, raw = part.split(':', 1)
        key = key.strip().strip("'\"")
        raw = raw.strip()
        if not re.fullmatch(r"-?\d+(\.\d+)?|'[^'`$]*'|\"[^\"`$]*\"", raw):
            return None
        decls.append((key, raw))
    return decls


def find_tag(s: str, pos: int):
    """Find the opening tag that contains `pos`, skipping comparison `<` operators."""
    start = pos
    while True:
        start = s.rfind('<', start - 1 if start > 0 else 0, pos) if start != pos else s.rfind('<', 0, pos)
        if start < 0:
            return None
        nxt = s[start + 1:start + 2]
        if nxt and (nxt.isalpha() or nxt in '/>!'):
            # A real opening tag cannot have a top-level `>` before the style attribute.
            depth, quote, k, bad = 0, None, start + 1, False
            while k < pos:
                c = s[k]
                if quote:
                    if c == '\\':
                        k += 2
                        continue
                    if c == quote:
                        quote = None
                else:
                    if c in "'\"`":
                        quote = c
                    elif c == '{':
                        depth += 1
                    elif c == '}':
                        depth -= 1
                    elif c == '>' and depth == 0:
                        bad = True
                        break
                k += 1
            if bad:
                continue
            depth, quote, k = 0, None, start + 1
            while k < len(s):
                c = s[k]
                if quote:
                    if c == '\\':
                        k += 2
                        continue
                    if c == quote:
                        quote = None
                else:
                    if c in "'\"`":
                        quote = c
                    elif c == '{':
                        depth += 1
                    elif c == '}':
                        depth -= 1
                    elif c == '>' and depth == 0:
                        return start, k + 1
                k += 1
            return None
        if start == 0:
            return None


CLASS_RE = re.compile(r"className\s*=\s*(\"([^\"]*)\"|'([^']*)'|\{\s*`([^`]*)`\s*\}|\{\s*\"([^\"]*)\"\s*\})")


def class_match(tag: str):
    m = CLASS_RE.search(tag)
    if not m:
        if re.search(r'className\s*=', tag):
            return 'dynamic'
        return None
    if m.group(4) is not None and '${' in m.group(4):
        return 'dynamic'
    value = m.group(2) if m.group(2) is not None else m.group(3) if m.group(3) is not None else m.group(4) if m.group(4) is not None else m.group(5)
    return (m.start(), m.end(), value)


def convert_file(path: Path, dry: bool):
    s = path.read_text()
    candidates = []
    skipped = 0
    idx = 0
    while True:
        idx = s.find('style={{', idx)
        if idx < 0:
            break
        end, body = scan_style(s, idx)
        if end is None:
            break
        decls = literal_decls(body)
        if decls is None:
            idx += 7
            skipped += 1
            continue
        classes = []
        ok = True
        for key, raw in decls:
            mapped = map_decl(key, raw)
            if mapped is None:
                ok = False
                break
            classes.extend(mapped)
        if not ok or not classes:
            idx += 7
            skipped += 1
            continue
        bounds = find_tag(s, idx)
        if not bounds:
            idx += 7
            skipped += 1
            continue
        tag_start, tag_end = bounds
        if not (tag_start < idx and end <= tag_end):
            idx += 7
            skipped += 1
            continue
        tag = s[tag_start:tag_end]
        cm = class_match(tag)
        if cm == 'dynamic':
            idx += 7
            skipped += 1
            continue
        candidates.append({
            'tag_start': tag_start, 'tag_end': tag_end, 'style_start': idx, 'style_end': end,
            'classes': classes, 'has_class': cm is not None,
        })
        idx += 7

    converted = 0
    last_start = len(s) + 1
    out = s
    for cand in sorted(candidates, key=lambda c: c['tag_start'], reverse=True):
        if cand['tag_end'] > last_start:
            skipped += 1
            continue
        tag_start, tag_end = cand['tag_start'], cand['tag_end']
        rel = cand['style_start'] - tag_start
        rel_end = cand['style_end'] - tag_start
        tag = s[tag_start:tag_end]
        if cand['has_class']:
            important = [c + '!' for c in cand['classes']]
            new_tag = tag[:rel] + tag[rel_end:]
            cm2 = class_match(new_tag)
            if not cm2 or cm2 == 'dynamic':
                skipped += 1
                continue
            cstart, cend, existing = cm2
            merged = ' '.join(dict.fromkeys((existing + ' ' + ' '.join(important)).split()))
            new_tag = new_tag[:cstart] + f'className="{merged}"' + new_tag[cend:]
        else:
            before = tag[:rel].rstrip()
            after = tag[rel_end:].lstrip()
            sep = '' if (not after or after[0] in '>/') else ' '
            new_tag = before + ' className="' + ' '.join(dict.fromkeys(cand['classes'])) + '"' + sep + after
        out = out[:tag_start] + new_tag + out[tag_end:]
        last_start = tag_start
        converted += 1
    if converted and not dry:
        path.write_text(out)
    return converted, skipped


def main():
    args = [a for a in sys.argv[1:] if a != '--dry-run']
    dry = '--dry-run' in sys.argv
    root = Path(args[0] if args else 'src/web/src')
    total = skipped = files = 0
    for path in sorted(root.rglob('*.tsx')):
        if '.test.' in path.name:
            continue
        c, s = convert_file(path, dry)
        if c:
            files += 1
            total += c
            if dry:
                print(f'{path}: {c} converted, {s} skipped')
        skipped += s
    print(f'{"DRY RUN: " if dry else ""}{total} objects converted in {files} files; {skipped} skipped') 


if __name__ == '__main__':
    main()
