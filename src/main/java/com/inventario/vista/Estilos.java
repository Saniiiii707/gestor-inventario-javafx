package com.inventario.vista;

// Colores de texto con contraste suficiente (WCAG 2.x AA: al menos 4,5:1 para texto normal).
// Medido contra los fondos de JavaFX (Modena): #f4f4f4 de las ventanas, #ececec (el más oscuro)
// y blanco. Gris #666666: 5,2:1, 4,9:1 y 5,7:1. Naranja #9c4d00: 5,5:1, 5,1:1 y 6,0:1.
// Rojo #c62828: 5,1:1, 4,8:1 y 5,6:1.
// Antes: gray (#808080) daba 3,6:1, #b35900 4,4:1, darkorange 2,1:1 y red 3,6:1 (revisión de los
// pasos 4-6). Los textos sin color propio usan el de Modena (#333333 o negro: más de 10:1).
public final class Estilos {

    private Estilos() { }

    // Texto de ayuda o secundario (reglas de contraseña, cantidad de filas, aclaraciones)
    public static final String TEXTO_SECUNDARIO = "-fx-text-fill: #666666;";

    // Avisos (sesión cerrada, stock bajo, clave mostrada una sola vez)
    public static final String AVISO = "-fx-text-fill: #9c4d00;";

    // Errores y alertas (stock insuficiente, productos con stock bajo)
    public static final String ERROR = "-fx-text-fill: #c62828;";
}
