package pe.syscore.facturacion.repository;

import java.net.InetAddress;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * FACTU.SUNAT_BITACORA: un registro por intento de envio o consulta. Un
 * error al escribir la bitacora nunca detiene el envio.
 */
@Repository
public class BitacoraRepository {

    private static final Logger log = LoggerFactory.getLogger(BitacoraRepository.class);

    public record Registro(String noCia, String tipoDoc, String noDocu, String operacion, String ambiente, String ticket,
                           String estadoAntes, String estadoDespues, String codigo, String descripcion, long duracionMs) {
    }

    private final JdbcTemplate jdbc;
    private final String host;

    public BitacoraRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
        String h;
        try {
            h = InetAddress.getLocalHost().getHostName();
        } catch (Exception e) {
            h = "desconocido";
        }
        this.host = h.length() > 60 ? h.substring(0, 60) : h;
    }

    public void registrar(Registro r) {
        try {
            jdbc.update("INSERT INTO FACTU.SUNAT_BITACORA (NO_CIA, TIPO_DOC, NO_DOCU, NRO_INTENTO, OPERACION, AMBIENTE, "
                            + "TICKET, ESTADO_ANTES, ESTADO_DESPUES, COD_RESPUESTA, DESCRIPCION, DURACION_MS, HOST, FEC_CREA, USU_CREA) "
                            + "SELECT ?, ?, ?, NVL(MAX(NRO_INTENTO), 0) + 1, ?, ?, ?, ?, ?, SUBSTR(?, 1, 10), SUBSTR(?, 1, 1000), ?, ?, "
                            + "SYSDATE, USER FROM FACTU.SUNAT_BITACORA WHERE NO_CIA = ? AND TIPO_DOC = ? AND NO_DOCU = ?",
                    r.noCia(), r.tipoDoc(), r.noDocu(), r.operacion(), r.ambiente(), r.ticket(), r.estadoAntes(),
                    r.estadoDespues(), r.codigo(), r.descripcion(), r.duracionMs(), host,
                    r.noCia(), r.tipoDoc(), r.noDocu());
        } catch (Exception e) {
            log.error("No se pudo escribir en SUNAT_BITACORA ({} {}): {}", r.tipoDoc(), r.noDocu(), e.getMessage());
        }
    }

    /** Purga mensual: borra lo anterior a 'meses' meses en bloques de 5 000 filas. */
    public int purgar(int meses) {
        int total = 0;
        int n;
        do {
            n = jdbc.update("DELETE FROM FACTU.SUNAT_BITACORA WHERE FEC_CREA < ADD_MONTHS(TRUNC(SYSDATE), ?) AND ROWNUM <= 5000",
                    -meses);
            total += n;
        } while (n == 5000);
        return total;
    }
}
