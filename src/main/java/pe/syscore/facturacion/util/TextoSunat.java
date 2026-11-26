package pe.syscore.facturacion.util;

import java.util.regex.Pattern;

/** Limpieza de textos para los XML de SUNAT. */
public final class TextoSunat {

    /** Caracteres de control que invalidan el XML. */
    private static final Pattern CONTROL = Pattern.compile("[\\x00-\\x08\\x0B\\x0C\\x0E-\\x1F\\x7F]");
    private static final Pattern ESPACIOS = Pattern.compile("\\s+");

    private TextoSunat() {
    }

    public static boolean vacio(String s) {
        return s == null || s.isBlank();
    }

    public static String nvl(String s) {
        return s == null ? "" : s.trim();
    }

    /** Quita caracteres de control y espacios repetidos. */
    public static String limpiar(String s) {
        if (s == null) {
            return "";
        }
        String t = CONTROL.matcher(s).replaceAll(" ");
        return ESPACIOS.matcher(t).replaceAll(" ").trim();
    }

    public static String cortar(String s, int max) {
        String t = limpiar(s);
        return t.length() <= max ? t : t.substring(0, max).trim();
    }

    /** "F0010000123" -> "F001-123"; "T00100000015" -> "T001-15"; ya formateado se respeta. */
    public static String serieNumero(String noDocumento) {
        String n = nvl(noDocumento).replace(" ", "");
        if (n.contains("-")) {
            String[] p = n.split("-", 2);
            return p[0] + "-" + sinCeros(p[1]);
        }
        if (n.length() <= 4) {
            return n;
        }
        return n.substring(0, 4) + "-" + sinCeros(n.substring(4));
    }

    public static String serie(String noDocumento) {
        return serieNumero(noDocumento).split("-", 2)[0];
    }

    public static String numero(String noDocumento) {
        String[] p = serieNumero(noDocumento).split("-", 2);
        return p.length > 1 ? p[1] : "";
    }

    public static String sinCeros(String correlativo) {
        String c = nvl(correlativo);
        try {
            return String.valueOf(Long.parseLong(c));
        } catch (NumberFormatException e) {
            return c;
        }
    }

    /** Placa sin guiones ni espacios, en mayusculas. */
    public static String placa(String p) {
        return nvl(p).replace("-", "").replace(" ", "").toUpperCase();
    }
}
