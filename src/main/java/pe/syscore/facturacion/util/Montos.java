package pe.syscore.facturacion.util;

import java.math.BigDecimal;
import java.math.RoundingMode;

/** Redondeo y formato de importes con BigDecimal (nunca double). */
public final class Montos {

    public static final BigDecimal CIEN = new BigDecimal("100");

    private Montos() {
    }

    public static BigDecimal nvl(BigDecimal v) {
        return v == null ? BigDecimal.ZERO : v;
    }

    /** Totales y montos de linea: 2 decimales. */
    public static String importe(BigDecimal v) {
        return nvl(v).setScale(2, RoundingMode.HALF_UP).toPlainString();
    }

    /** Valores y precios unitarios: hasta 10 decimales, sin ceros sobrantes (minimo 2). */
    public static String unitario(BigDecimal v) {
        BigDecimal x = nvl(v).setScale(10, RoundingMode.HALF_UP).stripTrailingZeros();
        if (x.scale() < 2) {
            x = x.setScale(2, RoundingMode.UNNECESSARY);
        }
        return x.toPlainString();
    }

    /** Cantidades: hasta 10 decimales, sin ceros sobrantes ("10", "2.5"). */
    public static String cantidad(BigDecimal v) {
        BigDecimal x = nvl(v).setScale(10, RoundingMode.HALF_UP).stripTrailingZeros();
        if (x.scale() < 0) {
            x = x.setScale(0, RoundingMode.UNNECESSARY);
        }
        return x.toPlainString();
    }

    public static BigDecimal r2(BigDecimal v) {
        return nvl(v).setScale(2, RoundingMode.HALF_UP);
    }

    public static boolean positivo(BigDecimal v) {
        return v != null && v.signum() > 0;
    }

    /** Diferencia absoluta menor o igual a la tolerancia. */
    public static boolean iguales(BigDecimal a, BigDecimal b, BigDecimal tolerancia) {
        return nvl(a).subtract(nvl(b)).abs().compareTo(tolerancia) <= 0;
    }
}
