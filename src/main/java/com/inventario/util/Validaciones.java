package com.inventario.util;
import com.inventario.modelo.Parametros;
import java.text.Normalizer;
import java.util.Locale;
import java.nio.charset.StandardCharsets;

public class Validaciones {

    // Máximo para los nombres de productos, categorías y proveedores. Se comprueba al crear y al editar;
    // un nombre más largo guardado antes se sigue leyendo.
    public static final int MAX_NOMBRE = 100;

    public static String nombreValido(String texto, String campo) {
        if (texto == null || texto.isBlank()) {
            throw new IllegalArgumentException("El " + campo + " no puede estar vacío.");
        }
        String limpio = texto.trim();
        // Se cuentan caracteres (code points): un emoji cuenta como uno
        if (limpio.codePointCount(0, limpio.length()) > MAX_NOMBRE) {
            throw new IllegalArgumentException("El " + campo + " no puede superar los " + MAX_NOMBRE + " caracteres.");
        }
        int invisible = primerInvisible(limpio);
        if (invisible >= 0) {
            throw new IllegalArgumentException("El " + campo + " tiene un carácter invisible ("
                    + codigo(invisible) + "). Escríbelo a mano en lugar de pegarlo.");
        }
        if (!limpio.matches(".*\\p{L}.*")) {
            throw new IllegalArgumentException("El " + campo + " debe contener al menos una letra.");
        }
        return limpio;
    }

    // Máximo y recorte los pone Movimiento; aquí solo se rechazan los caracteres invisibles
    public static String descripcionSinInvisibles(String texto) {
        int invisible = primerInvisible(texto);
        if (invisible >= 0) {
            throw new IllegalArgumentException("La descripción tiene un carácter invisible ("
                    + codigo(invisible) + "). Escríbela a mano en lugar de pegarla.");
        }
        return texto;
    }

    // El primer carácter de control, de formato (U+200B, U+200D, U+202E...) o separador de línea o de
    // párrafo; -1 si no hay. Con ellos un texto se ve distinto de lo que es. Los emojis compuestos
    // (unidos con U+200D) también se rechazan; los simples, las tildes y la ñ no.
    private static int primerInvisible(String texto) {
        return texto.codePoints().filter(c -> switch (Character.getType(c)) {
            case Character.CONTROL, Character.FORMAT, Character.LINE_SEPARATOR, Character.PARAGRAPH_SEPARATOR -> true;
            default -> false;
        }).findFirst().orElse(-1);
    }

    private static String codigo(int caracter) {
        return String.format("U+%04X", caracter);
    }

    public static String telefonoOpcional(String texto) {
        if (texto == null || texto.isBlank()) {
            return null;
        }
        String limpio = texto.trim();
        if (!limpio.matches("[0-9+()\\-\\s]{5,20}")) {
            throw new IllegalArgumentException(
                "El teléfono solo puede tener números, espacios y los símbolos + - ( ), entre 5 y 20 caracteres.");
        }
        return limpio;
    }

    public static String normalizarNombre(String texto) {
        String compuesto = Normalizer.normalize(texto.trim(), Normalizer.Form.NFC);
        StringBuilder clave = new StringBuilder();
        for (char c : compuesto.toLowerCase(Locale.ROOT).toCharArray()) {
            if (c == 'ñ') {
                clave.append(c);
            } else {
                String separado = Normalizer.normalize(String.valueOf(c), Normalizer.Form.NFD);
                clave.append(separado.replaceAll("\\p{M}", ""));
            }
        }
        return clave.toString().replaceAll("\\s+", " ");
    }

    // Búsqueda sin distinguir mayúsculas ni tildes: "cafe" encuentra "Café Molido"
    public static boolean contiene(String texto, String buscado) {
        return texto != null && normalizarNombre(texto).contains(normalizarNombre(buscado));
    }


    public static String usuarioValido(String texto) {
        if (texto == null || texto.isBlank()) {
            throw new IllegalArgumentException("El nombre de usuario no puede estar vacío.");
        }
        String limpio = texto.trim().toLowerCase(Locale.ROOT);
        if (!limpio.matches("[a-z][a-z0-9._]{2,29}")) {
            throw new IllegalArgumentException("Nombre de usuario no válido.");
        }
        return limpio;
    }


    // Comprueba una contraseña nueva contra la política vigente (pestaña Parámetros).
    // Cada rechazo explica el motivo, como pide el NIST SP 800-63B-4.
    // username es el de la cuenta a la que pertenece la contraseña (puede ser null).
    public static String contrasenaValida(String texto, Parametros politica, String username) {
        // Se cuentan caracteres (code points), no unidades de UTF-16: un emoji cuenta como uno
        if (texto == null || texto.isBlank()
                || texto.codePointCount(0, texto.length()) < politica.largoMinimo()) {
            throw new IllegalArgumentException(
                "La contraseña debe tener al menos " + politica.largoMinimo() + " caracteres.");
        }
        if (texto.getBytes(StandardCharsets.UTF_8).length > Contrasenas.MAX_BYTES) {
            throw new IllegalArgumentException(
                "La contraseña es demasiado larga (máximo " + Contrasenas.MAX_BYTES + " caracteres; la ñ y las letras con tilde cuentan doble).");
        }
        if (politica.exigirMayuscula() && texto.codePoints().noneMatch(Character::isUpperCase)) {
            throw new IllegalArgumentException("La contraseña debe tener al menos una letra mayúscula.");
        }
        if (politica.exigirMinuscula() && texto.codePoints().noneMatch(Character::isLowerCase)) {
            throw new IllegalArgumentException("La contraseña debe tener al menos una letra minúscula.");
        }
        if (politica.exigirNumero() && texto.codePoints().noneMatch(Character::isDigit)) {
            throw new IllegalArgumentException("La contraseña debe tener al menos un número.");
        }
        if (politica.exigirSimbolo() && texto.codePoints().noneMatch(Validaciones::esSimbolo)) {
            throw new IllegalArgumentException(
                "La contraseña debe tener al menos un símbolo, por ejemplo ! ? # - _ (los espacios no cuentan).");
        }
        if (username != null && normalizarNombre(texto).equals(normalizarNombre(username))) {
            throw new IllegalArgumentException("La contraseña no puede ser igual al nombre de usuario.");
        }
        if (ContrasenasComunes.contiene(texto)) {
            throw new IllegalArgumentException(
                "Esa contraseña es muy común y está en la lista de contraseñas prohibidas. Elige otra.");
        }
        // Palabras del contexto (NIST SP 800-63B-4 pide incluir en la comparación las propias del
        // servicio y el nombre de usuario): se rechaza contenerlas, no solo ser iguales.
        // Sin distinguir mayúsculas ni tildes. El nombre de usuario tiene al menos 3 caracteres.
        String normalizada = normalizarNombre(texto);
        if (username != null && normalizada.contains(normalizarNombre(username))) {
            throw new IllegalArgumentException("La contraseña no puede contener el nombre de usuario.");
        }
        if (normalizada.contains(PALABRA_DE_LA_APP)) {
            throw new IllegalArgumentException("La contraseña no puede contener la palabra \"inventario\".");
        }
        if (normalizada.codePoints().distinct().count() == 1) {
            throw new IllegalArgumentException(
                "La contraseña no puede ser un mismo carácter repetido (por ejemplo, aaaaaaaaaaaaaaa).");
        }
        return texto;
    }

    // La palabra propia de la app (su nombre es "Gestor de inventario"), ya normalizada
    private static final String PALABRA_DE_LA_APP = "inventario";

    // Símbolo: lo que no es letra, número ni espacio
    private static boolean esSimbolo(int c) {
        return !Character.isLetterOrDigit(c) && !Character.isWhitespace(c);
    }
}
