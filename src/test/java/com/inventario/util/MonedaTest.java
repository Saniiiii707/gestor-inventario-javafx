package com.inventario.util;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class MonedaTest {

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "0|Gs. 0",
            "999|Gs. 999",
            "1000|Gs. 1.000",
            "12500|Gs. 12.500",
            "12500000|Gs. 12.500.000",
            "5000000000|Gs. 5.000.000.000"
    })
    void formatoConPuntoDeMiles(long monto, String esperado) {
        assertEquals(esperado, Moneda.formatear(monto));
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "0|0",
            "12500|12500",
            "12.500|12500",
            "  12.500.000 |12500000",
            "1.000|1000",
            "5.000.000.000|5000000000"
    })
    void elPuntoSeparaLosMiles(String texto, long esperado) {
        assertEquals(esperado, Moneda.leerPrecio(texto));
    }

    // Lo que se muestra en el formulario se vuelve a leer igual
    @ParameterizedTest
    @ValueSource(longs = {0, 7, 1000, 12_500_000, 5_000_000_000L})
    void loQueSeMuestraSeVuelveALeer(long monto) {
        assertEquals(monto, Moneda.leerPrecio(Moneda.conPuntos(monto)));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "   ", "12.5", "12,50", "12.500,00", "1.2345", "1234.567", "-5", ".500",
            "1.000.", "1..000", "abc", "12 500", "Gs. 12.500", "١٢", "9999999999999999999"})
    void precioMalEscritoSeRechaza(String texto) {
        assertThrows(IllegalArgumentException.class, () -> Moneda.leerPrecio(texto));
    }

    // El espacio no separable (U+00A0) suele venir al copiar y pegar un precio
    @Test
    void espacioNoSeparableEnLosBordesSeIgnora() {
        assertEquals(12_500, Moneda.leerPrecio("\u00A012.500\u00A0"));
        assertThrows(IllegalArgumentException.class, () -> Moneda.leerPrecio("12\u00A0500"));
    }

    @Test
    void sinTextoSeRechaza() {
        assertThrows(IllegalArgumentException.class, () -> Moneda.leerPrecio(null));
    }
}
