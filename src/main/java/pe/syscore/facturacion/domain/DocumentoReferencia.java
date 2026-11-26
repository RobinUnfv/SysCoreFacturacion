package pe.syscore.facturacion.domain;

/** Documento que modifica una nota de credito (ARFAFE.TIPO_REFE_FACTU / NO_REFE_FACTU). */
public record DocumentoReferencia(TipoDocumento tipo, String serieNumero) {
}
