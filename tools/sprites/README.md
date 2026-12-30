# The pixel pictures

Own drawings of the animals and items. `animals.js` and `items.js` describe each as simple solid shapes, `render.js` lights them in a browser (Playwright),
`pix.py` and `sheet.py` turn them into pixels, and `export.py` writes `app/src/main/resources/sprites.txt`.

```
mkdir -p out
SET=./animals.js node render.js; SET=./items.js node render.js
python3 sheet.py sheet.png all $(...the names, such as "animal_seal")
python3 export.py
```
