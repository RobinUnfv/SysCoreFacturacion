package pe.syscore.facturacion.domain;

import java.math.BigDecimal;

/**
 * Linea de FACTU.ARFAFL.
 *
 * @param valorUnitario   valor unitario sin IGV (ARFAFL.PRECIO_UNIT)
 * @param precioUnitario  precio unitario con IGV (ARFAFL.PREC_IGV o calculado con la tasa de ARCGIV)
 * @param valorVenta      valor de venta de la linea sin IGV (ARFAFL.TOTAL)
 * @param igv             IGV de la linea (ARFAFL.IMP_IGV)
 * @param afectacion      Cat. 07 (10 gravado, 20 exonerado, 30 inafecto, 11-17/21/31-37 gratuitos)
 */
public record LineaComprobante(
        int orden,
        String codigoProducto,
        String descripcion,
        String unidad,
        BigDecimal cantidad,
        BigDecimal valorUnitario,
        BigDecimal precioUnitario,
        BigDecimal valorVenta,
        BigDecimal igv,
        String afectacion) {

    public boolean gratuita() {
        return switch (afectacion) {
            case "11", "12", "13", "14", "15", "16", "17", "21", "31", "32", "33", "34", "35", "36", "37" -> true;
            default -> false;
        };
    }

    /** Cat. 05: 1000 IGV, 9997 exonerado, 9998 inafecto, 9996 gratuito, 9995 exportacion. */
    public String codigoTributo() {
        if (gratuita()) {
            return "9996";
        }
        return switch (afectacion.substring(0, 1)) {
            case "2" -> "9997";
            case "3" -> "9998";
            case "4" -> "9995";
            default -> "1000";
        };
    }
}
