package pe.syscore.facturacion.sunat.rest;

/**
 * Error de la API GRE. datos=true: SUNAT rechazo el contenido (HTTP 400/422,
 * no se reintenta); datos=false: red, token o servidor (se reintenta).
 */
public class GreApiException extends Exception {

    private static final long serialVersionUID = 1L;

    private final int status;
    private final String codigo;
    private final boolean datos;

    public GreApiException(String mensaje, int status, String codigo, boolean datos, Throwable causa) {
        super(mensaje, causa);
        this.status = status;
        this.codigo = codigo;
        this.datos = datos;
    }

    public int status() {
        return status;
    }

    public String codigo() {
        return codigo;
    }

    public boolean datos() {
        return datos;
    }
}
