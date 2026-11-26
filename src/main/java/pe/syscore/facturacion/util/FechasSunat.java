package pe.syscore.facturacion.util;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;

/** Fechas en el formato de SUNAT, zona America/Lima. */
public final class FechasSunat {

    public static final ZoneId LIMA = ZoneId.of("America/Lima");
    private static final DateTimeFormatter FECHA = DateTimeFormatter.ofPattern("yyyy-MM-dd");
    private static final DateTimeFormatter HORA = DateTimeFormatter.ofPattern("HH:mm:ss");
    private static final DateTimeFormatter COMPACTA = DateTimeFormatter.ofPattern("yyyyMMdd");

    private FechasSunat() {
    }

    public static LocalDate hoy() {
        return LocalDate.now(LIMA);
    }

    public static LocalDateTime ahora() {
        return LocalDateTime.now(LIMA);
    }

    public static String fecha(LocalDate d) {
        return d.format(FECHA);
    }

    public static String hora(LocalTime t) {
        return t.withNano(0).format(HORA);
    }

    /** 2026-11-24 -> 20261124 (nombre de lotes RA y RC). */
    public static String compacta(LocalDate d) {
        return d.format(COMPACTA);
    }
}
