package pe.syscore.facturacion.sunat;

import pe.syscore.facturacion.domain.ProceStatus;

/**
 * Clasifica los codigos de SUNAT:
 * 0 aceptado; 0100-0999 excepcion del sistema o de comunicacion (se reintenta);
 * 1000-1999 excepcion por datos (no se corrige sola: revision manual);
 * 2000-3999 rechazo; 4000 o mas aceptado con observaciones.
 */
public final class CodigoRespuesta {

    private CodigoRespuesta() {
    }

    public static ProceStatus clasificar(String codigo, boolean conObservaciones) {
        int n = numero(codigo);
        if (n < 0) {
            return ProceStatus.X;
        }
        if (n == 0) {
            return conObservaciones ? ProceStatus.O : ProceStatus.E;
        }
        if (n < 1000) {
            return ProceStatus.X;
        }
        if (n < 2000) {
            return ProceStatus.M;
        }
        if (n < 4000) {
            return ProceStatus.T;
        }
        return ProceStatus.O;
    }

    /** Codigo numerico o -1 si no es un numero. */
    public static int numero(String codigo) {
        if (codigo == null) {
            return -1;
        }
        String c = codigo.trim();
        if (c.isEmpty() || !c.chars().allMatch(Character::isDigit)) {
            return -1;
        }
        return Integer.parseInt(c);
    }
}
