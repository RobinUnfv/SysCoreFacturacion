package pe.syscore.facturacion.domain;

/**
 * Estado del envio a SUNAT (PROCE_STATUS en ARFAFE y ARFAGE; ESTADO en
 * COMUNICACION_BAJA y T_RESUMEN_DIARIO).
 */
public enum ProceStatus {
    /** Pendiente de envio. */
    N,
    /** Tomado por un job (bloqueado mientras se procesa). */
    B,
    /** Enviado, con ticket; falta la respuesta. */
    P,
    /** Aceptado por SUNAT. */
    E,
    /** Aceptado con observaciones. */
    O,
    /** Rechazado por SUNAT (no se reenvia). */
    T,
    /** Error tecnico; se reintenta. */
    X,
    /** Revision manual: supero los reintentos o falta un dato. */
    M;

    public boolean aceptado() {
        return this == E || this == O;
    }
}
