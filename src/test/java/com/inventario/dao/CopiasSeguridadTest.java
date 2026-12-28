package com.inventario.dao;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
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
import java.time.LocalDateTime;
import java.util.List;
import java.util.stream.IntStream;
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

    // --- Rotación: reloj cambiado y archivos que no son copias automáticas ---

    private static final LocalDateTime HOY = LocalDateTime.of(2026, 12, 28, 10, 30, 0);
    private static final String COPIA_DE_HOY = "inventario-20261228-103000.db";

    private Path copiasCon(List<String> archivos) throws IOException {
        Path copias = carpeta.resolve("copias");
        Files.createDirectories(copias);
        for (String nombre : archivos) {
            Files.createFile(copias.resolve(nombre));
        }
        return copias;
    }

    // Diez nombres seguidos: formato con un %02d que va de 1 a 10
    private static List<String> diez(String formato) {
        return IntStream.rangeClosed(1, 10).mapToObj(i -> String.format(formato, i)).toList();
    }

    // La PC estuvo adelantada durante diez inicios y se corrigió la hora
    @Test
    void conDiezCopiasFuturasLaNuevaQuedaYSeBorraLaFuturaMasVieja() throws Exception {
        List<String> futuras = diez("inventario-203001%02d-000000.db");
        Path copias = copiasCon(futuras);

        Path nueva = CopiasSeguridad.copiaAutomatica(base, copias, HOY);

        assertEquals(1, categoriasEn(nueva));
        List<String> esperadas = Stream.concat(Stream.of(COPIA_DE_HOY), futuras.stream().skip(1)).toList();
        assertEquals(esperadas, nombres(copias));
    }

    // Las de fecha futura se van antes que las normales, aunque estas sean más viejas
    @Test
    void lasFuturasSeBorranAntesQueLasNormales() throws Exception {
        List<String> normales = diez("inventario-202611%02d-000000.db");
        Path copias = copiasCon(Stream.concat(normales.stream(),
                Stream.of("inventario-20300101-000000.db", "inventario-20300102-000000.db")).toList());

        CopiasSeguridad.copiaAutomatica(base, copias, HOY);

        // 13 en total: se van las dos futuras y después la normal más vieja
        List<String> esperadas = Stream.concat(normales.stream().skip(1), Stream.of(COPIA_DE_HOY)).toList();
        assertEquals(esperadas, nombres(copias));
    }

    // La pila de la placa se agotó: la hora vuelve a 2020 y las diez copias buenas parecen futuras
    @Test
    void conElRelojAtrasadoCadaCopiaNuevaSeConserva() throws Exception {
        List<String> normales = diez("inventario-202612%02d-000000.db");
        Path copias = copiasCon(normales);
        LocalDateTime atrasado = LocalDateTime.of(2020, 1, 1, 0, 0, 0);

        CopiasSeguridad.copiaAutomatica(base, copias, atrasado);
        CopiasSeguridad.copiaAutomatica(base, copias, atrasado.plusMinutes(5));

        List<String> esperadas = Stream.concat(
                Stream.of("inventario-20200101-000000.db", "inventario-20200101-000500.db"),
                normales.stream().skip(2)).toList();
        assertEquals(esperadas, nombres(copias));
    }

    // El nombre que propone la copia manual también empieza con "inventario-"
    @Test
    void lasCopiasManualesNoSeBorranNiOcupanLugar() throws Exception {
        List<String> manuales = diez("inventario-copia-202612%02d-000000.db");
        List<String> automaticas = diez("inventario-202611%02d-000000.db");
        Path copias = copiasCon(Stream.concat(manuales.stream(), automaticas.stream()).toList());

        CopiasSeguridad.copiaAutomatica(base, copias, HOY);

        List<String> quedan = nombres(copias);
        assertTrue(quedan.containsAll(manuales), "las manuales no se tocan");
        assertEquals(Stream.concat(automaticas.stream().skip(1), Stream.of(COPIA_DE_HOY)).toList(),
                quedan.stream().filter(n -> !manuales.contains(n)).toList());
    }

    // Se parecen a una copia automática, pero el nombre no es exacto o la fecha no existe
    @Test
    void losArchivosAjenosNoSeBorran() throws Exception {
        List<String> ajenos = List.of("inventario-2025.db", "inventario-20250101-000000-viejo.db",
                "inventario-20250231-000000.db", "inventario-20251301-000000.db", "inventario-20250101-250000.db",
                "inventario-20250101-000000.db.bak", "x-inventario-20250101-000000.db");
        Path copias = copiasCon(Stream.concat(ajenos.stream(),
                diez("inventario-202611%02d-000000.db").stream()).toList());
        Path subcarpeta = Files.createDirectory(copias.resolve("inventario-20240101-000000.db"));

        CopiasSeguridad.copiaAutomatica(base, copias, HOY);

        assertTrue(nombres(copias).containsAll(ajenos), "quedan: " + nombres(copias));
        assertTrue(Files.isDirectory(subcarpeta), "una carpeta no es una copia");
        assertFalse(Files.exists(copias.resolve("inventario-20261101-000000.db")), "la más vieja sí se borra");
    }

    // --- Copia manual ---

    // Antes el temporal era siempre <destino>.tmp y se borraba sin preguntar
    @Test
    void noBorraUnTmpAjeno() throws Exception {
        Path pendrive = Files.createDirectory(carpeta.resolve("pendrive"));
        Path ajeno = Files.writeString(pendrive.resolve("copia.db.tmp"), "algo del usuario");

        CopiasSeguridad.copiar(base, pendrive.resolve("copia.db"));

        assertEquals("algo del usuario", Files.readString(ajeno));
        assertEquals(1, categoriasEn(pendrive.resolve("copia.db")));
        assertEquals(List.of("copia.db", "copia.db.tmp"), nombres(pendrive), "no debe quedar otro temporal");
    }

    @Test
    void siLaCopiaFallaLaAnteriorQueda() throws Exception {
        Path pendrive = Files.createDirectory(carpeta.resolve("pendrive"));
        Path anterior = Files.writeString(pendrive.resolve("copia.db"), "copia anterior");
        Path danada = Files.writeString(carpeta.resolve("danada.db"), "no es una base de datos ".repeat(100));

        assertThrows(SQLException.class, () -> CopiasSeguridad.copiar(danada, anterior));

        assertEquals("copia anterior", Files.readString(anterior));
        assertEquals(List.of("copia.db"), nombres(pendrive), "no debe quedar ningún temporal");
    }

    // La copia lleva hashes y claves del doble factor: el temporal nace vacío y solo para el dueño,
    // no recién al terminar
    @Test
    void elTemporalNaceSoloParaElDueno() throws Exception {
        assumeTrue(FileSystems.getDefault().supportedFileAttributeViews().contains("posix"),
                "el sistema no usa permisos POSIX");
        Path temporal = CopiasSeguridad.crearTemporal(carpeta.resolve("copia.db"));

        assertEquals(carpeta, temporal.getParent(), "en la misma carpeta, para poder renombrarlo");
        assertEquals(0, Files.size(temporal));
        assertEquals("rw-------", PosixFilePermissions.toString(Files.getPosixFilePermissions(temporal)));
    }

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
