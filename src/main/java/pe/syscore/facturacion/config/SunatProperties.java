package pe.syscore.facturacion.config;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

/**
 * Conexion con SUNAT (prefijo sunat). Las claves llegan por variables de
 * entorno (seccion 3.11 del documento); toString() no las muestra.
 */
@Validated
@ConfigurationProperties(prefix = "sunat")
public record SunatProperties(
        @DefaultValue("BETA")
        String ambiente,
        @Valid
        Sol sol,
        @Valid
        Certificado certificado,
        Gre gre,
        @DefaultValue("https://e-beta.sunat.gob.pe/ol-ti-itcpfegem-beta/billService") String urlBillBeta,
        @DefaultValue("https://e-factura.sunat.gob.pe/ol-ti-itcpfegem/billService") String urlBillProd,
        @DefaultValue("15000") int timeoutConexionMs,
        @DefaultValue("60000") int timeoutLecturaMs) {

    public boolean produccion() {
        return "PROD".equalsIgnoreCase(ambiente);
    }

    public String urlBill() {
        return produccion() ? urlBillProd : urlBillBeta;
    }

    /** Usuario secundario SOL: RUC + usuario (p. ej. 20123456789MODDATOS). */
    public record Sol(@NotBlank String usuario, @NotBlank String clave) {
        @Override
        public String toString() {
            return "Sol[usuario=" + usuario + ", clave=****]";
        }
    }

    public record Certificado(@NotBlank String ruta, @NotBlank String clave,
                              @DefaultValue("PKCS12") String tipo, String alias,
                              @DefaultValue("SHA256") String algoritmo) {
        @Override
        public String toString() {
            return "Certificado[ruta=" + ruta + ", tipo=" + tipo + ", alias=" + alias + ", clave=****]";
        }
    }

    public record Gre(String clientId, String clientSecret,
                      @DefaultValue("https://api-seguridad.sunat.gob.pe/v1/clientessol/{client_id}/oauth2/token/") String urlToken,
                      @DefaultValue("https://api-cpe.sunat.gob.pe/v1") String urlApi,
                      @DefaultValue("https://api-cpe.sunat.gob.pe") String scope) {
        @Override
        public String toString() {
            return "Gre[clientId=" + clientId + ", urlApi=" + urlApi + ", clientSecret=****]";
        }

        public String urlTokenResuelta() {
            return urlToken.replace("{client_id}", clientId == null ? "" : clientId);
        }
    }
}
