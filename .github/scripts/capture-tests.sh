#!/usr/bin/env bash
# Installe l'application, filme avec la caméra de l'émulateur et rapatrie les preuves, même en cas d'échec.
# camera : tout ce qui filme, puis la panne du service caméra. images : fichiers comparés au viseur. moteur : tous les autres essais, puis la fermeture en plein développement.
set -u
SUITE=${1:?camera, images ou moteur}
CAMERA_TESTS=com.iroluma.app.CaptureTest; IMAGE_TESTS=com.iroluma.app.SameImageTest
# `notClass` : une nouvelle classe d'essais est prise sans avoir à la nommer ici.
case $SUITE in camera) FILTER="-e class $CAMERA_TESTS";; images) FILTER="-e class $IMAGE_TESTS";; moteur) FILTER="-e notClass $CAMERA_TESTS,$IMAGE_TESTS";; *) echo "Suite inconnue : $SUITE"; exit 2;; esac
mkdir -p capture-out
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb install -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
# Le lanceur, trop lent sur la CI, affiche sinon une alerte par-dessus l'application.
adb shell pm disable-user --user 0 com.google.android.apps.nexuslauncher
adb shell pm disable-user --user 0 com.google.android.googlequicksearchbox
adb shell settings put global hide_error_dialogs 1
# Au premier démarrage, Android recalcule ses couleurs et recrée les écrans ouverts : attendre qu'il ait fini.
for _ in $(seq 12); do
  A=$(adb shell dumpsys activity | grep -m1 mGlobalConfiguration | md5sum); sleep 10
  B=$(adb shell dumpsys activity | grep -m1 mGlobalConfiguration | md5sum); [ "$A" = "$B" ] && break
done
sleep 20
# Les services Google travaillent plusieurs minutes après le démarrage. Machine saturée, Android ferme l'application en pleine prise (« No response to onStartJob », charge 29).
for _ in $(seq 24); do
  LOAD=$(adb shell cat /proc/loadavg | cut -d. -f1); echo "Charge de la machine : $LOAD"
  [ "${LOAD:-99}" -lt 3 ] && break
  sleep 10
done
adb logcat -c
# L'émulateur s'éteint parfois tout seul. adb attendrait alors son retour jusqu'à la limite de la tâche : le dire tout de suite, c'est à relancer.
alive() { [ "$(timeout 60 adb shell echo ici 2>/dev/null | tr -d '\r')" = ici ] || { sleep 10; [ "$(timeout 60 adb shell echo ici 2>/dev/null | tr -d '\r')" = ici ]; } || { echo "ÉMULATEUR PERDU ($1) : l'essai ne dit rien de l'application" | tee capture-out/emulateur-perdu.txt; exit 1; }; }
adb shell am instrument -w -r $FILTER com.iroluma.camera.debug.test/androidx.test.runner.AndroidJUnitRunner | tee capture-out/instrumentation.txt
alive "pendant les essais"

PKG=com.iroluma.camera.debug; VERDICT=échec
adb root >/dev/null; timeout 60 adb wait-for-device; sleep 2
adb shell pm grant $PKG android.permission.CAMERA; adb shell pm grant $PKG android.permission.RECORD_AUDIO
if [ $SUITE = camera ]; then
# Panne réelle : on tue le service caméra pendant que le viseur tourne, l'application doit reprendre seule.
active() { adb shell dumpsys media.camera | sed -n '/Active Camera Clients/,/Allowed user/p' | grep -q "$PKG"; }
wait_active() { for _ in $(seq 30); do active && return 0; sleep 2; done; return 1; }
PASSED=0
adb shell am start -W -n $PKG/com.iroluma.app.MainActivity
# Plusieurs coupures : l'annonce de la panne est une course, un seul succès ne prouve rien.
for N in 1 2 3; do
  wait_active || { echo "Coupure $N : l'application n'a pas la caméra au départ"; break; }
  sleep 6; OLD=$(adb shell pidof cameraserver); adb shell kill -9 $OLD; sleep 6
  # Une seule lecture peut revenir vide sur une machine chargée : le service est attendu, puis l'application.
  for _ in $(seq 10); do NEW=$(adb shell pidof cameraserver); [ -n "$NEW" ] && [ "$OLD" != "$NEW" ] && break; sleep 2; done
  echo "Coupure $N : service caméra $OLD, puis ${NEW:-absent}"
  if [ -n "$NEW" ] && [ "$OLD" != "$NEW" ] && wait_active; then PASSED=$N; else echo "Coupure $N : pas de reprise"; break; fi
done
[ $PASSED = 3 ] && VERDICT=ok
sleep 8; adb exec-out screencap -p > capture-out/reprise.png
echo "REPRISE APRÈS PANNE CAMÉRA : $VERDICT ($PASSED sur 3)" | tee capture-out/reprise.txt

elif [ $SUITE = images ]; then VERDICT=ok
else
# Fermeture réelle en plein développement : la demande doit repartir seule au lancement suivant et aller au bout.
LIB=/data/data/$PKG/files/library.json
library() { adb shell cat $LIB 2>/dev/null; }
until_library() { for _ in $(seq "$2"); do library | grep -q "$1" && return 0; sleep 1; done; return 1; }
working() { adb shell ls -l /data/data/$PKG/cache | grep develop- || echo "aucun fichier en cours"; }
adb shell am force-stop $PKG
adb shell am instrument -w -r -e class com.iroluma.app.BackupDeviceTest#aRequestedDevelopmentIsWritten -e leave true $PKG.test/androidx.test.runner.AndroidJUnitRunner | tee capture-out/reprise-preparation.txt
adb shell am start -W -n $PKG/com.iroluma.app.MainActivity
if until_library '"tries":1' 90; then
  # Le temps d'ouvrir la vidéo et d'écrire quelques images : la coupure tombe au milieu du travail.
  sleep 30; echo "Au moment de la coupure :"; working; adb shell am force-stop $PKG; sleep 2; library > capture-out/reprise-avant.json
  if grep -q '"id":"j-reprise"' capture-out/reprise-avant.json && ! grep -q '"sourceId":"reprise","photo"' capture-out/reprise-avant.json; then
    adb shell am start -W -n $PKG/com.iroluma.app.MainActivity
    until_library '"jobs":\[\]' 420 && library > capture-out/reprise-apres.json && grep -q '"sourceId":"reprise","photo"' capture-out/reprise-apres.json && VERDICT=ok
  fi
fi
[ "$VERDICT" = ok ] || { working; library > capture-out/reprise-fin.json; adb exec-out screencap -p > capture-out/reprise.png; }
echo "REPRISE D'UN DÉVELOPPEMENT INTERROMPU : $VERDICT" | tee capture-out/reprise.txt
fi
alive "pendant la reprise"
adb logcat -d > capture-out/logcat.txt
adb pull /sdcard/Android/data/com.iroluma.camera.debug/files/capture capture-out/ || true
adb pull /sdcard/DCIM/IROLUMA capture-out/movies || true
# `am instrument` renvoie 0 même si un test échoue : le verdict se lit dans sa sortie.
if ! grep -q "^OK (" capture-out/instrumentation.txt || [ "$VERDICT" != ok ]; then
  echo "--- Journal utile"
  grep -E "TestRunner: (started|failed|finished)|Abort message|Cmdline: .*camera|FATAL EXCEPTION|IrolumaGL|IrolumaCamera|IrolumaExport|IrolumaBackup|CameraDevice\.on|public camera state|evicted" capture-out/logcat.txt | cut -c1-240 | tail -150
  exit 1
fi
