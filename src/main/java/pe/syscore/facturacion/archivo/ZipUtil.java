package pe.syscore.facturacion.archivo;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

/** ZIP en memoria: un XML por archivo, y lectura del ZIP del CDR. */
public final class ZipUtil {

    /** Limite para no descomprimir archivos maliciosos (zip bomb). */
    private static final long MAX_DESCOMPRIMIDO = 20L * 1024 * 1024;

    private ZipUtil() {
    }

    public static byte[] comprimir(String nombreXml, byte[] xml) {
        try {
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            try (ZipOutputStream zos = new ZipOutputStream(bos)) {
                zos.putNextEntry(new ZipEntry(nombreXml));
                zos.write(xml);
                zos.closeEntry();
            }
            return bos.toByteArray();
        } catch (IOException e) {
            throw new IllegalStateException("No se pudo crear el ZIP " + nombreXml, e);
        }
    }

    public static Map<String, byte[]> descomprimir(byte[] zip) {
        Map<String, byte[]> archivos = new LinkedHashMap<>();
        long total = 0;
        try (ZipInputStream zis = new ZipInputStream(new ByteArrayInputStream(zip))) {
            ZipEntry e;
            byte[] buf = new byte[8192];
            while ((e = zis.getNextEntry()) != null) {
                if (e.isDirectory()) {
                    continue;
                }
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                int n;
                while ((n = zis.read(buf)) > 0) {
                    total += n;
                    if (total > MAX_DESCOMPRIMIDO) {
                        throw new IllegalStateException("El ZIP descomprimido supera 20 MB");
                    }
                    out.write(buf, 0, n);
                }
                archivos.put(e.getName(), out.toByteArray());
            }
        } catch (IOException ex) {
            throw new IllegalStateException("ZIP invalido: " + ex.getMessage(), ex);
        }
        return archivos;
    }
}
