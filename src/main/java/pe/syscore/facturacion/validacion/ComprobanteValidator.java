package pe.syscore.facturacion.validacion;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import pe.syscore.facturacion.domain.Comprobante;
import pe.syscore.facturacion.domain.Cuota;
import pe.syscore.facturacion.domain.LineaComprobante;
import pe.syscore.facturacion.domain.TipoDocumento;
import pe.syscore.facturacion.util.Montos;

/**
 * Reglas que se revisan antes de enviar. Si alguna falla, el comprobante
 * pasa a revision manual (M) con todos los motivos y no se envia: SUNAT lo
 * rechazaria y el numero quedaria inutilizado.
 */
public final class ComprobanteValidator {

    private static final BigDecimal TOLERANCIA_LINEA = BigDecimal.ONE;
    private static final BigDecimal TOLERANCIA_TOTAL = new BigDecimal("0.05");

    private ComprobanteValidator() {
    }

    public static List<String> validar(Comprobante c) {
        List<String> e = new ArrayList<>();
        if (c.tipo() == TipoDocumento.FACTURA && !"6".equals(c.receptor().tipoDocumento())) {
            e.add("La factura requiere un cliente con RUC");
        }
        if ("6".equals(c.receptor().tipoDocumento()) && !c.receptor().numeroDocumento().matches("\\d{11}")) {
            e.add("El RUC del cliente debe tener 11 digitos: " + c.receptor().numeroDocumento());
        }
        if (c.tipo() == TipoDocumento.NOTA_CREDITO) {
            if (c.referencia() == null) {
                e.add("La nota de credito no tiene documento de referencia");
            }
            if (c.motivoNc() == null) {
                e.add("La nota de credito no tiene MOTIVO_NC (catalogo 09)");
            }
        }
        java.util.Set<String> articulos = new java.util.HashSet<>();
        for (LineaComprobante l : c.lineas()) {
            if (l.codigoProducto() != null && !articulos.add(l.codigoProducto().trim())) {
                e.add("Linea " + l.orden() + ": el articulo " + l.codigoProducto().trim()
                        + " ya esta en otra linea del comprobante (NO_ARTI repetido)");
            }
        }
        BigDecimal sumaOnerosa = BigDecimal.ZERO;
        BigDecimal sumaIgv = BigDecimal.ZERO;
        for (LineaComprobante l : c.lineas()) {
            if (!Montos.positivo(l.cantidad())) {
                e.add("Linea " + l.orden() + ": cantidad debe ser mayor a cero");
            }
            if (!l.gratuita()) {
                BigDecimal calculado = l.cantidad().multiply(l.valorUnitario());
                if (!Montos.iguales(calculado, l.valorVenta(), TOLERANCIA_LINEA)) {
                    e.add("Linea " + l.orden() + ": cantidad x valor unitario (" + Montos.importe(calculado)
                            + ") no coincide con el valor de venta (" + Montos.importe(l.valorVenta()) + ")");
                }
                sumaOnerosa = sumaOnerosa.add(l.valorVenta());
                sumaIgv = sumaIgv.add(Montos.nvl(l.igv()));
            }
        }
        BigDecimal cabecera = c.gravadas().add(c.exoneradas()).add(c.inafectas());
        if (!Montos.iguales(sumaOnerosa, cabecera, TOLERANCIA_TOTAL)) {
            e.add("La suma de las lineas (" + Montos.importe(sumaOnerosa) + ") no coincide con gravadas + exoneradas + inafectas ("
                    + Montos.importe(cabecera) + "); revisar descuentos globales");
        }
        if (!Montos.iguales(sumaIgv, c.igv(), TOLERANCIA_TOTAL)) {
            e.add("La suma del IGV de las lineas (" + Montos.importe(sumaIgv) + ") no coincide con IMPUESTO ("
                    + Montos.importe(c.igv()) + ")");
        }
        if (!Montos.iguales(cabecera.add(c.igv()), c.total(), TOLERANCIA_TOTAL)) {
            e.add("Valor de venta + IGV (" + Montos.importe(cabecera.add(c.igv())) + ") no coincide con TOTAL ("
                    + Montos.importe(c.total()) + ")");
        }
        if (c.credito()) {
            BigDecimal suma = c.cuotas().stream().map(Cuota::monto).reduce(BigDecimal.ZERO, BigDecimal::add);
            if (suma.compareTo(c.total()) > 0) {
                e.add("La suma de las cuotas (" + Montos.importe(suma) + ") supera el total (" + Montos.importe(c.total()) + ")");
            }
            for (Cuota q : c.cuotas()) {
                if (q.vencimiento().isBefore(c.fechaEmision()) || q.vencimiento().isEqual(c.fechaEmision())) {
                    e.add("La cuota " + q.numero() + " vence el " + q.vencimiento() + ", antes o el mismo dia de la emision");
                }
            }
        }
        return e;
    }
}
