#!/usr/bin/env python3
"""Builds app/src/main/assets/foods.tsv and dishes.tsv.

Inputs (public downloads, not kept in the repository):
  usda/fndds  FoodData_Central_survey_food_csv_2024-10-31   (USDA, public domain)
  usda/sr     FoodData_Central_sr_legacy_food_csv_2018-04   (USDA, public domain)
  aiy/en.txt  probability-labels-en.txt inside Google's AIY food_V1 model file
Usage: build_food_data.py <folder with the inputs> <assets folder>
"""
import csv, glob, os, re, sys, collections
src, out = sys.argv[1], sys.argv[2]
here = os.path.dirname(os.path.abspath(__file__))

def read(which, name):
    return csv.DictReader(open(glob.glob(f'{src}/usda/{which}/*/{name}.csv')[0], encoding='utf-8'))

def nutrient_columns(which):
    want = {'Protein': 1, 'Carbohydrate, by difference': 2, 'Total lipid (fat)': 3, 'Fiber, total dietary': 4,
            'Total Sugars': 5, 'Sugars, total including NLEA': 5, 'Fatty acids, total saturated': 6, 'Sodium, Na': 7}
    m = {}
    for r in read(which, 'nutrient'):
        col = 0 if r['name'] == 'Energy' and r['unit_name'] == 'KCAL' else want.get(r['name'])
        if col is not None:
            m[r['id']] = col
            m.setdefault(r['nutrient_nbr'].split('.')[0], col)
    return m

def load(which):
    cols = nutrient_columns(which)
    vals = collections.defaultdict(lambda: [None] * 8)
    for r in read(which, 'food_nutrient'):
        c = cols.get(r['nutrient_id'])
        if c is not None and r['amount']: vals[r['fdc_id']][c] = float(r['amount'])
    units = {r['id']: r['name'] for r in read(which, 'measure_unit')}
    por, typical = collections.defaultdict(list), {}
    for r in sorted(read(which, 'food_portion'), key=lambda r: int(r['seq_num'] or 0)):
        g = float(r['gram_weight'] or 0)
        d = r['portion_description'].strip()
        if which == 'fndds' and d.lower().startswith('quantity not specified'): typical[r['fdc_id']] = g; continue
        if which == 'sr':
            u = units.get(r['measure_unit_id'], '')
            d = ' '.join(x for x in [r['amount'].rstrip('0').rstrip('.') if '.' in r['amount'] else r['amount'], '' if u == 'undetermined' else u, r['modifier']] if x)
        if g > 0 and d and len(d) < 40: por[r['fdc_id']].append((re.sub(r'[|=\t]', ' ', d), g))
    foods = []
    for r in read(which, 'food'):
        v = vals.get(r['fdc_id'])
        if not v or v[0] is None: continue
        if which == 'sr' and r['food_category_id'] == '3': continue  # baby food
        foods.append((r['fdc_id'], ' '.join(r['description'].split()), v, por[r['fdc_id']][:5], typical.get(r['fdc_id'])))
    return foods

fndds, sr = load('fndds'), load('sr')
fmt = lambda x: '' if x is None else f'{x:.1f}'.rstrip('0').rstrip('.')
with open(f'{out}/foods.tsv', 'w', encoding='utf-8') as f:
    for i, n, v, p, _ in fndds + sr:
        f.write('\t'.join([i, n, *map(fmt, v), '|'.join(f'{d}={fmt(g)}' for d, g in p)]) + '\n')

words = lambda s: re.findall(r"[a-z0-9]+", s.lower())
stem = lambda w: w[:-1] if w.endswith('s') and len(w) > 3 else w
index = [(f, [stem(w) for w in words(f[1])]) for f in fndds]
def find(q):
    if q.startswith('='): return next((f for f in fndds if f[1] == q[1:]), None)
    qs = [stem(w) for w in words(q)]
    hits = [(len(ws) + (3 if 'baby' in ws else 0) + (0 if ws[0] == qs[0] else 1), k, f) for k, (f, ws) in enumerate(index) if all(w in ws for w in qs)]
    return min(hits)[2] if hits else None

# Photos the model calls just "Pepperoni" are nearly always pizza.
RENAME = {'Pepperoni': 'Pepperoni pizza', 'Patty': 'Hamburger patty', '"Peanut butter': 'Peanut butter sandwich', '"Bacon': 'Bacon'}
mapping, bad = {}, []
for line in open(f'{here}/dish_map.txt', encoding='utf-8'):
    if line.startswith('#') or '>' not in line: continue
    names, q = line.strip().rsplit(' > ', 1)
    q, _, grams = q.partition(' @')
    f = find(q)
    if not f: bad.append(q); continue
    if '-v' in sys.argv: print(f'{q:38} -> {f[1]} | {fmt(f[2][0])} kcal | {f[4]} g')
    for n in names.split('|'): mapping[n] = (f[0], float(grams) if grams else f[4] or (f[3][0][1] if f[3] else 200))
labels = open(f'{src}/aiy/en.txt', encoding='utf-8').read().split('\n')
used = 0
with open(f'{out}/dishes.tsv', 'w', encoding='utf-8') as f:
    for n in labels:
        m = mapping.get(n); used += bool(m)
        f.write('\t'.join([RENAME.get(n, n) if not n.startswith(('/m/', '/g/', '__')) else '', m[0] if m else '', fmt(m[1]) if m else '']) + '\n')
print(len(fndds), 'FNDDS +', len(sr), 'SR foods;', used, 'of', len(labels), 'dish labels mapped')
print('No food found for:', bad)
print('Not a model label:', [n for n in mapping if n not in labels])
