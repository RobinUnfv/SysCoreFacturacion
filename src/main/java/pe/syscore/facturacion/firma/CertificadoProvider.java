package pe.syscore.facturacion.firma;

import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyStore;
import java.security.PrivateKey;
import java.security.cert.X509Certificate;
import java.time.Duration;
import java.time.Instant;
import java.util.Enumeration;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import pe.syscore.facturacion.config.SunatProperties;

/**
 * Carga el certificado digital una sola vez. Avisa 30 dias antes del
 * vencimiento y deja de firmar si ya vencio.
 */
@Component
public class CertificadoProvider {

    private static final Logger log = LoggerFactory.getLogger(CertificadoProvider.class);

    private final SunatProperties.Certificado cfg;
    private volatile PrivateKey llave;
    private volatile X509Certificate certificado;

    @org.springframework.beans.factory.annotation.Autowired
    public CertificadoProvider(SunatProperties sunat) {
        this.cfg = sunat.certificado();
    }

    /** Constructor para pruebas. */
    public CertificadoProvider(PrivateKey llave, X509Certificate certificado) {
        this.cfg = null;
        this.llave = llave;
        this.certificado = certificado;
    }

    public synchronized void cargar() {
        if (llave != null) {
            return;
        }
        try (InputStream in = Files.newInputStream(Path.of(cfg.ruta()))) {
            KeyStore ks = KeyStore.getInstance(cfg.tipo());
            ks.load(in, cfg.clave().toCharArray());
            String alias = cfg.alias();
            if (alias == null || alias.isBlank()) {
                alias = null;
                Enumeration<String> al = ks.aliases();
                while (al.hasMoreElements()) {
                    String a = al.nextElement();
                    if (ks.isKeyEntry(a)) {
                        alias = a;
                        break;
                    }
                }
            }
            if (alias == null) {
                throw new IllegalStateException("El keystore " + cfg.ruta() + " no tiene una llave privada");
            }
            PrivateKey pk = (PrivateKey) ks.getKey(alias, cfg.clave().toCharArray());
            X509Certificate cert = (X509Certificate) ks.getCertificate(alias);
            if (pk == null || cert == null) {
                throw new IllegalStateException("El alias '" + alias + "' no tiene llave o certificado");
            }
            this.certificado = cert;
            this.llave = pk;
            log.info("Certificado cargado: {} (vence {})", cert.getSubjectX500Principal().getName(), cert.getNotAfter());
        } catch (IllegalStateException e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalStateException("No se pudo cargar el certificado " + cfg.ruta() + ": " + e.getMessage(), e);
        }
    }

    public PrivateKey llave() {
        cargar();
        verificarVigencia();
        return llave;
    }

    public X509Certificate certificado() {
        cargar();
        return certificado;
    }

    /** Dias que faltan para el vencimiento (negativo si ya vencio). */
    public long diasParaVencer() {
        return Duration.between(Instant.now(), certificado().getNotAfter().toInstant()).toDays();
    }

    public void verificarVigencia() {
        long dias = Duration.between(Instant.now(), certificado.getNotAfter().toInstant()).toDays();
        if (Instant.now().isAfter(certificado.getNotAfter().toInstant())) {
            throw new IllegalStateException("El certificado digital vencio el " + certificado.getNotAfter()
                    + ". SUNAT rechazara la firma: renovarlo y reiniciar el servicio.");
        }
        if (dias <= 30) {
            log.warn("ALERTA_CERTIFICADO: el certificado digital vence en {} dias ({})", dias, certificado.getNotAfter());
        }
    }
}
