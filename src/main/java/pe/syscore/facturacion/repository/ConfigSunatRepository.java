package pe.syscore.facturacion.repository;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * Parametros de FACTU.CONFIG_SUNAT por compania. Se releen cada 60 s, asi un
 * cambio de lote o plazo no requiere reiniciar el servicio. Las claves NO
 * se leen de aqui (variables de entorno, seccion 3.11).
 */
@Repository
public class ConfigSunatRepository {

    private static final long VIGENCIA_MS = 60_000;

    private final JdbcTemplate jdbc;
    private final Map<String, Map<String, String>> cache = new ConcurrentHashMap<>();
    private final Map<String, Long> leido = new ConcurrentHashMap<>();

    public ConfigSunatRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    private Map<String, String> valores(String noCia) {
        Long t = leido.get(noCia);
        if (t == null || System.currentTimeMillis() - t > VIGENCIA_MS) {
            Map<String, String> m = new ConcurrentHashMap<>();
            jdbc.query("SELECT CODIGO, VALOR FROM FACTU.CONFIG_SUNAT WHERE NO_CIA = ? AND NVL(ACTIVO, 'S') = 'S'",
                    rs -> {
                        if (rs.getString(2) != null) {
                            m.put(rs.getString(1), rs.getString(2));
                        }
                    }, noCia);
            cache.put(noCia, m);
            leido.put(noCia, System.currentTimeMillis());
        }
        return cache.get(noCia);
    }

    public String texto(String noCia, String codigo, String defecto) {
        String v = valores(noCia).get(codigo);
        return v == null || v.isBlank() ? defecto : v.trim();
    }

    public int entero(String noCia, String codigo, int defecto) {
        try {
            return Integer.parseInt(texto(noCia, codigo, String.valueOf(defecto)));
        } catch (NumberFormatException e) {
            return defecto;
        }
    }

    /** Fecha en formato DD/MM/YYYY; null si no existe. */
    public LocalDate fecha(String noCia, String codigo) {
        String v = texto(noCia, codigo, null);
        return v == null ? null : LocalDate.parse(v, DateTimeFormatter.ofPattern("dd/MM/yyyy"));
    }

    /**
     * Bloquea la fila HORA_RESUMEN hasta el fin de la transaccion: un solo
     * proceso numera lotes RA y RC a la vez (seccion 3.7). Debe llamarse
     * dentro de una transaccion.
     */
    public void bloquearNumeracionLotes(String noCia) {
        jdbc.queryForList("SELECT VALOR FROM FACTU.CONFIG_SUNAT WHERE NO_CIA = ? AND CODIGO = 'HORA_RESUMEN' FOR UPDATE",
                String.class, noCia);
    }
}
