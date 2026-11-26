package pe.syscore.facturacion.repository;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import pe.syscore.facturacion.config.SyscoreProperties;
import pe.syscore.facturacion.domain.Emisor;

/**
 * Emisor: RUC y razon social de FACTU.ARFAMC (T2); establecimiento, direccion
 * y ubigeo de FACTU.SUCURSAL_PTOVTA (A2). La sucursal del comprobante sale del
 * usuario que lo registro: ARFAFE.USU_CREA -> FACTU.V_SYSCORE_USUARIO.COD_SUC (T1).
 */
@Repository
public class EmisorRepository {

    private final JdbcTemplate jdbc;
    private final SyscoreProperties props;
    private final Map<String, Emisor> cache = new ConcurrentHashMap<>();
    private final Map<String, BigDecimal> tasas = new ConcurrentHashMap<>();

    public EmisorRepository(JdbcTemplate jdbc, SyscoreProperties props) {
        this.jdbc = jdbc;
        this.props = props;
    }

    /** RUC (NO_CLIENTE_ONLINE) y razon social completa. */
    public String[] empresa(String noCia) {
        List<String[]> l = jdbc.query("SELECT NO_CLIENTE_ONLINE, RAZON_SOCIAL FROM FACTU.ARFAMC WHERE NO_CIA = ?",
                (rs, i) -> new String[]{rs.getString(1), rs.getString(2)}, noCia);
        if (l.isEmpty() || l.get(0)[0] == null || l.get(0)[1] == null) {
            throw new DatoFaltanteException("FACTU.ARFAMC de la compania " + noCia + " no tiene NO_CLIENTE_ONLINE o RAZON_SOCIAL");
        }
        return new String[]{l.get(0)[0].trim(), l.get(0)[1].trim()};
    }

    /** Tasa de IGV de CONTA.ARCGIV (T13). Sin tasa, v2 no arranca. */
    public BigDecimal tasaIgv(String noCia) {
        return tasas.computeIfAbsent(noCia, cia -> {
            List<BigDecimal> l = jdbc.queryForList(
                    "SELECT X.PORCENTAJE FROM CONTA.ARCGIV X, FACTU.ARFAMC Z "
                            + "WHERE Z.NO_CIA = ? AND X.NO_CIA = Z.NO_CIA AND X.TIPO_TASA = Z.TIPO_TASA_IGV AND X.CLAVE = Z.CLAVE",
                    BigDecimal.class, cia);
            if (l.isEmpty() || l.get(0) == null) {
                throw new IllegalStateException("No se encontro la tasa de IGV en CONTA.ARCGIV para la compania " + cia);
            }
            return l.get(0);
        });
    }

    /** Sucursal del usuario que registro el comprobante (T1). */
    public String sucursalDeUsuario(String noCia, String usuario) {
        List<String> l = jdbc.queryForList(
                "SELECT COD_SUC FROM FACTU.V_SYSCORE_USUARIO WHERE NO_CIA = ? AND USUARIO = ?",
                String.class, noCia, usuario == null ? "" : usuario.trim());
        if (l.isEmpty() || l.get(0) == null || l.get(0).isBlank()) {
            throw new DatoFaltanteException("El usuario " + usuario + " no tiene sucursal (COD_SUC) en FACTU.ARFAUSU");
        }
        return l.get(0).trim();
    }

    /** Emisor con los datos de la sucursal. Si la sucursal tiene varios puntos de venta, deben tener el mismo establecimiento. */
    public Emisor emisor(String noCia, String codSucursal, String codPtoVta) {
        String clave = noCia + "|" + codSucursal + "|" + (codPtoVta == null ? "*" : codPtoVta);
        Emisor e = cache.get(clave);
        if (e != null) {
            return e;
        }
        String[] emp = empresa(noCia);
        List<Map<String, Object>> filas = jdbc.queryForList(
                "SELECT S.COD_EST_SUNAT, S.DIRECCION, S.NOM_COMERCIAL, S.CODI_DEPA, S.CODI_PROV, S.CODI_DIST, "
                        + "(SELECT D.DESC_DEPA FROM CXC.ARCCDP D WHERE D.NO_CIA = S.NO_CIA AND D.CODI_DEPA = S.CODI_DEPA) DEPA, "
                        + "(SELECT P.DESC_PROV FROM CXC.ARCCPR P WHERE P.NO_CIA = S.NO_CIA AND P.CODI_DEPA = S.CODI_DEPA "
                        + "   AND P.CODI_PROV = S.CODI_PROV) PROV, "
                        + "(SELECT I.DESC_DIST FROM CXC.ARCCDI I WHERE I.NO_CIA = S.NO_CIA AND I.CODI_DEPA = S.CODI_DEPA "
                        + "   AND I.CODI_PROV = S.CODI_PROV AND I.CODI_DIST = S.CODI_DIST) DIST "
                        + "FROM FACTU.SUCURSAL_PTOVTA S "
                        + "WHERE S.NO_CIA = ? AND S.COD_SUCURSAL = ?"
                        + (codPtoVta == null ? "" : " AND S.COD_PTO_VTA = ?"),
                codPtoVta == null ? new Object[]{noCia, codSucursal} : new Object[]{noCia, codSucursal, codPtoVta});
        if (filas.isEmpty()) {
            throw new DatoFaltanteException("No existe la sucursal " + codSucursal + " en FACTU.SUCURSAL_PTOVTA");
        }
        long establecimientos = filas.stream().map(f -> String.valueOf(f.get("COD_EST_SUNAT"))).distinct().count();
        if (establecimientos > 1) {
            throw new DatoFaltanteException("La sucursal " + codSucursal
                    + " tiene puntos de venta con distinto COD_EST_SUNAT; no se puede elegir el establecimiento");
        }
        Map<String, Object> f = filas.get(0);
        String est = s(f.get("COD_EST_SUNAT"));
        if (est.isEmpty()) {
            throw new DatoFaltanteException("La sucursal " + codSucursal + " no tiene COD_EST_SUNAT");
        }
        e = new Emisor(emp[0], emp[1], s(f.get("NOM_COMERCIAL")), est,
                s(f.get("CODI_DEPA")) + s(f.get("CODI_PROV")) + s(f.get("CODI_DIST")),
                s(f.get("DEPA")).toUpperCase(), s(f.get("PROV")).toUpperCase(), s(f.get("DIST")).toUpperCase(),
                s(f.get("DIRECCION")));
        cache.put(clave, e);
        return e;
    }

    /** Emisor minimo para RA y RC (RUC y razon social). */
    public Emisor emisorLote(String noCia) {
        String[] emp = empresa(noCia);
        return new Emisor(emp[0], emp[1], null, null, null, null, null, null, null);
    }

    /** Monto en letras con la funcion de la base (T6), para que coincida con el impreso. */
    public String montoEnLetras(BigDecimal total, String monedaInterna) {
        String funcion = props.funcionLetras();
        if (!funcion.matches("[A-Za-z0-9_.$#]+")) {
            throw new IllegalStateException("syscore.funcion-letras no es un nombre valido: " + funcion);
        }
        return jdbc.queryForObject("SELECT " + funcion + "(?, ?) FROM DUAL", String.class, total, monedaInterna);
    }

    private static String s(Object o) {
        return o == null ? "" : o.toString().trim();
    }
}
