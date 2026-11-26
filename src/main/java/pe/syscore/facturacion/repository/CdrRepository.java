package pe.syscore.facturacion.repository;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import pe.syscore.facturacion.domain.ResultadoCdr;

/** FACTU.SUNAT_CDR: un CDR por documento o lote; un reenvio lo reemplaza. */
@Repository
public class CdrRepository {

    private final JdbcTemplate jdbc;

    public CdrRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public void guardar(String noCia, String tipoDoc, String noDocu, ResultadoCdr cdr) {
        int n = jdbc.update("UPDATE FACTU.SUNAT_CDR SET COD_RESPUESTA = ?, DESCRIPCION = SUBSTR(?, 1, 1000), "
                        + "OBSERVACIONES = ?, NOMBRE_ARCHIVO = ?, CDR_ZIP = ?, FEC_CDR = SYSDATE, "
                        + "FEC_MODI = SYSDATE, USU_MODI = USER WHERE NO_CIA = ? AND TIPO_DOC = ? AND NO_DOCU = ?",
                cdr.codigo(), cdr.descripcion(), String.join("\n", cdr.observaciones()), cdr.nombreArchivo(), cdr.zip(),
                noCia, tipoDoc, noDocu);
        if (n == 0) {
            jdbc.update("INSERT INTO FACTU.SUNAT_CDR (NO_CIA, TIPO_DOC, NO_DOCU, COD_RESPUESTA, DESCRIPCION, OBSERVACIONES, "
                            + "NOMBRE_ARCHIVO, CDR_ZIP, FEC_CDR, FEC_CREA, USU_CREA) "
                            + "VALUES (?, ?, ?, ?, SUBSTR(?, 1, 1000), ?, ?, ?, SYSDATE, SYSDATE, USER)",
                    noCia, tipoDoc, noDocu, cdr.codigo(), cdr.descripcion(), String.join("\n", cdr.observaciones()),
                    cdr.nombreArchivo(), cdr.zip());
        }
    }
}
