import com.k2fsa.sherpa.onnx.tts.engine.SpanishNormalizer;
public class SpanishNormalizerTest {
    static int bad = 0, n = 0;
    static void t(String in, String want) {
        n++; String got = SpanishNormalizer.normalize(in);
        if (!got.equals(want)) { bad++; System.out.println("ENTRA:  " + in + "\nESPERA: " + want + "\nSALE:   " + got + "\n"); }
    }
    public static void main(String[] a) {
        t("El curso empieza el 24 de diciembre de 2026 y cuesta 350 euros.", "El curso empieza el veinticuatro de diciembre de dos mil veintiséis y cuesta trescientos cincuenta euros.");
        t("Asistió el 85 % del profesorado", "Asistió el ochenta y cinco por ciento del profesorado");
        t("Son 1.234.567 habitantes", "Son un millón doscientos treinta y cuatro mil quinientos sesenta y siete habitantes");
        t("Cuesta 3,50 €.", "Cuesta tres euros con cincuenta céntimos.");
        t("1 € o 21 €", "un euro o veintiún euros");
        t("1.000.000 €", "un millón de euros");
        t("Tiene 21 páginas y 200 personas", "Tiene veintiuna páginas y doscientas personas");
        t("Hay 31 libros y 500 días", "Hay treinta y un libros y quinientos días");
        t("Tengo 1 libro y 1 hora", "Tengo un libro y una hora");
        t("El capítulo 1 trata de eso", "El capítulo uno trata de eso");
        t("A las 10:30 h y a las 21:00.", "A las diez y treinta y a las veintiuna.");
        t("De 9:00-14:15", "De nueve a catorce y quince");
        t("El 24/12/2026", "El veinticuatro de diciembre de dos mil veintiséis");
        t("curso 2026-27", "curso dos mil veintiséis, veintisiete");
        t("curso 2026/2027", "curso dos mil veintiséis, dos mil veintisiete");
        t("2026-12-24", "veinticuatro de diciembre de dos mil veintiséis");
        t("el siglo XXI y el siglo V", "el siglo veintiuno y el siglo cinco");
        t("Felipe VI, Isabel II y Alfonso XIII", "Felipe sexto, Isabel segunda y Alfonso trece");
        t("Carlos I y Carlos V", "Carlos primero y Carlos quinto");
        t("II Jornadas y III Congreso", "segundas Jornadas y tercer Congreso");
        t("la II Guerra Mundial", "la segunda Guerra Mundial");
        t("Vitamina C, un CD y un PDF", "Vitamina C, un ce de y un pe de efe");
        t("1.º de ESO, 2ª planta, 3.er curso, 1º curso", "primero de ESO, segunda planta, tercer curso, primer curso");
        t("El Sr. García y la Dra. Ruiz", "El señor García y la doctora Ruiz");
        t("D. Luis y Dña. Ana", "don Luis y doña Ana");
        t("libros, revistas, etc. Después fuimos", "libros, revistas, etcétera. Después fuimos");
        t("libros, etc., y más", "libros, etcétera, y más");
        t("Véase la pág. 35 y el art. 12", "Véase la página treinta y cinco y el artículo doce");
        t("en EE. UU. viven", "en Estados Unidos viven");
        t("en el 44 a. C.", "en el cuarenta y cuatro antes de Cristo.");
        t("el n.º 7", "el número siete");
        t("Llama al 983 123 456", "Llama al novecientos ochenta y tres, ciento veintitrés, cuatrocientos cincuenta y seis");
        t("Entre 10-15 alumnos", "Entre diez a quince alumnos");
        t("120 km/h, 5 kg y 2,5 l", "ciento veinte kilómetros por hora, cinco kilos y dos coma cinco litros");
        t("Hace -5 ºC", "Hace menos cinco grados");
        t("0,05 y 3.5", "cero coma cero cinco y tres punto cinco");
        t("versión 1.12.3", "versión uno punto doce punto tres");
        t("el agente 007", "el agente cero cero siete");
        t("¿Cuántos? —dijo él— «nadie»", "Cuántos?, dijo él, nadie".replace("?,", "?"));
        t("TIC2 y 3D", "TIC dos y tres D");
        t("www.educa.jcyl.es", "educa punto jcyl punto es");
        t("1/2 y 3/4", "un medio y tres cuartos");
        t("El niño comio\u0301", "El niño comió");
        t("100 y 101 y 1000 y 1100 y 2001 y 21000 y 0", "cien y ciento uno y mil y mil cien y dos mil uno y veintiún mil y cero");
        t("Año 2026.", "Año dos mil veintiséis.");
        t("Terminó en 1998. Luego", "Terminó en mil novecientos noventa y ocho. Luego");
        t("***", "");
        t("3 millones de euros", "tres millones de euros");
        t("Eso es normal, sin nada raro.", "Eso es normal, sin nada raro.");
        t("Proyecto Erasmus+ del centro", "Proyecto Erasmus plus del centro");
        t("Apartado 3.2 del plan", "Apartado tres punto dos del plan");
        t("La página 1 dice", "La página uno dice");
        t("Son las 8:05 h.", "Son las ocho y cinco.");
        t("Mi casa. MI CASA. EL MIL", "Mi casa. MI CASA. EL MIL");
        t("El 1 de enero", "El uno de enero");
        t("50 % de 1.500 kg", "cincuenta por ciento de mil quinientos kilos");
        t("La Sra. López.\nEl Dr.", "La señora López.\nEl doctor.");
        t("El CFIE de Valladolid y los CFIE, CFIEs.", "El Cefie de Valladolid y los Cefie, Cefies.");
        System.out.println(n - bad + " de " + n + " correctas"); if (bad > 0) System.exit(1);
    }
}
