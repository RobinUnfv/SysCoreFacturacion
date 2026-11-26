package pe.syscore.facturacion.firma;

import java.util.Collections;
import java.util.List;
import javax.xml.crypto.dsig.CanonicalizationMethod;
import javax.xml.crypto.dsig.DigestMethod;
import javax.xml.crypto.dsig.Reference;
import javax.xml.crypto.dsig.SignatureMethod;
import javax.xml.crypto.dsig.SignedInfo;
import javax.xml.crypto.dsig.Transform;
import javax.xml.crypto.dsig.XMLSignature;
import javax.xml.crypto.dsig.XMLSignatureFactory;
import javax.xml.crypto.dsig.dom.DOMSignContext;
import javax.xml.crypto.dsig.dom.DOMValidateContext;
import javax.xml.crypto.dsig.keyinfo.KeyInfo;
import javax.xml.crypto.dsig.keyinfo.KeyInfoFactory;
import javax.xml.crypto.dsig.spec.C14NMethodParameterSpec;
import javax.xml.crypto.dsig.spec.TransformParameterSpec;
import java.security.cert.CertificateFactory;
import java.security.cert.X509Certificate;
import java.io.ByteArrayInputStream;
import java.util.Base64;
import org.springframework.stereotype.Component;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;
import pe.syscore.facturacion.config.SunatProperties;
import pe.syscore.facturacion.ubl.UblDocumento;

/**
 * Firma XMLDSig enveloped con la API del JDK (JSR 105), sin librerias
 * externas. Devuelve el DigestValue del XML propio, que se guarda en
 * COD_HASH (en v1 se guardaba por error el del CDR).
 */
@Component
public class XmlSigner {

    private static final String RSA_SHA256 = "http://www.w3.org/2001/04/xmldsig-more#rsa-sha256";

    private final CertificadoProvider certificados;
    private final boolean sha1;

    @org.springframework.beans.factory.annotation.Autowired
    public XmlSigner(CertificadoProvider certificados, SunatProperties sunat) {
        this(certificados, "SHA1".equalsIgnoreCase(sunat.certificado().algoritmo()));
    }

    public XmlSigner(CertificadoProvider certificados, boolean sha1) {
        this.certificados = certificados;
        this.sha1 = sha1;
    }

    /** Firma el documento (lo modifica) y devuelve el DigestValue en Base64. */
    public String firmar(Document doc) {
        try {
            Element contenedor = extensionContent(doc);
            XMLSignatureFactory fac = XMLSignatureFactory.getInstance("DOM");
            List<Transform> transforms = Collections.singletonList(
                    fac.newTransform(Transform.ENVELOPED, (TransformParameterSpec) null));
            Reference ref = fac.newReference("",
                    fac.newDigestMethod(sha1 ? DigestMethod.SHA1 : DigestMethod.SHA256, null), transforms, null, null);
            SignedInfo si = fac.newSignedInfo(
                    fac.newCanonicalizationMethod(CanonicalizationMethod.INCLUSIVE, (C14NMethodParameterSpec) null),
                    fac.newSignatureMethod(sha1 ? SignatureMethod.RSA_SHA1 : RSA_SHA256, null),
                    Collections.singletonList(ref));
            KeyInfoFactory kif = fac.getKeyInfoFactory();
            KeyInfo ki = kif.newKeyInfo(Collections.singletonList(
                    kif.newX509Data(Collections.singletonList(certificados.certificado()))));
            DOMSignContext dsc = new DOMSignContext(certificados.llave(), contenedor);
            dsc.setDefaultNamespacePrefix("ds");
            XMLSignature firma = fac.newXMLSignature(si, ki, null, UblDocumento.ID_FIRMA, null);
            firma.sign(dsc);
            NodeList dv = doc.getElementsByTagNameNS(UblDocumento.NS_DS, "DigestValue");
            return dv.getLength() > 0 ? dv.item(0).getTextContent().trim() : null;
        } catch (IllegalStateException e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalStateException("No se pudo firmar el XML: " + e.getMessage(), e);
        }
    }

    /** Verifica la firma (pruebas y diagnostico). */
    public static boolean verificar(Document doc) throws Exception {
        NodeList nl = doc.getElementsByTagNameNS(UblDocumento.NS_DS, "Signature");
        if (nl.getLength() == 0) {
            return false;
        }
        Element sig = (Element) nl.item(0);
        NodeList certs = sig.getElementsByTagNameNS(UblDocumento.NS_DS, "X509Certificate");
        byte[] der = Base64.getMimeDecoder().decode(certs.item(0).getTextContent());
        X509Certificate cert = (X509Certificate) CertificateFactory.getInstance("X.509")
                .generateCertificate(new ByteArrayInputStream(der));
        DOMValidateContext vc = new DOMValidateContext(cert.getPublicKey(), sig);
        return XMLSignatureFactory.getInstance("DOM").unmarshalXMLSignature(vc).validate(vc);
    }

    private static Element extensionContent(Document doc) {
        NodeList nl = doc.getElementsByTagNameNS(UblDocumento.NS_EXT, "ExtensionContent");
        if (nl.getLength() == 0) {
            throw new IllegalStateException("El XML no tiene ext:ExtensionContent");
        }
        Element e = (Element) nl.item(nl.getLength() - 1);
        for (Node n = e.getFirstChild(); n != null; n = n.getNextSibling()) {
            if (n.getNodeType() == Node.ELEMENT_NODE) {
                throw new IllegalStateException("El XML ya esta firmado");
            }
        }
        return e;
    }
}
