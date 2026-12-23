package com.inventario.util;

import java.awt.Color;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import org.openpdf.text.Document;
import org.openpdf.text.Element;
import org.openpdf.text.Font;
import org.openpdf.text.PageSize;
import org.openpdf.text.Paragraph;
import org.openpdf.text.Phrase;
import org.openpdf.text.pdf.ColumnText;
import org.openpdf.text.pdf.PdfContentByte;
import org.openpdf.text.pdf.PdfPCell;
import org.openpdf.text.pdf.PdfPTable;
import org.openpdf.text.pdf.PdfReader;
import org.openpdf.text.pdf.PdfStamper;
import org.openpdf.text.pdf.PdfWriter;

// Escribe un reporte en PDF: título, fecha de emisión, quién lo generó, filtros, una tabla y los
// totales; en cada página, al pie, el título y "Página X de Y". Sin JavaFX, para poder probarlo.
//
// Se arma en dos pasadas en memoria: la primera escribe el contenido y la segunda agrega los pies,
// cuando ya se sabe cuántas páginas hay. El resultado se escribe de una vez en la salida.
public final class ReportePdf {

    public static final DateTimeFormatter FECHA_HORA = DateTimeFormatter.ofPattern("dd/MM/uuuu HH:mm");
    public static final DateTimeFormatter FECHA = DateTimeFormatter.ofPattern("dd/MM/uuuu");
    static final String SIN_DATOS = "No hay datos para los filtros elegidos.";

    private static final float MARGEN = 36f;      // media pulgada
    private static final float MARGEN_PIE = 48f;
    private static final Color GRIS_ENCABEZADO = new Color(0xE0, 0xE0, 0xE0);

    public record Columna(String titulo, float ancho, boolean numerica) {
    }

    // filas: una lista de celdas (texto ya formateado) por fila, en el orden de columnas
    public record Reporte(String titulo, String usuario, LocalDateTime emitido, List<String> filtros,
                          List<Columna> columnas, List<List<String>> filas, List<String> totales) {
        public Reporte {
            filtros = List.copyOf(filtros);
            columnas = List.copyOf(columnas);
            filas = filas.stream().map(List::copyOf).toList();
            totales = List.copyOf(totales);
            for (List<String> fila : filas) {
                if (fila.size() != columnas.size()) {
                    throw new IllegalArgumentException("Cada fila debe tener una celda por columna");
                }
            }
        }
    }

    // sustituidos: caracteres que la fuente no tiene y se cambiaron por "?"; faltantes, sus códigos
    public record Resultado(int paginas, int sustituidos, String faltantes) {
    }

    private ReportePdf() {
    }

    public static Resultado escribir(Reporte reporte, OutputStream salida) throws IOException {
        FuentePdf fuente = new FuentePdf();
        Font titulo = fuente.fuente(14);
        Font normal = fuente.fuente(9);
        Font chica = fuente.fuente(8);

        ByteArrayOutputStream contenido = new ByteArrayOutputStream();
        Document documento = new Document(PageSize.A4.rotate(), MARGEN, MARGEN, MARGEN, MARGEN_PIE);
        PdfWriter.getInstance(documento, contenido);
        documento.addTitle(fuente.preparar(reporte.titulo()));
        documento.addCreator("inventario-app");
        documento.open();

        documento.add(new Paragraph(fuente.preparar(reporte.titulo()), titulo));
        documento.add(new Paragraph(fuente.preparar("Emitido: " + reporte.emitido().format(FECHA_HORA)
                + "    Generado por: " + reporte.usuario()), normal));
        for (String filtro : reporte.filtros()) {
            documento.add(new Paragraph(fuente.preparar(filtro), normal));
        }

        PdfPTable tabla = new PdfPTable(reporte.columnas().size());
        tabla.setWidthPercentage(100);
        tabla.setSpacingBefore(8);
        tabla.setWidths(anchos(reporte.columnas()));
        tabla.setHeaderRows(1);   // el encabezado se repite en cada página
        for (Columna columna : reporte.columnas()) {
            PdfPCell celda = celda(fuente.preparar(columna.titulo()), normal, columna.numerica());
            celda.setBackgroundColor(GRIS_ENCABEZADO);
            tabla.addCell(celda);
        }
        for (List<String> fila : reporte.filas()) {
            for (int i = 0; i < fila.size(); i++) {
                tabla.addCell(celda(fuente.preparar(fila.get(i)), normal, reporte.columnas().get(i).numerica()));
            }
        }
        documento.add(tabla);
        if (reporte.filas().isEmpty()) {
            documento.add(new Paragraph(SIN_DATOS, normal));
        }

        Paragraph totales = new Paragraph();
        totales.setSpacingBefore(8);
        for (String total : reporte.totales()) {
            totales.add(new Phrase(fuente.preparar(total) + "\n", normal));
        }
        documento.add(totales);
        documento.close();

        // Segunda pasada: el pie de cada página, con el total de páginas
        PdfReader lector = new PdfReader(contenido.toByteArray());
        int paginas = lector.getNumberOfPages();
        try {
            PdfStamper sello = new PdfStamper(lector, salida);
            String pieTitulo = fuente.preparar(reporte.titulo() + " - " + reporte.emitido().format(FECHA_HORA));
            for (int pagina = 1; pagina <= paginas; pagina++) {
                PdfContentByte encima = sello.getOverContent(pagina);
                float y = documento.bottomMargin() / 2;
                ColumnText.showTextAligned(encima, Element.ALIGN_LEFT,
                        new Phrase(pieTitulo, chica), documento.leftMargin(), y, 0);
                ColumnText.showTextAligned(encima, Element.ALIGN_RIGHT,
                        new Phrase("Página " + pagina + " de " + paginas, chica),
                        documento.getPageSize().getWidth() - documento.rightMargin(), y, 0);
            }
            sello.close();
        } finally {
            lector.close();
        }
        return new Resultado(paginas, fuente.sustituidos(), fuente.codigosFaltantes());
    }

    private static float[] anchos(List<Columna> columnas) {
        float[] anchos = new float[columnas.size()];
        for (int i = 0; i < anchos.length; i++) {
            anchos[i] = columnas.get(i).ancho();
        }
        return anchos;
    }

    // Las celdas ajustan el texto en varias líneas; una fila que no entra pasa entera a la página
    // siguiente (solo se corta si por sí sola no cabe en una página)
    private static PdfPCell celda(String texto, Font fuente, boolean numerica) {
        PdfPCell celda = new PdfPCell(new Phrase(texto, fuente));
        celda.setPadding(3);
        celda.setHorizontalAlignment(numerica ? Element.ALIGN_RIGHT : Element.ALIGN_LEFT);
        return celda;
    }
}
