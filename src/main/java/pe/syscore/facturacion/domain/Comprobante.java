package pe.syscore.facturacion.domain;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

/** Factura, boleta o nota de credito leida de FACTU.ARFAFE / ARFAFL / ARFCRED. */
public record Comprobante(
        String noCia,
        String tipoDocInterno,
        String noFactu,
        TipoDocumento tipo,
        LocalDate fechaEmision,
        LocalTime horaEmision,
        String moneda,
        String monedaInterna,
        Emisor emisor,
        Receptor receptor,
        BigDecimal gravadas,
        BigDecimal exoneradas,
        BigDecimal inafectas,
        BigDecimal gratuitas,
        BigDecimal igv,
        BigDecimal total,
        BigDecimal tasaIgv,
        String montoEnLetras,
        boolean credito,
        List<Cuota> cuotas,
        DocumentoReferencia referencia,
        String motivoNc,
        String sustentoNc,
        List<LineaComprobante> lineas) {

    /** F001-123 */
    public String serieNumero() {
        return pe.syscore.facturacion.util.TextoSunat.serieNumero(noFactu);
    }
}
