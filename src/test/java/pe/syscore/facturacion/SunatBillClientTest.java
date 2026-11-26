package pe.syscore.facturacion;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Base64;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import pe.syscore.facturacion.archivo.ZipUtil;
import pe.syscore.facturacion.domain.ResultadoCdr;
import pe.syscore.facturacion.sunat.cdr.CdrParser;
import pe.syscore.facturacion.sunat.soap.SunatBillClient;
import pe.syscore.facturacion.sunat.soap.SunatSoapException;

/** billService simulado con el servidor HTTP del JDK. */
class SunatBillClientTest {

    static final String CDR_XML = "<?xml version=\"1.0\" encoding=\"UTF-8\"?>"
            + "<ar:ApplicationResponse xmlns:ar=\"urn:oasis:names:specification:ubl:schema:xsd:ApplicationResponse-2\""
            + " xmlns:cac=\"urn:oasis:names:specification:ubl:schema:xsd:CommonAggregateComponents-2\""
            + " xmlns:cbc=\"urn:oasis:names:specification:ubl:schema:xsd:CommonBasicComponents-2\">"
            + "<cbc:ResponseDate>2026-11-24</cbc:ResponseDate>"
            + "<cbc:Note>4252 - El dato ingresado como atributo @listName es incorrecto</cbc:Note>"
            + "<cac:DocumentResponse><cac:Response><cbc:ReferenceID>F001-123</cbc:ReferenceID>"
            + "<cbc:ResponseCode>0</cbc:ResponseCode><cbc:Description>La Factura numero F001-123, ha sido aceptada</cbc:Description>"
            + "</cac:Response></cac:DocumentResponse></ar:ApplicationResponse>";

    private static String responder(String cuerpo) {
        return "<soap-env:Envelope xmlns:soap-env=\"http://schemas.xmlsoap.org/soap/envelope/\"><soap-env:Body>"
                + cuerpo + "</soap-env:Body></soap-env:Envelope>";
    }

    private static HttpServer servidor(String respuesta, int status, AtomicReference<String> recibido) throws Exception {
        HttpServer s = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        s.createContext("/billService", ex -> {
            recibido.set(new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            byte[] b = respuesta.getBytes(StandardCharsets.UTF_8);
            ex.getResponseHeaders().add("Content-Type", "text/xml");
            ex.sendResponseHeaders(status, b.length);
            ex.getResponseBody().write(b);
            ex.close();
        });
        s.start();
        return s;
    }

    private static SunatBillClient cliente(HttpServer s) {
        return new SunatBillClient(HttpClient.newHttpClient(),
                "http://127.0.0.1:" + s.getAddress().getPort() + "/billService",
                "20123456789MODDATOS", "clave&<secreta>", Duration.ofSeconds(5));
    }

    @Test
    void sendBillDevuelveCdrAceptadoConObservacion() throws Exception {
        byte[] cdrZip = ZipUtil.comprimir("R-20123456789-01-F001-123.xml", CDR_XML.getBytes(StandardCharsets.UTF_8));
        AtomicReference<String> req = new AtomicReference<>();
        HttpServer s = servidor(responder("<br:sendBillResponse xmlns:br=\"http://service.sunat.gob.pe\"><applicationResponse>"
                + Base64.getEncoder().encodeToString(cdrZip) + "</applicationResponse></br:sendBillResponse>"), 200, req);
        try {
            byte[] r = cliente(s).sendBill("20123456789-01-F001-123.zip", new byte[]{1, 2, 3});
            ResultadoCdr cdr = CdrParser.leerZip("R-x.zip", r);
            assertEquals("0", cdr.codigo());
            assertEquals(1, cdr.observaciones().size());
            assertTrue(req.get().contains("<wsse:Username>20123456789MODDATOS</wsse:Username>"));
            assertTrue(req.get().contains("clave&amp;&lt;secreta&gt;"), "la clave debe ir escapada en el XML");
            assertTrue(req.get().contains("<fileName>20123456789-01-F001-123.zip</fileName>"));
        } finally {
            s.stop(0);
        }
    }

    @Test
    void soapFaultConCodigoDeRechazo() throws Exception {
        HttpServer s = servidor(responder("<soap-env:Fault><faultcode>soap-env:Client.2335</faultcode>"
                + "<faultstring>El documento electronico ingresado ha sido alterado</faultstring></soap-env:Fault>"),
                500, new AtomicReference<>());
        try {
            SunatSoapException e = assertThrows(SunatSoapException.class, () -> cliente(s).sendBill("a.zip", new byte[]{1}));
            assertEquals("2335", e.codigo());
            assertFalse(e.comunicacion(), "un Fault con codigo no es error de comunicacion");
        } finally {
            s.stop(0);
        }
    }

    @Test
    void getStatusEnProceso() throws Exception {
        HttpServer s = servidor(responder("<br:getStatusResponse xmlns:br=\"http://service.sunat.gob.pe\"><status>"
                + "<statusCode>98</statusCode></status></br:getStatusResponse>"), 200, new AtomicReference<>());
        try {
            SunatBillClient.EstadoTicket t = cliente(s).getStatus("1772037294208");
            assertTrue(t.enProceso());
        } finally {
            s.stop(0);
        }
    }

    @Test
    void sinServidorEsErrorDeComunicacion() {
        SunatBillClient c = new SunatBillClient(HttpClient.newHttpClient(), "http://127.0.0.1:1/billService",
                "u", "c", Duration.ofSeconds(2));
        SunatSoapException e = assertThrows(SunatSoapException.class, () -> c.sendSummary("a.zip", new byte[]{1}));
        assertTrue(e.comunicacion());
        assertEquals("IO", e.codigo());
    }
}
