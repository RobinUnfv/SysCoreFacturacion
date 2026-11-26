package pe.syscore.facturacion.domain;

/** Cliente del comprobante. tipoDocumento = Cat. 06 (6 RUC, 1 DNI, 4 CE, 7 pasaporte, 0 otros). */
public record Receptor(String tipoDocumento, String numeroDocumento, String nombre, String direccion) {
}
