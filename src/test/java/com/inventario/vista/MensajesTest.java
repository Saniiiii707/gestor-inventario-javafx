package com.inventario.vista;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import java.sql.SQLException;
import java.util.logging.Level;
import java.util.logging.Logger;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

// Solo prueba traducirError(), que no necesita abrir ninguna ventana de JavaFX
class MensajesTest {

    // Referencia fuerte: si no, el Logger podría recolectarse y perder el nivel configurado
    private static final Logger LOG_MENSAJES = Logger.getLogger(Mensajes.class.getName());
    private static Level nivelAnterior;

    // traducirError registra los errores inesperados; en las pruebas no hace falta verlos en consola
    @BeforeAll
    static void silenciarRegistro() {
        nivelAnterior = LOG_MENSAJES.getLevel();
        LOG_MENSAJES.setLevel(Level.OFF);
    }

    @AfterAll
    static void restaurarRegistro() {
        LOG_MENSAJES.setLevel(nivelAnterior);
    }

    private static RuntimeException envuelto(String detalleTecnico) {
        return new RuntimeException("Error al guardar", new SQLException(detalleTecnico));
    }

    @Test
    void errorInesperadoNoMuestraElDetalleTecnico() {
        String mensaje = Mensajes.traducirError(
                envuelto("[SQLITE_CANTOPEN] unable to open database file (/home/ana/.local/share/inventario-app/inventario.db)"));

        assertEquals(Mensajes.MENSAJE_ERROR_INESPERADO, mensaje);
        assertFalse(mensaje.contains("SQLITE"), "no debe mostrar el código interno");
        assertFalse(mensaje.contains("/home/"), "no debe mostrar rutas");
    }

    @Test
    void errorSinCausaTampocoMuestraSuMensaje() {
        assertEquals(Mensajes.MENSAJE_ERROR_INESPERADO,
                Mensajes.traducirError(new IllegalStateException("estructura interna: tabla usuarios")));
    }

    @Test
    void losErroresEsperadosConservanSuMensaje() {
        assertEquals("Ya existe un registro con ese nombre.",
                Mensajes.traducirError(envuelto("[SQLITE_CONSTRAINT_UNIQUE] UNIQUE constraint failed: categorias.nombre")));
        assertEquals("No se puede completar: hay otros datos que dependen de este registro.",
                Mensajes.traducirError(envuelto("[SQLITE_CONSTRAINT_FOREIGNKEY] FOREIGN KEY constraint failed")));
        assertEquals("Algún valor no cumple las reglas de la base de datos.",
                Mensajes.traducirError(envuelto("[SQLITE_CONSTRAINT_CHECK] CHECK constraint failed: precio >= 0")));
    }
}
