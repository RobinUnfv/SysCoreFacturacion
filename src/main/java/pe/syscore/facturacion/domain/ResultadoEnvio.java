package pe.syscore.facturacion.domain;

/**
 * Resultado de un envio o consulta, ya traducido al estado que se guarda.
 *
 * @param estado      E, O, T, X, M o P
 * @param codigo      codigo de SUNAT (CDR, SOAP Fault o API) o interno
 * @param descripcion mensaje para el usuario
 * @param cdr         CDR si SUNAT lo devolvio
 * @param ticket      ticket (sendSummary / API GRE)
 */
public record ResultadoEnvio(ProceStatus estado, String codigo, String descripcion, ResultadoCdr cdr, String ticket) {

    public static ResultadoEnvio errorTecnico(String codigo, String descripcion) {
        return new ResultadoEnvio(ProceStatus.X, codigo, descripcion, null, null);
    }

    public static ResultadoEnvio revisionManual(String codigo, String descripcion) {
        return new ResultadoEnvio(ProceStatus.M, codigo, descripcion, null, null);
    }

    public static ResultadoEnvio conTicket(String ticket) {
        return new ResultadoEnvio(ProceStatus.P, null, "Ticket " + ticket, null, ticket);
    }
}
