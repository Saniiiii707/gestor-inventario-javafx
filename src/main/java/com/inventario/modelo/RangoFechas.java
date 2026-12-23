package com.inventario.modelo;

import java.time.LocalDate;

// Rango de fechas de un reporte, con los dos extremos incluidos. Se valida al crearse: así
// nunca llega a la consulta un rango sin fechas o invertido.
public record RangoFechas(LocalDate desde, LocalDate hasta) {

    public RangoFechas {
        if (desde == null || hasta == null) {
            throw new IllegalArgumentException("Elige las dos fechas (desde y hasta).");
        }
        if (desde.isAfter(hasta)) {
            throw new IllegalArgumentException("La fecha \"desde\" no puede ser posterior a la fecha \"hasta\".");
        }
    }

    // El rango que propone el diálogo del reporte según los filtros de la tabla (cada uno puede ser
    // null). Siempre es válido:
    //  - sin filtros: del primer día del mes a hoy;
    //  - solo "hasta": del primer día de ese mes a esa fecha;
    //  - solo "desde": de esa fecha a hoy (o a esa misma fecha, si es futura);
    //  - los dos: los del filtro, en orden (la tabla acepta un filtro invertido).
    public static RangoFechas sugerido(LocalDate desde, LocalDate hasta, LocalDate hoy) {
        LocalDate fin = hasta != null ? hasta : hoy;
        if (desde == null) {
            return new RangoFechas(fin.withDayOfMonth(1), fin);
        }
        if (desde.isAfter(fin)) {
            return hasta != null ? new RangoFechas(hasta, desde) : new RangoFechas(desde, desde);
        }
        return new RangoFechas(desde, fin);
    }
}
