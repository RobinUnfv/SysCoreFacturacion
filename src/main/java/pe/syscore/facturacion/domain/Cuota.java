package pe.syscore.facturacion.domain;

import java.math.BigDecimal;
import java.time.LocalDate;

/** Cuota de credito: FACTU.ARFCRED.MONTO y DIA_PAGO (vencimiento). */
public record Cuota(int numero, BigDecimal monto, LocalDate vencimiento) {
}
