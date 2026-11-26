package pe.syscore.facturacion;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import pe.syscore.facturacion.domain.Lote;
import pe.syscore.facturacion.domain.TipoDocumento;
import pe.syscore.facturacion.firma.XmlSigner;
import pe.syscore.facturacion.ubl.CreditNoteBuilder;
import pe.syscore.facturacion.ubl.DespatchAdviceBuilder;
import pe.syscore.facturacion.ubl.InvoiceBuilder;
import pe.syscore.facturacion.ubl.SummaryDocumentsBuilder;
import pe.syscore.facturacion.ubl.UblDocumento;
import pe.syscore.facturacion.ubl.VoidedDocumentsBuilder;
import pe.syscore.facturacion.ubl.XmlSerializer;

/** Arma cada tipo de XML, lo firma, lo serializa y verifica la firma sobre los bytes que se enviarian. */
class UblFirmaTest {

    private static Document firmarYReleer(Document doc) throws Exception {
        String digest = DatosPrueba.signer().firmar(doc);
        assertTrue(digest != null && !digest.isBlank(), "DigestValue vacio");
        byte[] bytes = XmlSerializer.aBytes(doc);
        Document releido = XmlSerializer.leer(bytes);
        assertTrue(XmlSigner.verificar(releido), "la firma no es valida despues de serializar");
        return releido;
    }

    private static String texto(Document d, String ns, String nombre) {
        return d.getElementsByTagNameNS(ns, nombre).item(0).getTextContent();
    }

    @Test
    void facturaCreditoFirmada() throws Exception {
        Document d = firmarYReleer(InvoiceBuilder.construir(DatosPrueba.factura()));
        assertEquals("Invoice", d.getDocumentElement().getLocalName());
        assertEquals("F001-123", texto(d, UblDocumento.NS_CBC, "ID"));
        assertEquals("01", texto(d, UblDocumento.NS_CBC, "InvoiceTypeCode"));
        assertEquals("2", texto(d, UblDocumento.NS_CBC, "LineCountNumeric"));
        assertEquals("0001", texto(d, UblDocumento.NS_CBC, "AddressTypeCode"));
        // Forma de pago: Credito + 2 cuotas
        assertEquals(3, d.getElementsByTagNameNS(UblDocumento.NS_CAC, "PaymentTerms").getLength());
        assertEquals("177.00", ((Element) d.getElementsByTagNameNS(UblDocumento.NS_CBC, "PayableAmount").item(0)).getTextContent());
        assertEquals("2.5", ((Element) d.getElementsByTagNameNS(UblDocumento.NS_CBC, "InvoicedQuantity").item(1)).getTextContent());
        // La firma esta dentro de ext:ExtensionContent
        Element ec = (Element) d.getElementsByTagNameNS(UblDocumento.NS_EXT, "ExtensionContent").item(0);
        assertEquals("Signature", ((Element) ec.getElementsByTagNameNS(UblDocumento.NS_DS, "Signature").item(0)).getLocalName());
    }

    @Test
    void notaCreditoFirmada() throws Exception {
        Document d = firmarYReleer(CreditNoteBuilder.construir(DatosPrueba.notaCredito()));
        assertEquals("CreditNote", d.getDocumentElement().getLocalName());
        assertEquals("FC01-5", texto(d, UblDocumento.NS_CBC, "ID"));
        assertEquals("F001-123", texto(d, UblDocumento.NS_CBC, "ReferenceID"));
        assertEquals("01", texto(d, UblDocumento.NS_CBC, "ResponseCode"));
    }

    @Test
    void comunicacionDeBajaFirmada() throws Exception {
        Lote lote = new Lote(TipoDocumento.COMUNICACION_BAJA, "01", LocalDate.of(2026, 11, 25), LocalDate.of(2026, 11, 24), 1,
                List.of(DatosPrueba.anulacionFactura()));
        Document d = firmarYReleer(VoidedDocumentsBuilder.construir(lote, DatosPrueba.emisor()));
        assertEquals("RA-20261125-1", texto(d, UblDocumento.NS_CBC, "ID"));
        assertEquals("2026-11-24", texto(d, UblDocumento.NS_CBC, "ReferenceDate"));
        assertEquals("123", texto(d, UblDocumento.NS_SAC, "DocumentNumberID"));
    }

    @Test
    void resumenDiarioFirmado() throws Exception {
        Lote lote = new Lote(TipoDocumento.RESUMEN_DIARIO, "01", LocalDate.of(2026, 11, 25), LocalDate.of(2026, 11, 24), 2,
                List.of(DatosPrueba.anulacionBoleta()));
        Document d = firmarYReleer(SummaryDocumentsBuilder.construir(lote, DatosPrueba.emisor()));
        assertEquals("RC-20261125-2", texto(d, UblDocumento.NS_CBC, "ID"));
        assertEquals("3", texto(d, UblDocumento.NS_CBC, "ConditionCode"));
        assertEquals("B001-65", d.getElementsByTagNameNS(UblDocumento.NS_SAC, "SummaryDocumentsLine").item(0)
                .getChildNodes().item(2).getTextContent());
    }

    @Test
    void guiaRemisionFirmada() throws Exception {
        Document d = firmarYReleer(DespatchAdviceBuilder.construir(DatosPrueba.guia()));
        assertEquals("T001-15", texto(d, UblDocumento.NS_CBC, "ID"));
        assertEquals("ABC123", ((Element) d.getElementsByTagNameNS(UblDocumento.NS_CAC, "TransportEquipment").item(0))
                .getElementsByTagNameNS(UblDocumento.NS_CBC, "ID").item(0).getTextContent());
        assertEquals("02", texto(d, UblDocumento.NS_CBC, "TransportModeCode"));
    }
}
