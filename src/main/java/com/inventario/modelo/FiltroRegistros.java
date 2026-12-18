package com.inventario.modelo;

import java.time.LocalDate;

// Filtros de la pestaña Auditoría. Un campo en null significa "sin filtrar por eso".
// quien: TODOS, NINGUNO (Sistema en auditoría; usuario inexistente en accesos) o UNO (usuarioId).
// accion: el nombre de una AccionAuditada o de un ResultadoAcceso, según la tabla.
public record FiltroRegistros(LocalDate desde, LocalDate hasta, Quien quien, Integer usuarioId, String accion) {

    public enum Quien { TODOS, NINGUNO, UNO }

    public FiltroRegistros {
        if (quien == null) {
            quien = Quien.TODOS;
        }
        if (quien == Quien.UNO && usuarioId == null) {
            throw new IllegalArgumentException("Falta el usuario del filtro.");
        }
        if (desde != null && hasta != null && hasta.isBefore(desde)) {
            throw new IllegalArgumentException("La fecha \"hasta\" no puede ser anterior a \"desde\".");
        }
    }

    public static FiltroRegistros sinFiltros() {
        return new FiltroRegistros(null, null, Quien.TODOS, null, null);
    }
}
