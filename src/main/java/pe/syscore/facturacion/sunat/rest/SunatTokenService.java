package pe.syscore.facturacion.sunat.rest;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import org.springframework.stereotype.Component;
import pe.syscore.facturacion.config.SunatProperties;

/** Token OAuth2 de la API GRE, en cache hasta 60 s antes de vencer. */
@Component
public class SunatTokenService {

    private final HttpClient http;
    private final SunatProperties sunat;
    private final ObjectMapper json = new ObjectMapper();
    private String token;
    private long vence;

    public SunatTokenService(HttpClient http, SunatProperties sunat) {
        this.http = http;
        this.sunat = sunat;
    }

    public synchronized String token() throws GreApiException {
        if (token != null && System.currentTimeMillis() < vence) {
            return token;
        }
        SunatProperties.Gre g = sunat.gre();
        if (g == null || g.clientId() == null || g.clientSecret() == null) {
            throw new GreApiException("Faltan SUNAT_GRE_CLIENT_ID / SUNAT_GRE_CLIENT_SECRET", 0, "CONFIG", false, null);
        }
        String cuerpo = "grant_type=password"
                + "&scope=" + enc(g.scope())
                + "&client_id=" + enc(g.clientId())
                + "&client_secret=" + enc(g.clientSecret())
                + "&username=" + enc(sunat.sol().usuario())
                + "&password=" + enc(sunat.sol().clave());
        HttpRequest req = HttpRequest.newBuilder(URI.create(g.urlTokenResuelta()))
                .timeout(Duration.ofMillis(sunat.timeoutLecturaMs()))
                .header("Content-Type", "application/x-www-form-urlencoded")
                .header("Accept", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(cuerpo))
                .build();
        try {
            HttpResponse<String> r = http.send(req, HttpResponse.BodyHandlers.ofString());
            if (r.statusCode() != 200) {
                throw new GreApiException("SUNAT no entrego el token (HTTP " + r.statusCode()
                        + "): revisar client_id, client_secret y usuario SOL", r.statusCode(), "TOKEN", false, null);
            }
            JsonNode n = json.readTree(r.body());
            String t = n.path("access_token").asText(null);
            if (t == null) {
                throw new GreApiException("Respuesta de token sin access_token", r.statusCode(), "TOKEN", false, null);
            }
            long exp = n.path("expires_in").asLong(3600);
            token = t;
            vence = System.currentTimeMillis() + Math.max(60, exp - 60) * 1000L;
            return token;
        } catch (IOException e) {
            throw new GreApiException("Sin comunicacion con el servicio de token: " + e.getMessage(), 0, "IO", false, e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new GreApiException("Interrumpido", 0, "IO", false, e);
        }
    }

    public synchronized void invalidar() {
        token = null;
        vence = 0;
    }

    private static String enc(String v) {
        return URLEncoder.encode(v == null ? "" : v, StandardCharsets.UTF_8);
    }
}
