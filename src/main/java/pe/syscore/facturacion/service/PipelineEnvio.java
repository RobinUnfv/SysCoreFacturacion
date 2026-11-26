package pe.syscore.facturacion.service;

import java.time.LocalDate;
import java.time.LocalDateTime;
import org.springframework.stereotype.Component;
import org.w3c.dom.Document;
import pe.syscore.facturacion.archivo.ArchivoStorage;
import pe.syscore.facturacion.archivo.ZipUtil;
import pe.syscore.facturacion.config.SunatProperties;
import pe.syscore.facturacion.domain.ProceStatus;
import pe.syscore.facturacion.firma.XmlSigner;
import pe.syscore.facturacion.repository.BitacoraRepository;
import pe.syscore.facturacion.repository.ConfigSunatRepository;
import pe.syscore.facturacion.ubl.XmlSerializer;
import pe.syscore.facturacion.util.FechasSunat;

/**
 * Pasos comunes a todos los envios: firmar, serializar, comprimir, guardar en
 * disco, registrar en bitacora y calcular el siguiente reintento.
 */
@Component
public class PipelineEnvio {

    /** XML firmado y ZIP listos para enviar. */
    public record Paquete(String nombre, byte[] xml, byte[] zip, String hash) {
        public String nombreZip() {
            return nombre + ".zip";
        }
    }

    /** Proximo estado tras un error tecnico: X con fecha de reintento, o M si se agotaron los intentos. */
    public record Reintento(ProceStatus estado, int intentos, LocalDateTime proximo) {
    }

    private final XmlSigner signer;
    private final ArchivoStorage storage;
    private final BitacoraRepository bitacora;
    private final ConfigSunatRepository config;
    private final SunatProperties sunat;

    public PipelineEnvio(XmlSigner signer, ArchivoStorage storage, BitacoraRepository bitacora,
                         ConfigSunatRepository config, SunatProperties sunat) {
        this.signer = signer;
        this.storage = storage;
        this.bitacora = bitacora;
        this.config = config;
        this.sunat = sunat;
    }

    public Paquete preparar(Document doc, String noCia, String ruc, LocalDate fecha, String nombre) {
        String hash = signer.firmar(doc);
        byte[] xml = XmlSerializer.aBytes(doc);
        byte[] zip = ZipUtil.comprimir(nombre + ".xml", xml);
        storage.guardar(noCia, ruc, fecha, nombre, xml, zip);
        return new Paquete(nombre, xml, zip, hash);
    }

    /** Espera exponencial: 1, 2, 4, 8... minutos (maximo 60); al llegar a MAX_REINTENTOS pasa a M. */
    public Reintento reintento(String noCia, int intentosPrevios) {
        int intentos = intentosPrevios + 1;
        int max = config.entero(noCia, "MAX_REINTENTOS", 5);
        if (intentos >= max) {
            return new Reintento(ProceStatus.M, intentos, null);
        }
        long minutos = Math.min(60, 1L << Math.min(intentos - 1, 6));
        return new Reintento(ProceStatus.X, intentos, FechasSunat.ahora().plusMinutes(minutos));
    }

    public LocalDateTime proximaConsulta(String noCia) {
        return FechasSunat.ahora().plusSeconds(config.entero(noCia, "ESPERA_TICKET_SEG", 60));
    }

    public void bitacora(String noCia, String tipoDoc, String noDocu, String operacion, String ticket,
                         ProceStatus antes, ProceStatus despues, String codigo, String descripcion, long inicioMs) {
        bitacora.registrar(new BitacoraRepository.Registro(noCia, tipoDoc, noDocu, operacion,
                sunat.produccion() ? "PROD" : "BETA", ticket, antes == null ? null : antes.name(),
                despues == null ? null : despues.name(), codigo, descripcion, System.currentTimeMillis() - inicioMs));
    }
}
