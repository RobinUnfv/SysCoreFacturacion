package pe.syscore.facturacion.service;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import org.w3c.dom.Document;
import pe.syscore.facturacion.archivo.NombreArchivo;
import pe.syscore.facturacion.domain.Anulacion;
import pe.syscore.facturacion.domain.Emisor;
import pe.syscore.facturacion.domain.Lote;
import pe.syscore.facturacion.domain.ProceStatus;
import pe.syscore.facturacion.domain.TipoDocumento;
import pe.syscore.facturacion.repository.AnulacionRepository;
import pe.syscore.facturacion.repository.ConfigSunatRepository;
import pe.syscore.facturacion.repository.EmisorRepository;
import pe.syscore.facturacion.repository.ResumenDiarioRepository;
import pe.syscore.facturacion.sunat.CodigoRespuesta;
import pe.syscore.facturacion.sunat.soap.SunatBillClient;
import pe.syscore.facturacion.sunat.soap.SunatSoapException;
import pe.syscore.facturacion.ubl.SummaryDocumentsBuilder;
import pe.syscore.facturacion.ubl.VoidedDocumentsBuilder;
import pe.syscore.facturacion.util.FechasSunat;

/**
 * Anulaciones de FACTU.COMUNICACION_BAJA:
 * RA (comunicacion de baja) para serie F y RC (resumen diario, condicion 3)
 * para serie B (seccion 2.2).
 * Reglas:
 *  - solo se informa la baja de un comprobante que SUNAT ya acepto (E u O);
 *    si aun no se envia, la anulacion espera;
 *  - plazo: hasta PLAZO_BAJA_DIAS (7) dias calendario contados desde el dia
 *    siguiente a la emision (art. 14 RS 097-2012/SUNAT, modificado por la
 *    RS 000048-2026/SUNAT, vigente desde 01/01/2027). Fuera de plazo: M;
 *  - no se envian bajas registradas antes de FECHA_INICIO_BAJAS;
 *  - un lote agrupa comprobantes de una sola fecha de emision (cbc:ReferenceDate).
 */
@Service
public class AnulacionService {

    private static final Logger log = LoggerFactory.getLogger(AnulacionService.class);
    private static final int MAX_LINEAS = 100;

    private record LotePreparado(Lote lote, String nombre) {
    }

    private final AnulacionRepository anulaciones;
    private final ResumenDiarioRepository resumenes;
    private final ConfigSunatRepository config;
    private final EmisorRepository emisores;
    private final SunatBillClient bill;
    private final PipelineEnvio pipeline;
    private final TransactionTemplate tx;

    public AnulacionService(AnulacionRepository anulaciones, ResumenDiarioRepository resumenes,
                            ConfigSunatRepository config, EmisorRepository emisores, SunatBillClient bill,
                            PipelineEnvio pipeline, TransactionTemplate tx) {
        this.anulaciones = anulaciones;
        this.resumenes = resumenes;
        this.config = config;
        this.emisores = emisores;
        this.bill = bill;
        this.pipeline = pipeline;
        this.tx = tx;
    }

    /** canal: "RA" o "RC". */
    public void procesar(String noCia, String canal) {
        Emisor emisor = emisores.emisorLote(noCia);
        List<LotePreparado> lotes = reservarLotes(noCia, canal, emisor);
        for (LotePreparado lp : lotes) {
            enviar(noCia, canal, emisor, lp);
        }
    }

    /** En una transaccion con la numeracion bloqueada: filtra, agrupa por fecha de emision y numera. */
    private List<LotePreparado> reservarLotes(String noCia, String canal, Emisor emisor) {
        LocalDate hoy = FechasSunat.hoy();
        LocalDate desde = config.fecha(noCia, "FECHA_INICIO_BAJAS");
        int plazo = config.entero(noCia, "PLAZO_BAJA_DIAS", 7);
        TipoDocumento tipo = "RA".equals(canal) ? TipoDocumento.COMUNICACION_BAJA : TipoDocumento.RESUMEN_DIARIO;
        return tx.execute(st -> {
            config.bloquearNumeracionLotes(noCia);
            List<Anulacion> pendientes = anulaciones.tomarPendientes(noCia, canal, desde == null ? LocalDate.of(2000, 1, 1) : desde);
            Map<LocalDate, List<Anulacion>> grupos = new TreeMap<>();
            for (Anulacion a : pendientes) {
                if (a.fechaEmision().plusDays(plazo).isBefore(hoy)) {
                    anulaciones.marcarManual(noCia, a.noFactu(), "Fuera de plazo: la baja se envia hasta " + plazo
                            + " dias despues de la emision (" + a.fechaEmision() + "). Emitir una nota de credito.");
                    continue;
                }
                ProceStatus estadoDoc = estado(a.estadoComprobante());
                if (estadoDoc == ProceStatus.T || estadoDoc == ProceStatus.M) {
                    anulaciones.marcarManual(noCia, a.noFactu(), "El comprobante no fue aceptado por SUNAT (PROCE_STATUS "
                            + a.estadoComprobante() + "): revisar si necesita baja");
                    continue;
                }
                if (estadoDoc == null || !estadoDoc.aceptado()) {
                    continue; // espera a que el comprobante sea aceptado
                }
                grupos.computeIfAbsent(a.fechaEmision(), f -> new ArrayList<>()).add(a);
            }
            List<LotePreparado> lotes = new ArrayList<>();
            for (Map.Entry<LocalDate, List<Anulacion>> g : grupos.entrySet()) {
                List<Anulacion> todas = g.getValue();
                for (int i = 0; i < todas.size(); i += MAX_LINEAS) {
                    List<Anulacion> parte = todas.subList(i, Math.min(todas.size(), i + MAX_LINEAS));
                    int n = "RA".equals(canal) ? anulaciones.siguienteCorrelativoRa(noCia, hoy)
                            : resumenes.siguienteCorrelativo(noCia, hoy, g.getKey());
                    Lote lote = new Lote(tipo, noCia, hoy, g.getKey(), n, List.copyOf(parte));
                    String nombre = NombreArchivo.lote(emisor.ruc(), lote);
                    for (Anulacion a : parte) {
                        anulaciones.reservarLote(noCia, a.noFactu(), canal, hoy, n, nombre, a.tipoDocInterno());
                    }
                    if ("RC".equals(canal)) {
                        resumenes.reservar(noCia, g.getKey(), n, emisor.ruc(), nombre, parte);
                    }
                    lotes.add(new LotePreparado(lote, nombre));
                }
            }
            return lotes;
        });
    }

    private void enviar(String noCia, String canal, Emisor emisor, LotePreparado lp) {
        long t0 = System.currentTimeMillis();
        String nombre = lp.nombre();
        try {
            Document doc = "RA".equals(canal) ? VoidedDocumentsBuilder.construir(lp.lote(), emisor)
                    : SummaryDocumentsBuilder.construir(lp.lote(), emisor);
            PipelineEnvio.Paquete p = pipeline.preparar(doc, noCia, emisor.ruc(), lp.lote().fechaGeneracion(), nombre);
            String ticket = bill.sendSummary(p.nombreZip(), p.zip());
            actualizar(noCia, canal, nombre, ProceStatus.P, ticket, null, "Enviado, ticket " + ticket,
                    pipeline.proximaConsulta(noCia));
            pipeline.bitacora(noCia, canal, lp.lote().id(), "SEND_SUMMARY", ticket, ProceStatus.B, ProceStatus.P,
                    null, lp.lote().anulaciones().size() + " comprobantes", t0);
            log.info("{} enviado con ticket {} ({} comprobantes)", nombre, ticket, lp.lote().anulaciones().size());
        } catch (SunatSoapException e) {
            ProceStatus est = e.comunicacion() || e.codigo() == null ? ProceStatus.X : CodigoRespuesta.clasificar(e.codigo(), false);
            fallo(noCia, canal, lp, est, e.codigo(), e.getMessage(), t0);
        } catch (Exception e) {
            log.error("{}: error inesperado", nombre, e);
            fallo(noCia, canal, lp, ProceStatus.X, "ERR", e.getClass().getSimpleName() + ": " + e.getMessage(), t0);
        }
    }

    private void fallo(String noCia, String canal, LotePreparado lp, ProceStatus estado, String codigo, String mensaje, long t0) {
        // X: ReprocesoService devuelve las anulaciones a N cuando vence la espera (con un lote nuevo).
        actualizar(noCia, canal, lp.nombre(), estado, null, codigo, mensaje,
                estado == ProceStatus.X ? pipeline.reintento(noCia, 0).proximo() : null);
        pipeline.bitacora(noCia, canal, lp.lote().id(), "SEND_SUMMARY", null, ProceStatus.B, estado, codigo, mensaje, t0);
        log.warn("{} -> {} ({})", lp.nombre(), estado, mensaje);
    }

    private void actualizar(String noCia, String canal, String nombre, ProceStatus estado, String ticket, String codigo,
                            String descripcion, java.time.LocalDateTime proximo) {
        tx.executeWithoutResult(st -> {
            anulaciones.actualizarLote(noCia, nombre, estado, ticket, codigo, descripcion, proximo);
            if ("RC".equals(canal)) {
                resumenes.actualizar(noCia, nombre, estado, ticket, codigo, descripcion, proximo);
            }
        });
    }

    private static ProceStatus estado(String s) {
        if (s == null || s.isBlank()) {
            return null;
        }
        try {
            return ProceStatus.valueOf(s.trim());
        } catch (IllegalArgumentException e) {
            return null;
        }
    }
}
