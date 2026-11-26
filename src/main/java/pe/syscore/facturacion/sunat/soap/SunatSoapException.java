package pe.syscore.facturacion.sunat.soap;

/**
 * Error del servicio billService. codigo: numero de SUNAT del SOAP Fault
 * (p. ej. 0306, 2335) o "IO"/"HTTP" si no hubo respuesta de SUNAT.
 */
public class SunatSoapException extends Exception {

    private static final long serialVersionUID = 1L;

    private final String codigo;
    private final boolean comunicacion;

    public SunatSoapException(String codigo, String mensaje, boolean comunicacion, Throwable causa) {
        super(mensaje, causa);
        this.codigo = codigo;
        this.comunicacion = comunicacion;
    }

    public String codigo() {
        return codigo;
    }

    /** true si no se llego a SUNAT o no respondio (red, timeout, HTTP 5xx). */
    public boolean comunicacion() {
        return comunicacion;
    }
}
