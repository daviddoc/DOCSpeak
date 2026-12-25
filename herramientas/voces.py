"""Descarga de Hugging Face las voces de DOCSpeak y las prepara para sherpa-onnx.

Uso: python herramientas/voces.py SALIDA   ->  SALIDA/<voz>.onnx y SALIDA/<voz>.tokens.txt

- Piper (Alba, Sabina): añade los metadatos y saca tokens.txt del .json.
- HiTZ (Laura, Alejandro): además adapta la entrada «scales», de [lote, 3] a [3]. Los tokens usan los
  alias de SpanishPhonemizer.java, porque sherpa-onnx pasa el texto a minúsculas.
Todas tienen licencia Apache 2.0 (ver VOCES.md).
"""
import json, os, sys, urllib.request
import onnx
from onnx import TensorProto, helper

HF = "https://huggingface.co/"
PIPER = {v: f"{HF}Dancenteno/voz-{v}-piper/resolve/main/es_ES-{v}-mejor_mos-medium.onnx" for v in ("alba", "sabina")}
HITZ = {v: f"{HF}Phoonnx/vits-es_es-{v}-ahotts/resolve/main/" for v in ("laura", "alejandro")}
PHONES, ALIAS = "AEIOUCðɡɣɾʎʝβθɲ", "áéíóúçďĝğŕļýьþñ"


def fetch(url, path):
    if not os.path.exists(path):
        urllib.request.urlretrieve(url, path)
    return path


def save(model, meta, out):
    del model.metadata_props[:]
    helper.set_model_props(model, meta)
    onnx.checker.check_model(model)
    onnx.save(model, out)


def tokens(ids, out, alias=False):
    with open(out, "w", encoding="utf-8") as f:
        for k, v in ids.items():
            if len(k) > 1:  # diptongos ingleses: sherpa-onnx solo admite símbolos de un carácter
                continue
            f.write(f"{ALIAS[PHONES.index(k)] if alias and k in PHONES else k} {v[0] if isinstance(v, list) else v}\n")


def main(out):
    tmp = os.path.join(out, "orig")
    os.makedirs(tmp, exist_ok=True)
    for v, url in PIPER.items():
        cfg = json.load(open(fetch(url + ".json", f"{tmp}/{v}.json"), encoding="utf-8"))
        save(onnx.load(fetch(url, f"{tmp}/{v}.onnx")), dict(model_type="vits", comment="piper", language="Spanish",
             voice="es", has_espeak="1", n_speakers="1", sample_rate=str(cfg["audio"]["sample_rate"])), f"{out}/{v}.onnx")
        tokens(cfg["phoneme_id_map"], f"{out}/{v}.tokens.txt")
    for v, url in HITZ.items():
        cfg = json.load(open(fetch(url + "phoonnx.json", f"{tmp}/{v}.json"), encoding="utf-8"))
        m = onnx.load(fetch(url + "model.onnx", f"{tmp}/{v}.onnx"))
        g = m.graph
        for n in g.node:
            for i, name in enumerate(n.input):
                if name == "scales":
                    n.input[i] = "scales_2d"
        g.initializer.append(helper.make_tensor("eje_0", TensorProto.INT64, [1], [0]))
        g.node.insert(0, helper.make_node("Unsqueeze", ["scales", "eje_0"], ["scales_2d"]))
        old = next(i for i in g.input if i.name == "scales")
        old.CopyFrom(helper.make_tensor_value_info("scales", TensorProto.FLOAT, [3]))
        save(m, dict(model_type="vits", comment="coqui", language="Spanish", frontend="characters", add_blank="1",
             blank_id="0", n_speakers="0", use_eos_bos="0", bos_id="0", eos_id="0", pad_id="0",
             sample_rate=str(cfg["audio"]["sample_rate"])), f"{out}/{v}.onnx")
        tokens(cfg["phoneme_id_map"], f"{out}/{v}.tokens.txt", alias=True)


if __name__ == "__main__":
    main(sys.argv[1])
