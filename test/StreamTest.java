import com.k2fsa.sherpa.onnx.tts.engine.*;
import java.util.*;

/** El estirado a trozos conserva tono y duración, y el recorte no se come la voz. */
public class StreamTest {
    static float[] all(Stream.Stretcher s, float[] x, int chunk) {
        List<float[]> out = new ArrayList<>(); int n = 0;
        for (int i = 0; i < x.length; i += chunk) out.add(s.add(Arrays.copyOfRange(x, i, Math.min(x.length, i + chunk))));
        out.add(s.end());
        for (float[] o : out) n += o.length;
        float[] r = new float[n]; int p = 0;
        for (float[] o : out) { System.arraycopy(o, 0, r, p, o.length); p += o.length; }
        return r;
    }
    static void check(boolean ok, String what) { if (!ok) throw new AssertionError(what); }

    public static void main(String[] a) {
        float[] x = new float[48000];
        for (int i = 0; i < x.length; i++) x[i] = (float) (0.5 * Math.sin(2 * Math.PI * 200 * i / 24000));
        for (float speed : new float[]{0.5f, 0.8f, 1f, 1.3f, 2f, 3f}) for (int chunk : new int[]{37, 1920, 7680, 48000}) {
            float[] y = all(new Stream.Stretcher(speed, 24000), x, chunk);
            check(Math.abs(y.length * speed / 48000 - 1) < 0.08, speed + "/" + chunk + " dura " + y.length);
            int c = 0; float jump = 0;
            for (int i = 1; i < y.length; i++) { if (y[i - 1] < 0 && y[i] >= 0) c++; if (i < y.length - 960) jump = Math.max(jump, Math.abs(y[i] - y[i - 1])); }
            double hz = c / (y.length / 24000.0);
            check(Math.abs(hz - 200) < 8, speed + "/" + chunk + " suena a " + hz);
            check(jump < 0.06, speed + "/" + chunk + " chasquido " + jump);
        }
        check(all(new Stream.Stretcher(1.5f, 24000), new float[100], 100).length == 100, "trozo corto");
        // silencio, voz, pausa, voz, silencio
        float[] z = new float[24000 * 3];
        for (int i = 0; i < z.length; i++) if (i >= 12000 && i < 24000 || i >= 36000 && i < 60000) z[i] = 0.3f;
        for (int chunk : new int[]{100, 1920, 7680, 72000}) {
            Stream.Trimmer t = new Stream.Trimmer(24000); int n = 0, loud = 0;
            for (int i = 0; i < z.length; i += chunk) for (float v : t.add(Arrays.copyOfRange(z, i, Math.min(z.length, i + chunk)))) { n++; if (v > 0) loud++; }
            n += t.end().length;
            check(loud == 36000, "voz perdida: " + loud);
            check(n == 48000 + 2 * 960, "recorte " + chunk + ": " + n);
        }
        System.out.println("Audio a trozos: correcto");
    }
}
