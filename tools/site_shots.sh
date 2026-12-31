#!/usr/bin/env bash
# Images de la page d'accueil du site : la scène references/scene.jpg passée par les vrais shaders dans toutes les pellicules,
# puis les vrais écrans de l'application autour. À relancer quand une pellicule ou un écran change.
#   ANDROID_HOME=/opt/android-sdk bash tools/site_shots.sh        (Node avec Playwright, Python avec Pillow)
set -eu
cd "$(dirname "$0")/.."; TMP=$(mktemp -d); mkdir -p "$TMP/photos" site/assets/films site/assets/ecrans site/assets/cartouches
./gradlew :core:jvmTest --rerun --tests '*exportShaderLab*' -PshaderLabOut="$PWD/tools/shader-lab/out" --console=plain -q
python3 -c "from PIL import Image; Image.open('references/scene.jpg').convert('RGB').save('$TMP/scene.png')"
read -r A B C < <(python3 -c "
import json; p=json.load(open('ui/src/commonMain/composeResources/files/index.json'))['profiles']; print(*[','.join(p[i::3]) for i in range(3)])")
P=(); for g in "$A" "$B" "$C"; do node tools/shader-lab/render.js "$TMP/scene.png" "$TMP/${#P[@]}.png" "$g" 2 600 & P+=($!); done
node tools/shader-lab/render.js "$TMP/scene.png" "$TMP/vues.png" 'site-*' 2 864 & P+=($!)
for p in "${P[@]}"; do wait "$p"; done
python3 - "$TMP" <<'PY'
import json, sys
from PIL import Image
tmp = sys.argv[1]; order = json.load(open('ui/src/commonMain/composeResources/files/index.json'))['profiles']
def cut(path, names, w, done):
    # Même ordre que render.js : celui des looks exportés, cinq par rangée, 26 px de légende.
    im = Image.open(path).convert('RGB'); rows = -(-len(names) // 5); h = im.height // rows - 26
    for i, n in enumerate(names): done(n, im.crop((i % 5 * w, i // 5 * (h + 26) + 26, (i % 5 + 1) * w, i // 5 * (h + 26) + 26 + h)))
def film(n, f): f.save(f'site/assets/films/{n}.webp', quality=74, method=6); f.save(f'{tmp}/photos/{n}.png')
exported = [l['id'] for l in json.load(open('tools/shader-lab/out/lab.json'))['looks']]
for k in range(3): cut(f'{tmp}/{k}.png', [i for i in exported if i in order[k::3]], 600, film)
views = [i for i in exported if i.startswith('site-')]
cut(f'{tmp}/vues.png', views, 864, lambda n, f: f.save(f"{tmp}/photos/{n.replace('site-', 'vue-')}.png"))
PY
IROLUMA_SITE_PHOTOS="$TMP/photos" ./gradlew :app:testDebugUnitTest --rerun -Proborazzi.test.record=true --tests '*SiteShots*' --console=plain -q
python3 - <<'PY'
import glob, os
from PIL import Image
for f in glob.glob('app/build/site/*.png'):
    n = os.path.basename(f)[:-4]; im = Image.open(f)
    if n.startswith('cartouche-'): im = im.convert('RGBA'); im.resize((176, round(176 * im.height / im.width)), Image.LANCZOS).save(f'site/assets/cartouches/{n[10:]}.webp', quality=82, method=6)
    elif n.startswith('planche-'): im = im.convert('RGB'); im.resize((600, round(600 * im.height / im.width)), Image.LANCZOS).save(f'site/assets/films/{n[8:]}.webp', quality=78, method=6)
    else: im.convert('RGB').resize((640, round(640 * im.height / im.width)), Image.LANCZOS).save(f'site/assets/ecrans/{n}.webp', quality=80, method=6)
# Noms et descriptions, dans les six langues, tels que l'application les affiche.
import json
D = 'ui/src/commonMain/composeResources/files/'
films = [json.load(open(f'{D}profiles/{i}.json')) for i in json.load(open(D + 'index.json'))['profiles']]
free = [f['id'] for f in films if not f['premium']]
with open('site/assets/films/liste.js', 'w') as o:
    o.write('/* Généré par tools/site_shots.sh à partir des pellicules de l\'application. */\nvar FILMS = ' + json.dumps([{'id': f['id'], 'n': f"{f['name']} {f['speed']}".strip() if f.get('speed') else f['name'], 'p': f['id'] not in free, 'd': f['description']['values']} for f in films], ensure_ascii=False, separators=(',', ':')).replace('},{"id"', '},\n{"id"') + ';\n')
PY
rm -r "$TMP"; du -sh site/assets/films site/assets/ecrans site/assets/cartouches
