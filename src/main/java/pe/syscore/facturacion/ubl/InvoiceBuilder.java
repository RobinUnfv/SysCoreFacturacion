package pe.syscore.facturacion.ubl;

import org.w3c.dom.Document;
import org.w3c.dom.Element;
import pe.syscore.facturacion.domain.Comprobante;
import pe.syscore.facturacion.domain.Cuota;
import pe.syscore.facturacion.domain.LineaComprobante;
import pe.syscore.facturacion.util.FechasSunat;
import pe.syscore.facturacion.util.Montos;

/** XML Invoice UBL 2.1 de facturas (01) y boletas (03). Sin firmar. */
public final class InvoiceBuilder extends ComprobanteUblBase {

    private static final String NS = "urn:oasis:names:specification:ubl:schema:xsd:Invoice-2";

    private InvoiceBuilder(Comprobante c) {
        super(NS, "Invoice", c);
    }

    public static Document construir(Comprobante c) {
        InvoiceBuilder b = new InvoiceBuilder(c);
        b.armar();
        return b.documento();
    }

    private void armar() {
        cabeceraComun();
        Element tipo = cbc(raiz, "InvoiceTypeCode", c.tipo().codigoSunat());
        tipo.setAttribute("listID", "0101");
        tipo.setAttribute("listAgencyName", "PE:SUNAT");
        tipo.setAttribute("listName", "Tipo de Documento");
        tipo.setAttribute("listURI", "urn:pe:gob:sunat:cpe:see:gem:catalogos:catalogo01");
        tipo.setAttribute("name", "Tipo de Operacion");
        tipo.setAttribute("listSchemeURI", "urn:pe:gob:sunat:cpe:see:gem:catalogos:catalogo51");
        leyendaMontoEnLetras();
        moneda();
        cbc(raiz, "LineCountNumeric", String.valueOf(c.lineas().size()));
        firmaReferencia(c.emisor());
        emisor21(c.emisor());
        cliente();
        formaDePago();
        totalTributos();
        totalesMonetarios();
        for (LineaComprobante l : c.lineas()) {
            linea("InvoiceLine", "InvoicedQuantity", l);
        }
    }

    /** Forma de pago (obligatoria en facturas): Contado o Credito con cuotas. */
    private void formaDePago() {
        if (!"01".equals(c.tipo().codigoSunat())) {
            return;
        }
        String mon = c.moneda();
        if (!c.credito()) {
            Element pt = cac(raiz, "PaymentTerms");
            cbc(pt, "ID", "FormaPago");
            cbc(pt, "PaymentMeansID", "Contado");
            return;
        }
        Element pt = cac(raiz, "PaymentTerms");
        cbc(pt, "ID", "FormaPago");
        cbc(pt, "PaymentMeansID", "Credito");
        monto(pt, "Amount", Montos.importe(c.cuotas().stream().map(Cuota::monto)
                .reduce(java.math.BigDecimal.ZERO, java.math.BigDecimal::add)), mon);
        for (Cuota q : c.cuotas()) {
            Element pq = cac(raiz, "PaymentTerms");
            cbc(pq, "ID", "FormaPago");
            cbc(pq, "PaymentMeansID", String.format("Cuota%03d", q.numero()));
            monto(pq, "Amount", Montos.importe(q.monto()), mon);
            cbc(pq, "PaymentDueDate", FechasSunat.fecha(q.vencimiento()));
        }
    }
}
