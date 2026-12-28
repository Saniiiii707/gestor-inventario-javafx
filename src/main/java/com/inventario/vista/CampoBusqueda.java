package com.inventario.vista;

import com.inventario.util.Validaciones;
import javafx.scene.control.TextField;
import javafx.scene.control.TextFormatter;

// Campo para buscar o filtrar, con un máximo de caracteres. Cada cambio se compara con todas las filas:
// sin máximo, pegar un texto enorme congelaba la pantalla. Lo que sobra se recorta antes de buscar.
final class CampoBusqueda {

    private static final int MAXIMO = Validaciones.MAX_NOMBRE;   // lo que se busca son nombres

    private CampoBusqueda() { }

    static TextField crear() {
        TextField campo = new TextField();
        campo.setTextFormatter(new TextFormatter<>(CampoBusqueda::recortar));
        return campo;
    }

    // Recorta solo lo que se agrega; lo ya escrito queda como está. Se cuentan caracteres (code points),
    // para no partir un emoji por la mitad.
    private static TextFormatter.Change recortar(TextFormatter.Change cambio) {
        String agregado = cambio.getText();
        String actual = cambio.getControlText();
        int quedan = largo(actual) - largo(actual.substring(cambio.getRangeStart(), cambio.getRangeEnd()));
        int lugar = Math.max(0, MAXIMO - quedan);
        if (largo(agregado) > lugar) {
            String recortado = agregado.substring(0, agregado.offsetByCodePoints(0, lugar));
            cambio.setText(recortado);
            int cursor = cambio.getRangeStart() + recortado.length();
            cambio.selectRange(cursor, cursor);
        }
        return cambio;
    }

    private static int largo(String texto) {
        return texto.codePointCount(0, texto.length());
    }
}
