package pe.syscore.facturacion.ubl;

import java.math.BigDecimal;
import java.math.RoundingMode;
import org.w3c.dom.Element;
import pe.syscore.facturacion.domain.Comprobante;
import pe.syscore.facturacion.domain.LineaComprobante;
import pe.syscore.facturacion.domain.Receptor;
import pe.syscore.facturacion.util.FechasSunat;
import pe.syscore.facturacion.util.Montos;
import pe.syscore.facturacion.util.TextoSunat;

/** Partes comunes de Invoice (01, 03) y CreditNote (07). */
abstract class ComprobanteUblBase extends UblDocumento {

    protected final Comprobante c;

    protected ComprobanteUblBase(String ns, String raizNombre, Comprobante c) {
        super(ns, raizNombre, false);
        this.c = c;
    }

    protected void cabeceraComun() {
        cbc(raiz, "UBLVersionID", "2.1");
        cbc(raiz, "CustomizationID", "2.0");
        cbc(raiz, "ID", c.serieNumero());
        cbc(raiz, "IssueDate", FechasSunat.fecha(c.fechaEmision()));
        cbc(raiz, "IssueTime", FechasSunat.hora(c.horaEmision()));
    }

    protected void leyendaMontoEnLetras() {
        if (!TextoSunat.vacio(c.montoEnLetras())) {
            Element n = cbc(raiz, "Note", TextoSunat.cortar(c.montoEnLetras(), 200));
            n.setAttribute("languageLocaleID", "1000");
        }
        if (Montos.positivo(c.gratuitas()) && !Montos.positivo(c.total())) {
            Element n = cbc(raiz, "Note", "TRANSFERENCIA GRATUITA DE UN BIEN Y/O SERVICIO PRESTADO GRATUITAMENTE");
            n.setAttribute("languageLocaleID", "1002");
        }
    }

    protected void moneda() {
        Element m = cbc(raiz, "DocumentCurrencyCode", c.moneda());
        m.setAttribute("listID", "ISO 4217 Alpha");
        m.setAttribute("listName", "Currency");
        m.setAttribute("listAgencyName", "United Nations Economic Commission for Europe");
    }

    protected void cliente() {
        Receptor r = c.receptor();
        Element party = cac(cac(raiz, "AccountingCustomerParty"), "Party");
        idDocumento(cac(party, "PartyIdentification"), r.tipoDocumento(), r.numeroDocumento());
        Element ple = cac(party, "PartyLegalEntity");
        cbc(ple, "RegistrationName", TextoSunat.cortar(r.nombre(), 1500));
        if (!TextoSunat.vacio(r.direccion())) {
            cbc(cac(cac(ple, "RegistrationAddress"), "AddressLine"), "Line", TextoSunat.cortar(r.direccion(), 200));
        }
    }

    /** cac:TaxTotal de la cabecera: IGV siempre; exonerado, inafecto y gratuito si tienen monto. */
    protected void totalTributos() {
        String mon = c.moneda();
        BigDecimal igvGratuito = igvGratuito();
        Element tt = cac(raiz, "TaxTotal");
        monto(tt, "TaxAmount", Montos.importe(c.igv()), mon);
        subtotal(tt, c.gravadas(), c.igv(), "1000", "IGV", "VAT");
        if (Montos.positivo(c.exoneradas())) {
            subtotal(tt, c.exoneradas(), BigDecimal.ZERO, "9997", "EXO", "VAT");
        }
        if (Montos.positivo(c.inafectas())) {
            subtotal(tt, c.inafectas(), BigDecimal.ZERO, "9998", "INA", "FRE");
        }
        if (Montos.positivo(c.gratuitas())) {
            subtotal(tt, c.gratuitas(), igvGratuito, "9996", "GRA", "FRE");
        }
    }

    private BigDecimal igvGratuito() {
        BigDecimal suma = BigDecimal.ZERO;
        for (LineaComprobante l : c.lineas()) {
            if (l.gratuita()) {
                suma = suma.add(igvLinea(l));
            }
        }
        return suma;
    }

    private void subtotal(Element tt, BigDecimal base, BigDecimal impuesto, String codigo, String nombre, String tipo) {
        String mon = c.moneda();
        Element ts = cac(tt, "TaxSubtotal");
        monto(ts, "TaxableAmount", Montos.importe(base), mon);
        monto(ts, "TaxAmount", Montos.importe(impuesto), mon);
        Element cat = cac(ts, "TaxCategory");
        categoriaId(cat, codigo);
        esquema(cat, codigo, nombre, tipo);
    }

    /** cbc:ID de la categoria (UN/ECE 5305): S gravado, E exonerado, O inafecto, Z gratuito, G exportacion. */
    private void categoriaId(Element categoria, String codigoTributo) {
        String id = switch (codigoTributo) {
            case "9997" -> "E";
            case "9998" -> "O";
            case "9996" -> "Z";
            case "9995" -> "G";
            default -> "S";
        };
        Element e = cbc(categoria, "ID", id);
        e.setAttribute("schemeID", "UN/ECE 5305");
        e.setAttribute("schemeName", "Tax Category Identifier");
        e.setAttribute("schemeAgencyName", "United Nations Economic Commission for Europe");
    }

    private void esquema(Element categoria, String codigo, String nombre, String tipo) {
        Element sch = cac(categoria, "TaxScheme");
        Element id = cbc(sch, "ID", codigo);
        id.setAttribute("schemeName", "Codigo de tributos");
        id.setAttribute("schemeAgencyName", "PE:SUNAT");
        id.setAttribute("schemeURI", "urn:pe:gob:sunat:cpe:see:gem:catalogos:catalogo05");
        cbc(sch, "Name", nombre);
        cbc(sch, "TaxTypeCode", tipo);
    }

    protected void totalesMonetarios() {
        String mon = c.moneda();
        Element lmt = cac(raiz, "LegalMonetaryTotal");
        BigDecimal valorVenta = Montos.nvl(c.gravadas()).add(Montos.nvl(c.exoneradas())).add(Montos.nvl(c.inafectas()));
        monto(lmt, "LineExtensionAmount", Montos.importe(valorVenta), mon);
        monto(lmt, "TaxInclusiveAmount", Montos.importe(c.total()), mon);
        monto(lmt, "PayableAmount", Montos.importe(c.total()), mon);
    }

    /** Linea de Invoice o CreditNote. */
    protected void linea(String nombreLinea, String nombreCantidad, LineaComprobante l) {
        String mon = c.moneda();
        Element il = cac(raiz, nombreLinea);
        cbc(il, "ID", String.valueOf(l.orden()));
        Element q = cbc(il, nombreCantidad, Montos.cantidad(l.cantidad()));
        q.setAttribute("unitCode", l.unidad());
        q.setAttribute("unitCodeListID", "UN/ECE rec 20");
        q.setAttribute("unitCodeListAgencyName", "United Nations Economic Commission for Europe");

        BigDecimal base = l.gratuita() ? l.valorUnitario().multiply(l.cantidad()).setScale(2, RoundingMode.HALF_UP) : l.valorVenta();
        monto(il, "LineExtensionAmount", Montos.importe(base), mon);

        Element acp = cac(cac(il, "PricingReference"), "AlternativeConditionPrice");
        monto(acp, "PriceAmount", Montos.unitario(l.gratuita() ? l.valorUnitario() : l.precioUnitario()), mon);
        Element ptc = cbc(acp, "PriceTypeCode", l.gratuita() ? "02" : "01");
        ptc.setAttribute("listName", "Tipo de Precio");
        ptc.setAttribute("listAgencyName", "PE:SUNAT");
        ptc.setAttribute("listURI", "urn:pe:gob:sunat:cpe:see:gem:catalogos:catalogo16");

        BigDecimal igv = igvLinea(l);
        Element tt = cac(il, "TaxTotal");
        monto(tt, "TaxAmount", Montos.importe(l.gratuita() ? BigDecimal.ZERO : igv), mon);
        Element ts = cac(tt, "TaxSubtotal");
        monto(ts, "TaxableAmount", Montos.importe(base), mon);
        monto(ts, "TaxAmount", Montos.importe(igv), mon);
        Element cat = cac(ts, "TaxCategory");
        categoriaId(cat, l.codigoTributo());
        boolean conIgv = l.afectacion().startsWith("1");
        cbc(cat, "Percent", conIgv ? Montos.importe(c.tasaIgv()) : "0.00");
        Element ter = cbc(cat, "TaxExemptionReasonCode", l.afectacion());
        ter.setAttribute("listAgencyName", "PE:SUNAT");
        ter.setAttribute("listName", "Afectacion del IGV");
        ter.setAttribute("listURI", "urn:pe:gob:sunat:cpe:see:gem:catalogos:catalogo07");
        String cod = l.codigoTributo();
        esquema(cat, cod, nombreTributo(cod), "1000".equals(cod) || "9997".equals(cod) ? "VAT" : "FRE");

        Element item = cac(il, "Item");
        cbc(item, "Description", TextoSunat.cortar(l.descripcion(), 500));
        if (!TextoSunat.vacio(l.codigoProducto())) {
            cbc(cac(item, "SellersItemIdentification"), "ID", TextoSunat.cortar(l.codigoProducto(), 30));
        }
        monto(cac(il, "Price"), "PriceAmount", Montos.unitario(l.gratuita() ? BigDecimal.ZERO : l.valorUnitario()), mon);
    }

    /** IGV de la linea: el de ARFAFL; en gratuitos gravados (11-17) se calcula con la tasa. */
    protected BigDecimal igvLinea(LineaComprobante l) {
        if (l.gratuita()) {
            if (!l.afectacion().startsWith("1")) {
                return BigDecimal.ZERO;
            }
            return l.valorUnitario().multiply(l.cantidad()).multiply(c.tasaIgv())
                    .divide(Montos.CIEN, 2, RoundingMode.HALF_UP);
        }
        return Montos.r2(l.igv());
    }

    private static String nombreTributo(String codigo) {
        return switch (codigo) {
            case "9997" -> "EXO";
            case "9998" -> "INA";
            case "9996" -> "GRA";
            case "9995" -> "EXP";
            default -> "IGV";
        };
    }
}
