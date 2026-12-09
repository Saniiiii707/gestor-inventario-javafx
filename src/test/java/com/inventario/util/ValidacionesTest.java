package com.inventario.util;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

class ValidacionesTest {

    // --- nombreValido ---

    @Test
    void nombreValidoRecortaEspacios() {
        assertEquals("Bebidas", Validaciones.nombreValido("  Bebidas  ", "nombre"));
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"   ", "\t"})
    void nombreVacioSeRechaza(String texto) {
        assertThrows(IllegalArgumentException.class, () -> Validaciones.nombreValido(texto, "nombre"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"123", "---", "12.5"})
    void nombreSinLetrasSeRechaza(String texto) {
        assertThrows(IllegalArgumentException.class, () -> Validaciones.nombreValido(texto, "nombre"));
    }

    // --- telefonoOpcional ---

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"   "})
    void telefonoVacioSeGuardaComoNull(String texto) {
        assertNull(Validaciones.telefonoOpcional(texto));
    }

    @ParameterizedTest
    @ValueSource(strings = {"0981 123 456", "+595 (21) 123-456", "12345"})
    void telefonosValidos(String texto) {
        assertEquals(texto, Validaciones.telefonoOpcional(texto));
    }

    @ParameterizedTest
    @ValueSource(strings = {"1234", "0981abc123", "123456789012345678901", "0981;DROP"})
    void telefonosInvalidos(String texto) {
        assertThrows(IllegalArgumentException.class, () -> Validaciones.telefonoOpcional(texto));
    }

    // --- normalizarNombre: la clave que impide nombres repetidos ---

    @Test
    void normalizarQuitaMayusculasYTildes() {
        assertEquals("cafe molido", Validaciones.normalizarNombre("Café Molido"));
    }

    @Test
    void normalizarConservaLaEnie() {
        assertEquals("ñanduti", Validaciones.normalizarNombre("Ñandutí"));
    }

    @Test
    void normalizarColapsaEspacios() {
        assertEquals("agua mineral", Validaciones.normalizarNombre("  Agua    Mineral  "));
    }

    @Test
    void normalizarUneFormasCompuestaYSeparada() {
        // "é" puede escribirse como un carácter o como "e" + tilde combinable: deben dar la misma clave
        String compuesta = "Café";
        String separada = "Café";
        assertEquals(Validaciones.normalizarNombre(compuesta), Validaciones.normalizarNombre(separada));
    }

    @Test
    void contieneIgnoraMayusculasYTildes() {
        assertTrue(Validaciones.contiene("Café Molido", "CAFE"));
        assertFalse(Validaciones.contiene("Café Molido", "té"));
        assertFalse(Validaciones.contiene(null, "cafe"));
    }

    // --- usuarioValido ---

    @Test
    void usuarioSePasaAMinusculas() {
        assertEquals("juan.perez", Validaciones.usuarioValido("  Juan.Perez "));
    }

    @ParameterizedTest
    @ValueSource(strings = {"ab", "1juan", "juan perez", "juan-perez", "ñandu", "admin'--",
            "a234567890123456789012345678901"})
    void usuariosInvalidos(String texto) {
        assertThrows(IllegalArgumentException.class, () -> Validaciones.usuarioValido(texto));
    }

    // --- contrasenaValida (regla NIST: mínimo 8, sin exigir símbolos, máximo 72 bytes) ---

    @Test
    void contrasenaDeOchoCaracteresEsValida() {
        assertEquals("12345678", Validaciones.contrasenaValida("12345678"));
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"1234567", "        "})
    void contrasenaCortaOVaciaSeRechaza(String texto) {
        assertThrows(IllegalArgumentException.class, () -> Validaciones.contrasenaValida(texto));
    }

    @Test
    void limiteDeSetentaYDosBytes() {
        assertEquals(72, Validaciones.contrasenaValida("a".repeat(72)).length());
        assertThrows(IllegalArgumentException.class, () -> Validaciones.contrasenaValida("a".repeat(73)));
    }

    @Test
    void laEnieCuentaDobleEnElLimite() {
        // 37 eñes = 74 bytes en UTF-8, aunque sean solo 37 caracteres
        assertThrows(IllegalArgumentException.class, () -> Validaciones.contrasenaValida("ñ".repeat(37)));
    }
}
