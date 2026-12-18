package com.inventario.util;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.OptionalLong;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

// Paso 6: el cálculo se comprueba con los vectores de prueba oficiales de los RFC
class TotpTest {

    // Clave de los apéndices de RFC 4226 y RFC 6238 (SHA-1): "12345678901234567890"
    private static final byte[] CLAVE_RFC = "12345678901234567890".getBytes(StandardCharsets.US_ASCII);

    // RFC 4226, Apéndice D: HOTP con contador 0 a 9
    @ParameterizedTest
    @CsvSource({"0,755224", "1,287082", "2,359152", "3,969429", "4,338314",
                "5,254676", "6,287922", "7,162583", "8,399871", "9,520489"})
    void vectoresDeRfc4226(long contador, String esperado) {
        assertEquals(esperado, Totp.codigo(CLAVE_RFC, contador));
    }

    // RFC 6238, Apéndice B (SHA-1). El RFC da 8 dígitos; con 6 son los últimos 6
    // (el mismo número módulo 10^6).
    @ParameterizedTest
    @CsvSource({"59,94287082", "1111111109,07081804", "1111111111,14050471",
                "1234567890,89005924", "2000000000,69279037", "20000000000,65353130"})
    void vectoresDeRfc6238(long segundos, String ochoDigitos) {
        long paso = Totp.paso(Instant.ofEpochSecond(segundos));
        assertEquals(ochoDigitos.substring(2), Totp.codigo(CLAVE_RFC, paso));
    }

    // RFC 4648, sección 10 (sin el relleno "=")
    @ParameterizedTest
    @CsvSource({"f,MY", "fo,MZXQ", "foo,MZXW6", "foob,MZXW6YQ", "fooba,MZXW6YTB", "foobar,MZXW6YTBOI"})
    void base32DeRfc4648(String texto, String esperado) {
        assertEquals(esperado, Totp.base32(texto.getBytes(StandardCharsets.US_ASCII)));
    }

    @Test
    void base32EnGruposDeCuatro() {
        assertEquals("GEZD GNBV GY3T QOJQ GEZD GNBV GY3T QOJQ", Totp.base32EnGrupos(CLAVE_RFC));
    }

    @Test
    void claveNuevaDe160BitsYDistinta() {
        byte[] a = Totp.nuevaClave();
        byte[] b = Totp.nuevaClave();
        assertEquals(20, a.length);
        assertFalse(java.util.Arrays.equals(a, b));
    }

    // RFC 6238 §5.2 y §6: un paso de tolerancia, hacia atrás o hacia adelante; dos, no
    @Test
    void toleraUnPasoDeDiferencia() {
        long ahora = 1_000_000;
        assertEquals(OptionalLong.of(ahora - 1), Totp.verificar(CLAVE_RFC, Totp.codigo(CLAVE_RFC, ahora - 1), ahora, 0));
        assertEquals(OptionalLong.of(ahora), Totp.verificar(CLAVE_RFC, Totp.codigo(CLAVE_RFC, ahora), ahora, 0));
        assertEquals(OptionalLong.of(ahora + 1), Totp.verificar(CLAVE_RFC, Totp.codigo(CLAVE_RFC, ahora + 1), ahora, 0));
        assertTrue(Totp.verificar(CLAVE_RFC, Totp.codigo(CLAVE_RFC, ahora - 2), ahora, 0).isEmpty());
        assertTrue(Totp.verificar(CLAVE_RFC, Totp.codigo(CLAVE_RFC, ahora + 2), ahora, 0).isEmpty());
    }

    // RFC 6238 §5.2: un código ya aceptado (o uno anterior) no vale otra vez
    @Test
    void noAceptaElMismoCodigoDosVeces() {
        long ahora = 1_000_000;
        String codigo = Totp.codigo(CLAVE_RFC, ahora);
        assertTrue(Totp.verificar(CLAVE_RFC, codigo, ahora, ahora).isEmpty());
        assertTrue(Totp.verificar(CLAVE_RFC, Totp.codigo(CLAVE_RFC, ahora - 1), ahora, ahora).isEmpty());
        // El siguiente sí
        assertEquals(OptionalLong.of(ahora + 1),
                Totp.verificar(CLAVE_RFC, Totp.codigo(CLAVE_RFC, ahora + 1), ahora, ahora));
    }

    // Para explicar el rechazo: solo es "ya usado" un código correcto cuyo paso ya se aceptó
    @Test
    void distingueUnCodigoYaUsadoDeUnoEquivocado() {
        long ahora = 1_000_000;
        String usado = Totp.codigo(CLAVE_RFC, ahora);
        assertTrue(Totp.yaUsado(CLAVE_RFC, usado, ahora, ahora));
        assertTrue(Totp.yaUsado(CLAVE_RFC, Totp.codigo(CLAVE_RFC, ahora - 1), ahora, ahora));
        assertFalse(Totp.yaUsado(CLAVE_RFC, Totp.codigo(CLAVE_RFC, ahora + 1), ahora, ahora));   // es válido
        assertFalse(Totp.yaUsado(CLAVE_RFC, usado, ahora, ahora - 1));                           // no se usó
        String otro = "000000".equals(usado) ? "111111" : "000000";
        assertFalse(Totp.yaUsado(CLAVE_RFC, otro, ahora, ahora));                                // equivocado
        assertFalse(Totp.yaUsado(CLAVE_RFC, Totp.codigo(CLAVE_RFC, ahora - 2), ahora, ahora));   // fuera de la ventana
    }

    @Test
    void rechazaLoQueNoSonSeisDigitos() {
        long ahora = 1_000_000;
        String codigo = Totp.codigo(CLAVE_RFC, ahora);
        assertTrue(Totp.verificar(CLAVE_RFC, codigo.substring(1), ahora, 0).isEmpty());
        assertTrue(Totp.verificar(CLAVE_RFC, codigo + "0", ahora, 0).isEmpty());
        assertTrue(Totp.verificar(CLAVE_RFC, "12a456", ahora, 0).isEmpty());
        assertTrue(Totp.verificar(CLAVE_RFC, null, ahora, 0).isEmpty());
        assertTrue(Totp.verificar(null, codigo, ahora, 0).isEmpty());
        // Espacios alrededor o en el medio ("123 456", como lo muestran algunas apps) se aceptan
        String conEspacio = " " + codigo.substring(0, 3) + " " + codigo.substring(3) + " ";
        assertTrue(Totp.verificar(CLAVE_RFC, conEspacio, ahora, 0).isPresent());
    }

    @Test
    void enlaceOtpauth() {
        assertEquals("otpauth://totp/Gestor%20de%20inventario:carlos_sosa?secret=GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQ"
                        + "&issuer=Gestor%20de%20inventario&algorithm=SHA1&digits=6&period=30",
                Totp.enlace("Gestor de inventario", "carlos_sosa", CLAVE_RFC));
    }
}
