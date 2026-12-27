#!/usr/bin/env python3
"""Builds the food lists that ship in the app (app/src/main/assets).

  foods.tsv      USDA foods: id, name, 8 nutrients per 100 g, household portions
  catalogue.tsv  common foods with Arabic names: id, English, Arabic, 8 nutrients per 100 g, grams of a medium portion
                 The line number is also the row in food_vectors.bin (see build_food_model.py).

Inputs (public domain downloads from fdc.nal.usda.gov, not kept here):
  usda/fndds  FoodData_Central_survey_food_csv_2024-10-31
  usda/sr     FoodData_Central_sr_legacy_food_csv_2018-04
Usage: build_food_data.py <folder with the inputs> <assets folder>
"""
import collections, csv, glob, os, re, sys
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
    por = collections.defaultdict(list)
    for r in sorted(read(which, 'food_portion'), key=lambda r: int(r['seq_num'] or 0)):
        g, d = float(r['gram_weight'] or 0), r['portion_description'].strip()
        if d.lower().startswith(('quantity not specified', 'guideline')): continue
        if which == 'sr':
            u = units.get(r['measure_unit_id'], '')
            a = r['amount'].rstrip('0').rstrip('.') if '.' in r['amount'] else r['amount']
            d = ' '.join(x for x in [a, '' if u == 'undetermined' else u, r['modifier']] if x)
        if g > 0 and d and len(d) < 40: por[r['fdc_id']].append((re.sub(r'[|=\t]', ' ', d), g))
    foods = []
    for r in read(which, 'food'):
        v = vals.get(r['fdc_id'])
        if not v or v[0] is None: continue
        if which == 'sr' and r['food_category_id'] == '3': continue  # baby food
        foods.append((r['fdc_id'], ' '.join(r['description'].split()), v, por[r['fdc_id']][:5]))
    return foods

fndds, sr = load('fndds'), load('sr')
fmt = lambda x: '' if x is None else f'{x:.1f}'.rstrip('0').rstrip('.')
with open(f'{out}/foods.tsv', 'w', encoding='utf-8') as f:
    for i, n, v, p in fndds + sr:
        f.write('\t'.join([i, n, *map(fmt, v), '|'.join(f'{d}={fmt(g)}' for d, g in p)]) + '\n')

exact = {f[1]: f for f in sr + fndds}
words = lambda s: [w[:-1] if w.endswith('s') and len(w) > 3 else w for w in re.findall(r'[a-z0-9%]+', s.lower())]
index = [(f, words(f[1])) for f in fndds]
def find(q):
    if q.startswith('='): return exact[q[1:]]
    qs = words(q)
    hits = [(len(ws) + (3 if 'baby' in ws else 0) + (ws[0] != qs[0]), k, f) for k, (f, ws) in enumerate(index) if all(w in ws for w in qs)]
    if not hits: raise SystemExit(f'No USDA food matches: {q}')
    return min(hits)[2]

rows = []
for line in open(f'{here}/catalogue.txt', encoding='utf-8'):
    if line.startswith('#') or '|' not in line: continue
    en, ar, recipe, grams = [x.strip() for x in line.split('|')]
    parts = []
    for part in recipe.split(' + '):
        m = re.fullmatch(r'(.*?)(?:\*(\d+))?', part.strip())
        parts.append((find(m[1]), float(m[2] or 100)))
    total = sum(w for _, w in parts)
    v = [sum((f[2][c] or 0) * w for f, w in parts) / total for c in range(8)]
    slug = 'c-' + re.sub('[^a-z0-9]+', '-', en.lower().replace('ö', 'o').replace('ä', 'a').replace('ê', 'e').replace('è', 'e')).strip('-')
    rows.append((slug, en, ar, *map(fmt, v), grams))
    if '-v' in sys.argv: print(f'{en:28} {v[0]:5.0f} kcal {v[1]:5.1f} P {v[2]:5.1f} C {v[3]:5.1f} F  {grams} g  ({parts[0][0][1][:60]})')
assert len({r[0] for r in rows}) == len(rows), 'duplicate names'
with open(f'{out}/catalogue.tsv', 'w', encoding='utf-8') as f:
    f.writelines('\t'.join(r) + '\n' for r in rows)
print(len(fndds), 'FNDDS +', len(sr), 'SR foods,', len(rows), 'catalogue foods')
