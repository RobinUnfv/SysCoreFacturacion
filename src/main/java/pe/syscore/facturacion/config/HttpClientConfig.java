package pe.syscore.facturacion.config;

import java.net.http.HttpClient;
import java.time.Duration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Un solo HttpClient (SOAP billService y API GRE). */
@Configuration
public class HttpClientConfig {

    @Bean
    public HttpClient httpClient(SunatProperties sunat) {
        return HttpClient.newBuilder()
                .connectTimeout(Duration.ofMillis(sunat.timeoutConexionMs()))
                .followRedirects(HttpClient.Redirect.NEVER)
                .version(HttpClient.Version.HTTP_1_1)
                .build();
    }
}
