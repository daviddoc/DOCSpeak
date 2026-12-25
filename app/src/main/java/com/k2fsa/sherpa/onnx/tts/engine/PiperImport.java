package com.k2fsa.sherpa.onnx.tts.engine;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

/**
 * Prepara en el móvil una voz de Piper original (.onnx + .onnx.json) para sherpa-onnx.
 *
 * sherpa-onnx busca unos metadatos dentro del .onnx que Piper no escribe. En protobuf, un campo
 * repetido puede ir en cualquier posición, así que basta con añadirlos al final del archivo
 * (ModelProto.metadata_props, campo 14) sin leer ni reescribir los 60 MB del modelo.
 */
public final class PiperImport {
    private PiperImport() {}

    public static void appendMetadata(File onnx, String espeakVoice, int speakers, int sampleRate) throws IOException {
        String[][] meta = {{"model_type", "vits"}, {"comment", "piper"}, {"language", espeakVoice},
                {"voice", espeakVoice}, {"has_espeak", "1"}, {"n_speakers", String.valueOf(speakers)},
                {"sample_rate", String.valueOf(sampleRate)}};
        ByteArrayOutputStream all = new ByteArrayOutputStream();
        for (String[] kv : meta) {
            ByteArrayOutputStream entry = new ByteArrayOutputStream();
            field(entry, 1, kv[0].getBytes(StandardCharsets.UTF_8));
            field(entry, 2, kv[1].getBytes(StandardCharsets.UTF_8));
            field(all, 14, entry.toByteArray());
        }
        try (FileOutputStream out = new FileOutputStream(onnx, true)) {
            all.writeTo(out);
        }
    }

    /** phoneme_id_map del .json -> tokens.txt: «símbolo id» por línea. */
    public static String tokens(Map<String, List<Integer>> phonemeIds) {
        StringBuilder b = new StringBuilder();
        for (Map.Entry<String, List<Integer>> e : phonemeIds.entrySet())
            b.append(e.getKey()).append(' ').append(e.getValue().get(0)).append('\n');
        return b.toString();
    }

    private static void field(ByteArrayOutputStream out, int number, byte[] data) {
        varint(out, number << 3 | 2);
        varint(out, data.length);
        out.write(data, 0, data.length);
    }

    private static void varint(ByteArrayOutputStream out, int v) {
        while (v > 0x7F) {
            out.write(v & 0x7F | 0x80);
            v >>>= 7;
        }
        out.write(v);
    }
}
