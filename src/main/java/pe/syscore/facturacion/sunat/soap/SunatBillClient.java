package pe.syscore.facturacion.sunat.soap;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Base64;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;
import pe.syscore.facturacion.config.SunatProperties;
import pe.syscore.facturacion.ubl.XmlSerializer;

/**
 * Cliente del servicio SOAP billService de SUNAT (sendBill, sendSummary,
 * getStatus) con WS-Security UsernameToken.
 *
 * Se arma el sobre SOAP directamente con java.net.http en lugar de generar
 * stubs JAX-WS: son tres operaciones con dos parametros, no hace falta el
 * WSDL en el build ni jaxws-rt en tiempo de ejecucion (JEP 320), y el log
 * nunca contiene la clave SOL.
 */
@Component
public class SunatBillClient {

    private static final Logger log = LoggerFactory.getLogger(SunatBillClient.class);
    private static final Pattern CODIGO = Pattern.compile("(\\d{3,4})");

    /** Respuesta de getStatus: 0 procesado, 98 en proceso, 99 procesado con errores. */
    public record EstadoTicket(String statusCode, byte[] cdrZip) {
        public boolean enProceso() {
            return "98".equals(statusCode);
        }
    }

    private final HttpClient http;
    private final String url;
    private final String usuario;
    private final String clave;
    private final Duration timeout;

    @org.springframework.beans.factory.annotation.Autowired
    public SunatBillClient(HttpClient http, SunatProperties sunat) {
        this(http, sunat.urlBill(), sunat.sol().usuario(), sunat.sol().clave(), Duration.ofMillis(sunat.timeoutLecturaMs()));
    }

    public SunatBillClient(HttpClient http, String url, String usuario, String clave, Duration timeout) {
        this.http = http;
        this.url = url;
        this.usuario = usuario;
        this.clave = clave;
        this.timeout = timeout;
    }

    /** Envia un comprobante; devuelve el ZIP del CDR (applicationResponse). */
    public byte[] sendBill(String nombreZip, byte[] zip) throws SunatSoapException {
        String cuerpo = "<ser:sendBill><fileName>" + nombreZip + "</fileName><contentFile>"
                + Base64.getEncoder().encodeToString(zip) + "</contentFile></ser:sendBill>";
        Document r = llamar("sendBill", cuerpo);
        String b64 = texto(r, "applicationResponse");
        if (b64 == null || b64.isBlank()) {
            throw new SunatSoapException("CDR", "SUNAT no devolvio el CDR de " + nombreZip, true, null);
        }
        return Base64.getMimeDecoder().decode(b64);
    }

    /** Envia un RA o RC; devuelve el ticket. */
    public String sendSummary(String nombreZip, byte[] zip) throws SunatSoapException {
        String cuerpo = "<ser:sendSummary><fileName>" + nombreZip + "</fileName><contentFile>"
                + Base64.getEncoder().encodeToString(zip) + "</contentFile></ser:sendSummary>";
        Document r = llamar("sendSummary", cuerpo);
        String ticket = texto(r, "ticket");
        if (ticket == null || ticket.isBlank()) {
            throw new SunatSoapException("TICKET", "SUNAT no devolvio ticket para " + nombreZip, true, null);
        }
        return ticket.trim();
    }

    public EstadoTicket getStatus(String ticket) throws SunatSoapException {
        Document r = llamar("getStatus", "<ser:getStatus><ticket>" + ticket + "</ticket></ser:getStatus>");
        String codigo = texto(r, "statusCode");
        String content = texto(r, "content");
        byte[] cdr = content == null || content.isBlank() ? null : Base64.getMimeDecoder().decode(content);
        return new EstadoTicket(codigo == null ? "" : codigo.trim(), cdr);
    }

    // ------------------------------------------------------------------ SOAP

    private Document llamar(String operacion, String cuerpoOperacion) throws SunatSoapException {
        String sobre = "<soapenv:Envelope xmlns:soapenv=\"http://schemas.xmlsoap.org/soap/envelope/\""
                + " xmlns:ser=\"http://service.sunat.gob.pe\""
                + " xmlns:wsse=\"http://docs.oasis-open.org/wss/2004/01/oasis-200401-wss-wssecurity-secext-1.0.xsd\">"
                + "<soapenv:Header><wsse:Security><wsse:UsernameToken>"
                + "<wsse:Username>" + xml(usuario) + "</wsse:Username>"
                + "<wsse:Password Type=\"http://docs.oasis-open.org/wss/2004/01/oasis-200401-wss-username-token-profile-1.0#PasswordText\">"
                + xml(clave) + "</wsse:Password>"
                + "</wsse:UsernameToken></wsse:Security></soapenv:Header>"
                + "<soapenv:Body>" + cuerpoOperacion + "</soapenv:Body></soapenv:Envelope>";
        HttpRequest req = HttpRequest.newBuilder(URI.create(url))
                .timeout(timeout)
                .header("Content-Type", "text/xml; charset=UTF-8")
                .header("SOAPAction", "urn:" + operacion)
                .POST(HttpRequest.BodyPublishers.ofString(sobre, StandardCharsets.UTF_8))
                .build();
        HttpResponse<byte[]> resp;
        long t0 = System.currentTimeMillis();
        try {
            resp = http.send(req, HttpResponse.BodyHandlers.ofByteArray());
        } catch (IOException e) {
            throw new SunatSoapException("IO", "Sin comunicacion con SUNAT (" + operacion + "): " + e.getMessage(), true, e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new SunatSoapException("IO", "Envio interrumpido", true, e);
        }
        log.debug("SUNAT {} HTTP {} en {} ms", operacion, resp.statusCode(), System.currentTimeMillis() - t0);
        Document d;
        try {
            d = XmlSerializer.leer(resp.body());
        } catch (IllegalStateException e) {
            throw new SunatSoapException("HTTP", "Respuesta no valida de SUNAT (HTTP " + resp.statusCode() + ")",
                    true, e);
        }
        NodeList faults = d.getElementsByTagNameNS("*", "Fault");
        if (faults.getLength() > 0) {
            Element f = (Element) faults.item(0);
            String faultCode = hijo(f, "faultcode");
            String faultString = hijo(f, "faultstring");
            String codigo = extraerCodigo(faultCode, faultString);
            throw new SunatSoapException(codigo, (codigo == null ? "" : codigo + " - ")
                    + (faultString == null ? "Error SOAP" : faultString.trim()),
                    resp.statusCode() >= 500 && codigo == null, null);
        }
        if (resp.statusCode() >= 400) {
            throw new SunatSoapException("HTTP", "SUNAT respondio HTTP " + resp.statusCode(), true, null);
        }
        return d;
    }

    /** "soap-env:Client.0306" o faultstring "0306" -> "0306". */
    static String extraerCodigo(String faultCode, String faultString) {
        for (String s : new String[]{faultCode, faultString}) {
            if (s == null) {
                continue;
            }
            String t = s.trim();
            int punto = t.lastIndexOf('.');
            String candidato = punto >= 0 ? t.substring(punto + 1) : t;
            Matcher m = CODIGO.matcher(candidato);
            if (m.find() && m.start() == 0) {
                return m.group(1);
            }
        }
        return null;
    }

    private static String hijo(Element padre, String nombre) {
        NodeList nl = padre.getElementsByTagNameNS("*", nombre);
        if (nl.getLength() == 0) {
            nl = padre.getElementsByTagName(nombre);
        }
        return nl.getLength() == 0 ? null : nl.item(0).getTextContent();
    }

    private static String texto(Document d, String nombre) {
        NodeList nl = d.getElementsByTagNameNS("*", nombre);
        if (nl.getLength() == 0) {
            nl = d.getElementsByTagName(nombre);
        }
        return nl.getLength() == 0 ? null : nl.item(0).getTextContent();
    }

    private static String xml(String s) {
        return s == null ? "" : s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
                .replace("\"", "&quot;");
    }
}
