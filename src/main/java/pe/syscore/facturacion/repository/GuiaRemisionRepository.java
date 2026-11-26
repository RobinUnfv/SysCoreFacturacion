package pe.syscore.facturacion.repository;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.support.TransactionTemplate;
import pe.syscore.facturacion.domain.Emisor;
import pe.syscore.facturacion.domain.GuiaRemision;
import pe.syscore.facturacion.domain.LineaGuia;
import pe.syscore.facturacion.domain.ProceStatus;
import pe.syscore.facturacion.domain.Receptor;
import pe.syscore.facturacion.domain.Transporte;
import pe.syscore.facturacion.util.TextoSunat;

/** Cola de guias de remision FACTU.ARFAGE / ARFAGL (las emite FACTU.PR_GUIA.EMITIR_GUIA). */
@Repository
public class GuiaRemisionRepository {

    public record Clave(String noCia, String noGuia, int intentos) {
    }

    public record GuiaConTicket(String noCia, String noGuia, String ticket, LocalDateTime fechaTicket) {
    }

    private final JdbcTemplate jdbc;
    private final TransactionTemplate tx;
    private final EmisorRepository emisores;
    private final CatalogoRepository catalogos;

    public GuiaRemisionRepository(JdbcTemplate jdbc, TransactionTemplate tx, EmisorRepository emisores,
                                  CatalogoRepository catalogos) {
        this.jdbc = jdbc;
        this.tx = tx;
        this.emisores = emisores;
        this.catalogos = catalogos;
    }

    public List<Clave> tomarPendientes(String noCia, int lote) {
        return tx.execute(st -> {
            List<Object[]> filas = jdbc.query(
                    "SELECT ROWID RID, NO_GUIA, INTENTOS FROM FACTU.ARFAGE WHERE ROWID IN ("
                            + " SELECT RID FROM (SELECT ROWID RID FROM FACTU.ARFAGE WHERE NO_CIA = ? AND ENVIAWS = 'S' "
                            + " AND ESTADO = 'D' AND PROCE_STATUS = 'N' ORDER BY FECHA) WHERE ROWNUM <= ?) "
                            + "FOR UPDATE SKIP LOCKED",
                    (rs, i) -> new Object[]{rs.getString("RID"), new Clave(noCia, rs.getString("NO_GUIA"), rs.getInt("INTENTOS"))},
                    noCia, lote);
            List<Clave> l = new ArrayList<>();
            for (Object[] f : filas) {
                jdbc.update("UPDATE FACTU.ARFAGE SET PROCE_STATUS = 'B', PROCE_FECHA = SYSDATE WHERE ROWID = ?", f[0]);
                l.add((Clave) f[1]);
            }
            return l;
        });
    }

    public GuiaRemision cargar(Clave k) {
        List<Map<String, Object>> cab = jdbc.queryForList(
                "SELECT G.*, C.NOMBRE NBR_COMPRADOR, C.RUC RUC_COMPRADOR, C.NU_DOCUMENTO DOC_COMPRADOR, "
                        + "C.TIPO_DOCUMENTO TIPO_COMPRADOR "
                        + "FROM FACTU.ARFAGE G LEFT JOIN CXC.ARCCMC C ON C.NO_CIA = G.NO_CIA AND C.NO_CLIENTE = G.NO_CLIENTE_COMPR "
                        + "WHERE G.NO_CIA = ? AND G.NO_GUIA = ?", k.noCia(), k.noGuia());
        if (cab.isEmpty()) {
            throw new DatoFaltanteException("No existe la guia " + k.noGuia());
        }
        Map<String, Object> g = cab.get(0);
        Emisor emisor = emisores.emisor(k.noCia(), s(g, "COD_SUCURSAL"), null);

        Receptor dest = new Receptor(catalogos.documentoIdentidad(s(g, "TIPO_DOC_CLI"), s(g, "NUM_DOC_CLI")),
                s(g, "NUM_DOC_CLI"), s(g, "NBR_CLIENTE"), null);
        Receptor comprador = null;
        if (!s(g, "NO_CLIENTE_COMPR").isEmpty()) {
            String num = !s(g, "RUC_COMPRADOR").isEmpty() ? s(g, "RUC_COMPRADOR") : s(g, "DOC_COMPRADOR");
            comprador = new Receptor(catalogos.documentoIdentidad(s(g, "TIPO_COMPRADOR"), num), num, s(g, "NBR_COMPRADOR"), null);
        }
        Receptor tercero = s(g, "NUM_DOC_TERC").isEmpty() ? null
                : new Receptor(catalogos.documentoIdentidad(s(g, "TIPO_DOC_TERC"), s(g, "NUM_DOC_TERC")),
                s(g, "NUM_DOC_TERC"), s(g, "NBR_TERC"), null);
        String tipoDocChofer = s(g, "NUM_DOC_CHOFER").isEmpty() ? ""
                : catalogos.documentoIdentidad(s(g, "TIPO_DOC_CHOFER"), s(g, "NUM_DOC_CHOFER"));
        Transporte t = new Transporte(s(g, "MODALIDAD"), s(g, "RUC_TRANSP"), s(g, "NBR_TRANSP"), s(g, "MTC_TRANSP"),
                s(g, "PLACA"), s(g, "TUC"), s(g, "PLACAS_SEC"), tipoDocChofer, s(g, "NUM_DOC_CHOFER"),
                s(g, "NOMBRES_CHOFER"), s(g, "APELLIDOS_CHOFER"), s(g, "LICENCIA"),
                "S".equals(s(g, "IND_VEHICULO_M1L")), "S".equals(s(g, "IND_TRANSBORDO")));

        LocalDateTime fecha = ComprobanteRepository.fechaHora(g.get("FECHA"));
        LocalDateTime inicio = ComprobanteRepository.fechaHora(g.get("FEC_INICIO_TRASLADO"));
        String tipoRel = switch (s(g, "TIPO_DOC_REF")) {
            case "F" -> "01";
            case "B" -> "03";
            default -> null;
        };
        Object bultos = g.get("NRO_BULTOS");

        List<LineaGuia> lineas = jdbc.query(
                "SELECT CONSECUTIVO, NO_ARTI, DESCRIPCION, MEDIDA, CANTIDAD, COD_PROD_SUNAT FROM FACTU.ARFAGL "
                        + "WHERE NO_CIA = ? AND NO_GUIA = ? ORDER BY CONSECUTIVO",
                (rs, i) -> new LineaGuia(rs.getInt("CONSECUTIVO"), rs.getString("NO_ARTI"), rs.getString("DESCRIPCION"),
                        rs.getString("MEDIDA"), rs.getBigDecimal("CANTIDAD"), rs.getString("COD_PROD_SUNAT")),
                k.noCia(), k.noGuia());

        return new GuiaRemision(k.noCia(), k.noGuia(), fecha.toLocalDate(),
                fecha.toLocalTime().equals(LocalTime.MIDNIGHT) ? LocalTime.NOON : fecha.toLocalTime(),
                emisor, dest, comprador, tercero, s(g, "MOTIVO_TRASLADO"), s(g, "DESC_MOTIVO"), inicio.toLocalDate(),
                new BigDecimal(g.get("PESO_BRUTO").toString()), s(g, "UND_PESO"),
                bultos == null ? null : Integer.valueOf(bultos.toString()), t,
                s(g, "PART_UBIGEO"), s(g, "PART_DIRECCION"), s(g, "PART_COD_ESTAB"),
                s(g, "LLEG_UBIGEO"), s(g, "LLEG_DIRECCION"), s(g, "LLEG_COD_ESTAB"),
                tipoRel, s(g, "NO_FACTU_REF"), s(g, "OBSERV"), k.intentos(), lineas);
    }

    public void guardarEnvio(Clave k, String ticket, String hash, String nombreArchivo) {
        jdbc.update("UPDATE FACTU.ARFAGE SET PROCE_STATUS = 'P', PROCE_FECHA = SYSDATE, TICKET = ?, FEC_TICKET = SYSDATE, "
                        + "FEC_ENVIO = SYSDATE, COD_HASH = ?, NOMBRE_ARCHIVO = ?, INTENTOS = ?, PROX_REINTENTO = NULL, "
                        + "FEC_MODI = SYSDATE, USU_MODI = USER WHERE NO_CIA = ? AND NO_GUIA = ?",
                ticket, hash, nombreArchivo, k.intentos() + 1, k.noCia(), k.noGuia());
    }

    public void guardarResultado(String noCia, String noGuia, ProceStatus estado, String codigo, String descripcion,
                                 String observaciones, String urlQr, Integer intentos, LocalDateTime proximo) {
        jdbc.update("UPDATE FACTU.ARFAGE SET PROCE_STATUS = ?, PROCE_FECHA = SYSDATE, COD_RESPUESTA = SUBSTR(?, 1, 10), "
                        + "CDR = SUBSTR(?, 1, 500), CDR_OBSERVACION = SUBSTR(?, 1, 1000), URL_QR = NVL(?, URL_QR), "
                        + "INTENTOS = NVL(?, INTENTOS), PROX_REINTENTO = ?, FEC_MODI = SYSDATE, USU_MODI = USER "
                        + "WHERE NO_CIA = ? AND NO_GUIA = ?",
                estado.name(), codigo, descripcion, observaciones, urlQr, intentos,
                proximo == null ? null : Timestamp.valueOf(proximo), noCia, noGuia);
    }

    public List<GuiaConTicket> conTicket(String noCia) {
        return jdbc.query("SELECT NO_GUIA, TICKET, FEC_TICKET FROM FACTU.ARFAGE WHERE NO_CIA = ? AND PROCE_STATUS = 'P' "
                        + "AND TICKET IS NOT NULL AND NVL(PROX_REINTENTO, SYSDATE - 1) <= SYSDATE",
                (rs, i) -> new GuiaConTicket(noCia, rs.getString("NO_GUIA"), rs.getString("TICKET"),
                        rs.getTimestamp("FEC_TICKET") == null ? null : rs.getTimestamp("FEC_TICKET").toLocalDateTime()),
                noCia);
    }

    /** Siguiente consulta del ticket sin cambiar el estado P. */
    public void reprogramarConsulta(String noCia, String noGuia, LocalDateTime proximo) {
        jdbc.update("UPDATE FACTU.ARFAGE SET PROX_REINTENTO = ? WHERE NO_CIA = ? AND NO_GUIA = ?",
                Timestamp.valueOf(proximo), noCia, noGuia);
    }

    private static String s(Map<String, Object> f, String c) {
        Object o = f.get(c);
        return o == null ? "" : TextoSunat.nvl(o.toString());
    }
}
