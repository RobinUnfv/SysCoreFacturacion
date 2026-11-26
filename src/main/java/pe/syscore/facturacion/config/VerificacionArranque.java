package pe.syscore.facturacion.config;

import java.util.ArrayList;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import pe.syscore.facturacion.firma.CertificadoProvider;
import pe.syscore.facturacion.repository.EmisorRepository;

/**
 * Al iniciar revisa que la base tenga los objetos de INSTALAR_SysCoreFacturacion_v2.sql,
 * que exista la tasa de IGV y el RUC de cada compania, y que el certificado
 * este vigente. Si algo falta, el servicio no arranca y el log dice que.
 */
@Component
public class VerificacionArranque implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(VerificacionArranque.class);

    /** Tabla.columna que deben existir (una por cada script). */
    private static final String[][] COLUMNAS = {
            {"ARFAGE", "COD_SUCURSAL"}, {"ARFAGL", "MEDIDA"}, {"SUNAT_CDR", "CDR_ZIP"},
            {"SUNAT_BITACORA", "NRO_INTENTO"}, {"T_RESUMEN_DIARIO_DET", "LINEA"},
            {"T_RESUMEN_DIARIO", "NOMBRE_ARCHIVO"}, {"COMUNICACION_BAJA", "TIPO_ENVIO"},
            {"ARFAFE", "INTENTOS"}, {"ARFAFE", "PROX_REINTENTO"}, {"V_SYSCORE_USUARIO", "COD_SUC"}};

    private final SyscoreProperties props;
    private final JdbcTemplate jdbc;
    private final EmisorRepository emisores;
    private final CertificadoProvider certificados;

    public VerificacionArranque(SyscoreProperties props, JdbcTemplate jdbc, EmisorRepository emisores,
                                CertificadoProvider certificados) {
        this.props = props;
        this.jdbc = jdbc;
        this.emisores = emisores;
        this.certificados = certificados;
    }

    @Override
    public void run(ApplicationArguments args) {
        if (!props.verificarArranque()) {
            log.warn("Verificacion de arranque desactivada (syscore.verificar-arranque=false)");
            return;
        }
        List<String> faltan = new ArrayList<>();
        for (String[] tc : COLUMNAS) {
            Integer n = jdbc.queryForObject("SELECT COUNT(*) FROM ALL_TAB_COLUMNS WHERE OWNER = 'FACTU' "
                    + "AND TABLE_NAME = ? AND COLUMN_NAME = ?", Integer.class, tc[0], tc[1]);
            if (n == null || n == 0) {
                faltan.add("FACTU." + tc[0] + "." + tc[1]);
            }
        }
        if (!faltan.isEmpty()) {
            throw new IllegalStateException("Faltan objetos de base de datos (ejecutar INSTALAR_SysCoreFacturacion_v2.sql "
                    + "o revisar permisos de LLE): " + faltan);
        }
        for (String cia : props.companias()) {
            String[] emp = emisores.empresa(cia);
            log.info("Compania {}: RUC {}, {}, IGV {}%", cia, emp[0], emp[1], emisores.tasaIgv(cia));
        }
        certificados.cargar();
        certificados.verificarVigencia();
        log.info("Verificacion de arranque correcta; el certificado vence en {} dias", certificados.diasParaVencer());
    }
}
