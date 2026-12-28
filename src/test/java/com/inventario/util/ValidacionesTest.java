package com.inventario.util;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.inventario.modelo.TipoMovimiento;
import com.inventario.modelo.Movimiento;
import com.inventario.modelo.Parametros;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

class ValidacionesTest {

    // --- nombreValido ---

    @Test
    void nombreDeHastaCienCaracteres() {
        String cien = "ñ".repeat(100);
        assertEquals(cien, Validaciones.nombreValido("  " + cien + "  ", "nombre"));
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class,
                () -> Validaciones.nombreValido(cien + "ñ", "nombre del producto"));
        assertEquals("El nombre del producto no puede superar los 100 caracteres.", e.getMessage());
    }

    // Se cuentan caracteres, no unidades de UTF-16: un emoji ocupa dos y cuenta como uno
    @Test
    void unEmojiCuentaComoUnCaracter() {
        String cien = "a" + "\uD83D\uDE00".repeat(99);
        assertEquals(cien, Validaciones.nombreValido(cien, "nombre"));
        assertThrows(IllegalArgumentException.class, () -> Validaciones.nombreValido(cien + "a", "nombre"));
    }

    // De control, de formato y separadores de línea y párrafo: no se ven, y U+202E hasta cambia el orden
    // en que se lee el resto
    @ParameterizedTest
    @ValueSource(strings = {"\u0000", "\u0007", "\t", "\n", "\u0085", "\u00AD", "\u200B", "\u200D", "\u200E",
            "\u202E", "\u2066", "\u2028", "\u2029", "\uFEFF", "\uDB40\uDC67"})
    void unCaracterInvisibleSeRechaza(String invisible) {
        String codigo = String.format("U+%04X", invisible.codePointAt(0));
        IllegalArgumentException enNombre = assertThrows(IllegalArgumentException.class,
                () -> Validaciones.nombreValido("Café" + invisible + "molido", "nombre del producto"));
        assertEquals("El nombre del producto tiene un carácter invisible (" + codigo
                + "). Escríbelo a mano en lugar de pegarlo.", enNombre.getMessage());
        IllegalArgumentException enDescripcion = assertThrows(IllegalArgumentException.class,
                () -> new Movimiento(1, 1, TipoMovimiento.ENTRADA, 1, "Compra" + invisible + "del lunes"));
        assertEquals("La descripción tiene un carácter invisible (" + codigo
                + "). Escríbela a mano en lugar de pegarla.", enDescripcion.getMessage());
    }

    // Tildes (también separadas de la letra), ñ, guaraní, otros alfabetos y emojis simples
    @ParameterizedTest
    @ValueSource(strings = {"Café Ñandutí", "Cafe\u0301", "mbohapỹ g̃uarã ₲", "Пиво 啤酒", "Jugo \uD83E\uDDC3",
            "Amor \u2764\uFE0F", "Té\u00A0verde", "50% \"extra\" (1/2) & más"})
    void unTextoComunSigueSirviendo(String texto) {
        assertEquals(texto, Validaciones.nombreValido(texto, "nombre"));
        assertEquals(texto, new Movimiento(1, 1, TipoMovimiento.ENTRADA, 1, texto).getDescripcion());
    }

    @Test
    void nombreValidoRecortaEspacios() {
        assertEquals("Bebidas", Validaciones.nombreValido("  Bebidas  ", "nombre"));
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"   ", "\t"})
    void nombreVacioSeRechaza(String texto) {
        assertThrows(IllegalArgumentException.class, () -> Validaciones.nombreValido(texto, "nombre"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"123", "---", "12.5"})
    void nombreSinLetrasSeRechaza(String texto) {
        assertThrows(IllegalArgumentException.class, () -> Validaciones.nombreValido(texto, "nombre"));
    }

    // --- telefonoOpcional ---

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"   "})
    void telefonoVacioSeGuardaComoNull(String texto) {
        assertNull(Validaciones.telefonoOpcional(texto));
    }

    @ParameterizedTest
    @ValueSource(strings = {"0981 123 456", "+595 (21) 123-456", "12345"})
    void telefonosValidos(String texto) {
        assertEquals(texto, Validaciones.telefonoOpcional(texto));
    }

    @ParameterizedTest
    @ValueSource(strings = {"1234", "0981abc123", "123456789012345678901", "0981;DROP"})
    void telefonosInvalidos(String texto) {
        assertThrows(IllegalArgumentException.class, () -> Validaciones.telefonoOpcional(texto));
    }

    // --- normalizarNombre: la clave que impide nombres repetidos ---

    @Test
    void normalizarQuitaMayusculasYTildes() {
        assertEquals("cafe molido", Validaciones.normalizarNombre("Café Molido"));
    }

    @Test
    void normalizarConservaLaEnie() {
        assertEquals("ñanduti", Validaciones.normalizarNombre("Ñandutí"));
    }

    @Test
    void normalizarColapsaEspacios() {
        assertEquals("agua mineral", Validaciones.normalizarNombre("  Agua    Mineral  "));
    }

    @Test
    void normalizarUneFormasCompuestaYSeparada() {
        // "é" puede escribirse como un carácter o como "e" + tilde combinable: deben dar la misma clave
        String compuesta = "Café";
        String separada = "Café";
        assertEquals(Validaciones.normalizarNombre(compuesta), Validaciones.normalizarNombre(separada));
    }

    @Test
    void contieneIgnoraMayusculasYTildes() {
        assertTrue(Validaciones.contiene("Café Molido", "CAFE"));
        assertFalse(Validaciones.contiene("Café Molido", "té"));
        assertFalse(Validaciones.contiene(null, "cafe"));
    }

    // --- usuarioValido ---

    @Test
    void usuarioSePasaAMinusculas() {
        assertEquals("juan.perez", Validaciones.usuarioValido("  Juan.Perez "));
    }

    @ParameterizedTest
    @ValueSource(strings = {"ab", "1juan", "juan perez", "juan-perez", "ñandu", "admin'--",
            "a234567890123456789012345678901"})
    void usuariosInvalidos(String texto) {
        assertThrows(IllegalArgumentException.class, () -> Validaciones.usuarioValido(texto));
    }

    // --- contrasenaValida (NIST SP 800-63B-4: mínimo 15 por defecto, lista de prohibidas,
    //     reglas de composición solo si el ADMIN las activa, máximo 72 bytes por BCrypt) ---

    private static final Parametros POR_DEFECTO = Parametros.porDefecto();
    private static final Parametros MINIMO_8 = new Parametros(8, false, false, false, false, 15);

    private static String mensaje(String contrasena, Parametros politica, String username) {
        return assertThrows(IllegalArgumentException.class,
                () -> Validaciones.contrasenaValida(contrasena, politica, username)).getMessage();
    }

    @Test
    void porDefectoElMinimoEsQuince() {
        assertEquals("caballo bateria", Validaciones.contrasenaValida("caballo bateria", POR_DEFECTO, "ana"));
        assertTrue(mensaje("caballo bateri", POR_DEFECTO, "ana").contains("15"));
    }

    @Test
    void elMinimoConfigurableSeRespeta() {
        assertEquals("kq7#mzpw", Validaciones.contrasenaValida("kq7#mzpw", MINIMO_8, "ana"));
        assertTrue(mensaje("kq7#mzp", MINIMO_8, "ana").contains("8"));
    }

    @Test
    void seCuentanCaracteresNoUnidadesDeUtf16() {
        // 7 letras + 1 emoji = 8 caracteres (el emoji ocupa 2 unidades de UTF-16)
        String conEmoji = "kq7mzpw\uD83D\uDE00";
        assertEquals(9, conEmoji.length());
        assertEquals(conEmoji, Validaciones.contrasenaValida(conEmoji, MINIMO_8, "ana"));
        assertThrows(IllegalArgumentException.class,
                () -> Validaciones.contrasenaValida("kq7mzp\uD83D\uDE00", MINIMO_8, "ana"));
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"               "})
    void contrasenaVaciaOEnBlancoSeRechaza(String texto) {
        assertThrows(IllegalArgumentException.class, () -> Validaciones.contrasenaValida(texto, MINIMO_8, "ana"));
    }

    @Test
    void limiteDeSetentaYDosBytes() {
        String setentaYDos = "kq7mzpwx".repeat(9);
        assertEquals(72, Validaciones.contrasenaValida(setentaYDos, POR_DEFECTO, "ana").length());
        assertTrue(mensaje("k".repeat(73), POR_DEFECTO, "ana").contains("demasiado larga"));
    }

    @Test
    void laEnieCuentaDobleEnElLimite() {
        // 37 eñes = 74 bytes en UTF-8, aunque sean solo 37 caracteres
        assertTrue(mensaje("ñ".repeat(37), POR_DEFECTO, "ana").contains("demasiado larga"));
    }

    @Test
    void cadaReglaDeComposicionSeExigeSoloSiEstaActiva() {
        String soloMinusculas = "frase larga sin nada mas";
        assertEquals(soloMinusculas, Validaciones.contrasenaValida(soloMinusculas, POR_DEFECTO, "ana"));

        Parametros mayus = new Parametros(15, true, false, false, false, 15);
        Parametros minus = new Parametros(15, false, true, false, false, 15);
        Parametros numero = new Parametros(15, false, false, true, false, 15);
        Parametros simbolo = new Parametros(15, false, false, false, true, 15);

        assertTrue(mensaje(soloMinusculas, mayus, "ana").contains("mayúscula"));
        assertTrue(mensaje("FRASE LARGA SIN NADA", minus, "ana").contains("minúscula"));
        assertTrue(mensaje(soloMinusculas, numero, "ana").contains("número"));
        // Los espacios no cuentan como símbolo
        assertTrue(mensaje(soloMinusculas, simbolo, "ana").contains("símbolo"));

        assertEquals("Frase larga sin nada", Validaciones.contrasenaValida("Frase larga sin nada", mayus, "ana"));
        assertEquals("Ñandú corre rápido", Validaciones.contrasenaValida("Ñandú corre rápido", mayus, "ana"));
        assertEquals("FRASE LARGa SIN NADA", Validaciones.contrasenaValida("FRASE LARGa SIN NADA", minus, "ana"));
        assertEquals("frase larga numero 7", Validaciones.contrasenaValida("frase larga numero 7", numero, "ana"));
        assertEquals("frase larga, con coma", Validaciones.contrasenaValida("frase larga, con coma", simbolo, "ana"));
    }

    @Test
    void todasLasReglasJuntas() {
        Parametros todas = new Parametros(15, true, true, true, true, 15);
        assertEquals("Frase larga n.7!", Validaciones.contrasenaValida("Frase larga n.7!", todas, "ana"));
    }

    @Test
    void noPuedeSerIgualAlNombreDeUsuario() {
        String usuario = "ana.gimenez.2026";
        assertTrue(mensaje("ana.gimenez.2026", POR_DEFECTO, usuario).contains("nombre de usuario"));
        // Sin distinguir mayúsculas ni tildes
        assertTrue(mensaje("ANA.GIMÉNEZ.2026", POR_DEFECTO, usuario).contains("nombre de usuario"));
    }

    // Revisión de los pasos 4-6 (palabras del contexto, NIST SP 800-63B-4): tampoco puede
    // contener el nombre de usuario ni "inventario", ni ser un solo carácter repetido
    @Test
    void noPuedeContenerElNombreDeUsuario() {
        assertTrue(mensaje("ana.gimenez.2026 y algo", POR_DEFECTO, "ana.gimenez.2026").contains("contener el nombre"));
        assertTrue(mensaje("mi clave es CARLOS y nada mas", POR_DEFECTO, "carlos").contains("contener el nombre"));
        assertTrue(mensaje("frase con cárlos adentro", POR_DEFECTO, "carlos").contains("contener el nombre"));
        // Sin usuario conocido no se aplica
        assertEquals("mi clave es carlos y nada mas",
                Validaciones.contrasenaValida("mi clave es carlos y nada mas", POR_DEFECTO, null));
    }

    @Test
    void noPuedeContenerLaPalabraInventario() {
        assertTrue(mensaje("mi gestor de INVENTARIO 2026", POR_DEFECTO, "ana").contains("inventario"));
        assertTrue(mensaje("el inventário de la tienda", POR_DEFECTO, "ana").contains("inventario"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"zzzzzzzzzzzzzzz", "ZZZZZzzzzzZZZZZ", "ééééééééééééééé", "777777777777777",
            "..............."})
    void noPuedeSerUnCaracterRepetido(String texto) {
        // Sin distinguir mayúsculas ni tildes (aaaaaaaaaaaaaaa ya está en la lista de prohibidas)
        assertTrue(mensaje(texto, POR_DEFECTO, "ana").contains("repetido"));
    }

    @Test
    void dosCaracteresAlternadosSiSeAceptan() {
        assertEquals("abababababababab", Validaciones.contrasenaValida("abababababababab", POR_DEFECTO, "ana"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"123456789", "password", "Password123", "contraseña123", "CONTRASEÑA123",
            "Contrasena123", "qwertyuiop", "inventario123", "123456789012345", "qwertyuiopasdfg"})
    void lasContrasenasComunesSeRechazanExplicandoPorQue(String comun) {
        assertTrue(mensaje(comun, MINIMO_8, "ana").contains("muy común"));
    }

    @Test
    void unaContrasenaParecidaPeroNoListadaSeAcepta() {
        assertEquals("password123 de mi tienda",
                Validaciones.contrasenaValida("password123 de mi tienda", POR_DEFECTO, "ana"));
    }

    @Test
    void elUsuarioPuedeNoConocerse() {
        assertEquals("caballo bateria", Validaciones.contrasenaValida("caballo bateria", POR_DEFECTO, null));
    }
}
