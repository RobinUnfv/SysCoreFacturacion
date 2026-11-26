package pe.syscore.facturacion.domain;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * Fila de FACTU.COMUNICACION_BAJA con los datos del comprobante anulado que
 * necesita el RA o el RC.
 */
public record Anulacion(
        String noCia,
        String noFactu,
        String tipoDocInterno,
        TipoDocumento tipo,
        LocalDate fechaEmision,
        String motivo,
        String estadoComprobante,
        // datos del comprobante para el RC (boletas y NC de serie B)
        String clienteTipoDoc,
        String clienteNumero,
        String moneda,
        BigDecimal gravadas,
        BigDecimal exoneradas,
        BigDecimal inafectas,
        BigDecimal gratuitas,
        BigDecimal igv,
        BigDecimal total,
        DocumentoReferencia referencia) {

    public String serieNumero() {
        return pe.syscore.facturacion.util.TextoSunat.serieNumero(noFactu);
    }
}
