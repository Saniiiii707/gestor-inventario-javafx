package com.inventario.modelo;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.temporal.TemporalAdjusters;

// Cada cuánto pasan los registros de auditoría y de accesos de la base a la carpeta archivo/.
// Se archiva lo de los periodos ya cerrados: todo lo anterior al inicio del periodo actual.
public enum Rotacion {
    DIARIA("Diaria"),
    SEMANAL("Semanal (desde el lunes)"),
    MENSUAL("Mensual");

    private final String texto;

    Rotacion(String texto) {
        this.texto = texto;
    }

    // Primer día del periodo en curso: lo anterior a ese día ya se puede archivar
    public LocalDate inicioDelPeriodo(LocalDate hoy) {
        return switch (this) {
            case DIARIA -> hoy;
            case SEMANAL -> hoy.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
            case MENSUAL -> hoy.withDayOfMonth(1);
        };
    }

    @Override
    public String toString() {
        return texto;
    }
}
