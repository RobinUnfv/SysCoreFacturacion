package pe.syscore.facturacion.domain;

/** Datos de transporte de la guia (FACTU.ARFAGE). */
public record Transporte(
        String modalidad,
        String rucTransportista,
        String nombreTransportista,
        String mtcTransportista,
        String placa,
        String tuc,
        String placasSecundarias,
        String tipoDocConductor,
        String numDocConductor,
        String nombresConductor,
        String apellidosConductor,
        String licencia,
        boolean vehiculoM1L,
        boolean transbordo) {

    public boolean publico() {
        return "01".equals(modalidad);
    }

    public boolean privado() {
        return "02".equals(modalidad);
    }
}
