package pe.syscore.facturacion.domain;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

/** Guia de remision remitente (FACTU.ARFAGE + ARFAGL). */
public record GuiaRemision(
        String noCia,
        String noGuia,
        LocalDate fechaEmision,
        LocalTime horaEmision,
        Emisor emisor,
        Receptor destinatario,
        Receptor comprador,
        Receptor tercero,
        String motivoTraslado,
        String descMotivo,
        LocalDate fechaInicioTraslado,
        BigDecimal pesoBruto,
        String unidadPeso,
        Integer nroBultos,
        Transporte transporte,
        String partidaUbigeo,
        String partidaDireccion,
        String partidaCodEstab,
        String llegadaUbigeo,
        String llegadaDireccion,
        String llegadaCodEstab,
        String tipoDocRelacionado,
        String docRelacionado,
        String observaciones,
        int intentos,
        List<LineaGuia> lineas) {

    /** T001-15 */
    public String serieNumero() {
        return pe.syscore.facturacion.util.TextoSunat.serieNumero(noGuia);
    }
}
