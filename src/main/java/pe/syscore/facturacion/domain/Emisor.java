package pe.syscore.facturacion.domain;

/**
 * Emisor: RUC y razon social de FACTU.ARFAMC (T2) y establecimiento de
 * FACTU.SUCURSAL_PTOVTA (A2, T1).
 */
public record Emisor(
        String ruc,
        String razonSocial,
        String nombreComercial,
        String codEstablecimiento,
        String ubigeo,
        String departamento,
        String provincia,
        String distrito,
        String direccion) {
}
