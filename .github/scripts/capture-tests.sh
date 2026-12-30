#!/usr/bin/env bash
# Installe l'application, filme avec la caméra de l'émulateur et rapatrie les preuves, même en cas d'échec.
set -u
mkdir -p capture-out
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb install -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
# Le lanceur, trop lent sur la CI, affiche sinon une alerte par-dessus l'application.
adb shell pm disable-user --user 0 com.google.android.apps.nexuslauncher
adb shell settings put global hide_error_dialogs 1
adb logcat -c
adb shell am instrument -w -r com.iroluma.camera.debug.test/androidx.test.runner.AndroidJUnitRunner | tee capture-out/instrumentation.txt
adb logcat -d > capture-out/logcat.txt
adb pull /sdcard/Android/data/com.iroluma.camera.debug/files/capture capture-out/ || true
adb pull /sdcard/Movies/IROLUMA capture-out/movies || true
# `am instrument` renvoie 0 même si un test échoue : le verdict se lit dans sa sortie.
if ! grep -q "^OK (" capture-out/instrumentation.txt; then
  echo "--- Journal utile"
  grep -E "TestRunner: (started|failed|finished)|Abort message|Cmdline: .*camera|FATAL EXCEPTION|IrolumaGL|IrolumaCamera|CameraDevice\.on|public camera state|evicted" capture-out/logcat.txt | cut -c1-240 | tail -150
  exit 1
fi
