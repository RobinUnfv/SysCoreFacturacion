package pe.syscore.facturacion.service;

import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import org.w3c.dom.Document;
import pe.syscore.facturacion.archivo.NombreArchivo;
import pe.syscore.facturacion.domain.Comprobante;
import pe.syscore.facturacion.domain.ProceStatus;
import pe.syscore.facturacion.domain.ResultadoCdr;
import pe.syscore.facturacion.domain.TipoDocumento;
import pe.syscore.facturacion.repository.CdrRepository;
import pe.syscore.facturacion.repository.ComprobanteRepository;
import pe.syscore.facturacion.repository.ComprobanteRepository.Clave;
import pe.syscore.facturacion.repository.DatoFaltanteException;
import pe.syscore.facturacion.repository.EmisorRepository;
import pe.syscore.facturacion.sunat.CodigoRespuesta;
import pe.syscore.facturacion.sunat.cdr.CdrParser;
import pe.syscore.facturacion.sunat.soap.SunatBillClient;
import pe.syscore.facturacion.sunat.soap.SunatSoapException;
import pe.syscore.facturacion.ubl.CreditNoteBuilder;
import pe.syscore.facturacion.ubl.InvoiceBuilder;
import pe.syscore.facturacion.validacion.ComprobanteValidator;

/** Procesa una factura, boleta o nota de credito: arma, firma, envia con sendBill y guarda el CDR. */
@Service
public class ComprobanteService {

    private static final Logger log = LoggerFactory.getLogger(ComprobanteService.class);

    private final ComprobanteRepository comprobantes;
    private final EmisorRepository emisores;
    private final CdrRepository cdrs;
    private final SunatBillClient bill;
    private final PipelineEnvio pipeline;
    private final TransactionTemplate tx;

    public ComprobanteService(ComprobanteRepository comprobantes, EmisorRepository emisores, CdrRepository cdrs,
                              SunatBillClient bill, PipelineEnvio pipeline, TransactionTemplate tx) {
        this.comprobantes = comprobantes;
        this.emisores = emisores;
        this.cdrs = cdrs;
        this.bill = bill;
        this.pipeline = pipeline;
        this.tx = tx;
    }

    public void procesar(Clave k) {
        long t0 = System.currentTimeMillis();
        String hash = null;
        try {
            Comprobante c = comprobantes.cargar(k, emisores.tasaIgv(k.noCia()));
            List<String> errores = ComprobanteValidator.validar(c);
            if (!errores.isEmpty()) {
                manual(k, "VAL", String.join("; ", errores), t0);
                return;
            }
            Document doc = c.tipo() == TipoDocumento.NOTA_CREDITO ? CreditNoteBuilder.construir(c) : InvoiceBuilder.construir(c);
            String nombre = NombreArchivo.comprobante(c.emisor().ruc(), c.tipo(), c.noFactu());
            PipelineEnvio.Paquete p = pipeline.preparar(doc, k.noCia(), c.emisor().ruc(), c.fechaEmision(), nombre);
            hash = p.hash();
            byte[] cdrZip = bill.sendBill(p.nombreZip(), p.zip());
            ResultadoCdr cdr = CdrParser.leerZip("R-" + p.nombreZip(), cdrZip);
            ProceStatus estado = CodigoRespuesta.clasificar(cdr.codigo(), !cdr.observaciones().isEmpty());
            String h = hash;
            tx.executeWithoutResult(st -> {
                comprobantes.guardarResultado(k, estado, cdr.codigo(), cdr.descripcion(), cdr.observacionesTexto(), h,
                        null, k.intentos() + 1);
                cdrs.guardar(k.noCia(), k.tipoDoc(), k.noFactu(), cdr);
            });
            pipeline.bitacora(k.noCia(), k.tipoDoc(), k.noFactu(), "SEND_BILL", null, ProceStatus.B, estado,
                    cdr.codigo(), cdr.descripcion(), t0);
            log.info("{} -> {} ({} {})", k.texto(), estado, cdr.codigo(), cdr.descripcion());
        } catch (DatoFaltanteException e) {
            manual(k, "DATO", e.getMessage(), t0);
        } catch (SunatSoapException e) {
            ProceStatus porCodigo = e.comunicacion() || e.codigo() == null ? ProceStatus.X
                    : CodigoRespuesta.clasificar(e.codigo(), false);
            if (porCodigo == ProceStatus.X) {
                errorTecnico(k, e.codigo(), e.getMessage(), hash, t0);
            } else {
                comprobantes.guardarResultado(k, porCodigo, e.codigo(), e.getMessage(), null, hash, null, k.intentos() + 1);
                pipeline.bitacora(k.noCia(), k.tipoDoc(), k.noFactu(), "SEND_BILL", null, ProceStatus.B, porCodigo,
                        e.codigo(), e.getMessage(), t0);
                log.warn("{} -> {} ({})", k.texto(), porCodigo, e.getMessage());
            }
        } catch (Exception e) {
            log.error("{}: error inesperado", k.texto(), e);
            errorTecnico(k, "ERR", e.getClass().getSimpleName() + ": " + e.getMessage(), hash, t0);
        }
    }

    private void manual(Clave k, String codigo, String mensaje, long t0) {
        comprobantes.guardarResultado(k, ProceStatus.M, codigo, mensaje, null, null, null, k.intentos());
        pipeline.bitacora(k.noCia(), k.tipoDoc(), k.noFactu(), "VALIDACION", null, ProceStatus.B, ProceStatus.M,
                codigo, mensaje, t0);
        log.warn("{} -> M: {}", k.texto(), mensaje);
    }

    private void errorTecnico(Clave k, String codigo, String mensaje, String hash, long t0) {
        PipelineEnvio.Reintento r = pipeline.reintento(k.noCia(), k.intentos());
        comprobantes.guardarResultado(k, r.estado(), codigo, mensaje, null, hash, r.proximo(), r.intentos());
        pipeline.bitacora(k.noCia(), k.tipoDoc(), k.noFactu(), "SEND_BILL", null, ProceStatus.B, r.estado(),
                codigo, mensaje, t0);
        log.warn("{} -> {} intento {} ({})", k.texto(), r.estado(), r.intentos(), mensaje);
    }
}
