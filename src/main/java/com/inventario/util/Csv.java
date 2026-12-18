package com.inventario.util;

// Una celda de CSV con ";" como separador (el que usa Excel en español). La usan la exportación
// de las tablas (vista/ExportarCsv) y el archivado de los registros (dao/ArchivoRegistros).
public final class Csv {

    private Csv() { }

    public static String celda(Object valor) {
        if (valor == null) {
            return "";
        }
        // Los números (incluido el precio, que es un entero en guaraníes) salen sin separador de
        // miles, para que Excel los tome como números y se puedan sumar
        if (valor instanceof Number) {
            return valor.toString();
        }
        String texto = valor.toString();
        // Evita que Excel ejecute como fórmula un texto escrito por el usuario (inyección CSV)
        if (!texto.isEmpty() && "=+-@\t\r".indexOf(texto.charAt(0)) >= 0) {
            texto = "'" + texto;
        }
        if (texto.contains(";") || texto.contains("\"") || texto.contains("\n") || texto.contains("\r")) {
            texto = "\"" + texto.replace("\"", "\"\"") + "\"";
        }
        return texto;
    }
}
