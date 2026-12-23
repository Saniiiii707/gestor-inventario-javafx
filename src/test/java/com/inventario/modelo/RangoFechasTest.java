package com.inventario.modelo;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.time.LocalDate;
import org.junit.jupiter.api.Test;

class RangoFechasTest {

    @Test
    void unSoloDiaEsValido() {
        LocalDate dia = LocalDate.of(2026, 12, 22);
        assertEquals(dia, new RangoFechas(dia, dia).hasta());
    }

    @Test
    void rangoInvertidoSeRechaza() {
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class,
                () -> new RangoFechas(LocalDate.of(2026, 12, 2), LocalDate.of(2026, 12, 1)));
        assertEquals("La fecha \"desde\" no puede ser posterior a la fecha \"hasta\".", e.getMessage());
    }

    @Test
    void faltaUnaFecha() {
        assertThrows(IllegalArgumentException.class, () -> new RangoFechas(null, LocalDate.of(2026, 12, 1)));
        assertThrows(IllegalArgumentException.class, () -> new RangoFechas(LocalDate.of(2026, 12, 1), null));
    }

    // --- El rango que propone el diálogo: siempre válido ---

    private static final LocalDate HOY = LocalDate.of(2026, 12, 23);

    private static void sugiere(LocalDate desde, LocalDate hasta, LocalDate filtroDesde, LocalDate filtroHasta) {
        assertEquals(new RangoFechas(desde, hasta), RangoFechas.sugerido(filtroDesde, filtroHasta, HOY));
    }

    @Test
    void sinFiltrosSugiereDelPrimerDiaDelMesAHoy() {
        sugiere(LocalDate.of(2026, 12, 1), HOY, null, null);
    }

    @Test
    void soloHastaSugiereDesdeElPrimerDiaDeEseMes() {
        LocalDate noviembre = LocalDate.of(2026, 11, 30);
        sugiere(LocalDate.of(2026, 11, 1), noviembre, null, noviembre);
    }

    @Test
    void soloDesdeSugiereHastaHoyOEseDiaSiEsFuturo() {
        sugiere(LocalDate.of(2026, 10, 5), HOY, LocalDate.of(2026, 10, 5), null);
        LocalDate futuro = LocalDate.of(2027, 1, 10);
        sugiere(futuro, futuro, futuro, null);
    }

    @Test
    void losDosFiltrosSeUsanEnOrden() {
        LocalDate a = LocalDate.of(2026, 3, 1);
        LocalDate b = LocalDate.of(2026, 4, 1);
        sugiere(a, b, a, b);
        sugiere(a, b, b, a);
    }
}
