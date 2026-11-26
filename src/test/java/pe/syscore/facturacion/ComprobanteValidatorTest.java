package pe.syscore.facturacion;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.Test;
import pe.syscore.facturacion.domain.Comprobante;
import pe.syscore.facturacion.domain.Receptor;
import pe.syscore.facturacion.validacion.ComprobanteValidator;
import pe.syscore.facturacion.validacion.GreValidator;

class ComprobanteValidatorTest {

    @Test
    void facturaCorrectaNoTieneErrores() {
        assertEquals(List.of(), ComprobanteValidator.validar(DatosPrueba.factura()));
    }

    @Test
    void facturaConDniYTotalDescuadrado() {
        Comprobante f = DatosPrueba.factura();
        Comprobante mal = new Comprobante(f.noCia(), f.tipoDocInterno(), f.noFactu(), f.tipo(), f.fechaEmision(),
                f.horaEmision(), f.moneda(), f.monedaInterna(), f.emisor(), new Receptor("1", "12345678", "PERSONA", null),
                f.gravadas(), f.exoneradas(), f.inafectas(), f.gratuitas(), f.igv(), new BigDecimal("180.00"), f.tasaIgv(),
                f.montoEnLetras(), f.credito(), f.cuotas(), null, null, null, f.lineas());
        List<String> e = ComprobanteValidator.validar(mal);
        assertTrue(e.stream().anyMatch(s -> s.contains("RUC")), e.toString());
        assertTrue(e.stream().anyMatch(s -> s.contains("TOTAL")), e.toString());
    }

    @Test
    void articuloRepetidoEsError() {
        Comprobante f = DatosPrueba.factura();
        var l1 = f.lineas().get(0);
        var l2 = f.lineas().get(1);
        var repetida = new pe.syscore.facturacion.domain.LineaComprobante(l2.orden(), l1.codigoProducto(), l2.descripcion(),
                l2.unidad(), l2.cantidad(), l2.valorUnitario(), l2.precioUnitario(), l2.valorVenta(), l2.igv(), l2.afectacion());
        Comprobante mal = new Comprobante(f.noCia(), f.tipoDocInterno(), f.noFactu(), f.tipo(), f.fechaEmision(),
                f.horaEmision(), f.moneda(), f.monedaInterna(), f.emisor(), f.receptor(),
                f.gravadas(), f.exoneradas(), f.inafectas(), f.gratuitas(), f.igv(), f.total(), f.tasaIgv(),
                f.montoEnLetras(), f.credito(), f.cuotas(), f.referencia(), f.motivoNc(), f.sustentoNc(), List.of(l1, repetida));
        List<String> e = ComprobanteValidator.validar(mal);
        assertTrue(e.stream().anyMatch(s -> s.contains("NO_ARTI")), e.toString());
    }

    @Test
    void guiaPrivadaCorrecta() {
        assertEquals(List.of(), GreValidator.validar(DatosPrueba.guia()));
    }
}
