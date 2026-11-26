package pe.syscore.facturacion.domain;

/**
 * Tipos de documento que maneja v2.
 * codigoInterno: valor en FACTU.ARFAFE.TIPO_DOC / tablas de lote; codigoSunat: Cat. 01.
 */
public enum TipoDocumento {
    FACTURA("F", "01"),
    BOLETA("B", "03"),
    NOTA_CREDITO("NC", "07"),
    GUIA("G", "09"),
    COMUNICACION_BAJA("RA", "RA"),
    RESUMEN_DIARIO("RC", "RC");

    private final String codigoInterno;
    private final String codigoSunat;

    TipoDocumento(String codigoInterno, String codigoSunat) {
        this.codigoInterno = codigoInterno;
        this.codigoSunat = codigoSunat;
    }

    public String codigoInterno() {
        return codigoInterno;
    }

    public String codigoSunat() {
        return codigoSunat;
    }

    /** ARFAFE.TIPO_DOC -> tipo. Acepta 'C' y 'NC' para nota de credito (v1 usaba ambos). */
    public static TipoDocumento desdeArfafe(String tipoDoc) {
        String t = tipoDoc == null ? "" : tipoDoc.trim().toUpperCase();
        return switch (t) {
            case "F" -> FACTURA;
            case "B" -> BOLETA;
            case "NC", "C" -> NOTA_CREDITO;
            default -> throw new IllegalArgumentException("Tipo de documento no soportado por v2: " + tipoDoc);
        };
    }

    /** Cat. 01 -> tipo (referencias de NC). */
    public static TipoDocumento desdeSunat(String codigo) {
        return switch (codigo) {
            case "01" -> FACTURA;
            case "03" -> BOLETA;
            case "07" -> NOTA_CREDITO;
            case "09" -> GUIA;
            default -> throw new IllegalArgumentException("Codigo SUNAT no soportado: " + codigo);
        };
    }
}
