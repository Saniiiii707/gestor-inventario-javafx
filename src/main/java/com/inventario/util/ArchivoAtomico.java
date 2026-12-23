package com.inventario.util;

import java.io.BufferedOutputStream;
import java.io.FilterOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.channels.Channels;
import java.nio.channels.FileChannel;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;

// Escribe un archivo sin dejarlo nunca a medias: primero en un temporal nuevo en la misma carpeta
// (nombre único: nunca pisa un archivo del usuario), lo fuerza al disco y recién entonces lo
// renombra sobre el destino. Si algo falla, se borra el temporal y el archivo anterior (si había)
// queda como estaba.
public final class ArchivoAtomico {

    @FunctionalInterface
    public interface Escritor {
        void escribir(OutputStream salida) throws IOException;
    }

    private ArchivoAtomico() {
    }

    public static void escribir(Path destino, Escritor escritor) throws IOException {
        Path absoluto = destino.toAbsolutePath();
        Path carpeta = absoluto.getParent();
        if (carpeta == null) {
            throw new IOException("El destino no tiene carpeta: " + absoluto.getFileName());
        }
        Path temporal = Files.createTempFile(carpeta, ".inventario-", ".tmp");
        try {
            try (FileChannel canal = FileChannel.open(temporal, StandardOpenOption.WRITE,
                    StandardOpenOption.TRUNCATE_EXISTING)) {
                OutputStream salida = new BufferedOutputStream(new SinCerrar(Channels.newOutputStream(canal)));
                escritor.escribir(salida);
                salida.flush();
                canal.force(true);
            }
            try {
                Files.move(temporal, absoluto, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException e) {
                // En la misma carpeta sigue siendo un renombrado
                Files.move(temporal, absoluto, StandardCopyOption.REPLACE_EXISTING);
            }
        } finally {
            Files.deleteIfExists(temporal);
        }
    }

    // Quien escribe puede cerrar el flujo (OpenPDF lo hace): aquí cerrar solo vacía el búfer,
    // para poder forzar el canal al disco después
    private static final class SinCerrar extends FilterOutputStream {
        SinCerrar(OutputStream salida) {
            super(salida);
        }

        @Override
        public void write(byte[] b, int off, int len) throws IOException {
            out.write(b, off, len);
        }

        @Override
        public void close() throws IOException {
            flush();
        }
    }
}
