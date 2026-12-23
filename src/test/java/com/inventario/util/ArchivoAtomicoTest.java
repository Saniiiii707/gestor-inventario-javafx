package com.inventario.util;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ArchivoAtomicoTest {

    @TempDir
    Path carpeta;

    private List<Path> archivos() throws IOException {
        try (Stream<Path> lista = Files.list(carpeta)) {
            return lista.toList();
        }
    }

    @Test
    void escribeElArchivoAunqueQuienEscribeCierreElFlujo() throws IOException {
        Path destino = carpeta.resolve("reporte.pdf");
        ArchivoAtomico.escribir(destino, salida -> {
            salida.write("hola".getBytes(StandardCharsets.UTF_8));
            salida.close();   // OpenPDF cierra la salida
        });
        assertEquals("hola", Files.readString(destino));
        assertEquals(List.of(destino), archivos());   // sin temporales
    }

    @Test
    void reemplazaElAnterior() throws IOException {
        Path destino = carpeta.resolve("reporte.pdf");
        Files.writeString(destino, "viejo");
        ArchivoAtomico.escribir(destino, salida -> salida.write("nuevo".getBytes(StandardCharsets.UTF_8)));
        assertEquals("nuevo", Files.readString(destino));
    }

    @Test
    void siFallaAMitadElAnteriorQuedaIgualYNoQuedaTemporal() throws IOException {
        Path destino = carpeta.resolve("reporte.pdf");
        byte[] anterior = "PDF anterior completo".getBytes(StandardCharsets.UTF_8);
        Files.write(destino, anterior);
        assertThrows(IOException.class, () -> ArchivoAtomico.escribir(destino, salida -> {
            salida.write(new byte[100_000]);   // ya escribió una parte
            throw new IOException("falla a mitad");
        }));
        assertArrayEquals(anterior, Files.readAllBytes(destino));
        assertEquals(List.of(destino), archivos());
    }

    @Test
    void siFallaConUnErrorInesperadoNoQuedaNingunArchivo() throws IOException {
        Path destino = carpeta.resolve("nuevo.pdf");
        assertThrows(IllegalStateException.class, () -> ArchivoAtomico.escribir(destino, salida -> {
            salida.write(1);
            throw new IllegalStateException("error del programa");
        }));
        assertFalse(Files.exists(destino));
        assertEquals(List.of(), archivos());
    }

    @Test
    void noPisaUnArchivoDelUsuarioConNombreDeTemporal() throws IOException {
        Path destino = carpeta.resolve("reporte.pdf");
        Path suyo = carpeta.resolve("reporte.pdf.tmp");
        Files.writeString(suyo, "del usuario");
        ArchivoAtomico.escribir(destino, salida -> salida.write('x'));
        assertEquals("del usuario", Files.readString(suyo));
    }
}
