package com.k2fsa.sherpa.onnx.tts.engine;

import java.text.Normalizer;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Pasa a palabras lo que las voces "letra a letra" (Coqui) no saben leer en español:
 * cifras, fechas, horas, importes, unidades, ordinales, números romanos, abreviaturas y siglas.
 * No depende de Android, así que se puede probar en cualquier JVM.
 *
 * Los límites de palabra se escriben con \p{L}\p{N} y no con \b ni \w, porque la JVM
 * y el motor ICU de Android los interpretan de forma distinta con las tildes.
 */
public final class SpanishNormalizer {
    private SpanishNormalizer() {}

    private interface Fn { String apply(Matcher m); }

    private static final String NB = "(?<![\\p{L}\\p{N}])";          // no hay letra ni cifra antes
    private static final String NA = "(?![\\p{L}\\p{N}])";           // ni después
    private static final String INT = "(\\d{1,3}(?:[.\\u00A0\\u2009\\u202F]\\d{3})+(?![\\d])|\\d+)";
    private static final String NUM = INT + "(?:,(\\d+))?";
    private static final String SP = "[ \\u00A0\\u2009\\u202F]";

    // ------------------------------------------------------------------ números
    private static final String[] U = {"cero", "uno", "dos", "tres", "cuatro", "cinco", "seis", "siete", "ocho",
            "nueve", "diez", "once", "doce", "trece", "catorce", "quince", "dieciséis", "diecisiete", "dieciocho",
            "diecinueve", "veinte", "veintiuno", "veintidós", "veintitrés", "veinticuatro", "veinticinco",
            "veintiséis", "veintisiete", "veintiocho", "veintinueve"};
    private static final String[] D = {"", "", "", "treinta", "cuarenta", "cincuenta", "sesenta", "setenta",
            "ochenta", "noventa"};
    private static final String[] C = {"", "ciento", "doscientos", "trescientos", "cuatrocientos", "quinientos",
            "seiscientos", "setecientos", "ochocientos", "novecientos"};

    private static String below1000(int n) {
        if (n < 30) return U[n];
        if (n < 100) return D[n / 10] + (n % 10 == 0 ? "" : " y " + U[n % 10]);
        if (n == 100) return "cien";
        return C[n / 100] + (n % 100 == 0 ? "" : " " + below1000(n % 100));
    }

    static String cardinal(long n) {
        if (n < 1000) return below1000((int) n);
        if (n < 1000000L) {
            long k = n / 1000, r = n % 1000;
            return (k == 1 ? "mil" : apocope(below1000((int) k)) + " mil") + (r == 0 ? "" : " " + below1000((int) r));
        }
        if (n < 1000000000000L) {
            long k = n / 1000000L, r = n % 1000000L;
            return (k == 1 ? "un millón" : apocope(cardinal(k)) + " millones") + (r == 0 ? "" : " " + cardinal(r));
        }
        long k = n / 1000000000000L, r = n % 1000000000000L;
        return (k == 1 ? "un billón" : apocope(cardinal(k)) + " billones") + (r == 0 ? "" : " " + cardinal(r));
    }

    /** uno -> un, veintiuno -> veintiún */
    private static String apocope(String s) {
        if (s.endsWith("veintiuno")) return s.substring(0, s.length() - 9) + "veintiún";
        if (s.equals("uno") || s.endsWith(" uno")) return s.substring(0, s.length() - 1);
        return s;
    }

    private static String feminine(String s) {
        s = s.replace("cientos", "cientas").replace("quinientos", "quinientas");
        if (s.endsWith("uno")) s = s.substring(0, s.length() - 1) + "a";
        return s.replace("veintiún mil", "veintiuna mil").replace(" y un mil", " y una mil");
    }

    private static String digits(String s) {
        StringBuilder b = new StringBuilder();
        for (char c : s.toCharArray()) if (c >= '0' && c <= '9') b.append(b.length() == 0 ? "" : " ").append(U[c - '0']);
        return b.toString();
    }

    private static String integer(String raw) {
        String s = raw.replaceAll("[^0-9]", "");
        if (s.length() > 15 || (s.length() > 1 && s.charAt(0) == '0')) return digits(s);
        return cardinal(Long.parseLong(s));
    }

    private static String decimals(String s) {
        int z = 0;
        while (z < s.length() && s.charAt(z) == '0') z++;
        if (z == s.length() || s.length() > 3) return digits(s);
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < z; i++) b.append("cero ");
        return b + cardinal(Long.parseLong(s.substring(z)));
    }

    private static String number(String i, String d) {
        return integer(i) + (d == null ? "" : " coma " + decimals(d));
    }

    // --------------------------------------------------------------- ordinales
    private static final String[] O1 = {"", "primero", "segundo", "tercero", "cuarto", "quinto", "sexto", "séptimo",
            "octavo", "noveno", "décimo", "undécimo", "duodécimo"};
    private static final String[] O10 = {"", "décimo", "vigésimo", "trigésimo", "cuadragésimo", "quincuagésimo",
            "sexagésimo", "septuagésimo", "octogésimo", "nonagésimo"};

    /** gender: 'o' / 'a'; */
    private static String ordinal(int n, char gender, boolean plural, boolean shortForm) {
        if (n < 1 || n > 99) return cardinal(n);
        String s;
        if (n <= 12) s = O1[n];
        else if (n < 20) s = "decimo" + O1[n % 10];
        else s = O10[n / 10] + (n % 10 == 0 ? "" : " " + O1[n % 10]);
        if (shortForm && gender == 'o' && !plural && (s.endsWith("primero") || s.endsWith("tercero")))
            return s.substring(0, s.length() - 1);
        if (gender == 'a') {
            StringBuilder b = new StringBuilder();
            for (String w : s.split(" ")) b.append(b.length() == 0 ? "" : " ").append(w, 0, w.length() - 1).append('a');
            s = b.toString();
        }
        return plural ? s + "s" : s;
    }

    // ------------------------------------------------------------------ género
    private static final Set<String> MASC_A = set("día días mapa mapas programa programas problema problemas sistema "
            + "sistemas tema temas idioma idiomas clima climas diploma diplomas poema poemas esquema esquemas planeta "
            + "planetas kilograma gramas dilema dilemas telegrama diagrama diagramas organigramas lema lemas síntomas "
            + "guardias policías artistas docentes turistas");
    private static final Set<String> FEM_X = set("veces vez clases clase partes parte noches noche tardes tarde "
            + "sesiones sesión flores imágenes imagen mujeres mujer calles calle claves clave series serie bases base "
            + "fases fase leyes ley redes red sedes sede voces voz luces luz tesis crisis mentes llaves llave naves");
    private static final Set<String> NOT_NOUN = set("de del y o u e a al en con por para que es son se fue era sin "
            + "sobre entre hasta desde como más menos si no lo la las los el un una su sus ha han hay ya cuando donde "
            + "pero ni ante bajo tras según durante mientras está están será serán también trata muestra dice explica "
            + "ambas otras estas esas aquellas nuestras vuestras cada todas muchas ellas contra apenas fueron eran");

    /** Detrás de estos, el 1 es una etiqueta: «página 1 trata», no «un trata». */
    private static final Set<String> LABELS = set("capítulo página tema punto número nivel fase grupo sesión día opción "
            + "paso aula ejercicio pregunta actividad versión artículo apartado tomo volumen parte bloque unidad módulo "
            + "figura tabla anexo sección alumno alumna planta puerta línea canal curso ciclo equipo modelo tipo");

    private static Set<String> set(String s) { return new HashSet<>(Arrays.asList(s.split(" +"))); }

    private static boolean isFem(String w) {
        w = w.toLowerCase(Locale.ROOT);
        if (NOT_NOUN.contains(w) || MASC_A.contains(w)) return false;
        return FEM_X.contains(w) || w.endsWith("a") || w.endsWith("as") || w.endsWith("ción") || w.endsWith("ciones")
                || w.endsWith("sión") || w.endsWith("siones") || w.endsWith("dad") || w.endsWith("dades")
                || w.endsWith("tud") || w.endsWith("tudes");
    }

    private static boolean isPluralNoun(String w) {
        return w.length() > 2 && w.endsWith("s") && !NOT_NOUN.contains(w.toLowerCase(Locale.ROOT));
    }

    // ------------------------------------------------------------------ romanos
    private static final Pattern ROMAN = Pattern.compile(
            "M{0,3}(?:CM|CD|D?C{0,3})(?:XC|XL|L?X{0,3})(?:IX|IV|V?I{0,3})");
    /** Tokens en mayúsculas que son romanos válidos, pero casi siempre otra cosa. */
    private static final Set<String> NOT_ROMAN = set("CD MD DC CV CC MC MM ML DL CL DI MI LI XL XX XXX MIX DIV CM CI "
            + "DCI MCI LV MV CDI CDL DM MD MCD MCM DVI CIV LXI");
    private static final Set<String> ROMAN_KEY = set("siglo siglos capítulo capítulos tomo tomos volumen título "
            + "anexo parte libro acto escena fase bloque unidad artículo sección apéndice tema nivel grupo módulo "
            + "ciclo canto lámina figura tabla liga división categoría");
    private static final Set<String> FEM_NAMES = set("isabel leonor beatriz carmen");

    private static int romanValue(String s) {
        int t = 0, prev = 0;
        for (int i = s.length() - 1; i >= 0; i--) {
            int v;
            switch (s.charAt(i)) {
                case 'I': v = 1; break;
                case 'V': v = 5; break;
                case 'X': v = 10; break;
                case 'L': v = 50; break;
                case 'C': v = 100; break;
                case 'D': v = 500; break;
                default: v = 1000;
            }
            t += v < prev ? -v : v;
            prev = Math.max(prev, v);
        }
        return t;
    }

    private static String romans(String t) {
        return sub(t, "(?:([\\p{L}]+)(" + SP + "))?" + NB + "([IVXLCDM]+)" + NA + "(?![.'’]\\p{L})(?=(?:" + SP
                + "([\\p{L}]+))?)", m -> {
            String prev = m.group(1), r = m.group(3), next = m.group(4);
            String lead = prev == null ? "" : prev + m.group(2);
            if (!ROMAN.matcher(r).matches()) return m.group();
            int n = romanValue(r);
            String p = prev == null ? "" : prev.toLowerCase(Locale.ROOT);
            boolean key = ROMAN_KEY.contains(p);
            boolean prevCaps = prev != null && prev.length() > 1 && prev.equals(prev.toUpperCase(Locale.ROOT));
            boolean name = prev != null && prev.length() > 2 && Character.isUpperCase(prev.charAt(0)) && !prevCaps
                    && !NOT_NOUN.contains(p);
            if (key) return lead + (n == 1 && p.startsWith("siglo") ? "primero" : cardinal(n));
            if (r.length() == 1) {
                if (!(name && (r.equals("I") || r.equals("V") || r.equals("X")))) return m.group();
            } else if (NOT_ROMAN.contains(r)) return m.group();
            if (name) { // Felipe VI, Isabel II, Alfonso XIII
                boolean fem = FEM_NAMES.contains(p) || p.endsWith("a");
                return lead + (n <= 10 ? ordinal(n, fem ? 'a' : 'o', false, false) : cardinal(n));
            }
            if (next != null && Character.isUpperCase(next.charAt(0)) && n <= 99) { // II Jornadas, III Congreso
                return lead + ordinal(n, isFem(next) ? 'a' : 'o', isPluralNoun(next), true);
            }
            return lead + cardinal(n);
        });
    }

    // ------------------------------------------------------------- abreviaturas
    private static final Map<String, String> ABBR = new LinkedHashMap<>();
    /** Solo cuando va una cifra (o un romano) detrás. */
    private static final Map<String, String> ABBR_NUM = new LinkedHashMap<>();
    static {
        String[][] a = {{"p. ej.", "por ejemplo"}, {"p.ej.", "por ejemplo"}, {"P. ej.", "Por ejemplo"},
                {"EE. UU.", "Estados Unidos"}, {"EE.UU.", "Estados Unidos"}, {"EEUU", "Estados Unidos"},
                {"a. C.", "antes de Cristo"}, {"a.C.", "antes de Cristo"}, {"d. C.", "después de Cristo"},
                {"d.C.", "después de Cristo"}, {"Sres.", "señores"}, {"Sras.", "señoras"}, {"Sr.", "señor"},
                {"Sra.", "señora"}, {"Srta.", "señorita"}, {"Dra.", "doctora"}, {"Dr.", "doctor"},
                {"Dña.", "doña"}, {"D.ª", "doña"}, {"Dª.", "doña"}, {"Dª", "doña"}, {"Uds.", "ustedes"},
                {"Ud.", "usted"}, {"Vds.", "ustedes"}, {"Vd.", "usted"}, {"Prof.", "profesor"},
                {"Profa.", "profesora"}, {"Avda.", "avenida"}, {"Av.", "avenida"}, {"C/", "calle "},
                {"Excmo.", "excelentísimo"}, {"Excma.", "excelentísima"}, {"Ilmo.", "ilustrísimo"},
                {"Ilma.", "ilustrísima"}, {"aprox.", "aproximadamente"}, {"Admón.", "administración"},
                {"Dpto.", "departamento"}, {"dpto.", "departamento"}, {"tfno.", "teléfono"}, {"Tfno.", "teléfono"},
                {"tel.", "teléfono"}, {"Tel.", "teléfono"}, {"vs.", "contra"}, {"Sto.", "santo"}, {"Sta.", "santa"},
                {"S. A.", "sociedad anónima"}, {"S.A.", "sociedad anónima"}, {"S. L.", "sociedad limitada"},
                {"S.L.", "sociedad limitada"}, {"pág.", "página"}, {"págs.", "páginas"}, {"Pág.", "Página"},
                {"etc.", "etcétera"}, {"núm.", "número"}, {"Núm.", "Número"}, {"núms.", "números"},
                {"n.º", "número"}, {"N.º", "Número"}, {"nº", "número"}, {"Nº", "Número"}, {"n°", "número"},
                {"Nº.", "Número"}, {"nº.", "número"}, {"n.ºs", "números"}};
        for (String[] x : a) ABBR.put(x[0], x[1]);
        String[][] b = {{"pp.", "páginas"}, {"p.", "página"}, {"art.", "artículo"}, {"arts.", "artículos"},
                {"Art.", "Artículo"}, {"cap.", "capítulo"}, {"Cap.", "Capítulo"}, {"vol.", "volumen"},
                {"Vol.", "Volumen"}, {"fig.", "figura"}, {"Fig.", "Figura"}, {"ed.", "edición"}, {"apdo.", "apartado"}};
        for (String[] x : b) ABBR_NUM.put(x[0], x[1]);
    }

    /** Siglas con pronunciación propia. Para añadir otra, basta una línea más. */
    private static final Map<String, String> SAY = new LinkedHashMap<>();
    static {
        SAY.put("CFIE", "Cefie");
    }

    private static String alternation(Map<String, String> m) {
        String[] k = m.keySet().toArray(new String[0]);
        Arrays.sort(k, (x, y) -> y.length() - x.length());
        StringBuilder b = new StringBuilder();
        for (String s : k) b.append(b.length() == 0 ? "" : "|").append(Pattern.quote(s));
        return b.toString();
    }

    private static String abbreviations(String t) {
        t = sub(t, NB + "(" + alternation(ABBR_NUM) + ")" + SP + "*(?=[\\dIVXLC])", m -> ABBR_NUM.get(m.group(1)) + " ");
        t = sub(t, NB + "D\\." + SP + "+(?=\\p{Lu}\\p{Ll})", m -> "don ");
        // Si la abreviatura cierra la frase, su punto también es el punto final.
        return sub(t, NB + "(" + alternation(ABBR) + ")(?!\\p{L})(" + SP + "*$|" + SP + "*(?=\\n)|(?=" + SP
                + "+[¿¡«\"]?\\p{Lu}))?", m -> {
            String k = m.group(1), v = ABBR.get(k);
            boolean closes = m.group(2) != null && k.endsWith(".")
                    && (k.equals("etc.") || k.endsWith(" C.") || k.endsWith(".C.") || m.end() == m.regionEnd());
            return v + (closes ? "." : "");
        });
    }

    // ----------------------------------------------------------------- unidades
    private static final Map<String, String[]> UNITS = new HashMap<>();
    static {
        String[][] u = {{"km/h", "kilómetro por hora", "kilómetros por hora"}, {"m/s", "metro por segundo", "metros por segundo"},
                {"km²", "kilómetro cuadrado", "kilómetros cuadrados"}, {"m²", "metro cuadrado", "metros cuadrados"},
                {"m2", "metro cuadrado", "metros cuadrados"}, {"cm²", "centímetro cuadrado", "centímetros cuadrados"},
                {"m³", "metro cúbico", "metros cúbicos"}, {"m3", "metro cúbico", "metros cúbicos"},
                {"km", "kilómetro", "kilómetros"}, {"m", "metro", "metros"}, {"cm", "centímetro", "centímetros"},
                {"mm", "milímetro", "milímetros"}, {"kg", "kilo", "kilos"}, {"g", "gramo", "gramos"},
                {"mg", "miligramo", "miligramos"}, {"l", "litro", "litros"}, {"L", "litro", "litros"},
                {"ml", "mililitro", "mililitros"}, {"cl", "centilitro", "centilitros"}, {"ha", "hectárea", "hectáreas"},
                {"h", "hora", "horas"}, {"min", "minuto", "minutos"}, {"s", "segundo", "segundos"},
                {"ms", "milisegundo", "milisegundos"}, {"°C", "grado", "grados"}, {"ºC", "grado", "grados"},
                {"°", "grado", "grados"}, {"KB", "kilobyte", "kilobytes"}, {"kB", "kilobyte", "kilobytes"},
                {"MB", "mega", "megas"}, {"GB", "giga", "gigas"}, {"TB", "tera", "teras"}, {"W", "vatio", "vatios"},
                {"kW", "kilovatio", "kilovatios"}, {"kWh", "kilovatio hora", "kilovatios hora"}, {"V", "voltio", "voltios"},
                {"Hz", "hercio", "hercios"}, {"MHz", "megahercio", "megahercios"}, {"GHz", "gigahercio", "gigahercios"},
                {"%", "por ciento", "por ciento"}, {"‰", "por mil", "por mil"}, {"€", "euro", "euros"},
                {"EUR", "euro", "euros"}, {"$", "dólar", "dólares"}, {"£", "libra", "libras"}};
        for (String[] x : u) UNITS.put(x[0], new String[]{x[1], x[2]});
    }

    private static String unitAlternation() {
        String[] k = UNITS.keySet().toArray(new String[0]);
        Arrays.sort(k, (x, y) -> y.length() - x.length());
        StringBuilder b = new StringBuilder();
        for (String s : k) b.append(b.length() == 0 ? "" : "|").append(Pattern.quote(s));
        return b.toString();
    }

    private static String measure(String i, String d, String unit) {
        String[] u = UNITS.get(unit);
        boolean pct = unit.equals("%") || unit.equals("‰");
        boolean fem = unit.equals("h") || unit.equals("£") || unit.equals("ha");
        boolean money = "€$£".contains(unit) || unit.equals("EUR");
        String n = integer(i);
        boolean one = n.equals("uno");
        if (!pct) n = fem ? feminine(n) : (d == null || money ? apocope(n) : n);
        boolean million = n.endsWith("millón") || n.endsWith("millones") || n.endsWith("billón") || n.endsWith("billones");
        if (money && d != null && d.length() <= 2) {
            int c = Integer.parseInt(d.length() == 1 ? d + "0" : d);
            String base = n + (million ? " de " : " ") + (one ? u[0] : u[1]);
            return c == 0 ? base : base + " con " + (c == 1 ? "un céntimo" : apocope(cardinal(c))
                    + (unit.equals("$") ? " centavos" : unit.equals("£") ? " peniques" : " céntimos"));
        }
        if (d != null) return n + " coma " + decimals(d) + " " + u[1];
        return n + (million && !pct ? " de " : " ") + (one ? u[0] : u[1]);
    }

    // ------------------------------------------------------------ fechas y horas
    private static final String[] MONTHS = {"enero", "febrero", "marzo", "abril", "mayo", "junio", "julio", "agosto",
            "septiembre", "octubre", "noviembre", "diciembre"};

    private static String date(int d, int m, String y, String fallback) {
        if (d < 1 || d > 31 || m < 1 || m > 12) return fallback;
        int yy = Integer.parseInt(y);
        if (y.length() == 2) yy += yy < 70 ? 2000 : 1900;
        return (d == 1 ? "uno" : cardinal(d)) + " de " + MONTHS[m - 1] + " de " + cardinal(yy);
    }

    private static String time(int h, int min) {
        return feminine(cardinal(h)) + (min == 0 ? "" : " y " + cardinal(min));
    }

    // -------------------------------------------------------------------- siglas
    private static final Map<Character, String> LETTERS = new HashMap<>();
    static {
        String[] l = {"Bbe", "Cce", "Dde", "Fefe", "Gge", "Hhache", "Jjota", "Kka", "Lele", "Meme", "Nene", "Ppe",
                "Qcu", "Rerre", "Sese", "Tte", "Vuve", "Wuve doble", "Xequis", "Yi griega", "Zzeta"};
        for (String s : l) LETTERS.put(s.charAt(0), s.substring(1));
    }

    // --------------------------------------------------------------------- texto
    private static final Map<String, Pattern> CACHE = new HashMap<>();

    private static synchronized Pattern pattern(String re) {
        Pattern p = CACHE.get(re);
        if (p == null) CACHE.put(re, p = Pattern.compile(re));
        return p;
    }

    private static String sub(String t, String re, Fn f) {
        Matcher m = pattern(re).matcher(t);
        StringBuffer b = new StringBuffer();
        while (m.find()) m.appendReplacement(b, Matcher.quoteReplacement(f.apply(m)));
        m.appendTail(b);
        return b.toString();
    }

    private static final String UNIT_ALT = unitAlternation();

    public static String normalize(String text) {
        if (text == null || text.isEmpty()) return "";
        String t = Normalizer.normalize(text, Normalizer.Form.NFC);
        t = t.replace("\u00AD", "").replace("\u200B", "").replace("\uFEFF", "").replace("…", "...")
                .replace('\u2010', '-').replace('\u2011', '-').replace('\u2212', '-').replace('’', '\'');

        // Direcciones web y correos
        t = sub(t, "(?:https?://)?(?:www\\.)?((?:[A-Za-z0-9_-]+\\.)+(?:com|org|net|es|eu|edu|gob|info|io|dev|app|me|tv|cat|gal))"
                + "(?![\\p{L}\\p{N}])(/[^\\s,;)»\"]*[^\\s,;.:)»\"?!])?/?", m -> {
            String s = m.group(1) + (m.group(2) == null ? "" : m.group(2));
            return s.replace(".", " punto ").replace("/", " barra ").replaceAll("[\\-_?=\\&#%]", " ");
        });
        t = t.replaceAll("https?://", "");
        t = sub(t, "(?<=[\\p{L}\\p{N}])@(?=[\\p{L}\\p{N}])", m -> " arroba ");

        t = t.replace("Erasmus+", "Erasmus plus");
        t = sub(t, NB + "(" + alternation(SAY) + ")(s|S)?" + NA, m -> SAY.get(m.group(1)) + (m.group(2) == null ? "" : "s"));
        t = abbreviations(t);
        t = romans(t);

        // Fechas
        t = sub(t, NB + "(\\d{4})-(\\d{2})-(\\d{2})" + NA, m -> date(Integer.parseInt(m.group(3)),
                Integer.parseInt(m.group(2)), m.group(1), m.group()));
        t = sub(t, NB + "(\\d{1,2})([/.-])(\\d{1,2})\\2(\\d{4}|\\d{2})" + NA + "(?![./-]\\d)", m -> date(
                Integer.parseInt(m.group(1)), Integer.parseInt(m.group(3)), m.group(4), m.group()));
        // Cursos escolares: 2026-27, 2026/2027
        t = sub(t, NB + "((?:19|20)\\d{2})" + "[/-]((?:19|20)?\\d{2})" + NA, m -> {
            int a = Integer.parseInt(m.group(1)), b = Integer.parseInt(m.group(2));
            boolean next = b == a + 1 || b == (a + 1) % 100;
            return cardinal(a) + (next ? ", " : " a ") + cardinal(b);
        });

        // Horas
        t = sub(t, NB + "([01]?\\d|2[0-3]):([0-5]\\d)(?::([0-5]\\d))?(?:" + SP + "*(?:horas|hrs?|h)(?![\\p{L}\\p{N}])(?:\\.(?=" + SP + "*[\\p{Ll},;)]))?)?" + "(?![\\d:])"
                + "(?:" + SP + "*[-–]" + SP + "*(?=\\d{1,2}:\\d{2}))?", m -> {
            String s = time(Integer.parseInt(m.group(1)), Integer.parseInt(m.group(2)));
            if (m.group(3) != null) s += " y " + cardinal(Integer.parseInt(m.group(3))) + " segundos";
            String all = m.group();
            return s + (all.endsWith("-") || all.endsWith("–") || all.matches("(?s).*[-–]\\s*") ? " a " : "");
        });
        t = sub(t, NB + "([01]?\\d|2[0-3])\\.([0-5]\\d)" + SP + "*(?:horas|h)" + NA, m -> time(
                Integer.parseInt(m.group(1)), Integer.parseInt(m.group(2))));

        // Ordinales: 1.º, 2ª, 3.er, 1.os
        t = sub(t, NB + "(\\d{1,2})\\.?(er|º|ª|°(?!C)|os|as)" + NA + "(?=(?:" + SP + "([\\p{L}]+))?)", m -> {
            String e = m.group(2), nx = m.group(3);
            boolean noun = nx != null && !NOT_NOUN.contains(nx.toLowerCase(Locale.ROOT)) && Character.isLowerCase(nx.charAt(0));
            return ordinal(Integer.parseInt(m.group(1)), e.startsWith("ª") || e.equals("as") ? 'a' : 'o',
                    e.endsWith("s"), e.equals("er") || noun);
        });

        // Teléfonos de nueve cifras
        t = sub(t, "(?<![\\p{L}\\p{N}.,])([6-9]\\d{2})" + SP + "?(\\d{3})" + SP + "?(\\d{3})(?![\\p{L}\\p{N}]|[.,]\\d)", m ->
                integer(m.group(1)) + ", " + integer(m.group(2)) + ", " + integer(m.group(3)));
        t = sub(t, "(?<![\\p{L}\\p{N}.,])([6-9]\\d{2})" + SP + "(\\d{2})" + SP + "(\\d{2})" + SP + "(\\d{2})(?![\\p{L}\\p{N}])", m ->
                integer(m.group(1)) + ", " + integer(m.group(2)) + ", " + integer(m.group(3)) + ", " + integer(m.group(4)));

        // Negativos, dobles puntos (versiones) y fracciones
        t = sub(t, "(?<=^|[\\s(])-(?=\\d)", m -> "menos ");
        t = sub(t, NB + "[vV]?(\\d+(?:\\.\\d+){2,})" + NA, m -> {
            if (m.group(1).matches("\\d{1,3}(\\.\\d{3})+")) return m.group();
            StringBuilder b = new StringBuilder();
            for (String s : m.group(1).split("\\.")) b.append(b.length() == 0 ? "" : " punto ").append(integer(s));
            return b.toString();
        });
        t = sub(t, NB + "([123])/([234])" + NA + "(?!/)", m -> {
            int a = m.group(1).charAt(0) - '0', b = m.group(2).charAt(0) - '0';
            if (a >= b) return m.group();
            return b == 2 ? "un medio" : (a == 1 ? "un " : U[a] + " ") + (b == 3 ? "tercio" : "cuarto") + (a == 1 ? "" : "s");
        });
        t = t.replace("½", " y medio").replace("¼", " un cuarto").replace("¾", " tres cuartos");

        // Intervalos: 10-15, 10–15 %
        t = sub(t, "(?<=\\d)" + SP + "?[-–]" + SP + "?(?=\\d)", m -> " a ");

        // Importes y medidas
        t = sub(t, "([\\$€£])" + SP + "?" + NUM, m -> measure(m.group(2), m.group(3), m.group(1)));
        t = sub(t, "(?<![\\p{L}\\p{N}])" + NUM + SP + "?(" + UNIT_ALT + ")(?![\\p{L}\\p{N}²³])", m ->
                measure(m.group(1), m.group(2), m.group(3)));

        // Superíndices: 5², x³; tras una palabra son llamadas a nota y no se leen
        t = sub(t, "(?<=\\d|" + NB + "\\p{L})([²³])", m -> m.group().equals("²") ? " al cuadrado " : " al cubo ");
        t = t.replaceAll("[¹²³⁰⁴-⁹₀-₉]", " ");

        // Con punto (3.5, apartado 3.2) (los millares 1.234 los resuelve NUM)
        t = sub(t, NB + "(\\d+)\\.(\\d{1,2}|\\d{4,})" + NA + "(?!\\.\\d)", m ->
                integer(m.group(1)) + " punto " + decimals(m.group(2)));

        // Cifras pegadas a letras: TIC2, 3D
        t = sub(t, "(?<=\\p{L})(?=\\d)|(?<=\\d)(?=\\p{L})", m -> " ");

        // Resto de números, con concordancia: 21 páginas, 200 personas, 1 libro
        t = sub(t, "(?:(?<![\\p{L}])([\\p{L}]+)(" + SP + "))?(?<!\\d)" + NUM + "(?=(?:" + SP + "([\\p{L}]+))?)", m -> {
            String prev = m.group(1), nx = m.group(5);
            String lead = prev == null ? "" : prev + m.group(2);
            String n = number(m.group(3), m.group(4));
            if (m.group(4) == null && nx != null) {
                boolean one = n.equals("uno");
                boolean noun = one
                        ? (prev == null || !LABELS.contains(prev.toLowerCase(Locale.ROOT))) && Character.isLowerCase(nx.charAt(0)) && !NOT_NOUN.contains(nx.toLowerCase(Locale.ROOT))
                        : isPluralNoun(nx);
                if (noun) n = isFem(nx) ? feminine(n) : apocope(n);
                if (nx.endsWith("s") && (n.endsWith("millón") || n.endsWith("millones"))) n += " de";
            }
            return lead + n;
        });

        // Siglas sin vocales: PDF -> pe de efe
        t = sub(t, NB + "([BCDFGHJKLMNPQRSTVWXYZ]{2,6})(?![\\p{L}\\p{N}])", m -> {
            StringBuilder b = new StringBuilder();
            for (char c : m.group(1).toCharArray()) b.append(b.length() == 0 ? "" : " ").append(LETTERS.get(c));
            return b.toString();
        });

        // Símbolos
        t = t.replace("&", " y ").replace("+", " más ").replace("×", " por ").replace("=", " igual a ")
                .replace("@", " arroba ").replace("%", " por ciento ").replace("€", " euros ").replace("·", " ");
        t = sub(t, SP + "[–—-]+" + SP + "|[—–]", m -> ", ");
        t = t.replace('/', ' ').replace('º', ' ').replace('ª', ' ').replace('°', ' ');
        t = t.replaceAll("[¿¡«»“”„\"‘*_`~#|<>\\\\^\\[\\]\\{\\}•]", " ");

        // Limpieza de espacios y puntuación duplicada
        t = t.replaceAll("[ \\t\\u00A0\\u2009\\u202F]+", " ").replaceAll(" +([,.;:!?])", "$1")
                .replaceAll("([.;:!?]),+", "$1").replaceAll(",{2,}", ",").replaceAll("(?m)^[ ,;:]+", "").trim();
        return t;
    }

    /** ¿Queda algo que pronunciar? Evita llamar al modelo con texto vacío. */
    public static boolean hasSpeech(String t) {
        for (int i = 0; i < t.length(); i++) if (Character.isLetterOrDigit(t.charAt(i))) return true;
        return false;
    }
}
