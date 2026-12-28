package com.inventario.vista;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.function.IntFunction;
import java.util.stream.Stream;
import javafx.scene.control.Alert;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

// Prueba celda(), escribir() y el recorrido de exportar() con diálogos simulados: no necesitan abrir ninguna ventana de JavaFX
class ExportarCsvTest {

    // Lo que pasó, en orden: así se comprueba que la auditoría va antes del aviso
    private final List<String> hechos = new ArrayList<>();
    private boolean sigueLaSesion = true;
    private boolean confirma = true;

    private void exportar(File elegido, int filas) {
        exportar(elegido, filas, i -> List.of("fila " + i));
    }

    private void exportar(File elegido, int filas, IntFunction<List<?>> fila) {
        ExportarCsv.Dialogos dialogos = new ExportarCsv.Dialogos() {
            @Override
            public File elegirArchivo() {
                hechos.add("elegir");
                return elegido;
            }

            @Override
            public boolean confirmar(String mensaje) {
                hechos.add("confirmar");
                return confirma;
            }

            @Override
            public void avisar(Alert.AlertType tipo, String mensaje) {
                hechos.add(tipo.name());
            }
        };
        ExportarCsv.exportar(new ExportarCsv.Contenido("productos", List.of("Nombre"), filas, fila), dialogos,
                () -> sigueLaSesion,
                detalle -> hechos.add("auditar (existe: " + elegido.exists() + ") " + detalle));
    }

    // --- exportar(): sesión, auditoría y avisos ---

    @Test
    void seAuditaApenasSeGuardaYAntesDelAviso() {
        File destino = carpeta.resolve("p.csv").toFile();
        exportar(destino, 2);
        assertEquals(List.of("elegir",
                "auditar (existe: true) tabla: productos; filas: 2; archivo: " + destino.getAbsolutePath(),
                "INFORMATION"), hechos);
    }

    @Test
    void siLaSesionVencioConElDialogoAbiertoNoSeGuardaNiSeAudita() {
        sigueLaSesion = false;
        File destino = carpeta.resolve("p.csv").toFile();
        exportar(destino, 2);
        assertEquals(List.of("elegir"), hechos);
        assertFalse(destino.exists());
    }

    @Test
    void siSeCancelaNoSeAudita() {
        exportar(null, 2);
        assertEquals(List.of("elegir"), hechos);
    }

    @Test
    void siNoSePuedeGuardarNoSeAudita() {
        exportar(carpeta.resolve("no-existe").resolve("p.csv").toFile(), 2);
        assertEquals(List.of("elegir", "ERROR"), hechos);
    }

    @Test
    void siFallaAlLeerUnaFilaNoSeAudita() {
        File destino = carpeta.resolve("p.csv").toFile();
        exportar(destino, 2, i -> {
            throw new IllegalStateException("error al leer una celda");
        });
        assertEquals(List.of("elegir", "ERROR"), hechos);
        assertFalse(destino.exists());
    }

    @Test
    void sinFilasNoSePideArchivo() {
        exportar(carpeta.resolve("p.csv").toFile(), 0);
        assertEquals(List.of("WARNING"), hechos);
    }

    // El diálogo del sistema confirmó otro nombre ("p"): si "p.csv" existe hay que preguntar
    @Test
    void siNoConfirmaElReemplazoElAnteriorQuedaIgualYNoSeAudita() throws IOException {
        confirma = false;
        Path anterior = carpeta.resolve("p.csv");
        Files.writeString(anterior, "anterior");
        exportar(carpeta.resolve("p").toFile(), 2);
        assertEquals(List.of("elegir", "confirmar"), hechos);
        assertEquals("anterior", Files.readString(anterior));
    }

    @TempDir
    Path carpeta;

    // --- escribir(): formato y escritura atómica ---

    @Test
    void formatoConBomPuntoYComaCrlfYProteccionContraFormulas() throws IOException {
        Path destino = carpeta.resolve("productos.csv");
        List<List<?>> filas = List.of(List.of("Café", 12_500_000L, "=1+1"), List.of("Peña; \"x\"", 0L, ""));
        ExportarCsv.escribir(destino, List.of("Nombre", "Precio (Gs.)", "Nota"), filas.size(), filas::get);
        String esperado = "\uFEFF\"Nombre\";\"Precio (Gs.)\";\"Nota\"\r\n"
                + "\"Café\";12500000;\"'=1+1\"\r\n"
                + "\"Peña; \"\"x\"\"\";0;\"\"\r\n";
        assertArrayEquals(esperado.getBytes(StandardCharsets.UTF_8), Files.readAllBytes(destino));
    }

    @Test
    void siFallaAMitadElCsvAnteriorQuedaIgualYNoQuedaTemporal() throws IOException {
        Path destino = carpeta.resolve("movimientos.csv");
        byte[] anterior = "\uFEFFcsv anterior;completo\r\n".getBytes(StandardCharsets.UTF_8);
        Files.write(destino, anterior);
        // Falla al leer la fila 5.000, después de haber escrito las anteriores
        assertThrows(IllegalStateException.class, () -> ExportarCsv.escribir(destino, List.of("A"), 10_000, i -> {
            if (i == 5_000) {
                throw new IllegalStateException("error al leer una celda");
            }
            return List.of("fila " + i);
        }));
        assertArrayEquals(anterior, Files.readAllBytes(destino));
        try (Stream<Path> archivos = Files.list(carpeta)) {
            assertEquals(List.of(destino), archivos.toList());
        }
    }

    @Test
    void nullEsCeldaVacia() {
        assertEquals("", ExportarCsv.celda(null));
    }

    @Test
    void numeros() {
        assertEquals("42", ExportarCsv.celda(42));
        assertEquals("-3", ExportarCsv.celda(-3));   // un número negativo no es una fórmula
    }

    // El precio (long) sale entero y sin separador de miles, para que Excel lo pueda sumar
    @Test
    void precioSaleEnteroSinSeparadores() {
        assertEquals("12500000", ExportarCsv.celda(12_500_000L));
        assertEquals("5000000000", ExportarCsv.celda(5_000_000_000L));
        assertEquals("0", ExportarCsv.celda(0L));
    }

    // Inyección de fórmulas (OWASP): = + - @, tabulación, retorno, salto de línea y las de ancho completo
    @ParameterizedTest
    @ValueSource(strings = {"=1+1", "+1", "-1", "@SUMA(A1)", "\tx", "\rx", "\nx",
            "\uFF1D1+1", "\uFF0B1", "\uFF0D1", "\uFF20SUMA(A1)", "=HYPERLINK(\"http://x\")"})
    void textoQueEmpiezaComoFormulaSeNeutraliza(String texto) {
        String celda = ExportarCsv.celda(texto);
        assertEquals("\"'" + texto.replace("\"", "\"\"") + "\"", celda);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "Agua mineral|\"Agua mineral\"",
            "Café, té|\"Café, té\"",
            "a;b|\"a;b\"",
            "di \"hola\"|\"di \"\"hola\"\"\""
    })
    void todoTextoVaEntreComillasConLasInternasDuplicadas(String texto, String esperado) {
        assertEquals(esperado, ExportarCsv.celda(texto));
    }

    // Si el programa separa las columnas con coma, tabulación o "|" y no con ";", las comillas no
    // alcanzan: la parte que sigue al separador empieza otra celda (comprobado en LibreOffice 24.2)
    @ParameterizedTest
    @ValueSource(strings = {",", ";", "\t", "|", "\n", "\r", "\r\n", ",\"", ",;"})
    void unaFormulaDespuesDeUnSeparadorSeNeutraliza(String separador) {
        for (String signo : List.of("=", "+", "-", "@", "\uFF1D", "\uFF0B", "\uFF0D", "\uFF20")) {
            String escrito = "Café" + separador + signo + "1+1,z";
            String esperado = "Café" + separador + "'" + signo + "1+1,z";
            assertEquals("\"" + esperado.replace("\"", "\"\"") + "\"", ExportarCsv.celda(escrito));
        }
    }

    // Al principio y después del salto: el primer apóstrofo no protege la línea siguiente
    @Test
    void unSaltoDeLineaInicialSeguidoDeFormula() {
        assertEquals("\"'\n'=1+1\"", ExportarCsv.celda("\n=1+1"));
    }

    @Test
    void cadaFormulaDelTextoSeNeutraliza() {
        assertEquals("\"'=1,'=2;'-3\"", ExportarCsv.celda("=1,=2;-3"));
    }

    // Lo que no sigue a un separador queda como se escribió
    @ParameterizedTest
    @ValueSource(strings = {"2026-12-25 08:00:00", "a=b", "talle 1, 2", "nombre: a; precio: Gs. 1.000", "x - y"})
    void unTextoComunNoCambia(String texto) {
        assertEquals("\"" + texto + "\"", ExportarCsv.celda(texto));
    }

    @Test
    void saltoDeLineaVaEntreComillas() {
        assertEquals("\"línea 1\nlínea 2\"", ExportarCsv.celda("línea 1\nlínea 2"));
    }

    @Test
    void formulaConSeparadorSeNeutralizaYSeEscapa() {
        assertEquals("\"'=a;b\"", ExportarCsv.celda("=a;b"));
    }
}
