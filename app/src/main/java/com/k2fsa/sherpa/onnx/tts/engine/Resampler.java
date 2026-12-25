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

    /**
     * Cambia la velocidad sin cambiar el tono (WSOLA): solapa ventanas de 40 ms y busca en cada
     * salto el punto donde la onda encaja mejor. speed 2 = la mitad de duración.
     */
    public static float[] stretch(float[] x, float speed, int rate) {
        int win = rate / 25 / 2 * 2, hop = win / 2, seek = rate / 100;
        if (Math.abs(speed - 1f) < 0.02f || x.length < win * 3) return x;
        int frames = (int) ((x.length - win - 2 * seek) / (hop * speed));
        if (frames < 2) return x;
        float[] y = new float[frames * hop + win];
        int prev = 0;
        for (int f = 0; f < frames; f++) {
            int at = Math.round(f * hop * speed);
            if (f > 0) {
                int natural = prev + hop, best = at;
                double max = -Double.MAX_VALUE;
                for (int c = Math.max(0, at - seek); c <= at + seek && c + win < x.length && natural + hop < x.length; c += 2) {
                    double dot = 0, energy = 1e-6;
                    for (int i = 0; i < hop; i += 4) {
                        dot += x[c + i] * x[natural + i];
                        energy += x[c + i] * x[c + i];
                    }
                    double score = dot / Math.sqrt(energy);
                    if (score > max) { max = score; best = c; }
                }
                at = best;
            }
            for (int i = 0; i < win && at + i < x.length; i++) {
                float w = 0.5f - 0.5f * (float) Math.cos(2 * Math.PI * i / win);
                if (f == 0 && i < hop) w = 1;
                y[f * hop + i] += w * x[at + i];
            }
            prev = at;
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
