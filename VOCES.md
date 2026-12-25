# Voces preparadas para DOCSpeak

Conversiones hechas con `herramientas/voces.py` para que sherpa-onnx pueda leerlas. El sonido no cambia. Todas con licencia Apache 2.0.

- **Laura** y **Alejandro**: [HiTZ](https://huggingface.co/HiTZ/TTS-es_laura), Aholab, UPV/EHU; en ONNX por [Phoonnx](https://huggingface.co/Phoonnx).
- **Sabina**: voz sintética de [Dancenteno](https://huggingface.co/Dancenteno), en formato Piper. No imita a ninguna persona.

# Otros idiomas

En la app, **Voces → Idioma**. Hay 155 voces del [catálogo oficial de Piper](https://huggingface.co/rhasspy/piper-voices), Pocket (inglés, francés y alemán), Kokoro (inglés) y Supertonic (31 idiomas con el mismo modelo). `herramientas/catalogo_piper.py` vuelve a generar la lista de Piper.

# Cómo encontrar modelos válidos

| Motor | Dónde | Qué descargar |
|---|---|---|
| Piper | [Catálogo oficial](https://huggingface.co/rhasspy/piper-voices/tree/main) · [buscar en Hugging Face](https://huggingface.co/models?search=piper&sort=modified) | Dos archivos: `voz.onnx` y `voz.onnx.json` |
| Piper, Coqui, Kokoro, Supertonic | [Paquetes de sherpa-onnx](https://github.com/k2-fsa/sherpa-onnx/releases/tag/tts-models) | Un `.tar.bz2` que empiece por `vits-piper`, `vits-coqui`, `kokoro` o `sherpa-onnx-supertonic`; mejor si es `int8` |
| Pocket | [Paquetes para sherpa-onnx](https://huggingface.co/Duf-1/pocket-tts-sherpa-onnx) | Un `.tar.bz2` por idioma |

Después, **Voces → Importar un modelo**. Con Piper se marcan los dos archivos a la vez. Los paquetes no se descomprimen.

No valen `.pth`, `.pt`, `.ckpt`, `.safetensors` ni `.gguf`, un `.onnx` de Piper sin su `.json`, ni las voces de Piper cuyo `.json` diga un `phoneme_type` distinto de `espeak`.
