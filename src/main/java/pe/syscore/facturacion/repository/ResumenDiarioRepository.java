package pe.syscore.facturacion.repository;

import java.sql.Date;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import pe.syscore.facturacion.domain.Anulacion;
import pe.syscore.facturacion.domain.ProceStatus;
import pe.syscore.facturacion.repository.AnulacionRepository.LoteEnviado;

/**
 * FACTU.T_RESUMEN_DIARIO (PK NO_CIA, FEC_EMISION, NRO_CORRELATIVO, se
 * mantiene, A1) y T_RESUMEN_DIARIO_DET. El correlativo n del nombre
 * RC-AAAAMMDD-n es unico por dia de generacion (FEC_RESDIA) y por la PK
 * (seccion 3.7): se calcula con la fila HORA_RESUMEN bloqueada.
 */
@Repository
public class ResumenDiarioRepository {

    private final JdbcTemplate jdbc;

    public ResumenDiarioRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** Debe llamarse con ConfigSunatRepository.bloquearNumeracionLotes en la misma transaccion. */
    public int siguienteCorrelativo(String noCia, LocalDate fechaGeneracion, LocalDate fechaEmision) {
        Integer max = jdbc.queryForObject(
                "SELECT NVL(MAX(TO_NUMBER(NRO_CORRELATIVO)), 0) FROM FACTU.T_RESUMEN_DIARIO "
                        + "WHERE NO_CIA = ? AND TRUNC(FEC_RESDIA) = ?",
                Integer.class, noCia, Date.valueOf(fechaGeneracion));
        int n = (max == null ? 0 : max) + 1;
        while (existe(noCia, fechaEmision, n)) {
            n++;
        }
        return n;
    }

    private boolean existe(String noCia, LocalDate fechaEmision, int n) {
        Integer c = jdbc.queryForObject("SELECT COUNT(*) FROM FACTU.T_RESUMEN_DIARIO "
                        + "WHERE NO_CIA = ? AND FEC_EMISION = ? AND NRO_CORRELATIVO = ?",
                Integer.class, noCia, Date.valueOf(fechaEmision), String.valueOf(n));
        return c != null && c > 0;
    }

    /** Crea el lote (ESTADO B) con su detalle. */
    public void reservar(String noCia, LocalDate fechaEmision, int correlativo, String ruc, String nombreArchivo,
                         List<Anulacion> anulaciones) {
        jdbc.update("INSERT INTO FACTU.T_RESUMEN_DIARIO (NO_CIA, FEC_EMISION, FEC_RESDIA, NRO_CORRELATIVO, RUC_EMISOR, "
                        + "ESTADO, NOMBRE_ARCHIVO, INTENTOS, FEC_CREA, USU_CREA) VALUES (?, ?, SYSDATE, ?, ?, 'B', ?, 0, SYSDATE, USER)",
                noCia, Date.valueOf(fechaEmision), String.valueOf(correlativo), ruc, nombreArchivo);
        int linea = 0;
        for (Anulacion a : anulaciones) {
            jdbc.update("INSERT INTO FACTU.T_RESUMEN_DIARIO_DET (NO_CIA, FEC_EMISION, NRO_CORRELATIVO, LINEA, TIPO_DOC, "
                            + "NO_FACTU, CONDICION, FEC_CREA, USU_CREA) VALUES (?, ?, ?, ?, ?, ?, '3', SYSDATE, USER)",
                    noCia, Date.valueOf(fechaEmision), String.valueOf(correlativo), ++linea,
                    a.tipoDocInterno(), a.noFactu());
        }
    }

    public void actualizar(String noCia, String nombreArchivo, ProceStatus estado, String ticket, String codigo,
                           String descripcion, LocalDateTime proximaConsulta) {
        jdbc.update("UPDATE FACTU.T_RESUMEN_DIARIO SET ESTADO = ?, TICKET = NVL(?, TICKET), COD_RESPUESTA = ?, "
                        + "CDR = SUBSTR(?, 1, 200), DESCRIPCION = SUBSTR(?, 1, 500), PROX_CONSULTA = ?, "
                        + "INTENTOS = CASE WHEN ? = 'P' THEN NVL(INTENTOS, 0) + 1 ELSE INTENTOS END, "
                        + "FEC_MODI = SYSDATE, USU_MODI = USER WHERE NO_CIA = ? AND NOMBRE_ARCHIVO = ?",
                estado.name(), ticket, codigo, descripcion, descripcion,
                proximaConsulta == null ? null : Timestamp.valueOf(proximaConsulta), estado.name(), noCia, nombreArchivo);
    }

    /** Lotes RC con ticket pendiente de respuesta. */
    public List<LoteEnviado> conTicket(String noCia) {
        return jdbc.query("SELECT NO_CIA, TICKET, NOMBRE_ARCHIVO, FEC_EMISION, NRO_CORRELATIVO, NVL(INTENTOS, 0) INTENTOS "
                        + "FROM FACTU.T_RESUMEN_DIARIO WHERE NO_CIA = ? AND ESTADO = 'P' AND TICKET IS NOT NULL "
                        + "AND NOMBRE_ARCHIVO IS NOT NULL AND NVL(PROX_CONSULTA, SYSDATE - 1) <= SYSDATE",
                (rs, i) -> new LoteEnviado(rs.getString("NO_CIA"), "RC", rs.getString("TICKET"),
                        rs.getString("NOMBRE_ARCHIVO"), rs.getDate("FEC_EMISION").toLocalDate(),
                        rs.getString("NRO_CORRELATIVO"), rs.getInt("INTENTOS")), noCia);
    }
}
