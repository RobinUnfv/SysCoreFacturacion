package pe.syscore.facturacion.ubl;

import org.w3c.dom.Document;
import org.w3c.dom.Element;
import pe.syscore.facturacion.domain.Anulacion;
import pe.syscore.facturacion.domain.Emisor;
import pe.syscore.facturacion.domain.Lote;
import pe.syscore.facturacion.util.FechasSunat;
import pe.syscore.facturacion.util.TextoSunat;

/**
 * XML de comunicacion de baja (RA) de facturas y notas de serie F. Todas las
 * lineas tienen la misma fecha de emision (cbc:ReferenceDate).
 */
public final class VoidedDocumentsBuilder extends UblDocumento {

    private static final String NS = "urn:sunat:names:specification:ubl:peru:schema:xsd:VoidedDocuments-1";

    private VoidedDocumentsBuilder() {
        super(NS, "VoidedDocuments", true);
    }

    public static Document construir(Lote lote, Emisor emisor) {
        VoidedDocumentsBuilder b = new VoidedDocumentsBuilder();
        b.cbc(b.raiz, "UBLVersionID", "2.0");
        b.cbc(b.raiz, "CustomizationID", "1.0");
        b.cbc(b.raiz, "ID", lote.id());
        b.cbc(b.raiz, "ReferenceDate", FechasSunat.fecha(lote.fechaEmision()));
        b.cbc(b.raiz, "IssueDate", FechasSunat.fecha(lote.fechaGeneracion()));
        b.firmaReferencia(emisor);
        b.emisor20(emisor);
        int n = 0;
        for (Anulacion a : lote.anulaciones()) {
            Element l = b.sac(b.raiz, "VoidedDocumentsLine");
            b.cbc(l, "LineID", String.valueOf(++n));
            b.cbc(l, "DocumentTypeCode", a.tipo().codigoSunat());
            b.sacValor(l, "DocumentSerialID", TextoSunat.serie(a.noFactu()));
            b.sacValor(l, "DocumentNumberID", TextoSunat.numero(a.noFactu()));
            b.sacValor(l, "VoidReasonDescription",
                    TextoSunat.cortar(TextoSunat.vacio(a.motivo()) ? "ANULACION DE LA OPERACION" : a.motivo(), 100));
        }
        return b.documento();
    }
}
