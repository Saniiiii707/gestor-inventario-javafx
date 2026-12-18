package com.inventario.vista;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.inventario.modelo.Parametros;
import com.inventario.modelo.Rotacion;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

// Lo que se escribe en la pestaña Parámetros. Antes, con Spinner, 7 se guardaba como 8 sin
// avisar: un valor fuera de rango tiene que dar el aviso, nunca ajustarse solo.
class ParametrosViewTest {

    private static String aviso(String largo, String minutos) {
        return assertThrows(IllegalArgumentException.class,
                () -> ParametrosView.leer(largo, false, false, false, false, minutos, Rotacion.MENSUAL)).getMessage();
    }

    @Test
    void valoresValidos() {
        assertEquals(new Parametros(20, true, false, true, false, 30),
                ParametrosView.leer(" 20 ", true, false, true, false, "30", Rotacion.MENSUAL));
    }

    @ParameterizedTest
    @ValueSource(strings = {"7", "65", "0", "-8", "1000"})
    void largoFueraDeRangoAvisaSinAjustar(String largo) {
        assertTrue(aviso(largo, "15").contains("entre 8 y 64"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "121", "-1"})
    void minutosFueraDeRangoAvisaSinAjustar(String minutos) {
        assertTrue(aviso("15", minutos).contains("entre 1 y 120"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "abc", "8.5", "99999999999"})
    void largoQueNoEsEnteroAvisa(String largo) {
        assertTrue(aviso(largo, "15").contains("número entero"));
    }

    @Test
    void minutosQueNoSonEnteroAvisa() {
        assertTrue(aviso("15", "diez").contains("número entero"));
    }

    @Test
    void losBordesSeAceptan() {
        assertEquals(8, ParametrosView.leer("8", false, false, false, false, "1", Rotacion.MENSUAL).largoMinimo());
        assertEquals(64, ParametrosView.leer("64", false, false, false, false, "120", Rotacion.MENSUAL).largoMinimo());
    }
}
