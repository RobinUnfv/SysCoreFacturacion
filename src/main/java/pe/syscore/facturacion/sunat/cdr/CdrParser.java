package pe.syscore.facturacion.sunat.cdr;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;
import pe.syscore.facturacion.archivo.ZipUtil;
import pe.syscore.facturacion.domain.ResultadoCdr;
import pe.syscore.facturacion.ubl.UblDocumento;
import pe.syscore.facturacion.ubl.XmlSerializer;

/** Lee la constancia de recepcion (ApplicationResponse) dentro del ZIP que devuelve SUNAT. */
public final class CdrParser {

    private CdrParser() {
    }

    public static ResultadoCdr leerZip(String nombreZip, byte[] zip) {
        Map<String, byte[]> archivos = ZipUtil.descomprimir(zip);
        for (Map.Entry<String, byte[]> e : archivos.entrySet()) {
            if (e.getKey().toLowerCase().endsWith(".xml")) {
                return leerXml(nombreZip, zip, e.getValue());
            }
        }
        throw new IllegalStateException("El ZIP del CDR no contiene un XML");
    }

    private static ResultadoCdr leerXml(String nombreZip, byte[] zip, byte[] xml) {
        Document d = XmlSerializer.leer(xml);
        Element root = d.getDocumentElement();
        List<String> notas = new ArrayList<>();
        for (Node n = root.getFirstChild(); n != null; n = n.getNextSibling()) {
            if (n instanceof Element && UblDocumento.NS_CBC.equals(n.getNamespaceURI()) && "Note".equals(n.getLocalName())) {
                String t = n.getTextContent().trim();
                if (!t.isEmpty()) {
                    notas.add(t);
                }
            }
        }
        String codigo = null;
        String descripcion = null;
        String url = null;
        NodeList drs = d.getElementsByTagNameNS(UblDocumento.NS_CAC, "DocumentResponse");
        if (drs.getLength() > 0) {
            Element dr = (Element) drs.item(0);
            Element resp = primero(dr, UblDocumento.NS_CAC, "Response");
            if (resp != null) {
                codigo = hijoTexto(resp, "ResponseCode");
                descripcion = hijoTexto(resp, "Description");
            }
            Element docRef = primero(dr, UblDocumento.NS_CAC, "DocumentReference");
            if (docRef != null) {
                url = buscarUrl(docRef);
            }
        }
        if (codigo == null) {
            throw new IllegalStateException("El CDR no tiene cbc:ResponseCode");
        }
        return new ResultadoCdr(codigo, descripcion, notas, url, nombreZip, zip);
    }

    private static String buscarUrl(Element e) {
        NodeList todos = e.getElementsByTagName("*");
        for (int k = 0; k < todos.getLength(); k++) {
            Node n = todos.item(k);
            if (n.getChildNodes().getLength() == 1 && n.getFirstChild().getNodeType() == Node.TEXT_NODE) {
                String t = n.getTextContent().trim();
                if (t.startsWith("http")) {
                    return t;
                }
            }
        }
        return null;
    }

    private static Element primero(Element padre, String ns, String nombre) {
        NodeList nl = padre.getElementsByTagNameNS(ns, nombre);
        return nl.getLength() == 0 ? null : (Element) nl.item(0);
    }

    private static String hijoTexto(Element padre, String nombre) {
        for (Node n = padre.getFirstChild(); n != null; n = n.getNextSibling()) {
            if (n instanceof Element && UblDocumento.NS_CBC.equals(n.getNamespaceURI()) && nombre.equals(n.getLocalName())) {
                return n.getTextContent().trim();
            }
        }
        return null;
    }
}
