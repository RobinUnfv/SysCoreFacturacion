package pe.syscore.facturacion.ubl;

import java.math.RoundingMode;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import pe.syscore.facturacion.domain.GuiaRemision;
import pe.syscore.facturacion.domain.LineaGuia;
import pe.syscore.facturacion.domain.Receptor;
import pe.syscore.facturacion.domain.Transporte;
import pe.syscore.facturacion.util.FechasSunat;
import pe.syscore.facturacion.util.Montos;
import pe.syscore.facturacion.util.TextoSunat;

/**
 * XML DespatchAdvice de la guia de remision remitente (GRE 2022,
 * CustomizationID 2.0). Respeta el orden del XSD: cambiarlo provoca rechazo.
 * Tomado del modulo GRE_Remitente (GreXmlBuilder).
 */
public final class DespatchAdviceBuilder extends UblDocumento {

    private static final String NS = "urn:oasis:names:specification:ubl:schema:xsd:DespatchAdvice-2";

    private final GuiaRemision g;

    private DespatchAdviceBuilder(GuiaRemision g) {
        super(NS, "DespatchAdvice", false);
        this.g = g;
    }

    public static Document construir(GuiaRemision g) {
        DespatchAdviceBuilder b = new DespatchAdviceBuilder(g);
        b.armar();
        return b.documento();
    }

    private void armar() {
        String ruc = g.emisor().ruc();
        cbc(raiz, "UBLVersionID", "2.1");
        cbc(raiz, "CustomizationID", "2.0");
        cbc(raiz, "ID", g.serieNumero());
        cbc(raiz, "IssueDate", FechasSunat.fecha(g.fechaEmision()));
        cbc(raiz, "IssueTime", FechasSunat.hora(g.horaEmision()));
        Element tipo = cbc(raiz, "DespatchAdviceTypeCode", "09");
        tipo.setAttribute("listAgencyName", "PE:SUNAT");
        tipo.setAttribute("listName", "Tipo de Documento");
        tipo.setAttribute("listURI", "urn:pe:gob:sunat:cpe:see:gem:catalogos:catalogo01");
        if (!TextoSunat.vacio(g.observaciones())) {
            cbc(raiz, "Note", TextoSunat.cortar(g.observaciones(), 250));
        }
        if (!TextoSunat.vacio(g.tipoDocRelacionado()) && !TextoSunat.vacio(g.docRelacionado())) {
            Element adr = cac(raiz, "AdditionalDocumentReference");
            cbc(adr, "ID", TextoSunat.serieNumero(g.docRelacionado()));
            Element dtc = cbc(adr, "DocumentTypeCode", g.tipoDocRelacionado());
            dtc.setAttribute("listAgencyName", "PE:SUNAT");
            dtc.setAttribute("listName", "Documento relacionado al transporte");
            dtc.setAttribute("listURI", "urn:pe:gob:sunat:cpe:see:gem:catalogos:catalogo61");
            cbc(adr, "DocumentType", "01".equals(g.tipoDocRelacionado()) ? "Factura" : "Boleta de Venta");
            idDocumento(cac(cac(adr, "IssuerParty"), "PartyIdentification"), "6", ruc);
        }
        firmaReferencia(g.emisor());
        parte(cac(raiz, "DespatchSupplierParty"), new Receptor("6", ruc, g.emisor().razonSocial(), null));
        parte(cac(raiz, "DeliveryCustomerParty"), g.destinatario());
        if (g.comprador() != null) {
            parte(cac(raiz, "BuyerCustomerParty"), g.comprador());
        }
        if (g.tercero() != null) {
            parte(cac(raiz, "SellerSupplierParty"), g.tercero());
        }
        envio(ruc);
        for (LineaGuia it : g.lineas()) {
            Element dl = cac(raiz, "DespatchLine");
            cbc(dl, "ID", String.valueOf(it.consecutivo()));
            Element q = cbc(dl, "DeliveredQuantity", Montos.cantidad(it.cantidad()));
            q.setAttribute("unitCode", it.unidad());
            q.setAttribute("unitCodeListID", "UN/ECE rec 20");
            q.setAttribute("unitCodeListAgencyName", "United Nations Economic Commission for Europe");
            cbc(cac(dl, "OrderLineReference"), "LineID", String.valueOf(it.consecutivo()));
            Element item = cac(dl, "Item");
            cbc(item, "Description", TextoSunat.cortar(it.descripcion(), 500));
            if (!TextoSunat.vacio(it.codigoProducto())) {
                cbc(cac(item, "SellersItemIdentification"), "ID", it.codigoProducto().trim());
            }
            if (!TextoSunat.vacio(it.codigoProductoSunat())) {
                Element icc = cbc(cac(item, "CommodityClassification"), "ItemClassificationCode", it.codigoProductoSunat().trim());
                icc.setAttribute("listID", "UNSPSC");
                icc.setAttribute("listAgencyName", "GS1 US");
                icc.setAttribute("listName", "Item Classification");
            }
        }
    }

    private void envio(String ruc) {
        Transporte t = g.transporte();
        Element sh = cac(raiz, "Shipment");
        cbc(sh, "ID", "SUNAT_Envio");
        Element hc = cbc(sh, "HandlingCode", g.motivoTraslado());
        hc.setAttribute("listAgencyName", "PE:SUNAT");
        hc.setAttribute("listName", "Motivo de traslado");
        hc.setAttribute("listURI", "urn:pe:gob:sunat:cpe:see:gem:catalogos:catalogo20");
        if (!TextoSunat.vacio(g.descMotivo())) {
            cbc(sh, "HandlingInstructions", TextoSunat.cortar(g.descMotivo(), 100));
        }
        Element peso = cbc(sh, "GrossWeightMeasure", g.pesoBruto().setScale(3, RoundingMode.HALF_UP).toPlainString());
        peso.setAttribute("unitCode", g.unidadPeso());
        if (g.nroBultos() != null && g.nroBultos() > 0) {
            cbc(sh, "TotalTransportHandlingUnitQuantity", String.valueOf(g.nroBultos()));
        }
        if (t.transbordo()) {
            cbc(sh, "SpecialInstructions", "SUNAT_Envio_IndicadorTransbordoProgramado");
        }
        if (t.vehiculoM1L()) {
            cbc(sh, "SpecialInstructions", "SUNAT_Envio_IndicadorTrasladoVehiculoM1L");
        }

        Element st = cac(sh, "ShipmentStage");
        Element tm = cbc(st, "TransportModeCode", t.modalidad());
        tm.setAttribute("listName", "Modalidad de traslado");
        tm.setAttribute("listAgencyName", "PE:SUNAT");
        tm.setAttribute("listURI", "urn:pe:gob:sunat:cpe:see:gem:catalogos:catalogo18");
        cbc(cac(st, "TransitPeriod"), "StartDate", FechasSunat.fecha(g.fechaInicioTraslado()));
        if (t.publico()) {
            Element cp = cac(st, "CarrierParty");
            Element id = cbc(cac(cp, "PartyIdentification"), "ID", TextoSunat.nvl(t.rucTransportista()));
            id.setAttribute("schemeID", "6");
            Element ple = cac(cp, "PartyLegalEntity");
            cbc(ple, "RegistrationName", TextoSunat.cortar(t.nombreTransportista(), 250));
            if (!TextoSunat.vacio(t.mtcTransportista())) {
                cbc(ple, "CompanyID", t.mtcTransportista().trim());
            }
        }
        if (t.privado() && !t.vehiculoM1L() && !TextoSunat.vacio(t.numDocConductor())) {
            Element dp = cac(st, "DriverPerson");
            idDocumento(dp, TextoSunat.nvl(t.tipoDocConductor()), t.numDocConductor());
            cbc(dp, "FirstName", TextoSunat.cortar(t.nombresConductor(), 250));
            cbc(dp, "FamilyName", TextoSunat.cortar(t.apellidosConductor(), 250));
            cbc(dp, "JobTitle", "Principal");
            cbc(cac(dp, "IdentityDocumentReference"), "ID", TextoSunat.nvl(t.licencia()).toUpperCase());
        }

        Element del = cac(sh, "Delivery");
        direccion(cac(del, "DeliveryAddress"), g.llegadaUbigeo(), g.llegadaCodEstab(), g.llegadaDireccion(), ruc);
        direccion(cac(cac(del, "Despatch"), "DespatchAddress"), g.partidaUbigeo(), g.partidaCodEstab(), g.partidaDireccion(), ruc);

        String placa = TextoSunat.placa(t.placa());
        if (t.privado() && !t.vehiculoM1L() && !placa.isEmpty()) {
            Element te = cac(cac(sh, "TransportHandlingUnit"), "TransportEquipment");
            cbc(te, "ID", placa);
            if (!TextoSunat.vacio(t.tuc())) {
                cbc(cac(te, "ApplicableTransportMeans"), "RegistrationNationalityID", t.tuc().trim());
            }
            if (!TextoSunat.vacio(t.placasSecundarias())) {
                for (String s : t.placasSecundarias().split(",")) {
                    String ps = TextoSunat.placa(s);
                    if (!ps.isEmpty()) {
                        cbc(cac(te, "AttachedTransportEquipment"), "ID", ps);
                    }
                }
            }
        }
    }

    private void direccion(Element dir, String ubigeo, String codEstab, String linea, String ruc) {
        Element id = cbc(dir, "ID", TextoSunat.nvl(ubigeo));
        id.setAttribute("schemeAgencyName", "PE:INEI");
        id.setAttribute("schemeName", "Ubigeos");
        if (!TextoSunat.vacio(codEstab)) {
            Element at = cbc(dir, "AddressTypeCode", codEstab.trim());
            at.setAttribute("listID", ruc);
        }
        cbc(cac(dir, "AddressLine"), "Line", TextoSunat.cortar(linea, 500));
    }

    private void parte(Element contenedor, Receptor r) {
        Element party = cac(contenedor, "Party");
        idDocumento(cac(party, "PartyIdentification"), r.tipoDocumento(), r.numeroDocumento());
        cbc(cac(party, "PartyLegalEntity"), "RegistrationName", TextoSunat.cortar(r.nombre(), 250));
    }
}
