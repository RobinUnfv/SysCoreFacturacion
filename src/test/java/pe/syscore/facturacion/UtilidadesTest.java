package pe.syscore.facturacion;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import pe.syscore.facturacion.archivo.NombreArchivo;
import pe.syscore.facturacion.archivo.ZipUtil;
import pe.syscore.facturacion.domain.Lote;
import pe.syscore.facturacion.domain.ProceStatus;
import pe.syscore.facturacion.domain.TipoDocumento;
import pe.syscore.facturacion.sunat.CodigoRespuesta;
import pe.syscore.facturacion.util.Montos;
import pe.syscore.facturacion.util.TextoSunat;

class UtilidadesTest {

    @Test
    void serieNumeroSinCeros() {
        assertEquals("F001-123", TextoSunat.serieNumero("F0010000123"));
        assertEquals("T001-15", TextoSunat.serieNumero("T00100000015"));
        assertEquals("B001-7", TextoSunat.serieNumero("B001-0000007"));
    }

    @Test
    void nombresDeArchivo() {
        assertEquals("20123456789-01-F001-123", NombreArchivo.comprobante("20123456789", TipoDocumento.FACTURA, "F0010000123"));
        assertEquals("20123456789-09-T001-15", NombreArchivo.comprobante("20123456789", TipoDocumento.GUIA, "T00100000015"));
        Lote l = new Lote(TipoDocumento.COMUNICACION_BAJA, "01", LocalDate.of(2026, 11, 24), LocalDate.of(2026, 11, 20), 3, List.of());
        assertEquals("20123456789-RA-20261124-3", NombreArchivo.lote("20123456789", l));
    }

    @Test
    void clasificacionDeCodigos() {
        assertEquals(ProceStatus.E, CodigoRespuesta.clasificar("0", false));
        assertEquals(ProceStatus.O, CodigoRespuesta.clasificar("0", true));
        assertEquals(ProceStatus.X, CodigoRespuesta.clasificar("0109", false));
        assertEquals(ProceStatus.M, CodigoRespuesta.clasificar("1033", false));
        assertEquals(ProceStatus.T, CodigoRespuesta.clasificar("2335", false));
        assertEquals(ProceStatus.O, CodigoRespuesta.clasificar("4252", false));
        assertEquals(ProceStatus.X, CodigoRespuesta.clasificar("abc", false));
    }

    @Test
    void montos() {
        assertEquals("10", Montos.cantidad(new BigDecimal("10.000")));
        assertEquals("2.5", Montos.cantidad(new BigDecimal("2.500")));
        assertEquals("59.00", Montos.unitario(new BigDecimal("59")));
        assertEquals("1.1234567", Montos.unitario(new BigDecimal("1.12345670")));
        assertEquals("100.01", Montos.importe(new BigDecimal("100.005")));
    }

    @Test
    void zipIdaYVuelta() {
        byte[] zip = ZipUtil.comprimir("a.xml", "<a/>".getBytes(StandardCharsets.UTF_8));
        Map<String, byte[]> m = ZipUtil.descomprimir(zip);
        assertEquals("<a/>", new String(m.get("a.xml"), StandardCharsets.UTF_8));
        assertTrue(m.size() == 1);
    }
}
