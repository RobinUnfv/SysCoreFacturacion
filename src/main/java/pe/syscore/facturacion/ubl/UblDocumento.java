package pe.syscore.facturacion.ubl;

import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.parsers.ParserConfigurationException;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import pe.syscore.facturacion.domain.Emisor;
import pe.syscore.facturacion.util.TextoSunat;

/**
 * Base comun de los XML UBL: namespaces, ext:UBLExtensions vacio para la
 * firma, cac:Signature, emisor y ayudas para crear elementos.
 */
public class UblDocumento {

    public static final String NS_CAC = "urn:oasis:names:specification:ubl:schema:xsd:CommonAggregateComponents-2";
    public static final String NS_CBC = "urn:oasis:names:specification:ubl:schema:xsd:CommonBasicComponents-2";
    public static final String NS_EXT = "urn:oasis:names:specification:ubl:schema:xsd:CommonExtensionComponents-2";
    public static final String NS_DS = "http://www.w3.org/2000/09/xmldsig#";
    public static final String NS_SAC = "urn:sunat:names:specification:ubl:peru:schema:xsd:SunatAggregateComponents-1";
    public static final String NS_XMLNS = "http://www.w3.org/2000/xmlns/";

    /** Id de ds:Signature y referencia de cac:Signature (#SignatureSP). */
    public static final String ID_FIRMA = "SignatureSP";

    public static final String CAT06 = "urn:pe:gob:sunat:cpe:see:gem:catalogos:catalogo06";

    protected final Document doc;
    protected final Element raiz;

    protected UblDocumento(String nsRaiz, String nombreRaiz, boolean conSac) {
        try {
            DocumentBuilderFactory f = DocumentBuilderFactory.newInstance();
            f.setNamespaceAware(true);
            this.doc = f.newDocumentBuilder().newDocument();
        } catch (ParserConfigurationException e) {
            throw new IllegalStateException(e);
        }
        doc.setXmlStandalone(true);
        raiz = doc.createElementNS(nsRaiz, nombreRaiz);
        raiz.setAttributeNS(NS_XMLNS, "xmlns", nsRaiz);
        raiz.setAttributeNS(NS_XMLNS, "xmlns:cac", NS_CAC);
        raiz.setAttributeNS(NS_XMLNS, "xmlns:cbc", NS_CBC);
        raiz.setAttributeNS(NS_XMLNS, "xmlns:ds", NS_DS);
        raiz.setAttributeNS(NS_XMLNS, "xmlns:ext", NS_EXT);
        if (conSac) {
            raiz.setAttributeNS(NS_XMLNS, "xmlns:sac", NS_SAC);
        }
        doc.appendChild(raiz);
        // Contenedor de la firma
        Element exts = ext(raiz, "UBLExtensions");
        Element ex = ext(exts, "UBLExtension");
        ext(ex, "ExtensionContent");
    }

    // ---------------------------------------------------------------- bloques comunes

    /** cac:Signature que referencia a ds:Signature. */
    protected void firmaReferencia(Emisor e) {
        Element sig = cac(raiz, "Signature");
        cbc(sig, "ID", ID_FIRMA);
        Element sp = cac(sig, "SignatoryParty");
        cbc(cac(sp, "PartyIdentification"), "ID", e.ruc());
        cbc(cac(sp, "PartyName"), "Name", TextoSunat.cortar(e.razonSocial(), 250));
        Element dsa = cac(sig, "DigitalSignatureAttachment");
        cbc(cac(dsa, "ExternalReference"), "URI", "#" + ID_FIRMA);
    }

    /** cac:AccountingSupplierParty de facturas, boletas y notas (UBL 2.1). */
    protected void emisor21(Emisor e) {
        Element party = cac(cac(raiz, "AccountingSupplierParty"), "Party");
        idDocumento(cac(party, "PartyIdentification"), "6", e.ruc());
        if (!TextoSunat.vacio(e.nombreComercial())) {
            cbc(cac(party, "PartyName"), "Name", TextoSunat.cortar(e.nombreComercial(), 1500));
        }
        Element ple = cac(party, "PartyLegalEntity");
        cbc(ple, "RegistrationName", TextoSunat.cortar(e.razonSocial(), 1500));
        Element ra = cac(ple, "RegistrationAddress");
        Element id = cbc(ra, "ID", TextoSunat.nvl(e.ubigeo()));
        id.setAttribute("schemeName", "Ubigeos");
        id.setAttribute("schemeAgencyName", "PE:INEI");
        Element at = cbc(ra, "AddressTypeCode", TextoSunat.vacio(e.codEstablecimiento()) ? "0000" : e.codEstablecimiento().trim());
        at.setAttribute("listAgencyName", "PE:SUNAT");
        at.setAttribute("listName", "Establecimientos anexos");
        cbc(ra, "CitySubdivisionName", "-");
        cbc(ra, "CityName", TextoSunat.cortar(e.provincia(), 30));
        cbc(ra, "CountrySubentity", TextoSunat.cortar(e.departamento(), 30));
        cbc(ra, "District", TextoSunat.cortar(e.distrito(), 30));
        cbc(cac(ra, "AddressLine"), "Line", TextoSunat.cortar(e.direccion(), 200));
        Element pais = cbc(cac(ra, "Country"), "IdentificationCode", "PE");
        pais.setAttribute("listID", "ISO 3166-1");
    }

    /** cac:AccountingSupplierParty de RA y RC (UBL 2.0). */
    protected void emisor20(Emisor e) {
        Element asp = cac(raiz, "AccountingSupplierParty");
        cbc(asp, "CustomerAssignedAccountID", e.ruc());
        cbc(asp, "AdditionalAccountID", "6");
        cbc(cac(cac(asp, "Party"), "PartyLegalEntity"), "RegistrationName", TextoSunat.cortar(e.razonSocial(), 250));
    }

    protected void idDocumento(Element contenedor, String tipo, String numero) {
        Element id = cbc(contenedor, "ID", TextoSunat.nvl(numero));
        id.setAttribute("schemeID", TextoSunat.nvl(tipo));
        id.setAttribute("schemeName", "Documento de Identidad");
        id.setAttribute("schemeAgencyName", "PE:SUNAT");
        id.setAttribute("schemeURI", CAT06);
    }

    // ---------------------------------------------------------------- helpers DOM

    protected Element ext(Element padre, String nombre) {
        Element e = doc.createElementNS(NS_EXT, "ext:" + nombre);
        padre.appendChild(e);
        return e;
    }

    protected Element cac(Element padre, String nombre) {
        Element e = doc.createElementNS(NS_CAC, "cac:" + nombre);
        padre.appendChild(e);
        return e;
    }

    protected Element sac(Element padre, String nombre) {
        Element e = doc.createElementNS(NS_SAC, "sac:" + nombre);
        padre.appendChild(e);
        return e;
    }

    protected Element cbc(Element padre, String nombre, String valor) {
        Element e = doc.createElementNS(NS_CBC, "cbc:" + nombre);
        e.setTextContent(valor == null ? "" : valor);
        padre.appendChild(e);
        return e;
    }

    protected Element sacValor(Element padre, String nombre, String valor) {
        Element e = sac(padre, nombre);
        e.setTextContent(valor == null ? "" : valor);
        return e;
    }

    protected Element monto(Element padre, String nombre, String valor, String moneda) {
        Element e = cbc(padre, nombre, valor);
        e.setAttribute("currencyID", moneda);
        return e;
    }

    public Document documento() {
        return doc;
    }
}
