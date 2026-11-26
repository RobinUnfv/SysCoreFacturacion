package pe.syscore.facturacion.repository;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.Date;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.support.TransactionTemplate;
import pe.syscore.facturacion.config.SyscoreProperties;
import pe.syscore.facturacion.domain.Comprobante;
import pe.syscore.facturacion.domain.Cuota;
import pe.syscore.facturacion.domain.DocumentoReferencia;
import pe.syscore.facturacion.domain.Emisor;
import pe.syscore.facturacion.domain.LineaComprobante;
import pe.syscore.facturacion.domain.ProceStatus;
import pe.syscore.facturacion.domain.Receptor;
import pe.syscore.facturacion.domain.TipoDocumento;
import pe.syscore.facturacion.util.Montos;
import pe.syscore.facturacion.util.TextoSunat;

/**
 * Cola de comprobantes en FACTU.ARFAFE (01, 03, 07) y su detalle.
 * La consulta de pendientes repite las expresiones del indice IX_ARFAFE_PEND.
 */
@Repository
public class ComprobanteRepository {

    /** Llave de un comprobante en ARFAFE. */
    public record Clave(String noCia, String tipoDoc, String noFactu, int intentos) {
        public String texto() {
            return tipoDoc + " " + noFactu;
        }
    }

    private static final String PEND_CIA = "CASE WHEN ENVIAWS = 'S' AND PROCE_STATUS IN ('N','X','B') THEN NO_CIA END";
    private static final String PEND_EST = "CASE WHEN ENVIAWS = 'S' AND PROCE_STATUS IN ('N','X','B') THEN PROCE_STATUS END";
    private static final String PEND_FEC = "CASE WHEN ENVIAWS = 'S' AND PROCE_STATUS IN ('N','X','B') THEN FEC_CREA END";

    private final JdbcTemplate jdbc;
    private final TransactionTemplate tx;
    private final SyscoreProperties props;
    private final EmisorRepository emisores;
    private final ClienteRepository clientes;
    private final CatalogoRepository catalogos;

    public ComprobanteRepository(JdbcTemplate jdbc, TransactionTemplate tx, SyscoreProperties props,
                                 EmisorRepository emisores, ClienteRepository clientes, CatalogoRepository catalogos) {
        this.jdbc = jdbc;
        this.tx = tx;
        this.props = props;
        this.emisores = emisores;
        this.clientes = clientes;
        this.catalogos = catalogos;
    }

    /**
     * Toma hasta 'lote' comprobantes pendientes (N), los marca B y confirma.
     * Otra instancia que corra a la vez salta las filas bloqueadas (SKIP LOCKED).
     */
    public List<Clave> tomarPendientes(String noCia, int lote) {
        String tipos = String.join(",", props.tiposDocumento().stream().map(t -> "'" + t.replace("'", "") + "'").toList());
        String sql = "SELECT ROWID RID, NO_CIA, TIPO_DOC, NO_FACTU, NVL(INTENTOS, 0) INTENTOS FROM FACTU.ARFAFE "
                + "WHERE ROWID IN (SELECT RID FROM (SELECT ROWID RID FROM FACTU.ARFAFE "
                + "  WHERE " + PEND_CIA + " = ? AND " + PEND_EST + " = 'N' AND TIPO_DOC IN (" + tipos + ") "
                + "  ORDER BY " + PEND_FEC + ") WHERE ROWNUM <= ?) "
                + "FOR UPDATE SKIP LOCKED";
        return tx.execute(st -> {
            List<Object[]> filas = jdbc.query(sql, (rs, i) -> new Object[]{rs.getString("RID"),
                    new Clave(rs.getString("NO_CIA"), rs.getString("TIPO_DOC"), rs.getString("NO_FACTU"), rs.getInt("INTENTOS"))},
                    noCia, lote);
            List<Clave> claves = new ArrayList<>();
            for (Object[] f : filas) {
                jdbc.update("UPDATE FACTU.ARFAFE SET PROCE_STATUS = 'B', PROCE_FECHA = SYSDATE WHERE ROWID = ?", f[0]);
                claves.add((Clave) f[1]);
            }
            return claves;
        });
    }

    /** Arma el comprobante completo. Lanza DatoFaltanteException si falta un dato. */
    public Comprobante cargar(Clave k, BigDecimal tasaIgvCompania) {
        List<Map<String, Object>> cab = jdbc.queryForList(
                "SELECT F.FECHA, F.FEC_CREA, F.NO_CLIENTE, F.NBR_CLIENTE, F.TIPO_DOC_CLI, F.NUM_DOC_CLI, F.RUC, F.MONEDA, "
                        + "F.OPER_GRAVADAS, F.OPER_EXONERADAS, F.OPER_INAFECTAS, F.OPER_GRATUITAS, F.IMPUESTO, F.TOTAL, F.IGV, "
                        + "F.TIPO_FPAGO, F.TIPO_REFE_FACTU, F.NO_REFE_FACTU, F.MOTIVO_NC, F.MOT_ANULAR, F.SUSTENTO, "
                        + "F.NO_ORDEN, F.USU_CREA "
                        + "FROM FACTU.ARFAFE F WHERE F.NO_CIA = ? AND F.TIPO_DOC = ? AND F.NO_FACTU = ?",
                k.noCia(), k.tipoDoc(), k.noFactu());
        if (cab.isEmpty()) {
            throw new DatoFaltanteException("No existe " + k.texto() + " en ARFAFE");
        }
        Map<String, Object> f = cab.get(0);
        TipoDocumento tipo = TipoDocumento.desdeArfafe(k.tipoDoc());

        Emisor emisor = emisores.emisor(k.noCia(), emisores.sucursalDeUsuario(k.noCia(), s(f, "USU_CREA")), null);

        String monedaInterna = s(f, "MONEDA").isEmpty() ? "SOL" : s(f, "MONEDA");
        String moneda = catalogos.moneda(monedaInterna);

        String numDoc = !s(f, "NUM_DOC_CLI").isEmpty() ? s(f, "NUM_DOC_CLI")
                : !s(f, "RUC").isEmpty() ? s(f, "RUC") : s(f, "NO_CLIENTE");
        String tipoDocCli = catalogos.documentoIdentidad(s(f, "TIPO_DOC_CLI"), numDoc);
        if ("0".equals(tipoDocCli) && tipo == TipoDocumento.BOLETA) {
            numDoc = numDoc.isEmpty() ? "-" : numDoc;
        }
        String nombre = s(f, "NBR_CLIENTE").isEmpty() ? "CLIENTES VARIOS" : s(f, "NBR_CLIENTE");
        Receptor receptor = new Receptor(tipoDocCli, numDoc, nombre, clientes.direccionPrincipal(k.noCia(), s(f, "NO_CLIENTE")));

        BigDecimal tasa = n(f, "IGV").signum() > 0 ? n(f, "IGV") : tasaIgvCompania;
        BigDecimal total = Montos.r2(n(f, "TOTAL"));

        LocalDateTime creado = fechaHora(f.get("FEC_CREA"));
        LocalTime hora = creado == null ? LocalTime.NOON : creado.toLocalTime();
        LocalDateTime emitido = fechaHora(f.get("FECHA"));
        if (emitido == null) {
            throw new DatoFaltanteException(k.texto() + " no tiene FECHA");
        }
        java.time.LocalDate fecha = emitido.toLocalDate();

        boolean credito = "CRE".equalsIgnoreCase(s(f, "TIPO_FPAGO"));
        List<Cuota> cuotas = credito ? cuotas(k, s(f, "NO_ORDEN"), s(f, "NO_CLIENTE")) : List.of();

        DocumentoReferencia ref = null;
        String motivo = null;
        if (tipo == TipoDocumento.NOTA_CREDITO) {
            String noRef = s(f, "NO_REFE_FACTU");
            if (noRef.isEmpty()) {
                throw new DatoFaltanteException("La nota de credito " + k.noFactu() + " no tiene NO_REFE_FACTU");
            }
            TipoDocumento tipoRef = noRef.startsWith("B") ? TipoDocumento.BOLETA : TipoDocumento.FACTURA;
            ref = new DocumentoReferencia(tipoRef, TextoSunat.serieNumero(noRef));
            motivo = s(f, "MOTIVO_NC");
            String digitos = motivo.replaceAll("\\D", "");
            motivo = digitos.isEmpty() ? null : String.format("%02d", Integer.parseInt(digitos));
        }
        String sustento = !s(f, "SUSTENTO").isEmpty() ? s(f, "SUSTENTO") : s(f, "MOT_ANULAR");

        return new Comprobante(k.noCia(), k.tipoDoc(), k.noFactu(), tipo, fecha, hora, moneda, monedaInterna,
                emisor, receptor,
                Montos.r2(n(f, "OPER_GRAVADAS")), Montos.r2(n(f, "OPER_EXONERADAS")), Montos.r2(n(f, "OPER_INAFECTAS")),
                Montos.r2(n(f, "OPER_GRATUITAS")), Montos.r2(n(f, "IMPUESTO")), total, tasa,
                emisores.montoEnLetras(total, monedaInterna), credito, cuotas, ref, motivo, sustento,
                lineas(k, s(f, "NO_ORDEN"), tasa));
    }

    /**
     * Lineas de ARFAFL. Descripcion: ARINDA1 si el articulo existe; si no, la
     * del pedido (ARPFOL), igual que INVE.PR_ARTICULO.GET_NOMBRE (T3). Unidad:
     * ARINDA1.MEDIDA -> TABLAS_SUNAT_FE clase 3, igual que FACTU.UNI_MED_SUNAT (T5);
     * los conceptos que no son articulos (servicios) van con ZZ.
     */
    private List<LineaComprobante> lineas(Clave k, String noOrden, BigDecimal tasa) {
        String sql = "SELECT L.CONSECUTIVO, L.NO_ARTI, L.CANTIDAD_FACT, L.PRECIO_UNIT, L.PREC_IGV, L.TOTAL, L.IMP_IGV, "
                + "NVL(L.TIPO_AFECTACION, '10') TIPO_AFECTACION, A.NO_ARTI ARTICULO, A.MEDIDA, "
                + "NVL(A.DESCRIPCION, (SELECT O.DESCRIPCION FROM FACTU.ARPFOL O WHERE O.NO_CIA = L.NO_CIA "
                + "   AND O.NO_ORDEN = ? AND O.NO_ARTI = UPPER(TRIM(L.NO_ARTI)) AND ROWNUM = 1)) DESCRIPCION, "
                + "(SELECT T.CODIGO FROM CONTA.TABLAS_SUNAT_FE T WHERE T.CLASE = 3 AND T.VALOR = A.MEDIDA AND ROWNUM = 1) UNIDAD_SUNAT "
                + "FROM FACTU.ARFAFL L "
                + "LEFT JOIN INVE.ARINDA1 A ON A.NO_CIA = L.NO_CIA AND A.NO_ARTI = UPPER(TRIM(L.NO_ARTI)) "
                + "WHERE L.NO_CIA = ? AND L.TIPO_DOC = ? AND L.NO_FACTU = ? ORDER BY L.CONSECUTIVO";
        List<LineaComprobante> lineas = new ArrayList<>();
        jdbc.query(sql, (ResultSet rs) -> {
            String afect = rs.getString("TIPO_AFECTACION").trim();
            if (afect.length() == 1) {
                afect = afect + "0";
            }
            String unidad;
            if (rs.getString("ARTICULO") == null) {
                unidad = "ZZ";
            } else {
                unidad = rs.getString("UNIDAD_SUNAT");
                if (unidad == null) {
                    throw new DatoFaltanteException("El articulo " + rs.getString("NO_ARTI") + " (medida "
                            + rs.getString("MEDIDA") + ") no tiene unidad SUNAT en TABLAS_SUNAT_FE clase 3");
                }
            }
            String desc = rs.getString("DESCRIPCION");
            if (desc == null || desc.isBlank() || desc.trim().equals("-----")) {
                throw new DatoFaltanteException("La linea " + rs.getInt("CONSECUTIVO") + " (" + rs.getString("NO_ARTI")
                        + ") no tiene descripcion en ARINDA1 ni en el pedido");
            }
            BigDecimal valorUnit = bd(rs, "PRECIO_UNIT");
            BigDecimal precio = rs.getBigDecimal("PREC_IGV");
            if (precio == null) {
                precio = afect.startsWith("1")
                        ? valorUnit.multiply(BigDecimal.ONE.add(tasa.divide(Montos.CIEN, 6, RoundingMode.HALF_UP)))
                        .setScale(2, RoundingMode.HALF_UP)
                        : valorUnit;
            }
            lineas.add(new LineaComprobante(rs.getInt("CONSECUTIVO"), rs.getString("NO_ARTI"), desc.trim(), unidad,
                    bd(rs, "CANTIDAD_FACT"), valorUnit, precio, Montos.r2(bd(rs, "TOTAL")), Montos.r2(bd(rs, "IMP_IGV")), afect));
        }, noOrden, k.noCia(), k.tipoDoc(), k.noFactu());
        if (lineas.isEmpty()) {
            throw new DatoFaltanteException(k.texto() + " no tiene lineas en ARFAFL");
        }
        return lineas;
    }

    /** Cuotas de FACTU.ARFCRED (T8): monto MONTO, vencimiento DIA_PAGO. */
    private List<Cuota> cuotas(Clave k, String noOrden, String noCliente) {
        String llave = "NO_FACTU".equalsIgnoreCase(props.cuotasPor()) ? k.noFactu() : noOrden;
        List<Cuota> l = new ArrayList<>();
        jdbc.query("SELECT MONTO, DIA_PAGO FROM FACTU.ARFCRED WHERE NO_CIA = ? AND NO_ORDEN = ? AND NO_CLIENTE = ? "
                        + "ORDER BY DIA_PAGO, NO_CREDITO",
                (ResultSet rs) -> {
                    Date d = rs.getDate("DIA_PAGO");
                    if (d == null) {
                        throw new DatoFaltanteException("Una cuota de " + k.noFactu() + " no tiene DIA_PAGO");
                    }
                    l.add(new Cuota(l.size() + 1, Montos.r2(rs.getBigDecimal("MONTO")), d.toLocalDate()));
                }, k.noCia(), llave, noCliente);
        if (l.isEmpty()) {
            throw new DatoFaltanteException("La factura a credito " + k.noFactu() + " no tiene cuotas en ARFCRED (NO_ORDEN = " + llave + ")");
        }
        return l;
    }

    /** Guarda el resultado del envio. */
    public void guardarResultado(Clave k, ProceStatus estado, String codigo, String descripcion,
                                 String observaciones, String hash, LocalDateTime proximoReintento, int intentos) {
        jdbc.update("UPDATE FACTU.ARFAFE SET PROCE_STATUS = ?, PROCE_FECHA = SYSDATE, "
                        + "CDR = SUBSTR(?, 1, 200), CDR_OBSERVACION = SUBSTR(?, 1, 500), "
                        + "COD_HASH = NVL(?, COD_HASH), FEC_ENVIO = CASE WHEN ? IN ('E','O','T') THEN SYSDATE ELSE FEC_ENVIO END, "
                        + "INTENTOS = ?, PROX_REINTENTO = ? "
                        + "WHERE NO_CIA = ? AND TIPO_DOC = ? AND NO_FACTU = ?",
                estado.name(), (codigo == null ? "" : codigo + "|") + TextoSunat.nvl(descripcion), observaciones, hash,
                estado.name(), intentos, proximoReintento == null ? null : Timestamp.valueOf(proximoReintento),
                k.noCia(), k.tipoDoc(), k.noFactu());
    }

    static LocalDateTime fechaHora(Object o) {
        if (o == null) {
            return null;
        }
        if (o instanceof Timestamp t) {
            return t.toLocalDateTime();
        }
        if (o instanceof Date d) {
            return d.toLocalDate().atStartOfDay();
        }
        if (o instanceof LocalDateTime l) {
            return l;
        }
        if (o instanceof java.util.Date d) {
            return new Timestamp(d.getTime()).toLocalDateTime();
        }
        throw new IllegalArgumentException("Fecha no reconocida: " + o.getClass());
    }

    private static String s(Map<String, Object> f, String c) {
        Object o = f.get(c);
        return o == null ? "" : o.toString().trim();
    }

    private static BigDecimal n(Map<String, Object> f, String c) {
        Object o = f.get(c);
        return o == null ? BigDecimal.ZERO : new BigDecimal(o.toString());
    }

    private static BigDecimal bd(ResultSet rs, String c) throws SQLException {
        BigDecimal v = rs.getBigDecimal(c);
        return v == null ? BigDecimal.ZERO : v;
    }
}
