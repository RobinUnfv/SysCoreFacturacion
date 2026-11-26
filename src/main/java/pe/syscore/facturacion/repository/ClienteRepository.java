package pe.syscore.facturacion.repository;

import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * Direccion del cliente: siempre la tienda principal '001' de CXC.ARCCTDA (T4),
 * con departamento, provincia y distrito. Si no tiene, la direccion se omite
 * en el XML (no se envia '-----').
 */
@Repository
public class ClienteRepository {

    private final JdbcTemplate jdbc;

    public ClienteRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public String direccionPrincipal(String noCia, String noCliente) {
        if (noCliente == null || noCliente.isBlank()) {
            return null;
        }
        List<String> l = jdbc.queryForList(
                "SELECT TRIM(CD.DIRECCION || ' ' || UPPER(D.DESC_DEPA) || ' - ' || UPPER(P.DESC_PROV) || ' - ' || UPPER(DI.DESC_DIST)) "
                        + "FROM CXC.ARCCTDA CD "
                        + "LEFT JOIN CXC.ARCCDP D ON D.NO_CIA = CD.NO_CIA AND D.CODI_DEPA = CD.CODI_DEPA "
                        + "LEFT JOIN CXC.ARCCPR P ON P.NO_CIA = CD.NO_CIA AND P.CODI_DEPA = CD.CODI_DEPA AND P.CODI_PROV = CD.CODI_PROV "
                        + "LEFT JOIN CXC.ARCCDI DI ON DI.NO_CIA = CD.NO_CIA AND DI.CODI_DEPA = CD.CODI_DEPA "
                        + "      AND DI.CODI_PROV = CD.CODI_PROV AND DI.CODI_DIST = CD.CODI_DIST "
                        + "WHERE CD.NO_CIA = ? AND CD.NO_CLIENTE = ? AND CD.COD_TIENDA = '001' AND CD.DIRECCION IS NOT NULL",
                String.class, noCia, noCliente.trim());
        return l.isEmpty() ? null : l.get(0).replaceAll("( - )+$", "").trim();
    }
}
