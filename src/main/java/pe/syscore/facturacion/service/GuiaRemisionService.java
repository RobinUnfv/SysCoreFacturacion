package pe.syscore.facturacion.service;

import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.w3c.dom.Document;
import pe.syscore.facturacion.archivo.NombreArchivo;
import pe.syscore.facturacion.domain.GuiaRemision;
import pe.syscore.facturacion.domain.ProceStatus;
import pe.syscore.facturacion.domain.TipoDocumento;
import pe.syscore.facturacion.repository.DatoFaltanteException;
import pe.syscore.facturacion.repository.GuiaRemisionRepository;
import pe.syscore.facturacion.repository.GuiaRemisionRepository.Clave;
import pe.syscore.facturacion.sunat.rest.GreApiException;
import pe.syscore.facturacion.sunat.rest.SunatGreClient;
import pe.syscore.facturacion.ubl.DespatchAdviceBuilder;
import pe.syscore.facturacion.validacion.GreValidator;

/**
 * Procesa una guia de remision remitente: valida, arma el XML, firma, envia a
 * la API GRE y guarda el ticket. La respuesta la consulta ConsultaTicketService.
 */
@Service
public class GuiaRemisionService {

    private static final Logger log = LoggerFactory.getLogger(GuiaRemisionService.class);

    private final GuiaRemisionRepository guias;
    private final SunatGreClient gre;
    private final PipelineEnvio pipeline;

    public GuiaRemisionService(GuiaRemisionRepository guias, SunatGreClient gre, PipelineEnvio pipeline) {
        this.guias = guias;
        this.gre = gre;
        this.pipeline = pipeline;
    }

    public void procesar(Clave k) {
        long t0 = System.currentTimeMillis();
        try {
            GuiaRemision g = guias.cargar(k);
            List<String> errores = GreValidator.validar(g);
            if (!errores.isEmpty()) {
                manual(k, "VAL", String.join("; ", errores), t0);
                return;
            }
            Document doc = DespatchAdviceBuilder.construir(g);
            String nombre = NombreArchivo.comprobante(g.emisor().ruc(), TipoDocumento.GUIA, g.noGuia());
            PipelineEnvio.Paquete p = pipeline.preparar(doc, k.noCia(), g.emisor().ruc(), g.fechaEmision(), nombre);
            String ticket = gre.enviar(nombre, p.nombreZip(), p.zip());
            guias.guardarEnvio(k, ticket, p.hash(), nombre);
            pipeline.bitacora(k.noCia(), "G", k.noGuia(), "GRE_POST", ticket, ProceStatus.B, ProceStatus.P, null,
                    "Ticket " + ticket, t0);
            log.info("Guia {} enviada, ticket {}", k.noGuia(), ticket);
        } catch (DatoFaltanteException e) {
            manual(k, "DATO", e.getMessage(), t0);
        } catch (GreApiException e) {
            if (e.datos()) {
                // SUNAT rechazo el contenido: se corrige la guia y se usa PR_GUIA.REENCOLAR_GUIA
                manual(k, e.codigo(), e.getMessage(), t0);
            } else {
                errorTecnico(k, e.codigo(), e.getMessage(), t0);
            }
        } catch (Exception e) {
            log.error("Guia {}: error inesperado", k.noGuia(), e);
            errorTecnico(k, "ERR", e.getClass().getSimpleName() + ": " + e.getMessage(), t0);
        }
    }

    private void manual(Clave k, String codigo, String mensaje, long t0) {
        guias.guardarResultado(k.noCia(), k.noGuia(), ProceStatus.M, codigo, mensaje, null, null, null, null);
        pipeline.bitacora(k.noCia(), "G", k.noGuia(), "GRE_POST", null, ProceStatus.B, ProceStatus.M, codigo, mensaje, t0);
        log.warn("Guia {} -> M: {}", k.noGuia(), mensaje);
    }

    private void errorTecnico(Clave k, String codigo, String mensaje, long t0) {
        PipelineEnvio.Reintento r = pipeline.reintento(k.noCia(), k.intentos());
        guias.guardarResultado(k.noCia(), k.noGuia(), r.estado(), codigo, mensaje, null, null, r.intentos(), r.proximo());
        pipeline.bitacora(k.noCia(), "G", k.noGuia(), "GRE_POST", null, ProceStatus.B, r.estado(), codigo, mensaje, t0);
        log.warn("Guia {} -> {} intento {} ({})", k.noGuia(), r.estado(), r.intentos(), mensaje);
    }
}
