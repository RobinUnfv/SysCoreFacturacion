package pe.syscore.facturacion.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import pe.syscore.facturacion.repository.BitacoraRepository;
import pe.syscore.facturacion.repository.ConfigSunatRepository;

/**
 * Reintentos y limpieza:
 *  - X con PROX_REINTENTO vencido vuelve a N (ARFAFE, ARFAGE sin ticket, COMUNICACION_BAJA);
 *  - B de mas de 10 minutos (proceso caido a mitad) vuelve a N;
 *  - anulaciones con X que llegaron al tope pasan a M;
 *  - purga mensual de SUNAT_BITACORA.
 */
@Service
public class ReprocesoService {

    private static final Logger log = LoggerFactory.getLogger(ReprocesoService.class);
    private static final String PEND_CIA = "CASE WHEN ENVIAWS = 'S' AND PROCE_STATUS IN ('N','X','B') THEN NO_CIA END";
    private static final String PEND_EST = "CASE WHEN ENVIAWS = 'S' AND PROCE_STATUS IN ('N','X','B') THEN PROCE_STATUS END";

    private final JdbcTemplate jdbc;
    private final ConfigSunatRepository config;
    private final BitacoraRepository bitacora;

    public ReprocesoService(JdbcTemplate jdbc, ConfigSunatRepository config, BitacoraRepository bitacora) {
        this.jdbc = jdbc;
        this.config = config;
        this.bitacora = bitacora;
    }

    public void ejecutar(String noCia) {
        int max = config.entero(noCia, "MAX_REINTENTOS", 5);
        int a = jdbc.update("UPDATE FACTU.ARFAFE SET PROCE_STATUS = 'N', PROCE_FECHA = SYSDATE WHERE "
                + PEND_CIA + " = ? AND " + PEND_EST + " = 'X' AND PROX_REINTENTO <= SYSDATE", noCia);
        int b = jdbc.update("UPDATE FACTU.ARFAFE SET PROCE_STATUS = 'N', PROCE_FECHA = SYSDATE WHERE "
                + PEND_CIA + " = ? AND " + PEND_EST + " = 'B' AND PROCE_FECHA < SYSDATE - 10 / 1440", noCia);
        int c = jdbc.update("UPDATE FACTU.ARFAGE SET PROCE_STATUS = 'N', PROCE_FECHA = SYSDATE WHERE NO_CIA = ? "
                + "AND ((PROCE_STATUS = 'X' AND PROX_REINTENTO <= SYSDATE AND TICKET IS NULL) "
                + "  OR (PROCE_STATUS = 'B' AND PROCE_FECHA < SYSDATE - 10 / 1440))", noCia);
        int d = jdbc.update("UPDATE FACTU.COMUNICACION_BAJA SET ESTADO = 'N', FEC_MODI = SYSDATE WHERE NO_CIA = ? "
                + "AND ((ESTADO = 'X' AND PROX_CONSULTA <= SYSDATE AND NVL(INTENTOS, 0) < ?) "
                + "  OR (ESTADO = 'B' AND FEC_MODI < SYSDATE - 10 / 1440))", noCia, max);
        int e = jdbc.update("UPDATE FACTU.COMUNICACION_BAJA SET ESTADO = 'M', DESC_RESPUESTA = "
                + "SUBSTR('Supero ' || ? || ' intentos: ' || DESC_RESPUESTA, 1, 500), FEC_MODI = SYSDATE "
                + "WHERE NO_CIA = ? AND ESTADO = 'X' AND NVL(INTENTOS, 0) >= ?", max, noCia, max);
        int f = jdbc.update("UPDATE FACTU.T_RESUMEN_DIARIO SET ESTADO = 'X', DESCRIPCION = 'Lote abandonado (proceso detenido)', "
                + "FEC_MODI = SYSDATE WHERE NO_CIA = ? AND ESTADO = 'B' AND FEC_RESDIA < SYSDATE - 10 / 1440", noCia);
        if (a + b + c + d + e + f > 0) {
            log.info("Reproceso {}: ARFAFE X->N {}, B->N {}; ARFAGE {}; bajas ->N {}, ->M {}; RC abandonados {}",
                    noCia, a, b, c, d, e, f);
        }
    }

    public void purgarBitacora(String noCia) {
        int meses = config.entero(noCia, "BITACORA_MESES", 13);
        int n = bitacora.purgar(meses);
        log.info("Purga de SUNAT_BITACORA: {} registros de mas de {} meses", n, meses);
    }
}
