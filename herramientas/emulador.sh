#!/bin/bash
# Lo ejecuta GitHub dentro del emulador: instala, prueba el motor de verdad y saca pantallas.
P=es.doc.docspeak
adb install -r -g app/build/outputs/apk/debug/app-debug.apk
adb install -r -g app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb logcat -c
adb shell am instrument -w $P.test/androidx.test.runner.AndroidJUnitRunner | tee registro.txt
adb logcat -d | grep -E "DOCSpeak|AndroidRuntime|sherpa|FATAL" | tail -150 >> registro.txt
mkdir -p emu
adb shell am start -W -n $P/com.k2fsa.sherpa.onnx.tts.engine.MainActivity | tee -a registro.txt
sleep 6; adb exec-out screencap -p > emu/app.png
adb pull /sdcard/Android/data/$P/files/pruebas emu/ || true
zip -qr emulador.zip emu
grep -q "^OK (" registro.txt
