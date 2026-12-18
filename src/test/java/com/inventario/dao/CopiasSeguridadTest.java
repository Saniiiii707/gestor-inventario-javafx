package com.inventario.dao;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import com.inventario.modelo.Categoria;
import com.inventario.util.RutasApp;
import java.io.IOException;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class CopiasSeguridadTest extends BaseTemporal {

    private Path base;

    @BeforeEach
    void cargarDatos() {
        base = Database.getArchivo();
        new CategoriaDAO().insertar(new Categoria("Bebidas"), 1);
    }

    // Abre una copia por su cuenta y cuenta las categorías: si se puede leer, la copia es válida
    private static int categoriasEn(Path archivo) throws SQLException {
        try (Connection conn = DriverManager.getConnection("jdbc:sqlite:" + archivo);
             ResultSet rs = conn.createStatement().executeQuery("SELECT COUNT(*) FROM categorias")) {
            rs.next();
            return rs.getInt(1);
        }
    }

    private static List<String> nombres(Path carpetaCopias) throws IOException {
        try (Stream<Path> archivos = Files.list(carpetaCopias)) {
            return archivos.map(p -> p.getFileName().toString()).sorted().toList();
        }
    }

    // --- Migración de la base vieja ---

    @Test
    void migraUnaSolaVezSinTocarLaOriginal() throws Exception {
        Path nueva = carpeta.resolve("nueva").resolve("inventario.db");
        Files.createDirectories(nueva.getParent());
        byte[] antes = Files.readAllBytes(base);

        assertTrue(CopiasSeguridad.migrarSiHaceFalta(base, nueva));
        assertEquals(1, categoriasEn(nueva));
        assertArrayEquals(antes, Files.readAllBytes(base), "la base original no debe cambiar");

        assertFalse(CopiasSeguridad.migrarSiHaceFalta(base, nueva), "la segunda vez no copia");
    }

    @Test
    void sinBaseViejaNoMigraNiCreaNada() throws Exception {
        Path nueva = carpeta.resolve("inventario-nueva.db");
        assertFalse(CopiasSeguridad.migrarSiHaceFalta(carpeta.resolve("no-existe.db"), nueva));
        assertFalse(Files.exists(nueva));
    }

    // --- Copia automática ---

    @Test
    void sinBaseNoHayCopiaAutomatica() throws Exception {
        assertNull(CopiasSeguridad.copiaAutomatica(carpeta.resolve("no-existe.db"), carpeta.resolve("copias")));
    }

    @Test
    void copiaAutomaticaValidaYSinTemporales() throws Exception {
        Path copias = carpeta.resolve("copias");
        Path copia = CopiasSeguridad.copiaAutomatica(base, copias);

        assertEquals(1, categoriasEn(copia));
        assertEquals(List.of(copia.getFileName().toString()), nombres(copias), "no debe quedar ningún .tmp");
    }

    @Test
    void seConservanSoloLasDiezMasRecientes() throws Exception {
        Path copias = carpeta.resolve("copias");
        Files.createDirectories(copias);
        for (int i = 1; i <= 12; i++) {
            Files.createFile(copias.resolve(String.format("inventario-200001%02d-000000.db", i)));
        }

        Path nueva = CopiasSeguridad.copiaAutomatica(base, copias);

        List<String> quedan = nombres(copias);
        assertEquals(CopiasSeguridad.COPIAS_AUTOMATICAS, quedan.size());
        assertTrue(quedan.contains(nueva.getFileName().toString()), "la nueva siempre se conserva");
        assertFalse(quedan.contains("inventario-20000103-000000.db"), "las más viejas se borran");
        assertTrue(quedan.contains("inventario-20000104-000000.db"));
    }

    @Test
    void laRotacionNoBorraOtrosArchivos() throws Exception {
        Path copias = carpeta.resolve("copias");
        Files.createDirectories(copias);
        Files.createFile(copias.resolve("mi-copia-importante.db"));
        for (int i = 1; i <= 12; i++) {
            Files.createFile(copias.resolve(String.format("inventario-200001%02d-000000.db", i)));
        }
        CopiasSeguridad.copiaAutomatica(base, copias);
        assertTrue(Files.exists(copias.resolve("mi-copia-importante.db")));
    }

    // --- Copia manual ---

    @Test
    void copiaManualReemplazaUnArchivoExistente() throws Exception {
        Path destino = carpeta.resolve("pendrive").resolve("copia.db");
        Files.createDirectories(destino.getParent());
        Files.writeString(destino, "contenido viejo");

        CopiasSeguridad.copiar(base, destino);

        assertEquals(1, categoriasEn(destino));
        assertEquals(List.of("copia.db"), nombres(destino.getParent()));
    }

    // --- Permisos (solo en Linux y macOS) ---

    @Test
    void copiasYCarpetasSoloParaElDueno() throws Exception {
        assumeTrue(FileSystems.getDefault().supportedFileAttributeViews().contains("posix"),
                "el sistema no usa permisos POSIX");

        Path copias = carpeta.resolve("copias");
        Files.createDirectories(copias, PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rwxr-xr-x")));
        RutasApp.crearCarpetaPrivada(copias);   // corrige una carpeta que ya existía con permisos abiertos
        Path copia = CopiasSeguridad.copiaAutomatica(base, copias);

        assertEquals("rwx------", PosixFilePermissions.toString(Files.getPosixFilePermissions(copias)));
        assertEquals("rw-------", PosixFilePermissions.toString(Files.getPosixFilePermissions(copia)));
    }

    // La base vieja tiene los hashes de las contraseñas: tras migrar queda solo para el dueño,
    // sin cambiar su contenido
    @Test
    void laBaseOriginalQuedaSoloParaElDuenoTrasMigrar() throws Exception {
        assumeTrue(FileSystems.getDefault().supportedFileAttributeViews().contains("posix"),
                "el sistema no usa permisos POSIX");

        Files.setPosixFilePermissions(base, PosixFilePermissions.fromString("rw-rw-r--"));
        byte[] antes = Files.readAllBytes(base);
        Path nueva = carpeta.resolve("nueva").resolve("inventario.db");
        Files.createDirectories(nueva.getParent());

        assertTrue(CopiasSeguridad.migrarSiHaceFalta(base, nueva));

        assertEquals("rw-------", PosixFilePermissions.toString(Files.getPosixFilePermissions(base)));
        assertArrayEquals(antes, Files.readAllBytes(base), "el contenido de la original no debe cambiar");
    }

    // Si no hubo migración (ya existe la nueva), la original no se toca, ni siquiera sus permisos
    @Test
    void sinMigracionNoSeCambianLosPermisosDeLaOriginal() throws Exception {
        assumeTrue(FileSystems.getDefault().supportedFileAttributeViews().contains("posix"),
                "el sistema no usa permisos POSIX");

        Files.setPosixFilePermissions(base, PosixFilePermissions.fromString("rw-rw-r--"));
        Path nueva = carpeta.resolve("ya-existe.db");
        Files.writeString(nueva, "");

        assertFalse(CopiasSeguridad.migrarSiHaceFalta(base, nueva));
        assertEquals("rw-rw-r--", PosixFilePermissions.toString(Files.getPosixFilePermissions(base)));
    }
}
