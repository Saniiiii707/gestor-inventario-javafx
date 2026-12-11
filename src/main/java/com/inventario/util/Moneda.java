package com.inventario.util;

import java.util.regex.Pattern;

// Dinero en guaraníes: enteros (long), sin céntimos. En Paraguay el punto separa los miles.
public final class Moneda {

    // "12500" o "12.500.000" (grupos de exactamente 3 cifras). \d solo acepta dígitos ASCII.
    private static final Pattern PRECIO = Pattern.compile("\\d+|\\d{1,3}(\\.\\d{3})+");
    // Sin los puntos: solo dígitos, y como mucho 18 (siempre cabe en un long)
    private static final Pattern DIGITOS = Pattern.compile("\\d{1,18}");

    private Moneda() {
    }

    // Lee un precio escrito por el usuario. El rango (mínimo y máximo) lo valida Producto.
    public static long leerPrecio(String texto) {
        if (texto == null || texto.isBlank()) {
            throw new IllegalArgumentException("Escribe el precio.");
        }
        // Primero se transforma y después se valida todo (el texto original y el resultado).
        // El espacio no separable (U+00A0, común al copiar y pegar) no lo quitan trim() ni strip():
        // se cambia por un espacio normal. Uno en el medio ("12 500") se sigue rechazando.
        String limpio = texto.replace('\u00A0', ' ').trim();
        String digitos = limpio.replace(".", "");
        if (limpio.indexOf(',') >= 0) {
            throw new IllegalArgumentException("El precio va en guaraníes, sin decimales. "
                    + "El punto solo separa los miles (por ejemplo, 12.500).");
        }
        if (!PRECIO.matcher(limpio).matches()) {
            throw new IllegalArgumentException("Precio no válido. Escribe solo números, "
                    + "con o sin punto de miles (por ejemplo, 12500 o 12.500).");
        }
        if (!DIGITOS.matcher(digitos).matches()) {
            throw new IllegalArgumentException("El precio es demasiado grande.");
        }
        return Long.parseLong(digitos);
    }

    // 12500000 -> "Gs. 12.500.000". El separador es fijo, no depende del idioma del sistema.
    public static String formatear(long monto) {
        return "Gs. " + conPuntos(monto);
    }

    // 12500000 -> "12.500.000" (para el campo de texto, que se vuelve a leer con leerPrecio)
    public static String conPuntos(long monto) {
        String digitos = Long.toString(Math.abs(monto));
        if (monto == Long.MIN_VALUE) {
            digitos = digitos.substring(1);   // Math.abs(MIN_VALUE) sigue siendo negativo
        }
        StringBuilder texto = new StringBuilder();
        int primerGrupo = digitos.length() % 3 == 0 ? 3 : digitos.length() % 3;
        texto.append(digitos, 0, primerGrupo);
        for (int i = primerGrupo; i < digitos.length(); i += 3) {
            texto.append('.').append(digitos, i, i + 3);
        }
        return monto < 0 ? "-" + texto : texto.toString();
    }
}
