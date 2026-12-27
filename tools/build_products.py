#!/usr/bin/env python3
"""Packs packaged foods for the barcode scanner from Open Food Facts (https://openfoodfacts.org, ODbL 1.0).

Source: huggingface.co/datasets/openfoodfacts/product-database, file food.parquet (8 GB).
Keeps products sold in Germany, Austria, Turkey and Arabic-speaking countries that have calories, protein, carbs and fat.

  products.bin  "OFP1", int32 number of blocks, then per block int64 first code, int32 offset and int32 length (all big-endian),
                then the blocks: raw-deflated UTF-8 lines sorted by code, tab-separated:
                code, name, brand, Arabic name, kcal, protein, carbs, fat, fibre, sugar, saturated fat, salt (all per 100 g or ml),
                grams of a serving, grams of the package, flags (m: values are per 100 ml, d: calories do not fit the rest)

Usage: build_products.py <food.parquet> <assets folder>
"""
import re, struct, sys, zlib
from multiprocessing import Pool
import pyarrow as pa, pyarrow.compute as pc, pyarrow.parquet as pq

COUNTRIES = ['en:germany', 'en:austria', 'en:turkey', 'en:egypt', 'en:saudi-arabia', 'en:united-arab-emirates', 'en:jordan', 'en:lebanon', 'en:iraq', 'en:syria',
             'en:morocco', 'en:tunisia', 'en:algeria', 'en:palestinian-territories', 'en:kuwait', 'en:qatar', 'en:oman', 'en:bahrain', 'en:yemen', 'en:libya', 'en:sudan']
COLUMNS = ['code', 'product_name', 'brands', 'nutriments', 'countries_tags', 'unique_scans_n', 'serving_quantity', 'product_quantity', 'product_quantity_unit', 'obsolete']
PER_BLOCK = 128

def tidy(s, n):
    return re.sub(r'\s+', ' ', re.sub(r'[\x00-\x1f\u200b-\u200f\ufeff]', ' ', s or '')).strip()[:n].strip()

def short(x):
    return '' if x is None else ('%.1f' % x).rstrip('0').rstrip('.') or '0'

def grams(s, most):
    try: v = float(s)
    except (TypeError, ValueError): return None
    return v if 1 <= v <= most else None

def record(d):
    code = d['code'] or ''
    if not re.fullmatch(r'\d{8,14}', code) or len(code.lstrip('0')) < 6: return None
    n = {x['name']: float(x['100g']) for x in d['nutriments'] or [] if x['100g'] is not None}
    if any(k not in n for k in ('proteins', 'carbohydrates', 'fat')): return None
    p, c, f = n['proteins'], n['carbohydrates'], n['fat']
    if min(p, c, f) < 0 or max(p, c, f) > 100 or p + c + f > 106: return None
    fibre, alcohol = n.get('fiber') or 0, n.get('alcohol') or 0
    made = 4 * p + 4 * c + 9 * f + 2 * fibre + 5.5 * alcohol
    kj = n.get('energy-kj', n.get('energy'))
    # Sometimes one of the two energy values was typed in wrongly. The one nearer to the other nutrients wins.
    options = [x for x in (n.get('energy-kcal'), kj / 4.184 if kj is not None else None) if x is not None and 0 <= x <= 910]
    if not options: return None
    kcal = options[0]
    off = lambda x: abs(x - made) > max(25, 0.22 * made)
    if off(kcal) and len(options) > 1 and not off(options[1]): kcal = options[1]
    if kcal < 1 and made > 25: return None
    names = {x['lang']: tidy(x['text'], 90) for x in d['product_name'] or [] if x['text']}
    name = names.get('de') or names.get('main') or names.get('en') or next(iter(names.values()), '')
    brand = tidy((d['brands'] or '').split(',')[0], 30)
    if not name and not brand: return None
    ar = names.get('ar', '')
    sub = lambda k, most: n[k] if k in n and 0 <= n[k] <= most else None
    flags = ('m' if d['product_quantity_unit'] == 'ml' else '') + ('d' if off(kcal) else '')
    cells = [str(int(code)), name or brand, brand if brand.lower() not in name.lower() else '', ar if ar != name else '', str(round(kcal)), short(p), short(c), short(f),
             short(sub('fiber', 100)), short(sub('sugars', c + 1)), short(sub('saturated-fat', f + 1)),
             '' if sub('salt', 100) is None else ('%.2f' % n['salt']).rstrip('0').rstrip('.'),
             short(grams(d['serving_quantity'], 1000)), short(grams(d['product_quantity'], 5000)), flags]
    return int(code), d['unique_scans_n'] or 0, '\t'.join(cells)

def job(a):
    path, first, last = a
    f, out = pq.ParquetFile(path), []
    for g in range(first, last, 40):
        t = f.read_row_groups(list(range(g, min(g + 40, last))), columns=COLUMNS, use_threads=False)
        tags = t['countries_tags'].combine_chunks()
        t = t.take(pc.unique(pc.filter(pc.list_parent_indices(tags), pc.is_in(pc.list_flatten(tags), pa.array(COUNTRIES)))))
        out += [r for d in t.to_pylist() if not d['obsolete'] for r in [record(d)] if r]
    return out

if __name__ == '__main__':
    path, assets = sys.argv[1:3]
    groups = pq.ParquetFile(path).metadata.num_row_groups
    step = groups // 16 + 1
    with Pool() as pool: rows = [r for part in pool.imap_unordered(job, [(path, i, min(i + step, groups)) for i in range(0, groups, step)]) for r in part]
    best = {}
    for code, scans, line in rows:
        if code not in best or scans > best[code][0]: best[code] = (scans, line)
    codes = sorted(best)
    blocks, index, at = [], [], 0
    for i in range(0, len(codes), PER_BLOCK):
        z = zlib.compressobj(9, zlib.DEFLATED, -15)
        b = z.compress('\n'.join(best[c][1] for c in codes[i:i + PER_BLOCK]).encode()) + z.flush()
        index.append((codes[i], at, len(b))); blocks.append(b); at += len(b)
    head = 8 + 16 * len(index)
    with open(f'{assets}/products.bin', 'wb') as f:
        f.write(b'OFP1' + struct.pack('>i', len(index)))
        for c, o, n in index: f.write(struct.pack('>qii', c, head + o, n))
        for b in blocks: f.write(b)
    print(len(codes), 'products,', round((head + at) / 1e6, 1), 'MB,', sum(best[c][1].endswith('d') for c in codes), 'doubtful,', sum(bool(best[c][1].split('\t')[3]) for c in codes), 'with Arabic names')
