package pe.syscore.facturacion.archivo;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.LocalDate;
import org.springframework.stereotype.Component;
import pe.syscore.facturacion.config.SyscoreProperties;
import pe.syscore.facturacion.repository.ConfigSunatRepository;

/**
 * Guarda el XML firmado y el ZIP enviado en disco (D3):
 * RUTA_ARCHIVOS\{RUC}\{AAAA}\{MM}\nombre.xml. El CDR va a SUNAT_CDR.
 * Escribe en un temporal y lo renombra para no dejar archivos a medias.
 */
@Component
public class ArchivoStorage {

    private final ConfigSunatRepository config;
    private final SyscoreProperties props;

    public ArchivoStorage(ConfigSunatRepository config, SyscoreProperties props) {
        this.config = config;
        this.props = props;
    }

    public Path guardar(String noCia, String ruc, LocalDate fecha, String nombre, byte[] xml, byte[] zip) {
        String base = config.texto(noCia, "RUTA_ARCHIVOS", props.rutaArchivosDefecto());
        Path dir = Path.of(base, ruc, String.valueOf(fecha.getYear()), String.format("%02d", fecha.getMonthValue()));
        try {
            Files.createDirectories(dir);
            escribir(dir.resolve(nombre + ".xml"), xml);
            escribir(dir.resolve(nombre + ".zip"), zip);
            return dir.resolve(nombre + ".xml");
        } catch (IOException e) {
            throw new UncheckedIOException("No se pudo guardar " + nombre + " en " + dir, e);
        }
    }

    private static void escribir(Path destino, byte[] datos) throws IOException {
        Path tmp = destino.resolveSibling(destino.getFileName() + ".tmp");
        Files.write(tmp, datos);
        Files.move(tmp, destino, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
    }
}
