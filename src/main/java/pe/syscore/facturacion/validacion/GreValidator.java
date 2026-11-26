package pe.syscore.facturacion.validacion;

import java.util.ArrayList;
import java.util.List;
import pe.syscore.facturacion.domain.GuiaRemision;
import pe.syscore.facturacion.domain.LineaGuia;
import pe.syscore.facturacion.domain.Transporte;
import pe.syscore.facturacion.util.Montos;
import pe.syscore.facturacion.util.TextoSunat;

/**
 * Reglas de la GRE revisadas antes del envio. Son las mismas de
 * FACTU.PR_GUIA.VALIDAR_GUIA; se repiten aqui por si la guia se modifico
 * despues de emitirla.
 */
public final class GreValidator {

    private GreValidator() {
    }

    public static List<String> validar(GuiaRemision g) {
        List<String> e = new ArrayList<>();
        if (TextoSunat.vacio(g.destinatario().numeroDocumento()) || TextoSunat.vacio(g.destinatario().nombre())) {
            e.add("Falta el documento o el nombre del destinatario");
        }
        String m = g.motivoTraslado();
        if (TextoSunat.vacio(m)) {
            e.add("Falta el motivo de traslado");
        }
        if ("13".equals(m) && TextoSunat.vacio(g.descMotivo())) {
            e.add("El motivo 13 requiere descripcion");
        }
        if ("03".equals(m) && g.comprador() == null) {
            e.add("El motivo 03 requiere el comprador");
        }
        if ("04".equals(m)) {
            if (!g.emisor().ruc().equals(g.destinatario().numeroDocumento())) {
                e.add("En el motivo 04 el destinatario debe ser la misma empresa");
            }
            if (TextoSunat.vacio(g.partidaCodEstab()) || TextoSunat.vacio(g.llegadaCodEstab())) {
                e.add("El motivo 04 requiere el codigo de establecimiento de partida y de llegada");
            }
        }
        if (g.fechaInicioTraslado().isBefore(g.fechaEmision())) {
            e.add("La fecha de inicio del traslado es anterior a la emision");
        }
        if (!Montos.positivo(g.pesoBruto())) {
            e.add("El peso bruto debe ser mayor a cero");
        }
        Transporte t = g.transporte();
        if (t.publico()) {
            if (!TextoSunat.nvl(t.rucTransportista()).matches("\\d{11}")) {
                e.add("Transporte publico: el RUC del transportista debe tener 11 digitos");
            }
            if (TextoSunat.vacio(t.nombreTransportista())) {
                e.add("Transporte publico: falta la razon social del transportista");
            }
        } else if (t.privado()) {
            if (!t.vehiculoM1L()) {
                if (TextoSunat.placa(t.placa()).isEmpty()) {
                    e.add("Transporte privado: falta la placa");
                }
                if (TextoSunat.vacio(t.numDocConductor()) || TextoSunat.vacio(t.nombresConductor())
                        || TextoSunat.vacio(t.apellidosConductor()) || TextoSunat.vacio(t.licencia())) {
                    e.add("Transporte privado: faltan datos del conductor");
                }
            }
        } else {
            e.add("La modalidad de transporte debe ser 01 o 02");
        }
        if (!TextoSunat.nvl(g.partidaUbigeo()).matches("\\d{6}") || TextoSunat.vacio(g.partidaDireccion())) {
            e.add("Punto de partida sin ubigeo valido o sin direccion");
        }
        if (!TextoSunat.nvl(g.llegadaUbigeo()).matches("\\d{6}") || TextoSunat.vacio(g.llegadaDireccion())) {
            e.add("Punto de llegada sin ubigeo valido o sin direccion");
        }
        if (g.lineas().isEmpty()) {
            e.add("La guia no tiene bienes");
        }
        for (LineaGuia l : g.lineas()) {
            if (!Montos.positivo(l.cantidad()) || TextoSunat.vacio(l.unidad()) || "-".equals(l.unidad())) {
                e.add("Linea " + l.consecutivo() + ": sin unidad SUNAT o cantidad no positiva");
            }
        }
        return e;
    }
}
