package com.inventario.util;

import java.util.regex.Pattern;

// Una celda de CSV con ";" como separador (el que usa Excel en español). La usan la exportación
// de las tablas (vista/ExportarCsv) y el archivado de los registros (dao/ArchivoRegistros).
//
// Protección contra la inyección de fórmulas (OWASP, "CSV Injection"): un texto que empieza con un
// carácter que Excel o Calc toman como fórmula lleva un apóstrofo delante, y todo texto va entre
// comillas con las internas duplicadas, para que un separador o una comilla escritos por el usuario
// no puedan empezar otra celda. Límite conocido: Excel puede quitar esa protección si el archivo se
// guarda desde Excel y se vuelve a abrir (avisado en la guía de usuario).
//
// Las comillas solo protegen si el programa separa con ";". Si separa con coma, tabulación o "|"
// (la configuración regional puede cambiarlo), lo que sigue a ese separador dentro de un texto pasa
// a ser otra celda; los saltos de línea también empiezan una. Por eso el apóstrofo va además delante
// de cada signo que sigue a uno de ellos (paso 8, comprobado en LibreOffice). Con espacio o dos
// puntos como separador todavía es posible: límite aceptado, avisado en la guía de usuario.
public final class Csv {

    // = + - @, tabulación, retorno, salto de línea y las variantes de ancho completo ＝ ＋ － ＠
    // (algunas configuraciones regionales las toman como fórmula)
    private static final String INICIOS_PELIGROSOS = "=+-@\t\r\n\uFF1D\uFF0B\uFF0D\uFF20";

    // Un signo de fórmula después de un separador (y de las comillas que haya entre los dos)
    private static final Pattern FORMULA_TRAS_SEPARADOR =
            Pattern.compile("([,;\t|\r\n]\"*)([=+\\-@\uFF1D\uFF0B\uFF0D\uFF20])");

    private Csv() { }

    public static String celda(Object valor) {
        if (valor == null) {
            return "";
        }
        // Los números van sin comillas (incluido el precio, que es un entero en guaraníes) y sin separador
        // de miles, para que Excel los tome como números y se puedan sumar
        if (valor instanceof Number) {
            return valor.toString();
        }
        String texto = valor.toString();
        if (!texto.isEmpty() && INICIOS_PELIGROSOS.indexOf(texto.charAt(0)) >= 0) {
            texto = "'" + texto;
        }
        texto = FORMULA_TRAS_SEPARADOR.matcher(texto).replaceAll("$1'$2");
        return "\"" + texto.replace("\"", "\"\"") + "\"";
    }
}
