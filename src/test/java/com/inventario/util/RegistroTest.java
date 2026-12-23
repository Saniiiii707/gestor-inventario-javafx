package com.inventario.util;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import org.junit.jupiter.api.Test;

class RegistroTest {

    // Un nombre de archivo con saltos de línea no puede inventar una línea falsa en el registro
    @Test
    void limpiarEscribeLosSaltosDeLinea() {
        assertEquals("copia.db\\n2026-12-07 10:00:00 SEVERE falso\\r",
                Registro.limpiar(Path.of("copia.db\n2026-12-07 10:00:00 SEVERE falso\r")));
    }

    // Separadores de línea de Unicode que algunos visores también cortan (un nombre de producto pegado)
    @Test
    void limpiarEscribeLosSeparadoresDeUnicode() {
        String limpio = Registro.limpiar("Agua\u2028SEVERE falso\u2029x\u0085y");
        assertEquals("Agua\\u2028SEVERE falso\\u2029x\\u0085y", limpio);
        assertFalse(limpio.matches("(?s).*[\\r\\n\\u2028\\u2029\\u0085].*"));
    }

    @Test
    void limpiarNoCambiaUnaRutaNormal() {
        assertEquals("/home/ana/copia.db", Registro.limpiar(Path.of("/home/ana/copia.db")));
    }

    // --- Traza de las excepciones ---

    private static String formatear(Throwable error) {
        LogRecord registro = new LogRecord(Level.SEVERE, "No se pudo guardar");
        registro.setLoggerName("prueba");
        registro.setThrown(error);
        return new Registro.Formato().format(registro);
    }

    // El texto de la excepción trae la ruta tal cual: tampoco ahí puede inventar una línea del registro
    @Test
    void losSaltosDeLineaDeLaExcepcionSusCausasYLasSuprimidasSeEscriben() {
        String falsa = "\n2026-12-23 10:00:00 SEVERE falso";
        IOException causa = new NoSuchFileException("/causa" + falsa);
        IOException error = new IOException("/ruta" + falsa, causa);
        error.addSuppressed(new IOException("/suprimida\r" + falsa));

        String texto = formatear(error);

        assertFalse(texto.lines().skip(1).anyMatch(l -> l.startsWith("2026")), texto);
        assertTrue(texto.contains("java.io.IOException: /ruta\\n2026-12-23 10:00:00 SEVERE falso"), texto);
        assertTrue(texto.contains("Caused by: java.nio.file.NoSuchFileException: /causa\\n2026"), texto);
        assertTrue(texto.contains("\tSuppressed: java.io.IOException: /suprimida\\r\\n2026"), texto);
    }

    // Sin nada que limpiar, la traza es la misma que la de printStackTrace (llamadas, causas y "... n more")
    @Test
    void laTrazaEsLaMismaQueLaDeJava() {
        IOException error = new IOException("exterior", new IllegalStateException("causa", new IOException("raíz")));
        error.addSuppressed(new IllegalArgumentException("suprimida", new IOException("causa de la suprimida")));
        StringWriter deJava = new StringWriter();
        error.printStackTrace(new PrintWriter(deJava));
        String texto = formatear(error);
        assertEquals(deJava.toString(), texto.substring(texto.indexOf(System.lineSeparator())
                + System.lineSeparator().length()));
    }

    @Test
    void unaCausaCircularNoDejaElRegistroEnUnBucle() {
        IOException a = new IOException("a");
        IOException b = new IOException("b", a);
        a.initCause(b);
        assertTrue(formatear(a).contains("CIRCULAR REFERENCE: java.io.IOException: a"));
    }

    @Test
    void limpiarAceptaNull() {
        assertEquals("null", Registro.limpiar(null));
    }
}
