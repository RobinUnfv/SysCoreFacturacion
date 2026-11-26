package pe.syscore.facturacion.repository;

import java.math.BigDecimal;
import java.sql.Date;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import pe.syscore.facturacion.domain.Anulacion;
import pe.syscore.facturacion.domain.DocumentoReferencia;
import pe.syscore.facturacion.domain.ProceStatus;
import pe.syscore.facturacion.domain.TipoDocumento;
import pe.syscore.facturacion.util.Montos;
import pe.syscore.facturacion.util.TextoSunat;

/**
 * Cola de anulaciones FACTU.COMUNICACION_BAJA. Serie F va por RA, serie B
 * por RC (2.2 del documento). Lee de ARFAFE los datos que necesita el RC.
 */
@Repository
public class AnulacionRepository {

    /** Lote enviado esperando respuesta (un ticket). */
    public record LoteEnviado(String noCia, String canal, String ticket, String nombreArchivo, LocalDate fechaEmision,
                              String nroCorrelativo, int intentos) {
    }

    private final JdbcTemplate jdbc;
    private final CatalogoRepository catalogos;

    public AnulacionRepository(JdbcTemplate jdbc, CatalogoRepository catalogos) {
        this.jdbc = jdbc;
        this.catalogos = catalogos;
    }

    /**
     * Anulaciones pendientes (ESTADO N) del canal, registradas desde
     * FECHA_INICIO_BAJAS. Debe llamarse dentro de una transaccion: bloquea las
     * filas que devuelve.
     */
    public List<Anulacion> tomarPendientes(String noCia, String canal, LocalDate desde) {
        String letra = "RA".equals(canal) ? "F" : "B";
        return jdbc.query(
                "SELECT B.NO_CIA, B.NO_FACTU, B.FEC_EMISION, B.DESC_MOTIVO, F.TIPO_DOC, F.PROCE_STATUS, "
                        + "F.TIPO_DOC_CLI, F.NUM_DOC_CLI, F.RUC, F.NO_CLIENTE, F.MONEDA, F.OPER_GRAVADAS, F.OPER_EXONERADAS, "
                        + "F.OPER_INAFECTAS, F.OPER_GRATUITAS, F.IMPUESTO, F.TOTAL, F.NO_REFE_FACTU "
                        + "FROM FACTU.COMUNICACION_BAJA B "
                        + "JOIN FACTU.ARFAFE F ON F.NO_CIA = B.NO_CIA AND F.NO_FACTU = B.NO_FACTU "
                        + "     AND (B.TIPO_DOC IS NULL OR F.TIPO_DOC = B.TIPO_DOC) "
                        + "WHERE B.NO_CIA = ? AND B.ESTADO = 'N' AND SUBSTR(B.NO_FACTU, 1, 1) = ? AND B.FEC_BAJA >= ? "
                        + "ORDER BY B.FEC_EMISION, B.NO_FACTU "
                        + "FOR UPDATE OF B.ESTADO SKIP LOCKED",
                (rs, i) -> mapear(rs), noCia, letra, Date.valueOf(desde));
    }

    private Anulacion mapear(ResultSet rs) throws SQLException {
        TipoDocumento tipo = TipoDocumento.desdeArfafe(rs.getString("TIPO_DOC"));
        String num = TextoSunat.nvl(rs.getString("NUM_DOC_CLI"));
        if (num.isEmpty()) {
            num = TextoSunat.nvl(rs.getString("RUC"));
        }
        if (num.isEmpty()) {
            num = TextoSunat.nvl(rs.getString("NO_CLIENTE"));
        }
        String tipoCli = catalogos.documentoIdentidad(rs.getString("TIPO_DOC_CLI"), num);
        String noRef = rs.getString("NO_REFE_FACTU");
        DocumentoReferencia ref = tipo == TipoDocumento.NOTA_CREDITO && noRef != null
                ? new DocumentoReferencia(noRef.startsWith("B") ? TipoDocumento.BOLETA : TipoDocumento.FACTURA,
                TextoSunat.serieNumero(noRef))
                : null;
        String monedaInterna = rs.getString("MONEDA") == null ? "SOL" : rs.getString("MONEDA");
        return new Anulacion(rs.getString("NO_CIA"), rs.getString("NO_FACTU"), rs.getString("TIPO_DOC"), tipo,
                rs.getDate("FEC_EMISION").toLocalDate(), rs.getString("DESC_MOTIVO"), rs.getString("PROCE_STATUS"),
                tipoCli, num.isEmpty() ? "-" : num, catalogos.moneda(monedaInterna),
                r2(rs, "OPER_GRAVADAS"), r2(rs, "OPER_EXONERADAS"), r2(rs, "OPER_INAFECTAS"), r2(rs, "OPER_GRATUITAS"),
                r2(rs, "IMPUESTO"), r2(rs, "TOTAL"), ref);
    }

    /** Correlativo RA del dia de generacion (las filas RC usan T_RESUMEN_DIARIO). */
    public int siguienteCorrelativoRa(String noCia, LocalDate fechaGeneracion) {
        Integer max = jdbc.queryForObject(
                "SELECT NVL(MAX(TO_NUMBER(NRO_CORRELATIVO)), 0) FROM FACTU.COMUNICACION_BAJA "
                        + "WHERE NO_CIA = ? AND TIPO_ENVIO = 'RA' AND TRUNC(FEC_GENERACION) = ?",
                Integer.class, noCia, Date.valueOf(fechaGeneracion));
        return (max == null ? 0 : max) + 1;
    }

    /** Asigna el lote a las filas y las deja tomadas (B). */
    public void reservarLote(String noCia, String noFactu, String canal, LocalDate fechaGeneracion, int correlativo,
                             String nombreArchivo, String tipoDocInterno) {
        jdbc.update("UPDATE FACTU.COMUNICACION_BAJA SET ESTADO = 'B', TIPO_ENVIO = ?, FEC_GENERACION = SYSDATE, "
                        + "NRO_CORRELATIVO = ?, NOMBRE_ARCHIVO = ?, TIPO_DOC = NVL(TIPO_DOC, ?), "
                        + "FEC_MODI = SYSDATE, USU_MODI = USER WHERE NO_CIA = ? AND NO_FACTU = ?",
                canal, String.valueOf(correlativo), nombreArchivo, tipoDocInterno, noCia, noFactu);
    }

    /** Estado de todas las filas de un lote (por nombre de archivo). */
    public void actualizarLote(String noCia, String nombreArchivo, ProceStatus estado, String ticket, String codigo,
                               String descripcion, LocalDateTime proximaConsulta) {
        jdbc.update("UPDATE FACTU.COMUNICACION_BAJA SET ESTADO = ?, TICKET_SUNAT = NVL(?, TICKET_SUNAT), "
                        + "COD_RESPUESTA = ?, DESC_RESPUESTA = SUBSTR(?, 1, 500), CDR_SUNAT = SUBSTR(?, 1, 200), "
                        + "INTENTOS = CASE WHEN ? = 'X' THEN NVL(INTENTOS, 0) + 1 ELSE INTENTOS END, "
                        + "PROX_CONSULTA = ?, FEC_MODI = SYSDATE, USU_MODI = USER "
                        + "WHERE NO_CIA = ? AND NOMBRE_ARCHIVO = ?",
                estado.name(), ticket, codigo, descripcion, descripcion, estado.name(),
                proximaConsulta == null ? null : Timestamp.valueOf(proximaConsulta), noCia, nombreArchivo);
    }

    /** Pasa una anulacion a revision manual (fuera de plazo, comprobante no aceptado...). */
    public void marcarManual(String noCia, String noFactu, String motivo) {
        jdbc.update("UPDATE FACTU.COMUNICACION_BAJA SET ESTADO = 'M', DESC_RESPUESTA = SUBSTR(?, 1, 500), "
                + "CDR_SUNAT = SUBSTR(?, 1, 200), FEC_MODI = SYSDATE, USU_MODI = USER WHERE NO_CIA = ? AND NO_FACTU = ?",
                motivo, motivo, noCia, noFactu);
    }

    /**
     * Lotes RA con ticket pendiente. Incluye las filas de v1 pasadas a P por
     * 02_alter_existentes.sql (sin NOMBRE_ARCHIVO): se agrupan por ticket.
     */
    public List<LoteEnviado> lotesRaConTicket(String noCia) {
        return jdbc.query(
                "SELECT NO_CIA, TICKET_SUNAT, MAX(NOMBRE_ARCHIVO) NOMBRE_ARCHIVO, MIN(FEC_EMISION) FEC_EMISION, "
                        + "MAX(NRO_CORRELATIVO) NRO, MAX(NVL(INTENTOS, 0)) INTENTOS "
                        + "FROM FACTU.COMUNICACION_BAJA "
                        + "WHERE NO_CIA = ? AND ESTADO = 'P' AND TICKET_SUNAT IS NOT NULL "
                        + "AND NVL(TIPO_ENVIO, CASE WHEN SUBSTR(NO_FACTU, 1, 1) = 'B' THEN 'RC' ELSE 'RA' END) = 'RA' "
                        + "AND NVL(PROX_CONSULTA, SYSDATE - 1) <= SYSDATE "
                        + "GROUP BY NO_CIA, TICKET_SUNAT",
                (rs, i) -> new LoteEnviado(rs.getString("NO_CIA"), "RA", rs.getString("TICKET_SUNAT"),
                        rs.getString("NOMBRE_ARCHIVO"), rs.getDate("FEC_EMISION").toLocalDate(), rs.getString("NRO"),
                        rs.getInt("INTENTOS")), noCia);
    }

    /** Cierra todas las filas (RA o RC) que comparten el ticket. */
    public void cerrarPorTicket(String noCia, String ticket, ProceStatus estado, String codigo, String descripcion,
                                LocalDateTime proximaConsulta) {
        jdbc.update("UPDATE FACTU.COMUNICACION_BAJA SET ESTADO = ?, COD_RESPUESTA = ?, DESC_RESPUESTA = SUBSTR(?, 1, 500), "
                        + "CDR_SUNAT = SUBSTR(?, 1, 200), PROX_CONSULTA = ?, "
                        + "INTENTOS = CASE WHEN ? = 'P' THEN NVL(INTENTOS, 0) + 1 ELSE INTENTOS END, "
                        + "FEC_MODI = SYSDATE, USU_MODI = USER WHERE NO_CIA = ? AND TICKET_SUNAT = ? AND ESTADO = 'P'",
                estado.name(), codigo, descripcion, descripcion,
                proximaConsulta == null ? null : Timestamp.valueOf(proximaConsulta), estado.name(), noCia, ticket);
    }

    private static BigDecimal r2(ResultSet rs, String c) throws SQLException {
        return Montos.r2(rs.getBigDecimal(c));
    }
}
