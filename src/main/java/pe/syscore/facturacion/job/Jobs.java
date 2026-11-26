package pe.syscore.facturacion.job;

import java.util.function.Consumer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import pe.syscore.facturacion.config.SyscoreProperties;
import pe.syscore.facturacion.repository.ComprobanteRepository;
import pe.syscore.facturacion.repository.ConfigSunatRepository;
import pe.syscore.facturacion.repository.GuiaRemisionRepository;
import pe.syscore.facturacion.service.AlertaPlazoService;
import pe.syscore.facturacion.service.AnulacionService;
import pe.syscore.facturacion.service.ComprobanteService;
import pe.syscore.facturacion.service.ConsultaTicketService;
import pe.syscore.facturacion.service.GuiaRemisionService;
import pe.syscore.facturacion.service.ReprocesoService;

/**
 * Los jobs de v2 (seccion 5.1). Cada uno lee su propia cola, recorre todas
 * las companias (D7) y nunca deja que el error de una compania detenga a las demas.
 * Frecuencias en application.yml (syscore.jobs.*), en milisegundos.
 */
@Component
public class Jobs {

    private static final Logger log = LoggerFactory.getLogger(Jobs.class);

    private final SyscoreProperties props;
    private final ConfigSunatRepository config;
    private final ComprobanteRepository comprobantes;
    private final GuiaRemisionRepository guias;
    private final ComprobanteService comprobanteService;
    private final AnulacionService anulacionService;
    private final GuiaRemisionService guiaService;
    private final ConsultaTicketService tickets;
    private final ReprocesoService reproceso;
    private final AlertaPlazoService alertas;

    public Jobs(SyscoreProperties props, ConfigSunatRepository config, ComprobanteRepository comprobantes,
                GuiaRemisionRepository guias, ComprobanteService comprobanteService, AnulacionService anulacionService,
                GuiaRemisionService guiaService, ConsultaTicketService tickets, ReprocesoService reproceso,
                AlertaPlazoService alertas) {
        this.props = props;
        this.config = config;
        this.comprobantes = comprobantes;
        this.guias = guias;
        this.comprobanteService = comprobanteService;
        this.anulacionService = anulacionService;
        this.guiaService = guiaService;
        this.tickets = tickets;
        this.reproceso = reproceso;
        this.alertas = alertas;
    }

    /** ComprobanteJob: facturas, boletas y notas de credito por sendBill. */
    @Scheduled(initialDelayString = "${syscore.jobs.inicio:20000}", fixedDelayString = "${syscore.jobs.comprobante:15000}")
    public void comprobantes() {
        porCompania("ComprobanteJob", cia -> {
            for (ComprobanteRepository.Clave k : comprobantes.tomarPendientes(cia, config.entero(cia, "LOTE_ENVIO", 20))) {
                comprobanteService.procesar(k);
            }
        });
    }

    /** BajaJob: comunicaciones de baja (RA) de serie F. */
    @Scheduled(initialDelayString = "${syscore.jobs.inicio:20000}", fixedDelayString = "${syscore.jobs.baja:300000}")
    public void bajas() {
        porCompania("BajaJob", cia -> anulacionService.procesar(cia, "RA"));
    }

    /** ResumenDiarioJob: anulaciones de boletas y notas de serie B (RC, condicion 3). */
    @Scheduled(initialDelayString = "${syscore.jobs.inicio:20000}", fixedDelayString = "${syscore.jobs.resumen:300000}")
    public void resumenes() {
        porCompania("ResumenDiarioJob", cia -> anulacionService.procesar(cia, "RC"));
    }

    /** GreJob: guias de remision emitidas. */
    @Scheduled(initialDelayString = "${syscore.jobs.inicio:20000}", fixedDelayString = "${syscore.jobs.gre:15000}")
    public void guias() {
        if (!props.greHabilitada()) {
            return;
        }
        porCompania("GreJob", cia -> {
            for (GuiaRemisionRepository.Clave k : guias.tomarPendientes(cia, config.entero(cia, "GRE_LOTE", 10))) {
                guiaService.procesar(k);
            }
        });
    }

    /** TicketJob: tickets de RA, RC y guias. */
    @Scheduled(initialDelayString = "${syscore.jobs.inicio:20000}", fixedDelayString = "${syscore.jobs.ticket:60000}")
    public void tickets() {
        porCompania("TicketJob", cia -> {
            tickets.lotes(cia);
            if (props.greHabilitada()) {
                tickets.guias(cia);
            }
        });
    }

    /** ReprocesoJob: reintentos y filas abandonadas. */
    @Scheduled(initialDelayString = "${syscore.jobs.inicio:20000}", fixedDelayString = "${syscore.jobs.reproceso:600000}")
    public void reproceso() {
        porCompania("ReprocesoJob", reproceso::ejecutar);
    }

    /** Alerta de plazo, cada hora. */
    @Scheduled(initialDelayString = "${syscore.jobs.inicio:20000}", fixedDelayString = "${syscore.jobs.alerta:3600000}")
    public void alertaPlazo() {
        porCompania("AlertaPlazo", alertas::revisar);
    }

    /** Purga de SUNAT_BITACORA: dia 1 de cada mes a las 03:00. */
    @Scheduled(cron = "${syscore.jobs.purga:0 0 3 1 * *}", zone = "America/Lima")
    public void purga() {
        porCompania("PurgaBitacora", reproceso::purgarBitacora);
    }

    private void porCompania(String job, Consumer<String> accion) {
        for (String cia : props.companias()) {
            try {
                accion.accept(cia);
            } catch (Exception e) {
                log.error("{} compania {}: {}", job, cia, e.getMessage(), e);
            }
        }
    }
}
