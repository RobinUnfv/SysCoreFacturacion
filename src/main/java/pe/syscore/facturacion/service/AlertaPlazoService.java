package pe.syscore.facturacion.service;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.actuate.health.Health;
import org.springframework.boot.actuate.health.HealthIndicator;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import pe.syscore.facturacion.repository.ConfigSunatRepository;

/**
 * Alerta de plazo (7.2): documentos sin aceptacion de SUNAT con mas de
 * ALERTA_PLAZO_HORAS desde su emision. Escribe una linea WARN con la
 * etiqueta ALERTA_PLAZO por documento y pone en DOWN el indicador
 * plazoSunat de /actuator/health. Se apaga sola cuando ya no hay pendientes.
 */
@Service("plazoSunat")
public class AlertaPlazoService implements HealthIndicator {

    private static final Logger log = LoggerFactory.getLogger(AlertaPlazoService.class);

    private final JdbcTemplate jdbc;
    private final ConfigSunatRepository config;
    private final Map<String, Integer> pendientes = new ConcurrentHashMap<>();

    public AlertaPlazoService(JdbcTemplate jdbc, ConfigSunatRepository config) {
        this.jdbc = jdbc;
        this.config = config;
    }

    public void revisar(String noCia) {
        int horas = config.entero(noCia, "ALERTA_PLAZO_HORAS", 24);
        List<Map<String, Object>> filas = jdbc.queryForList(
                "SELECT 'COMPROBANTE' TIPO, TIPO_DOC || ' ' || NO_FACTU DOC, PROCE_STATUS ESTADO, FECHA, CDR MENSAJE "
                        + "FROM FACTU.ARFAFE WHERE NO_CIA = ? AND ENVIAWS = 'S' AND PROCE_STATUS IN ('N','B','P','X','T','M') "
                        + "AND FECHA < SYSDATE - ? / 24 AND FECHA >= TRUNC(SYSDATE) - 15 "
                        + "UNION ALL "
                        + "SELECT 'GUIA', NO_GUIA, PROCE_STATUS, FECHA, CDR FROM FACTU.ARFAGE WHERE NO_CIA = ? AND ENVIAWS = 'S' "
                        + "AND ESTADO = 'D' AND PROCE_STATUS IN ('N','B','P','X','T','M') "
                        + "AND FECHA < SYSDATE - ? / 24 AND FECHA >= TRUNC(SYSDATE) - 15 "
                        + "UNION ALL "
                        + "SELECT 'BAJA', NO_FACTU, ESTADO, FEC_BAJA, DESC_RESPUESTA FROM FACTU.COMUNICACION_BAJA WHERE NO_CIA = ? "
                        + "AND ESTADO NOT IN ('E','O') AND FEC_BAJA < SYSDATE - ? / 24 AND FEC_BAJA >= TRUNC(SYSDATE) - 15 "
                        + "AND FEC_BAJA >= NVL((SELECT TO_DATE(VALOR, 'DD/MM/YYYY') FROM FACTU.CONFIG_SUNAT "
                        + "     WHERE NO_CIA = ? AND CODIGO = 'FECHA_INICIO_BAJAS'), FEC_BAJA)",
                noCia, horas, noCia, horas, noCia, horas, noCia);
        pendientes.put(noCia, filas.size());
        int mostrados = 0;
        for (Map<String, Object> f : filas) {
            if (++mostrados > 50) {
                log.warn("ALERTA_PLAZO: ... y {} documentos mas", filas.size() - 50);
                break;
            }
            log.warn("ALERTA_PLAZO: {} {} en estado {} desde {} ({})", f.get("TIPO"), f.get("DOC"), f.get("ESTADO"),
                    f.get("FECHA"), f.get("MENSAJE"));
        }
    }

    @Override
    public Health health() {
        int total = pendientes.values().stream().mapToInt(Integer::intValue).sum();
        return total == 0 ? Health.up().build()
                : Health.down().withDetail("documentosFueraDeTiempo", total).withDetail("porCompania", pendientes).build();
    }
}
