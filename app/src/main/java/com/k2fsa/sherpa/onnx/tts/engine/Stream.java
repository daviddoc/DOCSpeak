package com.k2fsa.sherpa.onnx.tts.engine;

import java.util.Arrays;

/** Lo que se hace con el audio de Pocket mientras llega a trozos, sin esperar al final de la frase. */
public final class Stream {
    private Stream() {}

    /**
     * Quita el silencio del principio y el del final. El de en medio se conserva: se retiene
     * hasta saber si detrás viene más voz.
     */
    public static final class Trimmer {
        private static final float QUIET = 0.01f;
        private final int margin;
        private float[] held = new float[0];
        private boolean started;

        public Trimmer(int rate) { margin = rate / 25; }

        public float[] add(float[] x) {
            float[] all = join(held, x, x.length);
            int first = 0, last = all.length - 1;
            while (last >= 0 && Math.abs(all[last]) < QUIET) last--;
            if (last < 0) { // todo silencio: antes de empezar basta con guardar el margen
                held = started ? all : Arrays.copyOfRange(all, Math.max(0, all.length - margin), all.length);
                return new float[0];
            }
            if (!started) {
                while (Math.abs(all[first]) < QUIET) first++;
                first = Math.max(0, first - margin);
                started = true;
            }
            int end = Math.min(all.length, last + 1);
            held = Arrays.copyOfRange(all, end, all.length);
            return Arrays.copyOfRange(all, first, end);
        }

        /** Lo que quedaba, recortado para que la voz no acabe en seco. */
        public float[] end() {
            float[] r = started ? Arrays.copyOf(held, Math.min(held.length, margin)) : new float[0];
            held = new float[0];
            return r;
        }
    }

    /** Cambia la velocidad sin cambiar el tono (WSOLA, como {@link Resampler#stretch}) sobre la marcha. */
    public static final class Stretcher {
        private final float speed;
        private final int win, hop, seek;
        private final float[] window;
        private float[] in = new float[0];
        private int offset; // posición en el original de in[0]
        private int frame, prev;
        private float[] tail;

        public Stretcher(float speed, int rate) {
            this.speed = speed;
            win = rate / 25 / 2 * 2;
            hop = win / 2;
            seek = rate / 100;
            window = new float[win];
            for (int i = 0; i < win; i++) window[i] = 0.5f - 0.5f * (float) Math.cos(2 * Math.PI * i / win);
        }

        private boolean same() { return Math.abs(speed - 1f) < 0.02f; }

        public float[] add(float[] x) {
            if (same()) return x;
            in = join(in, x, x.length);
            return run(false);
        }

        public float[] end() {
            if (same()) return new float[0];
            float[] y = run(true);
            if (tail == null) return in; // demasiado corto para estirarlo
            float[] r = join(y, tail, hop);
            tail = null;
            return r;
        }

        private float[] run(boolean last) {
            float[] y = new float[0];
            int n = 0, total = offset + in.length;
            while (true) {
                int at = Math.round(frame * hop * speed);
                // La continuación natural del tramo anterior también tiene que haber llegado.
                int need = Math.max(at + seek + win, frame > 0 ? prev + 2 * hop : 0);
                if (last ? at + win > total : need > total) break;
                if (frame > 0) at = best(at, total);
                if (y.length < n + hop) y = Arrays.copyOf(y, Math.max(n + hop, y.length * 2));
                for (int i = 0; i < hop; i++)
                    y[n + i] = in[at - offset + i] * (frame == 0 ? 1 : window[i]) + (tail == null ? 0 : tail[i]);
                float[] t = new float[hop];
                for (int i = 0; i < hop; i++) t[i] = in[at - offset + hop + i] * window[hop + i];
                tail = t;
                n += hop;
                prev = at;
                frame++;
            }
            int keep = Math.max(offset, Math.min(prev, Math.round(frame * hop * speed) - seek));
            keep = Math.min(keep, total);
            in = Arrays.copyOfRange(in, keep - offset, in.length);
            offset = keep;
            return Arrays.copyOf(y, n);
        }

        private int best(int at, int total) {
            int natural = prev + hop, best = at;
            double max = -Double.MAX_VALUE;
            for (int c = Math.max(offset, at - seek); c <= at + seek && c + win <= total && natural + hop <= total; c += 2) {
                double dot = 0, energy = 1e-6;
                for (int i = 0; i < hop; i += 4) {
                    float a = in[c - offset + i];
                    dot += a * in[natural - offset + i];
                    energy += a * a;
                }
                double score = dot / Math.sqrt(energy);
                if (score > max) { max = score; best = c; }
            }
            return best;
        }
    }

    static float[] join(float[] a, float[] b, int n) {
        if (a.length == 0 && n == b.length) return b;
        float[] r = Arrays.copyOf(a, a.length + n);
        System.arraycopy(b, 0, r, a.length, n);
        return r;
    }
}
