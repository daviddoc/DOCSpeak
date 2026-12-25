"""Genera PiperCatalog.kt y Languages.kt a partir del catálogo oficial de Piper.

    python catalogo_piper.py        (necesita conexión; no hace falta ejecutarlo para compilar)

Deja fuera las voces que sherpa-onnx no sabe leer (las que no usan eSpeak), las de español, que
están escogidas a mano en Voices.kt, y las de calidad baja cuando la misma voz existe en media o alta.
"""
import concurrent.futures, json, os, urllib.parse, urllib.request

REV = "6f75de497640247e030d7607ac2a5fe335b6f8e9"
BASE = f"https://huggingface.co/rhasspy/piper-voices/resolve/{REV}/"
HERE = os.path.dirname(os.path.abspath(__file__))
OUT = os.path.join(HERE, "../app/src/main/java/com/k2fsa/sherpa/onnx/tts/engine/")


def get(path):
    for attempt in range(4):
        try:
            return json.load(urllib.request.urlopen(BASE + urllib.parse.quote(path), timeout=60))
        except Exception:
            if attempt == 3:
                raise


voices = get("voices.json")
wanted = {k: v for k, v in voices.items() if v["language"]["family"] != "es"}
best = {(v["language"]["code"], v["name"]) for v in wanted.values() if v["quality"] in ("medium", "high")}
wanted = {k: v for k, v in wanted.items()
          if v["quality"] in ("medium", "high") or (v["language"]["code"], v["name"]) not in best}


def row(item):
    key, v = item
    model = next(f for f in v["files"] if f.endswith(".onnx"))
    config = get(model + ".json")
    if config.get("phoneme_type", "espeak") != "espeak":
        return None
    folder = urllib.parse.quote(os.path.dirname(model))
    size = round(v["files"][model]["size_bytes"] / 1048576)
    return "|".join([v["language"]["code"].replace("_", "-"), v["name"], v["quality"], str(v["num_speakers"]), str(size), folder,
                     urllib.parse.quote(os.path.basename(model))])


with concurrent.futures.ThreadPoolExecutor(8) as pool:
    rows = sorted(r for r in pool.map(row, wanted.items()) if r)
with open(OUT + "PiperCatalog.kt", "w") as f:
    f.write("package com.k2fsa.sherpa.onnx.tts.engine\n\n// Generado por herramientas/catalogo_piper.py: no editar a mano.\n\n"
            f'internal const val PIPER_BASE = "{BASE}"\n\n/** idioma|nombre|calidad|voces|MB|carpeta|archivo */\n'
            'internal const val PIPER_VOICES = """\n' + "\n".join(rows) + '\n"""\n')
samples = json.load(open(os.path.join(HERE, "idiomas.json")))
with open(OUT + "SampleTexts.kt", "w") as f:
    f.write("package com.k2fsa.sherpa.onnx.tts.engine\n\n// Generado a partir de herramientas/idiomas.json.\n\n"
            "internal val SAMPLE_TEXTS = mapOf(\n" + "".join(f'    "{k}" to "{t}",\n' for k, t in samples.items() if k != "es") + ")\n")
print(len(rows), "voces en", len({r[:2] for r in rows}), "idiomas")
