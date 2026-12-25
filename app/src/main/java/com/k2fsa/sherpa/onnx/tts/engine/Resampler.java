package com.k2fsa.sherpa.onnx.tts.engine;

/** Cambia el tono leyendo las muestras más deprisa o más despacio (interpolación cúbica). */
public final class Resampler {
    private Resampler() {}

    /** tone 1.1 = un 10 % más agudo, y un 10 % más corto. Con 1 devuelve la misma tabla. */
    public static float[] shift(float[] x, float tone) {
        if (Math.abs(tone - 1f) < 0.005f || x.length < 4) return x;
        int n = (int) (x.length / tone);
        float[] y = new float[n];
        for (int i = 0; i < n; i++) {
            double pos = (double) i * tone;
            int k = (int) pos;
            float t = (float) (pos - k);
            float a = x[Math.max(0, k - 1)], b = x[k], c = x[Math.min(x.length - 1, k + 1)], d = x[Math.min(x.length - 1, k + 2)];
            y[i] = b + 0.5f * t * (c - a + t * (2 * a - 5 * b + 4 * c - d + t * (3 * (b - c) + d - a)));
        }
        return y;
    }

    /** A 16 bits, recortando los picos en lugar de dejar que den la vuelta. */
    public static byte[] pcm16(float[] x) {
        byte[] b = new byte[x.length * 2];
        for (int i = 0; i < x.length; i++) {
            int s = Math.round(Math.max(-1f, Math.min(1f, x[i])) * 32767f);
            b[2 * i] = (byte) s;
            b[2 * i + 1] = (byte) (s >> 8);
        }
        return b;
    }
}
