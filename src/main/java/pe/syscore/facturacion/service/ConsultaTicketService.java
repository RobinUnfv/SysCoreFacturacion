package pe.syscore.facturacion.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import pe.syscore.facturacion.domain.ProceStatus;
import pe.syscore.facturacion.domain.ResultadoCdr;
import pe.syscore.facturacion.repository.AnulacionRepository;
import pe.syscore.facturacion.repository.AnulacionRepository.LoteEnviado;
import pe.syscore.facturacion.repository.CdrRepository;
import pe.syscore.facturacion.repository.ConfigSunatRepository;
import pe.syscore.facturacion.repository.GuiaRemisionRepository;
import pe.syscore.facturacion.repository.GuiaRemisionRepository.GuiaConTicket;
import pe.syscore.facturacion.repository.ResumenDiarioRepository;
import pe.syscore.facturacion.sunat.CodigoRespuesta;
import pe.syscore.facturacion.sunat.cdr.CdrParser;
import pe.syscore.facturacion.sunat.rest.GreApiException;
import pe.syscore.facturacion.sunat.rest.SunatGreClient;
import pe.syscore.facturacion.sunat.soap.SunatBillClient;
import pe.syscore.facturacion.sunat.soap.SunatSoapException;
import pe.syscore.facturacion.util.FechasSunat;

/** Consulta los tickets pendientes de RA, RC (getStatus) y guias (API GRE) y cierra su estado. */
@Service
public class ConsultaTicketService {

    private static final Logger log = LoggerFactory.getLogger(ConsultaTicketService.class);

    private final AnulacionRepository anulaciones;
    private final ResumenDiarioRepository resumenes;
    private final GuiaRemisionRepository guias;
    private final CdrRepository cdrs;
    private final ConfigSunatRepository config;
    private final SunatBillClient bill;
    private final SunatGreClient gre;
    private final PipelineEnvio pipeline;
    private final TransactionTemplate tx;

    public ConsultaTicketService(AnulacionRepository anulaciones, ResumenDiarioRepository resumenes,
                                 GuiaRemisionRepository guias, CdrRepository cdrs, ConfigSunatRepository config,
                                 SunatBillClient bill, SunatGreClient gre, PipelineEnvio pipeline, TransactionTemplate tx) {
        this.anulaciones = anulaciones;
        this.resumenes = resumenes;
        this.guias = guias;
        this.cdrs = cdrs;
        this.config = config;
        this.bill = bill;
        this.gre = gre;
        this.pipeline = pipeline;
        this.tx = tx;
    }

    public void lotes(String noCia) {
        for (LoteEnviado l : anulaciones.lotesRaConTicket(noCia)) {
            lote(l);
        }
        for (LoteEnviado l : resumenes.conTicket(noCia)) {
            lote(l);
        }
    }

    private void lote(LoteEnviado l) {
        long t0 = System.currentTimeMillis();
        String id = l.nombreArchivo() != null ? l.nombreArchivo() : "TICKET-" + l.ticket();
        try {
            SunatBillClient.EstadoTicket st = bill.getStatus(l.ticket());
            if (st.enProceso()) {
                cerrar(l, ProceStatus.P, "98", "En proceso en SUNAT", pipeline.proximaConsulta(l.noCia()), null);
                return;
            }
            if (st.cdrZip() == null) {
                cerrar(l, ProceStatus.M, st.statusCode(), "SUNAT respondio " + st.statusCode() + " sin CDR", null, null);
                pipeline.bitacora(l.noCia(), l.canal(), id, "GET_STATUS", l.ticket(), ProceStatus.P, ProceStatus.M,
                        st.statusCode(), "Sin CDR", t0);
                return;
            }
            ResultadoCdr cdr = CdrParser.leerZip("R-" + id + ".zip", st.cdrZip());
            ProceStatus estado = CodigoRespuesta.clasificar(cdr.codigo(), !cdr.observaciones().isEmpty());
            cerrar(l, estado, cdr.codigo(), cdr.descripcion(), null, cdr);
            pipeline.bitacora(l.noCia(), l.canal(), id, "GET_STATUS", l.ticket(), ProceStatus.P, estado,
                    cdr.codigo(), cdr.descripcion(), t0);
            log.info("{} ticket {} -> {} ({})", id, l.ticket(), estado, cdr.descripcion());
        } catch (SunatSoapException e) {
            if (e.comunicacion()) {
                cerrar(l, ProceStatus.P, e.codigo(), e.getMessage(), pipeline.proximaConsulta(l.noCia()), null);
            } else {
                cerrar(l, ProceStatus.M, e.codigo(), e.getMessage(), null, null);
            }
            pipeline.bitacora(l.noCia(), l.canal(), id, "GET_STATUS", l.ticket(), ProceStatus.P,
                    e.comunicacion() ? ProceStatus.P : ProceStatus.M, e.codigo(), e.getMessage(), t0);
        } catch (Exception e) {
            log.error("{}: error al consultar el ticket {}", id, l.ticket(), e);
            cerrar(l, ProceStatus.P, "ERR", e.getMessage(), pipeline.proximaConsulta(l.noCia()), null);
        }
    }

    private void cerrar(LoteEnviado l, ProceStatus estado, String codigo, String descripcion,
                        java.time.LocalDateTime proxima, ResultadoCdr cdr) {
        tx.executeWithoutResult(s -> {
            anulaciones.cerrarPorTicket(l.noCia(), l.ticket(), estado, codigo, descripcion, proxima);
            if ("RC".equals(l.canal())) {
                resumenes.actualizar(l.noCia(), l.nombreArchivo(), estado, null, codigo, descripcion, proxima);
            }
            if (cdr != null) {
                cdrs.guardar(l.noCia(), l.canal(), l.nombreArchivo() != null ? l.nombreArchivo() : l.ticket(), cdr);
            }
        });
    }

    public void guias(String noCia) {
        int maxConsultas = config.entero(noCia, "GRE_MAX_CONSULTAS", 40);
        int espera = config.entero(noCia, "ESPERA_TICKET_SEG", 60);
        for (GuiaConTicket g : guias.conTicket(noCia)) {
            long t0 = System.currentTimeMillis();
            try {
                SunatGreClient.EstadoGre st = gre.consultar(g.ticket());
                if (st.enProceso()) {
                    guias.reprogramarConsulta(noCia, g.noGuia(), pipeline.proximaConsulta(noCia));
                    if (g.fechaTicket() != null
                            && g.fechaTicket().plusSeconds((long) maxConsultas * espera).isBefore(FechasSunat.ahora())) {
                        log.warn("ALERTA_PLAZO: la guia {} lleva mas de {} consultas en proceso (ticket {})",
                                g.noGuia(), maxConsultas, g.ticket());
                    }
                    continue;
                }
                ProceStatus estado;
                String codigo;
                String descripcion;
                String obs = null;
                String url = null;
                if (st.cdrZip() != null) {
                    ResultadoCdr cdr = CdrParser.leerZip("R-" + g.noGuia() + ".zip", st.cdrZip());
                    estado = CodigoRespuesta.clasificar(cdr.codigo(), !cdr.observaciones().isEmpty());
                    codigo = cdr.codigo();
                    descripcion = cdr.descripcion();
                    obs = cdr.observacionesTexto();
                    url = cdr.urlQr();
                    cdrs.guardar(noCia, "G", g.noGuia(), cdr);
                } else {
                    estado = "99".equals(st.codRespuesta()) ? ProceStatus.T : ProceStatus.M;
                    codigo = st.numError() != null ? st.numError() : st.codRespuesta();
                    descripcion = st.desError() != null ? st.desError() : "Respuesta sin CDR";
                }
                guias.guardarResultado(noCia, g.noGuia(), estado, codigo, descripcion, obs, url, null, null);
                pipeline.bitacora(noCia, "G", g.noGuia(), "GRE_TICKET", g.ticket(), ProceStatus.P, estado, codigo,
                        descripcion, t0);
                log.info("Guia {} -> {} ({})", g.noGuia(), estado, descripcion);
            } catch (GreApiException e) {
                guias.reprogramarConsulta(noCia, g.noGuia(), pipeline.proximaConsulta(noCia));
                pipeline.bitacora(noCia, "G", g.noGuia(), "GRE_TICKET", g.ticket(), ProceStatus.P, ProceStatus.P,
                        e.codigo(), e.getMessage(), t0);
            } catch (Exception e) {
                log.error("Guia {}: error al consultar el ticket", g.noGuia(), e);
                guias.reprogramarConsulta(noCia, g.noGuia(), pipeline.proximaConsulta(noCia));
            }
        }
    }
}
