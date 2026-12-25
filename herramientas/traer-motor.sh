#!/bin/bash
# Coloca la parte nativa de la versión «motor» donde Gradle la incluye en la app.
set -e
cd "$(dirname "$0")/.."
for abi in arm64-v8a armeabi-v7a x86_64; do
  mkdir -p app/src/main/jniLibs/$abi
  curl -fsSL --retry 3 -o app/src/main/jniLibs/$abi/libsherpa-onnx-jni.so https://github.com/daviddoc/DOCSpeak/releases/download/motor/$abi.so
done
sha256sum app/src/main/jniLibs/*/*.so
