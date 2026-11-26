package pe.syscore.facturacion.domain;

import java.math.BigDecimal;

/** Linea de FACTU.ARFAGL. */
public record LineaGuia(int consecutivo, String codigoProducto, String descripcion, String unidad,
                        BigDecimal cantidad, String codigoProductoSunat) {
}
