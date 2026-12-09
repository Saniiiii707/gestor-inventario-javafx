package com.inventario.vista;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

// Solo prueba celda(), que no necesita abrir ninguna ventana de JavaFX
class ExportarCsvTest {

    @Test
    void nullEsCeldaVacia() {
        assertEquals("", ExportarCsv.celda(null));
    }

    @Test
    void numerosSinNotacionCientificaYConComaDecimal() {
        assertEquals("12500000", ExportarCsv.celda(12_500_000.0));   // no "1.25E7"
        assertEquals("12,5", ExportarCsv.celda(12.5));
        assertEquals("42", ExportarCsv.celda(42));
        assertEquals("-3", ExportarCsv.celda(-3));   // un número negativo no es una fórmula
    }

    @Test
    void precioInvalidoEnLaBaseFalla() {
        // Solo pasa si alguien edita la base a mano; exportar() lo atrapa y muestra un error
        assertThrows(NumberFormatException.class, () -> ExportarCsv.celda(Double.NaN));
    }

    // Inyección de fórmulas: Excel ejecutaría un texto que empieza con = + - @ tab o retorno
    @ParameterizedTest
    @ValueSource(strings = {"=1+1", "+1", "-1", "@SUMA(A1)", "\tx", "=HYPERLINK(\"http://x\")"})
    void textoQueEmpiezaComoFormulaSeNeutraliza(String texto) {
        String celda = ExportarCsv.celda(texto);
        String sinComillas = celda.startsWith("\"") ? celda.substring(1) : celda;
        assertEquals('\'', sinComillas.charAt(0), "debería empezar con apóstrofo: " + celda);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "Agua mineral|Agua mineral",
            "a;b|\"a;b\"",
            "di \"hola\"|\"di \"\"hola\"\"\""
    })
    void separadorYComillasSeEscapan(String texto, String esperado) {
        assertEquals(esperado, ExportarCsv.celda(texto));
    }

    @Test
    void saltoDeLineaVaEntreComillas() {
        assertEquals("\"línea 1\nlínea 2\"", ExportarCsv.celda("línea 1\nlínea 2"));
    }

    @Test
    void formulaConSeparadorSeNeutralizaYSeEscapa() {
        assertEquals("\"'=a;b\"", ExportarCsv.celda("=a;b"));
    }
}
