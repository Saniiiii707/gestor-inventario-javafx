package com.inventario.util;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.nio.file.Path;
import org.junit.jupiter.api.Test;

class RegistroTest {

    // Un nombre de archivo con saltos de línea no puede inventar una línea falsa en el registro
    @Test
    void limpiarEscribeLosSaltosDeLinea() {
        assertEquals("copia.db\\n2026-12-07 10:00:00 SEVERE falso\\r",
                Registro.limpiar(Path.of("copia.db\n2026-12-07 10:00:00 SEVERE falso\r")));
    }

    @Test
    void limpiarNoCambiaUnaRutaNormal() {
        assertEquals("/home/ana/copia.db", Registro.limpiar(Path.of("/home/ana/copia.db")));
    }

    @Test
    void limpiarAceptaNull() {
        assertEquals("null", Registro.limpiar(null));
    }
}
