#!/bin/bash
# Compila la parte nativa de sherpa-onnx con el parche que hace que Pocket suene mientras se genera.
# Uso: motor.sh arm64-v8a|armv7-eabi|x86-64 carpeta-de-salida. Necesita ANDROID_NDK. Lo ejecuta GitHub.
set -ex
here=$(cd "$(dirname "$0")" && pwd)
mkdir -p "$2"; out=$(cd "$2" && pwd)
git clone --depth 1 -b v1.13.8 https://github.com/k2-fsa/sherpa-onnx /tmp/sherpa
cd /tmp/sherpa
git apply "$here/pocket-continuo.patch"
export SHERPA_ONNX_ENABLE_SPEAKER_DIARIZATION=OFF SHERPA_ONNX_ENABLE_C_API=OFF
bash "./build-android-$1.sh"
cp "build-android-$1/install/lib/libsherpa-onnx-jni.so" "$out/$3.so"
