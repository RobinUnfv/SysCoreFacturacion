package pe.syscore.facturacion.ubl;

import java.math.BigDecimal;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import pe.syscore.facturacion.domain.Anulacion;
import pe.syscore.facturacion.domain.Emisor;
import pe.syscore.facturacion.domain.Lote;
import pe.syscore.facturacion.util.FechasSunat;
import pe.syscore.facturacion.util.Montos;

/**
 * XML de resumen diario (RC). En v2 solo informa anulaciones de boletas y
 * notas de serie B: todas las lineas van con condicion 3 (D1).
 */
public final class SummaryDocumentsBuilder extends UblDocumento {

    private static final String NS = "urn:sunat:names:specification:ubl:peru:schema:xsd:SummaryDocuments-1";

    private SummaryDocumentsBuilder() {
        super(NS, "SummaryDocuments", true);
    }

    public static Document construir(Lote lote, Emisor emisor) {
        SummaryDocumentsBuilder b = new SummaryDocumentsBuilder();
        b.cbc(b.raiz, "UBLVersionID", "2.0");
        b.cbc(b.raiz, "CustomizationID", "1.1");
        b.cbc(b.raiz, "ID", lote.id());
        b.cbc(b.raiz, "ReferenceDate", FechasSunat.fecha(lote.fechaEmision()));
        b.cbc(b.raiz, "IssueDate", FechasSunat.fecha(lote.fechaGeneracion()));
        b.firmaReferencia(emisor);
        b.emisor20(emisor);
        int n = 0;
        for (Anulacion a : lote.anulaciones()) {
            b.linea(++n, a);
        }
        return b.documento();
    }

    private void linea(int n, Anulacion a) {
        String mon = a.moneda();
        Element l = sac(raiz, "SummaryDocumentsLine");
        cbc(l, "LineID", String.valueOf(n));
        cbc(l, "DocumentTypeCode", a.tipo().codigoSunat());
        cbc(l, "ID", a.serieNumero());
        Element acp = cac(l, "AccountingCustomerParty");
        cbc(acp, "CustomerAssignedAccountID", a.clienteNumero());
        cbc(acp, "AdditionalAccountID", a.clienteTipoDoc());
        if (a.referencia() != null) {
            Element idr = cac(cac(l, "BillingReference"), "InvoiceDocumentReference");
            cbc(idr, "ID", a.referencia().serieNumero());
            cbc(idr, "DocumentTypeCode", a.referencia().tipo().codigoSunat());
        }
        cbc(cac(l, "Status"), "ConditionCode", "3");
        Element total = sacValor(l, "TotalAmount", Montos.importe(a.total()));
        total.setAttribute("currencyID", mon);
        pago(l, a.gravadas(), "01", mon);
        pago(l, a.exoneradas(), "02", mon);
        pago(l, a.inafectas(), "03", mon);
        pago(l, a.gratuitas(), "05", mon);
        Element tt = cac(l, "TaxTotal");
        monto(tt, "TaxAmount", Montos.importe(a.igv()), mon);
        Element ts = cac(tt, "TaxSubtotal");
        monto(ts, "TaxAmount", Montos.importe(a.igv()), mon);
        Element sch = cac(cac(ts, "TaxCategory"), "TaxScheme");
        cbc(sch, "ID", "1000");
        cbc(sch, "Name", "IGV");
        cbc(sch, "TaxTypeCode", "VAT");
    }

    private void pago(Element l, BigDecimal valor, String instruccion, String mon) {
        if (!Montos.positivo(valor) && !"01".equals(instruccion)) {
            return;
        }
        Element bp = sac(l, "BillingPayment");
        monto(bp, "PaidAmount", Montos.importe(valor), mon);
        cbc(bp, "InstructionID", instruccion);
    }
}
