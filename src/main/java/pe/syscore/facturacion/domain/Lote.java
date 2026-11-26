package pe.syscore.facturacion.domain;

import java.time.LocalDate;
import java.util.List;

/** Lote RA o RC: RA-20261124-1, con su fecha de referencia (emision) y las anulaciones. */
public record Lote(TipoDocumento tipo, String noCia, LocalDate fechaGeneracion, LocalDate fechaEmision,
                   int correlativo, List<Anulacion> anulaciones) {

    /** RA-20261124-1 o RC-20261124-1 */
    public String id() {
        return tipo.codigoSunat() + "-" + pe.syscore.facturacion.util.FechasSunat.compacta(fechaGeneracion) + "-" + correlativo;
    }
}
