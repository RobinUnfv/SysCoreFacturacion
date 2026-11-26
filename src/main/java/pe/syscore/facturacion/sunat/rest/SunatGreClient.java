package pe.syscore.facturacion.sunat.rest;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Base64;
import org.springframework.stereotype.Component;
import pe.syscore.facturacion.config.SunatProperties;
import pe.syscore.facturacion.util.Hash;

/**
 * API REST de la GRE:
 * POST {api}/contribuyente/gem/comprobantes/{RUC-09-SERIE-NUMERO} -> numTicket;
 * GET  {api}/contribuyente/gem/comprobantes/envios/{ticket} -> codRespuesta, arcCdr.
 */
@Component
public class SunatGreClient {

    /** codRespuesta: 0 procesado, 98 en proceso, 99 procesado con error. */
    public record EstadoGre(String codRespuesta, String numError, String desError, byte[] cdrZip) {
        public boolean enProceso() {
            return "98".equals(codRespuesta);
        }
    }

    private final HttpClient http;
    private final SunatProperties sunat;
    private final SunatTokenService tokens;
    private final ObjectMapper json = new ObjectMapper();

    public SunatGreClient(HttpClient http, SunatProperties sunat, SunatTokenService tokens) {
        this.http = http;
        this.sunat = sunat;
        this.tokens = tokens;
    }

    public String enviar(String idExterno, String nombreZip, byte[] zip) throws GreApiException {
        ObjectNode archivo = json.createObjectNode();
        archivo.put("nomArchivo", nombreZip);
        archivo.put("arcGreZip", Base64.getEncoder().encodeToString(zip));
        archivo.put("hashZip", Hash.sha256Hex(zip));
        ObjectNode cuerpo = json.createObjectNode();
        cuerpo.set("archivo", archivo);
        String url = sunat.gre().urlApi() + "/contribuyente/gem/comprobantes/" + idExterno;
        HttpResponse<String> r = conToken("POST", url, cuerpo.toString());
        if (r.statusCode() != 200 && r.statusCode() != 201) {
            throw error("SUNAT no acepto el envio de " + idExterno, r);
        }
        String ticket = leer(r).path("numTicket").asText(null);
        if (ticket == null) {
            throw new GreApiException("Respuesta sin numTicket", r.statusCode(), "TICKET", false, null);
        }
        return ticket;
    }

    public EstadoGre consultar(String ticket) throws GreApiException {
        String url = sunat.gre().urlApi() + "/contribuyente/gem/comprobantes/envios/" + ticket;
        HttpResponse<String> r = conToken("GET", url, null);
        if (r.statusCode() != 200) {
            throw error("Error al consultar el ticket " + ticket, r);
        }
        JsonNode n = leer(r);
        String cdr64 = n.path("arcCdr").asText(null);
        return new EstadoGre(n.path("codRespuesta").asText(""),
                n.path("error").path("numError").asText(null),
                n.path("error").path("desError").asText(null),
                cdr64 == null || cdr64.isBlank() ? null : Base64.getMimeDecoder().decode(cdr64));
    }

    private HttpResponse<String> conToken(String metodo, String url, String cuerpo) throws GreApiException {
        HttpResponse<String> r = llamar(metodo, url, cuerpo, tokens.token());
        if (r.statusCode() == 401) {
            tokens.invalidar();
            r = llamar(metodo, url, cuerpo, tokens.token());
        }
        return r;
    }

    private HttpResponse<String> llamar(String metodo, String url, String cuerpo, String token) throws GreApiException {
        HttpRequest.Builder b = HttpRequest.newBuilder(URI.create(url))
                .timeout(Duration.ofMillis(sunat.timeoutLecturaMs()))
                .header("Accept", "application/json")
                .header("Authorization", "Bearer " + token);
        if (cuerpo == null) {
            b.GET();
        } else {
            b.header("Content-Type", "application/json").method(metodo, HttpRequest.BodyPublishers.ofString(cuerpo));
        }
        try {
            return http.send(b.build(), HttpResponse.BodyHandlers.ofString());
        } catch (IOException e) {
            throw new GreApiException("Sin comunicacion con la API GRE: " + e.getMessage(), 0, "IO", false, e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new GreApiException("Interrumpido", 0, "IO", false, e);
        }
    }

    private JsonNode leer(HttpResponse<String> r) throws GreApiException {
        try {
            return json.readTree(r.body());
        } catch (IOException e) {
            throw new GreApiException("Respuesta no JSON (HTTP " + r.statusCode() + ")", r.statusCode(), "JSON", false, e);
        }
    }

    /** Traduce {cod, msg, errors:[{codError, desError}]} a una excepcion. 400 y 422 son errores de datos. */
    private GreApiException error(String contexto, HttpResponse<String> r) {
        String codigo = String.valueOf(r.statusCode());
        StringBuilder msg = new StringBuilder(contexto).append(" [HTTP ").append(r.statusCode()).append("]");
        try {
            JsonNode n = json.readTree(r.body());
            String m = n.path("msg").asText(null);
            if (m != null) {
                msg.append(": ").append(m);
            }
            for (JsonNode e : n.path("errors")) {
                String ce = e.path("codError").asText(null);
                if (ce != null && codigo.equals(String.valueOf(r.statusCode()))) {
                    codigo = ce;
                }
                msg.append(" | ").append(ce).append(" - ").append(e.path("desError").asText(""));
            }
        } catch (IOException ignore) {
            if (r.body() != null && !r.body().isBlank()) {
                msg.append(": ").append(r.body(), 0, Math.min(300, r.body().length()));
            }
        }
        boolean datos = r.statusCode() == 400 || r.statusCode() == 422;
        return new GreApiException(msg.toString(), r.statusCode(), codigo, datos, null);
    }
}
