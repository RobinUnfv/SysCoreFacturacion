package pe.syscore.facturacion.domain;

import java.util.List;

/** Contenido del CDR (ApplicationResponse). */
public record ResultadoCdr(String codigo, String descripcion, List<String> observaciones, String urlQr,
                           String nombreArchivo, byte[] zip) {

    public String observacionesTexto() {
        return String.join("; ", observaciones);
    }
}
