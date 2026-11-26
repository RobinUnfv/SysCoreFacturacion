package pe.syscore.facturacion.repository;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * Catalogos de CONTA.TABLAS_SUNAT_FE: clase 2 moneda, clase 6 documento de
 * identidad. Para estas clases VALOR es el codigo interno y CODIGO el de SUNAT.
 */
@Repository
public class CatalogoRepository {

    private final JdbcTemplate jdbc;
    private final Map<String, String> cache = new ConcurrentHashMap<>();

    public CatalogoRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** SOL -> PEN, DOL -> USD, EUR -> EUR (clase 2). */
    public String moneda(String monedaInterna) {
        String m = monedaInterna == null ? "SOL" : monedaInterna.trim().toUpperCase();
        String r = buscar(2, m);
        if (r != null) {
            return r;
        }
        if (m.length() == 3 && List.of("PEN", "USD", "EUR").contains(m)) {
            return m;
        }
        throw new DatoFaltanteException("La moneda " + m + " no tiene codigo SUNAT en TABLAS_SUNAT_FE clase 2 (VALOR)");
    }

    /**
     * ARFAFE.TIPO_DOC_CLI (DNI, RUC, CE...) -> Cat. 06. Si esta vacio se deduce
     * por la longitud del numero: 11 RUC, 8 DNI.
     */
    public String documentoIdentidad(String tipoInterno, String numero) {
        String t = tipoInterno == null ? "" : tipoInterno.trim().toUpperCase();
        if (!t.isEmpty()) {
            String r = buscar(6, t);
            if (r != null) {
                return r;
            }
            if (t.matches("[014567A]")) {
                return t;
            }
        }
        String n = numero == null ? "" : numero.replaceAll("[^0-9]", "");
        if (n.length() == 11) {
            return "6";
        }
        if (n.length() == 8) {
            return "1";
        }
        return "0";
    }

    /** true si el codigo existe en la clase (p. ej. motivo de NC en la 9). */
    public boolean existe(int clase, String codigo) {
        Integer n = jdbc.queryForObject("SELECT COUNT(*) FROM CONTA.TABLAS_SUNAT_FE WHERE CLASE = ? AND CODIGO = ?",
                Integer.class, clase, codigo);
        return n != null && n > 0;
    }

    private String buscar(int clase, String valor) {
        String clave = clase + "|" + valor;
        String r = cache.get(clave);
        if (r == null) {
            List<String> l = jdbc.queryForList(
                    "SELECT CODIGO FROM CONTA.TABLAS_SUNAT_FE WHERE CLASE = ? AND VALOR = ? AND CODIGO <> '99999999' ORDER BY CODIGO",
                    String.class, clase, valor);
            if (l.isEmpty()) {
                return null;
            }
            r = l.get(0);
            cache.put(clave, r);
        }
        return r;
    }
}
