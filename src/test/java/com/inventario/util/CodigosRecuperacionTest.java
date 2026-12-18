package com.inventario.util;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class CodigosRecuperacionTest {

    @Test
    void diezCodigosDeVeinteCaracteresConPrefijosDistintos() {
        List<String> codigos = CodigosRecuperacion.generar();
        assertEquals(10, codigos.size());
        for (String c : codigos) {
            assertEquals(20, c.length());
            assertTrue(c.matches("[0-9A-HJKMNP-TV-Z]{20}"), c);   // Crockford: sin I, L, O ni U
        }
        assertEquals(10, codigos.stream().map(CodigosRecuperacion::prefijo).collect(Collectors.toSet()).size());
    }

    // NIST SP 800-63B-4 §4.2.1.1: al menos 64 bits secretos (aquí 16 caracteres de 5 bits = 80)
    @Test
    void elSecretoTieneAlMenos64Bits() {
        assertEquals(80, CodigosRecuperacion.LARGO_SECRETO * 5);
        assertTrue(CodigosRecuperacion.LARGO_SECRETO * 5 >= 64);
    }

    @Test
    void seMuestraEnCincoGruposDeCuatro() {
        assertEquals("ABCD-EFGH-JKMN-PQRS-TVWX", CodigosRecuperacion.conGuiones("ABCDEFGHJKMNPQRSTVWX"));
    }

    @Test
    void aceptaMinusculasEspaciosGuionesYLetrasParecidas() {
        String guardado = "0123456789ABCDEFGH1K";
        assertEquals(guardado, CodigosRecuperacion.normalizar("0123-4567-89ab-cdef-gh1k"));
        assertEquals(guardado, CodigosRecuperacion.normalizar(" 0123 4567 89AB CDEF GH1K "));
        // Crockford: la O se lee como 0 y la I o la L como 1
        assertEquals(guardado, CodigosRecuperacion.normalizar("O123-4567-89AB-CDEF-GHIK"));
        assertEquals(guardado, CodigosRecuperacion.normalizar("O123-4567-89AB-CDEF-GHlK"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "123456", "0123-4567-89AB-CDEF-GH1", "0123-4567-89AB-CDEF-GH1KK",
                            "0123-4567-89AB-CDEF-GHUK", "0123-4567-89AB-CDEF-GH*K",
                            // La "ı" turca (sin punto) no se toma como I: se rechaza
                            "0123-4567-89AB-CDEF-GH\u0131K"})
    void rechazaLoQueNoPuedeSerUnCodigo(String escrito) {
        assertNull(CodigosRecuperacion.normalizar(escrito));
    }

    @Test
    void nuloEsInvalido() {
        assertNull(CodigosRecuperacion.normalizar(null));
    }
}
