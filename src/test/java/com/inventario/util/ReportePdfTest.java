package com.inventario.util;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.inventario.modelo.MovimientoReporte;
import com.inventario.modelo.Producto;
import com.inventario.modelo.RangoFechas;
import com.inventario.modelo.TipoMovimiento;
import com.inventario.util.ReportePdf.Columna;
import com.inventario.util.ReportePdf.Reporte;
import com.inventario.util.ReportePdf.Resultado;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.text.Normalizer;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.openpdf.text.pdf.PdfReader;
import org.openpdf.text.pdf.parser.PdfTextExtractor;

class ReportePdfTest {

    private static final LocalDateTime EMITIDO = LocalDateTime.of(2026, 12, 22, 9, 5);
    // ẽ ĩ ũ ỹ (compuestas), g̃ (g + tilde combinante: no tiene forma compuesta), ₲, ñ y á
    private static final String GUARANI = "ẽ ĩ ũ ỹ g\u0303 ₲ ñ á";

    private record Pdf(Resultado resultado, List<String> paginas) {
        String todo() {
            return String.join("\n", paginas);
        }
    }

    private static Pdf generar(Reporte reporte) throws IOException {
        ByteArrayOutputStream salida = new ByteArrayOutputStream();
        Resultado resultado = ReportePdf.escribir(reporte, salida);
        PdfReader lector = new PdfReader(salida.toByteArray());
        try {
            PdfTextExtractor extractor = new PdfTextExtractor(lector);
            List<String> paginas = new ArrayList<>();
            for (int i = 1; i <= lector.getNumberOfPages(); i++) {
                paginas.add(Normalizer.normalize(extractor.getTextFromPage(i), Normalizer.Form.NFC));
            }
            return new Pdf(resultado, paginas);
        } finally {
            lector.close();
        }
    }

    private static Reporte simple(List<List<String>> filas) {
        return new Reporte("Prueba", "admin", EMITIDO, List.of("Filtros: ninguno"),
                List.of(new Columna("Nombre", 3, false), new Columna("Cantidad", 1, true)), filas, List.of("Total: 0"));
    }

    private static String sinEspacios(String texto) {
        return texto.replaceAll("\\s", "");
    }

    private static Producto producto(int id, String nombre, long precio, int stock, int minimo) {
        return new Producto(id, nombre, precio, stock, minimo, 1, "Bebidas", null, null);
    }

    // --- Fuente ---

    @Test
    void lasLetrasDelGuaraniYElSimboloDelGuaraniSeLeenDeVuelta() throws IOException {
        Pdf pdf = generar(simple(List.of(List.of(GUARANI, "1"))));
        assertTrue(pdf.todo().contains(GUARANI), pdf.todo());
        assertEquals(0, pdf.resultado().sustituidos());
    }

    // Se comprueba preparar() directamente: generar() pasa a NFC el texto que lee del PDF, así que
    // ahí la prueba pasaría aunque preparar() no uniera la tilde
    @Test
    void unaLetraConLaTildeSueltaSeUneALaLetraCompuesta() throws IOException {
        FuentePdf fuente = new FuentePdf();
        assertEquals("por\u1EBD", fuente.preparar("pore\u0303"));   // e + U+0303 -> ẽ
        assertEquals("g\u0303", fuente.preparar("g\u0303"));        // g̃ no tiene forma compuesta
        assertEquals(0, fuente.sustituidos());
    }

    @Test
    void unCaracterQueLaFuenteNoTieneSeCambiaPorSignoDePreguntaYSeCuenta() throws IOException {
        // Un emoji (fuera del BMP) y un ideograma: Liberation Sans no los tiene
        Pdf pdf = generar(simple(List.of(List.of("Café \uD83D\uDE00 中", "1"))));
        assertTrue(pdf.todo().contains("Café ? ?"), pdf.todo());
        assertEquals(2, pdf.resultado().sustituidos());
        assertEquals("U+4E2D (1), U+1F600 (1)", pdf.resultado().faltantes());
    }

    @Test
    void codigosDeLosFaltantes() throws IOException {
        FuentePdf fuente = new FuentePdf();
        assertEquals("a?b?", fuente.preparar("a\uD83D\uDE00b\uD83D\uDE00"));
        assertEquals("U+1F600 (2)", fuente.codigosFaltantes());
        assertEquals(2, fuente.sustituidos());
        assertEquals("", fuente.preparar(null));
    }

    // Sin tope, unas pocas descripciones con símbolos raros darían un aviso de miles de caracteres
    @Test
    void codigosDeLosFaltantesHastaDiezYCuantosMas() throws IOException {
        FuentePdf diez = new FuentePdf();
        diez.preparar(ideogramas(10));
        assertTrue(diez.codigosFaltantes().endsWith("U+4E09 (1)"), diez.codigosFaltantes());

        FuentePdf muchos = new FuentePdf();
        muchos.preparar(ideogramas(200));
        assertEquals("U+4E00 (1), U+4E01 (1), U+4E02 (1), U+4E03 (1), U+4E04 (1), U+4E05 (1), U+4E06 (1), "
                + "U+4E07 (1), U+4E08 (1), U+4E09 (1) y 190 más", muchos.codigosFaltantes());
        assertEquals(200, muchos.sustituidos());
    }

    private static String ideogramas(int cantidad) {
        StringBuilder texto = new StringBuilder();
        for (int i = 0; i < cantidad; i++) {
            texto.append((char) (0x4E00 + i));
        }
        return texto.toString();
    }

    // --- Estructura ---

    @Test
    void llevaTituloEmisionUsuarioFiltrosYPie() throws IOException {
        Pdf pdf = generar(simple(List.of(List.of("Agua", "3"))));
        String texto = pdf.todo();
        assertTrue(texto.contains("Prueba"));
        assertTrue(texto.contains("Emitido: 22/12/2026 09:05"));
        assertTrue(texto.contains("Generado por: admin"));
        assertTrue(texto.contains("Filtros: ninguno"));
        assertTrue(texto.contains("Total: 0"));
        assertTrue(texto.contains("Página 1 de 1"), texto);
    }

    @Test
    void reporteVacioSeGeneraYLoDice() throws IOException {
        Pdf pdf = generar(simple(List.of()));
        assertEquals(1, pdf.paginas().size());
        assertTrue(pdf.todo().contains(ReportePdf.SIN_DATOS));
        assertTrue(pdf.todo().contains("Página 1 de 1"));
    }

    @Test
    void variasPaginasConPieYEncabezadoEnCadaUna() throws IOException {
        List<List<String>> filas = new ArrayList<>();
        for (int i = 1; i <= 200; i++) {
            filas.add(List.of("Producto " + i, Integer.toString(i)));
        }
        Pdf pdf = generar(simple(filas));
        int n = pdf.paginas().size();
        assertTrue(n > 1, "deberían ser varias páginas");
        assertEquals(n, pdf.resultado().paginas());
        for (int i = 1; i <= n; i++) {
            String pagina = pdf.paginas().get(i - 1);
            assertTrue(pagina.contains("Página " + i + " de " + n), pagina);
            assertTrue(pagina.contains("Nombre"), "el encabezado de la tabla se repite");
        }
        // Ninguna fila se pierde ni se repite. El extractor da una línea por fila, con las celdas
        // pegadas: "Producto 7" y "7" salen como "Producto 77"
        List<String> lineas = pdf.todo().lines().map(String::strip).toList();
        for (int i = 1; i <= 200; i++) {
            String fila = "Producto " + i + i;
            assertEquals(1, lineas.stream().filter(fila::equals).count(), "fila " + i);
        }
    }

    @Test
    void unNombreLargoNoPierdeTexto() throws IOException {
        String largo = "Yerba mate compuesta con hierbas ".repeat(6) + "FIN";   // más de 200 caracteres
        Pdf pdf = generar(simple(List.of(List.of(largo, "1"))));
        assertTrue(sinEspacios(pdf.todo()).contains(sinEspacios(largo)), pdf.todo());
    }

    @Test
    void cadaFilaDebeTenerUnaCeldaPorColumna() {
        assertThrows(IllegalArgumentException.class, () -> simple(List.of(List.of("solo una"))));
    }

    // --- Los tres reportes ---

    @Test
    void stockActualConValorYTotal() throws IOException {
        List<Producto> productos = List.of(producto(1, "Agua", 5_000, 10, 2), producto(2, "Café", 12_500_000, 3, 5));
        Reporte r = ReportesInventario.stockActual(productos, "admin", EMITIDO);
        assertEquals(List.of("Agua", "Bebidas", "—", "10", "2", "5.000", "50.000"), r.filas().get(0));
        assertTrue(r.totales().contains("Valor total del inventario: Gs. 37.550.000"));
        assertTrue(generar(r).todo().contains("Gs. 37.550.000"));
    }

    @Test
    void stockActualQueDesbordaNoSeGenera() {
        // Cada valor cabe (5 × 10^18), la suma de los dos no
        List<Producto> productos = List.of(
                producto(1, "A", Producto.MAX_PRECIO, Producto.MAX_STOCK, 0),
                producto(2, "B", Producto.MAX_PRECIO, Producto.MAX_STOCK, 0));
        assertThrows(ArithmeticException.class, () -> ReportesInventario.stockActual(productos, "admin", EMITIDO));
    }

    @Test
    void stockBajoSoloLosQueLleganAlMinimo() {
        List<Producto> productos = List.of(producto(1, "Agua", 5_000, 10, 2), producto(2, "Café", 1, 5, 5),
                producto(3, "Té", 1, 1, 4));
        Reporte r = ReportesInventario.stockBajo(productos, "admin", EMITIDO);
        assertEquals(2, r.filas().size());
        assertEquals("Café", r.filas().get(0).get(0));
        assertEquals("0", r.filas().get(0).get(5));    // en el mínimo: cuenta, pero no falta nada
        assertEquals("3", r.filas().get(1).get(5));
        assertTrue(r.totales().contains("Unidades que faltan para llegar al mínimo: 3"));
    }

    @Test
    void movimientosConSignoTotalesYFiltro() throws IOException {
        RangoFechas rango = new RangoFechas(LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 31));
        List<MovimientoReporte> movimientos = List.of(
                new MovimientoReporte("2026-12-01 00:00:00", "Agua", TipoMovimiento.ENTRADA, 10, "admin", null),
                new MovimientoReporte("2026-12-02 10:30:00", "Agua", TipoMovimiento.SALIDA, -4, "ana", "venta"),
                new MovimientoReporte("2026-12-31 23:59:59", "Agua", TipoMovimiento.AJUSTE, -1, "admin", "rotura"));
        Reporte r = ReportesInventario.movimientos(movimientos, rango, "admin", EMITIDO);
        assertEquals(List.of("01/12/2026 00:00", "Agua", "Entrada", "+10", "admin", ""), r.filas().get(0));
        assertEquals("-4", r.filas().get(1).get(3));
        assertEquals(List.of("Movimientos: 3", "Entradas: +10 unidades", "Salidas: -4 unidades",
                "Ajustes (neto): -1 unidades"), r.totales());
        String texto = generar(r).todo();
        assertTrue(texto.contains("desde el 01/12/2026 hasta el 31/12/2026"), texto);
    }

    @Test
    void movimientosSinDatos() throws IOException {
        RangoFechas rango = new RangoFechas(LocalDate.of(2026, 1, 1), LocalDate.of(2026, 1, 1));
        Pdf pdf = generar(ReportesInventario.movimientos(List.of(), rango, "admin", EMITIDO));
        assertTrue(pdf.todo().contains(ReportePdf.SIN_DATOS));
        assertTrue(pdf.todo().contains("Movimientos: 0"));
    }

    @Test
    void fechaConOtroFormatoSeMuestraComoEsta() {
        assertEquals("22/12/2026 14:05", ReportesInventario.fecha("2026-12-22 14:05:09"));
        assertEquals("ayer", ReportesInventario.fecha("ayer"));
        assertFalse(ReportesInventario.conSigno(0).startsWith("+"));
    }
}
