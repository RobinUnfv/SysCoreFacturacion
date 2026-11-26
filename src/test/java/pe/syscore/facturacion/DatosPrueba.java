package pe.syscore.facturacion;

import java.io.InputStream;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyStore;
import java.security.PrivateKey;
import java.security.cert.X509Certificate;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import pe.syscore.facturacion.domain.Anulacion;
import pe.syscore.facturacion.domain.Comprobante;
import pe.syscore.facturacion.domain.Cuota;
import pe.syscore.facturacion.domain.DocumentoReferencia;
import pe.syscore.facturacion.domain.Emisor;
import pe.syscore.facturacion.domain.GuiaRemision;
import pe.syscore.facturacion.domain.LineaComprobante;
import pe.syscore.facturacion.domain.LineaGuia;
import pe.syscore.facturacion.domain.Receptor;
import pe.syscore.facturacion.domain.TipoDocumento;
import pe.syscore.facturacion.domain.Transporte;
import pe.syscore.facturacion.firma.CertificadoProvider;
import pe.syscore.facturacion.firma.XmlSigner;

/** Datos y certificado de prueba (autofirmado, generado con keytool del JDK). */
public final class DatosPrueba {

    private static XmlSigner signer;

    private DatosPrueba() {
    }

    public static synchronized XmlSigner signer() throws Exception {
        if (signer == null) {
            Path dir = Files.createTempDirectory("syscore-cert");
            Path ks = dir.resolve("prueba.p12");
            String keytool = Path.of(System.getProperty("java.home"), "bin", "keytool").toString();
            Process p = new ProcessBuilder(keytool, "-genkeypair", "-alias", "prueba", "-keyalg", "RSA", "-keysize", "2048",
                    "-dname", "CN=PRUEBA SYSCORE, O=PRUEBA, C=PE", "-validity", "30", "-storetype", "PKCS12",
                    "-keystore", ks.toString(), "-storepass", "clave123", "-keypass", "clave123")
                    .redirectErrorStream(true).start();
            p.getInputStream().readAllBytes();
            if (p.waitFor() != 0) {
                throw new IllegalStateException("keytool fallo");
            }
            KeyStore k = KeyStore.getInstance("PKCS12");
            try (InputStream in = Files.newInputStream(ks)) {
                k.load(in, "clave123".toCharArray());
            }
            PrivateKey pk = (PrivateKey) k.getKey("prueba", "clave123".toCharArray());
            X509Certificate cert = (X509Certificate) k.getCertificate("prueba");
            signer = new XmlSigner(new CertificadoProvider(pk, cert), false);
        }
        return signer;
    }

    public static Emisor emisor() {
        return new Emisor("20123456789", "EMPRESA DE PRUEBA S.A.C.", "PRUEBA", "0001", "150101",
                "LIMA", "LIMA", "LIMA", "AV. PRUEBA 123");
    }

    private static BigDecimal d(String v) {
        return new BigDecimal(v);
    }

    /** Factura a credito: 2 lineas gravadas (100 + 50), IGV 27, total 177, 2 cuotas. */
    public static Comprobante factura() {
        List<LineaComprobante> lineas = List.of(
                new LineaComprobante(1, "ART01", "PRODUCTO UNO", "NIU", d("2"), d("50"), d("59.00"), d("100.00"), d("18.00"), "10"),
                new LineaComprobante(2, "ART02", "PRODUCTO DOS", "KGM", d("2.5"), d("20"), d("23.60"), d("50.00"), d("9.00"), "10"));
        return new Comprobante("01", "F", "F0010000123", TipoDocumento.FACTURA, LocalDate.of(2026, 11, 24),
                LocalTime.of(10, 15, 30), "PEN", "SOL", emisor(),
                new Receptor("6", "20987654321", "CLIENTE S.A.", "AV. CLIENTE 456 LIMA - LIMA - MIRAFLORES"),
                d("150.00"), d("0.00"), d("0.00"), d("0.00"), d("27.00"), d("177.00"), d("18"),
                "CIENTO SETENTA Y SIETE Y 00/100 SOLES", true,
                List.of(new Cuota(1, d("88.50"), LocalDate.of(2026, 12, 24)), new Cuota(2, d("88.50"), LocalDate.of(2027, 1, 24))),
                null, null, null, lineas);
    }

    public static Comprobante notaCredito() {
        Comprobante f = factura();
        return new Comprobante("01", "NC", "FC010000005", TipoDocumento.NOTA_CREDITO, f.fechaEmision(), f.horaEmision(),
                f.moneda(), f.monedaInterna(), f.emisor(), f.receptor(), f.gravadas(), f.exoneradas(), f.inafectas(),
                f.gratuitas(), f.igv(), f.total(), f.tasaIgv(), f.montoEnLetras(), false, List.of(),
                new DocumentoReferencia(TipoDocumento.FACTURA, "F001-123"), "01", "ANULACION DE LA OPERACION", f.lineas());
    }

    public static Anulacion anulacionBoleta() {
        return new Anulacion("01", "B0010000065", "B", TipoDocumento.BOLETA, LocalDate.of(2026, 11, 24), "MERCADERIA DEVUELTA",
                "E", "1", "12345678", "PEN", d("100.00"), d("0"), d("0"), d("0"), d("18.00"), d("118.00"), null);
    }

    public static Anulacion anulacionFactura() {
        return new Anulacion("01", "F0010000123", "F", TipoDocumento.FACTURA, LocalDate.of(2026, 11, 24), "ERROR EN EL RUC",
                "E", "6", "20987654321", "PEN", d("150.00"), d("0"), d("0"), d("0"), d("27.00"), d("177.00"), null);
    }

    public static GuiaRemision guia() {
        Transporte t = new Transporte("02", null, null, null, "ABC-123", null, null, "1", "12345678", "JUAN", "PEREZ",
                "Q12345678", false, false);
        return new GuiaRemision("01", "T00100000015", LocalDate.of(2026, 11, 24), LocalTime.of(9, 40), emisor(),
                new Receptor("6", "20987654321", "CLIENTE S.A.", null), null, null, "01", null,
                LocalDate.of(2026, 11, 24), d("120.5"), "KGM", null, t,
                "150101", "AV. PRUEBA 123", "0001", "150122", "AV. CLIENTE 456", null, "01", "F0010000123",
                null, 0, List.of(new LineaGuia(1, "ART01", "PRODUCTO UNO", "NIU", d("10"), null)));
    }
}
