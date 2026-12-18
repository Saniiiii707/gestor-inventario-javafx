package com.inventario.vista;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.format.ResolverStyle;
import javafx.scene.control.DatePicker;
import javafx.util.StringConverter;

// Campos de fecha con formato fijo dd/mm/aaaa (no depende del idioma del sistema).
// La usan Usuarios (vencimiento) y Auditoría (filtros).
final class CampoFecha {

    // STRICT rechaza fechas como 31/02/2027
    static final DateTimeFormatter FORMATO =
            DateTimeFormatter.ofPattern("dd/MM/uuuu").withResolverStyle(ResolverStyle.STRICT);

    private CampoFecha() { }

    static void configurar(DatePicker campo) {
        campo.setConverter(new StringConverter<>() {
            @Override public String toString(LocalDate fecha) {
                return fecha == null ? "" : FORMATO.format(fecha);
            }
            @Override public LocalDate fromString(String texto) {
                // Si el texto no es una fecha, el campo conserva el valor anterior; leer()
                // vuelve a leer el texto y avisa
                try {
                    return texto == null || texto.isBlank() ? null : LocalDate.parse(texto.strip(), FORMATO);
                } catch (DateTimeParseException ex) {
                    return campo.getValue();
                }
            }
        });
    }

    static void mostrar(DatePicker campo, LocalDate fecha) {
        campo.setValue(fecha);
        campo.getEditor().setText(fecha == null ? "" : FORMATO.format(fecha));
    }

    // Lee el texto escrito (el DatePicker no lo toma hasta que se pulsa Enter o se cambia de
    // campo). Vacío = null. Si no es una fecha válida, IllegalArgumentException con el mensaje.
    static LocalDate leer(DatePicker campo, String mensajeSiNoEsValida) {
        String texto = campo.getEditor().getText();
        if (texto == null || texto.isBlank()) {
            return null;
        }
        try {
            return LocalDate.parse(texto.strip(), FORMATO);
        } catch (DateTimeParseException ex) {
            throw new IllegalArgumentException(mensajeSiNoEsValida, ex);
        }
    }
}
