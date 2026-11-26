package pe.syscore.facturacion.repository;

/**
 * Falta un dato en la base para armar el documento (sucursal, unidad SUNAT,
 * descripcion...). El documento pasa a revision manual (M) con este mensaje.
 */
public class DatoFaltanteException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    public DatoFaltanteException(String mensaje) {
        super(mensaje);
    }
}
