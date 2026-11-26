package pe.syscore.facturacion.archivo;

import pe.syscore.facturacion.domain.Lote;
import pe.syscore.facturacion.domain.TipoDocumento;
import pe.syscore.facturacion.util.TextoSunat;

/**
 * Nombres de archivo de SUNAT (sin ceros a la izquierda en el correlativo):
 * 20123456789-01-F001-123, 20123456789-RA-20261124-1, 20123456789-09-T001-15.
 */
public final class NombreArchivo {

    private NombreArchivo() {
    }

    public static String comprobante(String ruc, TipoDocumento tipo, String noDocumento) {
        return ruc + "-" + tipo.codigoSunat() + "-" + TextoSunat.serieNumero(noDocumento);
    }

    public static String lote(String ruc, Lote lote) {
        return ruc + "-" + lote.id();
    }
}
