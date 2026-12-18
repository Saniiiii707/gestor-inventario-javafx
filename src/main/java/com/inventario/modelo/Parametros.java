package com.inventario.modelo;

// Parámetros de seguridad que el ADMIN puede cambiar en la pestaña "Parámetros".
// Los valores por defecto siguen el NIST SP 800-63B-4 (julio de 2025): con la contraseña como
// único factor, mínimo 15 caracteres y sin reglas de composición. El PDF del MITIC pide que
// la política se pueda endurecer, por eso las casillas existen, pero empiezan apagadas.
public record Parametros(int largoMinimo,
                         boolean exigirMayuscula,
                         boolean exigirMinuscula,
                         boolean exigirNumero,
                         boolean exigirSimbolo,
                         int minutosInactividad,
                         Rotacion rotacion) {

    public static final int LARGO_MINIMO_POR_DEFECTO = 15;
    public static final int LARGO_MINIMO_MIN = 8;
    public static final int LARGO_MINIMO_MAX = 64;

    public static final int MINUTOS_INACTIVIDAD_POR_DEFECTO = 15;
    public static final int MINUTOS_INACTIVIDAD_MIN = 1;
    public static final int MINUTOS_INACTIVIDAD_MAX = 120;

    public static final Rotacion ROTACION_POR_DEFECTO = Rotacion.MENSUAL;

    // Sin rotación explícita: la de por defecto (lo usan las pruebas de la política)
    public Parametros(int largoMinimo, boolean exigirMayuscula, boolean exigirMinuscula,
                      boolean exigirNumero, boolean exigirSimbolo, int minutosInactividad) {
        this(largoMinimo, exigirMayuscula, exigirMinuscula, exigirNumero, exigirSimbolo,
                minutosInactividad, ROTACION_POR_DEFECTO);
    }

    public Parametros {
        if (rotacion == null) {
            throw new IllegalArgumentException("Elige cada cuánto se archivan los registros.");
        }
        if (largoMinimo < LARGO_MINIMO_MIN || largoMinimo > LARGO_MINIMO_MAX) {
            throw new IllegalArgumentException("El largo mínimo de la contraseña debe estar entre "
                    + LARGO_MINIMO_MIN + " y " + LARGO_MINIMO_MAX + ".");
        }
        if (minutosInactividad < MINUTOS_INACTIVIDAD_MIN || minutosInactividad > MINUTOS_INACTIVIDAD_MAX) {
            throw new IllegalArgumentException("Los minutos de inactividad deben estar entre "
                    + MINUTOS_INACTIVIDAD_MIN + " y " + MINUTOS_INACTIVIDAD_MAX + ".");
        }
    }

    public static Parametros porDefecto() {
        return new Parametros(LARGO_MINIMO_POR_DEFECTO, false, false, false, false,
                MINUTOS_INACTIVIDAD_POR_DEFECTO, ROTACION_POR_DEFECTO);
    }

    // Texto para mostrar junto a los campos de contraseña
    public String describirPolitica() {
        StringBuilder texto = new StringBuilder("Contraseña: al menos " + largoMinimo + " caracteres");
        StringBuilder exige = new StringBuilder();
        agregar(exige, exigirMayuscula, "una mayúscula");
        agregar(exige, exigirMinuscula, "una minúscula");
        agregar(exige, exigirNumero, "un número");
        agregar(exige, exigirSimbolo, "un símbolo");
        if (exige.length() > 0) {
            texto.append(", con ").append(exige);
        }
        return texto.append(". Mejor una frase larga que una palabra rara.").toString();
    }

    private static void agregar(StringBuilder lista, boolean exigido, String que) {
        if (exigido) {
            if (lista.length() > 0) {
                lista.append(", ");
            }
            lista.append(que);
        }
    }
}
