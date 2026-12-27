#!/usr/bin/env python3
"""Precomputes what each catalogue food "looks like" for the photo recogniser.

The phone runs only the image half of SigLIP 2 (Apache-2.0, google/siglip2-base-patch16-224, ONNX files from
huggingface.co/onnx-community/siglip2-base-patch16-224-ONNX). This script runs the text half once, here.

  food_vectors.bin  float32 little-endian, 768 per row: one row per line of catalogue.tsv, then the rows for not-food

Usage: build_food_model.py <folder with text.onnx and tokenizer.json> <assets folder>
"""
import os, sys
import numpy as np, onnxruntime as ort
from tokenizers import Tokenizer
src, out = sys.argv[1], sys.argv[2]

# What the camera may see instead of food. A photo closest to one of these is answered with "no food found".
NOT_FOOD = ['a table with nothing on it', 'an empty plate', 'a person', 'a hand', 'a room', 'a computer keyboard', 'a screen',
            'a blurry dark picture', 'a street', 'a cat or a dog', 'clothes', 'a plant', 'a text document', 'a floor or a wall', 'a car', 'a phone',
            'a nutrition facts label', 'a printed table of nutrition values']
# Names that a picture model may read differently, described by how the food looks.
LOOKS = {}
for line in open(f'{os.path.dirname(os.path.abspath(__file__))}/looks.txt', encoding='utf-8'):
    if '|' in line and line[0] != '#':
        name, look = line.split('|'); LOOKS[name.strip()] = look.strip()

names = [l.split('\t')[1] for l in open(f'{out}/catalogue.tsv', encoding='utf-8')]
assert not set(LOOKS) - set(names), set(LOOKS) - set(names)
tok = Tokenizer.from_file(f'{src}/tokenizer.json').compile()  # pads to 64 by itself
s = ort.InferenceSession(f'{src}/text.onnx')
PROMPTS = ['this is a photo of {}.', 'a photo of {}, a type of food.', 'a close-up photo of {} on a plate.']
def embed(texts):
    ids = np.array([e.ids for e in tok.encode_batch(texts)], np.int64)
    v = s.run(['pooler_output'], {'input_ids': ids})[0]
    return v / np.linalg.norm(v, axis=1, keepdims=True)
rows = []
for n in names:
    looks = [n] + ([LOOKS[n]] if n in LOOKS else [])
    rows.append(embed([p.format(x.lower()) for x in looks for p in PROMPTS]).mean(0))
rows += [embed([f'this is a photo of {n}.'])[0] for n in NOT_FOOD]
v = np.array(rows, '<f4'); v /= np.linalg.norm(v, axis=1, keepdims=True)
v.tofile(f'{out}/food_vectors.bin')
print(len(names), 'foods,', len(NOT_FOOD), 'not food', v.shape)
