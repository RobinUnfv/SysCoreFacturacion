package pe.syscore.facturacion.ubl;

import org.w3c.dom.Document;
import org.w3c.dom.Element;
import pe.syscore.facturacion.domain.Comprobante;
import pe.syscore.facturacion.domain.LineaComprobante;
import pe.syscore.facturacion.util.TextoSunat;

/** XML CreditNote UBL 2.1 (07). Sin firmar. */
public final class CreditNoteBuilder extends ComprobanteUblBase {

    private static final String NS = "urn:oasis:names:specification:ubl:schema:xsd:CreditNote-2";

    private CreditNoteBuilder(Comprobante c) {
        super(NS, "CreditNote", c);
    }

    public static Document construir(Comprobante c) {
        CreditNoteBuilder b = new CreditNoteBuilder(c);
        b.armar();
        return b.documento();
    }

    private void armar() {
        cabeceraComun();
        leyendaMontoEnLetras();
        moneda();
        cbc(raiz, "LineCountNumeric", String.valueOf(c.lineas().size()));

        String ref = c.referencia().serieNumero();
        Element dr = cac(raiz, "DiscrepancyResponse");
        cbc(dr, "ReferenceID", ref);
        Element rc = cbc(dr, "ResponseCode", c.motivoNc());
        rc.setAttribute("listAgencyName", "PE:SUNAT");
        rc.setAttribute("listName", "Tipo de nota de credito");
        rc.setAttribute("listURI", "urn:pe:gob:sunat:cpe:see:gem:catalogos:catalogo09");
        cbc(dr, "Description", TextoSunat.cortar(TextoSunat.vacio(c.sustentoNc()) ? "NOTA DE CREDITO" : c.sustentoNc(), 250));

        Element idr = cac(cac(raiz, "BillingReference"), "InvoiceDocumentReference");
        cbc(idr, "ID", ref);
        Element dtc = cbc(idr, "DocumentTypeCode", c.referencia().tipo().codigoSunat());
        dtc.setAttribute("listAgencyName", "PE:SUNAT");
        dtc.setAttribute("listName", "Tipo de Documento");
        dtc.setAttribute("listURI", "urn:pe:gob:sunat:cpe:see:gem:catalogos:catalogo01");

        firmaReferencia(c.emisor());
        emisor21(c.emisor());
        cliente();
        totalTributos();
        totalesMonetarios();
        for (LineaComprobante l : c.lineas()) {
            linea("CreditNoteLine", "CreditedQuantity", l);
        }
    }
}
