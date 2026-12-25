package com.k2fsa.sherpa.onnx.tts.engine;

import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Texto en español -> fonemas de las voces de HiTZ (Laura y Alejandro): un carácter por fonema,
 * vocal tónica en mayúscula, C = ch, θ = c/z. Escrito para DOCSpeak y contrastado con AhoTTS.
 *
 * Se trabaja por grupos fónicos (entre pausas), porque b/d/g y la n cambian según lo que haya
 * al otro lado del espacio: «un vaso» = Um bAso, «la bodega» = la βoðEɣa.
 */
public final class SpanishPhonemizer {
    private SpanishPhonemizer() {}

    /** Los fonemas, en el orden de {@link #ALIAS}. sherpa-onnx pasa el texto a minúsculas, así que se le da un alias. */
    private static final String PHONES = "AEIOUCðɡɣɾʎʝβθɲ";
    private static final String ALIAS = "áéíóúçďĝğŕļýьþñ";

    private static final Set<String> ATONIC = new HashSet<>(Arrays.asList(("el la los las lo al del de a ante bajo con contra desde "
            + "en entre hacia hasta para por sin sobre tras y e o u ni que si pero mas sino aunque porque pues como cuando donde "
            + "quien me te se le les nos os mi mis tu tus su sus nuestro nuestra nuestros nuestras vuestro "
            + "vuestra vuestros vuestras mientras según durante mediante").split(" ")));
    /** Palabras de fuera muy corrientes, escritas como se dicen en España. */
    private static final Map<String, String> FOREIGN = new HashMap<>();
    static {
        String f = "google:gúguel youtube:yutub whatsapp:guasap wifi:güifi web:güeb software:sofgüer hardware:jargüer "
                + "twitter:tuíter facebook:féisbuk instagram:ínstagram windows:güindous office:ofis word:güord online:onláin "
                + "email:ímeil mail:meil tablet:táblet tablets:táblets blog:blog show:chou tour:tur iphone:áifon android:ándroid "
                + "padlet:pádlet genially:yéniali moodle:múdel teams:tims chatbot:chátbot prompt:prom prompts:proms "
                + "erasmus:erásmus plus:plus feedback:fídbak john:yon joe:you george:yorch james:yeims jack:yak house:jaus "
                + "home:joum new:niu york:york the:de https:hache smart:esmart scratch:escrach streaming:estrímin podcast:pódkast "
                + "marketing:márketin club:klub ok:okéi pdf:pedeéfe pizza:pitsa ahi:ahí ebook:íbuk kindle:kíndel";
        for (String x : f.split(" ")) FOREIGN.put(x.substring(0, x.indexOf(':')), x.substring(x.indexOf(':') + 1));
    }
    private static final String VOWELS = "aeiouáéíóúü";

    /** Fonemas de un grupo fónico, con espacios entre palabras. */
    public static String phonemes(String clause) {
        String t = clause.toLowerCase(Locale.ROOT).replaceAll("m[ée]xic", "méjic").replace("texas", "tejas").replace("cohol", "col")
                .replaceAll("[^a-záéíóúüñç]+", " ").trim();
        if (t.isEmpty()) return "";
        StringBuilder out = new StringBuilder();
        for (String w : t.split(" ")) {
            String es = FOREIGN.get(w);
            if (es != null) w = es;
            w = w.replaceAll("([bcdfgkmnpstz])\\1$", "$1").replaceAll("ck$", "k");
            out.append(out.length() == 0 ? "" : " ").append(word(w));
        }
        return sandhi(out.toString());
    }

    /** Lo mismo, con los alias que hay en tokens.txt. */
    public static String encode(String clause) {
        StringBuilder b = new StringBuilder();
        for (char c : phonemes(clause).toCharArray()) {
            int i = PHONES.indexOf(c);
            b.append(i < 0 ? c : ALIAS.charAt(i));
        }
        return b.toString();
    }

    static char alias(char phone) {
        int i = PHONES.indexOf(phone);
        return i < 0 ? phone : ALIAS.charAt(i);
    }

    private static boolean vowel(char c) { return VOWELS.indexOf(c) >= 0; }
    private static boolean strong(char c) { return "aeoáéíóú".indexOf(c) >= 0; }
    private static char at(String s, int i) { return i < 0 || i >= s.length() ? ' ' : s.charAt(i); }

    /** Palabra ortográfica -> fonemas sin ajustar al contexto (b, d, g siempre oclusivas). */
    private static String word(String w) {
        if (w.equals("y")) return "i";
        if (w.length() == 1 && !vowel(w.charAt(0))) return word(letterName(w.charAt(0)));
        if (w.equals("muy")) return "mwI";
        int stress = ATONIC.contains(w) ? -1 : stressed(w);

        StringBuilder p = new StringBuilder();
        for (int i = 0; i < w.length(); i++) {
            char c = w.charAt(i), n = at(w, i + 1), prev = at(w, i - 1);
            boolean front = "eiéí".indexOf(n) >= 0;
            switch (c) {
                case 'b': case 'v': p.append('b'); break;
                case 'c':
                    if (n == 'h') { p.append('C'); i++; } else p.append(front ? 'θ' : 'k');
                    break;
                case 'ç': p.append('θ'); break;
                case 'g':
                    if (n == 'u' && "eiéí".indexOf(at(w, i + 2)) >= 0) { p.append('ɡ'); i++; }
                    else p.append(front ? 'x' : 'ɡ');
                    break;
                case 'h': break;
                case 'j': p.append('x'); break;
                case 'l':
                    if (n == 'l' && vowel(at(w, i + 2))) { p.append('ʎ'); i++; } else if (n != 'l') p.append('l');
                    break;
                case 'ñ': p.append('ɲ'); break;
                case 'q':
                    p.append('k');
                    if (n == 'u' && "eiéí".indexOf(at(w, i + 2)) >= 0) i++;
                    break;
                case 'r':
                    if (n == 'r') { p.append('r'); i++; }
                    else p.append(i == 0 || "nls".indexOf(prev) >= 0 ? 'r' : 'ɾ');
                    break;
                case 'w':
                    p.append(n == 'h' || n == 'i' ? "w" : "ɡw");
                    break;
                case 'x': p.append(i == 0 ? "s" : "ks"); break;
                case 'y':
                    if (vowel(n)) p.append('ʝ');
                    else p.append(vowel(prev) ? 'j' : i == stress ? 'I' : 'i');
                    break;
                case 'z': p.append('θ'); break;
                default:
                    if (vowel(c)) p.append(vowelPhone(w, i, stress));
                    else p.append(c);
            }
        }
        return p.toString();
    }

    private static char vowelPhone(String w, int i, int stress) {
        char c = w.charAt(i), base = plain(c);
        if (i == stress) return Character.toUpperCase(base);
        if (c != 'i' && c != 'u' && c != 'ü') return base;
        char semi = c == 'i' ? 'j' : 'w', n = at(w, i + 1), prev = at(w, i - 1);
        if (c == 'i' && prev == 'h' && i == 1 && n == 'e') return 'ʝ';             // hielo
        if (vowel(n) && !(plain(n) == base)) {
            if (n == 'y') return base;
            // iu, ui: la primera es la semiconsonante; tras otra vocal, la semivocal va con la anterior
            return semi;
        }
        if (vowel(prev) && plain(prev) != base && !(prev == 'u' && (at(w, i - 2) == 'q' || at(w, i - 2) == 'g'))) {
            if (strong(prev) && "íú".indexOf(prev) < 0) return semi;
            return base;
        }
        return base;
    }

    private static char plain(char c) {
        int i = "áéíóúü".indexOf(c);
        return i < 0 ? c : "aeiouu".charAt(i);
    }

    /** Posición de la vocal tónica en la palabra escrita. */
    private static int stressed(String w) {
        for (int i = 0; i < w.length(); i++) if ("áéíóú".indexOf(w.charAt(i)) >= 0) return i;
        int[] nuclei = new int[w.length()];
        int k = 0;
        for (int i = 0; i < w.length(); i++) {
            char c = w.charAt(i);
            boolean y = c == 'y' && i == w.length() - 1 && i > 0 && !vowel(w.charAt(i - 1)); // Harry
            if (!vowel(c) && !y) continue;
            if (c == 'u' && (at(w, i - 1) == 'q' || at(w, i - 1) == 'g') && "ei".indexOf(at(w, i + 1)) >= 0) continue;
            boolean weak = "iuü".indexOf(c) >= 0;
            char n = at(w, i + 1), p = at(w, i - 1);
            if (weak && vowel(n) && n != c) continue;                                 // cie, cui, viu
            if (weak && vowel(p) && strong(p) && p != c) continue;                    // ai, eu
            nuclei[k++] = i;
        }
        if (k == 0) return -1;
        char last = w.charAt(w.length() - 1);
        boolean plainEnd = vowel(last) || (last == 'y' && !vowel(at(w, w.length() - 2))) || ((last == 'n' || last == 's') && vowel(at(w, w.length() - 2)));
        return nuclei[plainEnd && k > 1 ? k - 2 : k - 1];
    }

    private static String letterName(char c) {
        String names = "b:be c:ce d:de f:efe g:ge h:hache j:jota k:ka l:ele m:eme n:ene ñ:eñe p:pe q:cu r:erre s:ese t:te v:uve w:uvedoble x:equis z:zeta";
        int i = names.indexOf(c + ":");
        int e = names.indexOf(' ', i);
        return i < 0 ? "" : names.substring(i + 2, e < 0 ? names.length() : e);
    }

    /** Ajustes que cruzan la frontera de palabra. */
    private static String sandhi(String s) {
        StringBuilder b = new StringBuilder(s);
        for (int i = 0; i < b.length(); i++) {
            char c = b.charAt(i);
            int j = i - 1;
            while (j >= 0 && b.charAt(j) == ' ') j--;
            char prev = j < 0 ? '|' : b.charAt(j);
            if (c == 'b' && "|mn".indexOf(prev) < 0) b.setCharAt(i, 'β');
            else if (c == 'd' && "|nml".indexOf(prev) < 0) b.setCharAt(i, 'ð');
            else if (c == 'ɡ' && "|nm".indexOf(prev) < 0) b.setCharAt(i, 'ɣ');
            else if (c == 'n') {
                int k = i + 1;
                while (k < b.length() && b.charAt(k) == ' ') k++;
                if (k < b.length() && "bpmf".indexOf(b.charAt(k)) >= 0) b.setCharAt(i, 'm');
            }
        }
        return b.toString();
    }
}
