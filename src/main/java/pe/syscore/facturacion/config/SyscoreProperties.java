package pe.syscore.facturacion.config;

import jakarta.validation.constraints.NotEmpty;
import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

/**
 * Parametros de la aplicacion (prefijo syscore). Los parametros de negocio
 * que cambian sin reiniciar (lotes, plazos, rutas) estan en FACTU.CONFIG_SUNAT.
 *
 * @param companias        companias que procesa (D7); arranca con 01
 * @param tiposDocumento   valores de ARFAFE.TIPO_DOC que se envian por sendBill
 * @param funcionLetras    funcion Oracle del monto en letras (T6)
 * @param greHabilitada    false = GreJob no envia guias (primer dia en produccion)
 * @param verificarArranque false solo en pruebas sin base de datos
 * @param cuotasPor        columna de ARFAFE que se compara con ARFCRED.NO_ORDEN: NO_ORDEN (T8) o NO_FACTU (como v1)
 */
@Validated
@ConfigurationProperties(prefix = "syscore")
public record SyscoreProperties(
        @NotEmpty List<String> companias,
        @DefaultValue({"F", "B", "C", "NC"}) List<String> tiposDocumento,
        @DefaultValue("FACTU.LETRAS") String funcionLetras,
        @DefaultValue("true") boolean greHabilitada,
        @DefaultValue("true") boolean verificarArranque,
        @DefaultValue("C:/syscore/archivos") String rutaArchivosDefecto,
        @DefaultValue("NO_ORDEN") String cuotasPor) {
}
