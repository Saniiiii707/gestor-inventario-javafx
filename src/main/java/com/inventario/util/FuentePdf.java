package com.inventario.util;

import java.io.IOException;
import java.io.InputStream;
import java.text.Normalizer;
import java.util.Locale;
import java.util.SortedMap;
import java.util.TreeMap;
import java.util.stream.Collectors;
import org.openpdf.text.Font;
import org.openpdf.text.pdf.BaseFont;

// Fuente de los reportes PDF: Liberation Sans (SIL OFL 1.1, viene dentro del jar de OpenPDF),
// incrustada y con IDENTITY_H (Unicode). Las fuentes estándar del PDF (Helvetica, CP1252) pierden
// sin avisar ẽ ĩ ũ ỹ, la tilde de g̃ y ₲.
//
// Un carácter que la fuente no tiene no desaparece en silencio: se cambia por "?" y se cuenta
// (sustituidos y faltantes), para avisar al terminar. Se crea una por reporte.
public final class FuentePdf {

    static final String RUTA = "/font-fallback/LiberationSans-Regular.ttf";
    public static final char REEMPLAZO = '?';
    // Cuántos códigos distintos se nombran en el aviso y en el registro de errores: sin tope, unas
    // pocas descripciones con símbolos raros darían una lista de miles de caracteres
    static final int MAX_CODIGOS = 10;

    private final BaseFont base;
    // Carácter que faltó (code point) -> cuántas veces
    private final SortedMap<Integer, Integer> faltantes = new TreeMap<>();

    public FuentePdf() throws IOException {
        byte[] datos;
        try (InputStream entrada = BaseFont.class.getResourceAsStream(RUTA)) {
            if (entrada == null) {
                throw new IOException("No se encontró la fuente " + RUTA + " en el jar de OpenPDF");
            }
            datos = entrada.readAllBytes();
        }
        base = BaseFont.createFont("LiberationSans-Regular.ttf", BaseFont.IDENTITY_H, BaseFont.EMBEDDED,
                false, datos, null);
    }

    // Esta fuente en el tamaño pedido (en puntos)
    public Font fuente(float tamano) {
        return new Font(base, tamano);
    }

    // Texto listo para la fuente: en forma NFC (así "e" + tilde combinante usa la letra ẽ ya
    // compuesta) y con "?" en lugar de cada carácter que la fuente no tiene. La g̃ no tiene forma
    // compuesta: queda como g + U+0303, que la fuente sí tiene.
    public String preparar(String texto) {
        if (texto == null || texto.isEmpty()) {
            return "";
        }
        String nfc = Normalizer.normalize(texto, Normalizer.Form.NFC);
        StringBuilder resultado = new StringBuilder(nfc.length());
        nfc.codePoints().forEach(c -> {
            if (base.charExists(c)) {
                resultado.appendCodePoint(c);
            } else {
                resultado.append(REEMPLAZO);
                faltantes.merge(c, 1, Integer::sum);
            }
        });
        return resultado.toString();
    }

    // Cuántos caracteres se cambiaron por "?"
    public int sustituidos() {
        return faltantes.values().stream().mapToInt(Integer::intValue).sum();
    }

    // Los caracteres que faltaron, por código y con cuántas veces: "U+4E2D (1), U+1F600 (2)". Como
    // máximo MAX_CODIGOS distintos; del resto, solo cuántos son: "... y 5 más".
    // Solo códigos: nunca el texto donde aparecían (puede ir al registro de errores)
    public String codigosFaltantes() {
        String codigos = faltantes.entrySet().stream()
                .limit(MAX_CODIGOS)
                .map(e -> String.format(Locale.ROOT, "U+%04X (%d)", e.getKey(), e.getValue()))
                .collect(Collectors.joining(", "));
        int resto = faltantes.size() - MAX_CODIGOS;
        return resto > 0 ? codigos + " y " + resto + " más" : codigos;
    }
}
