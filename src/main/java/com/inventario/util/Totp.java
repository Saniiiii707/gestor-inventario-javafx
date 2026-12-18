package com.inventario.util;

import java.net.URLEncoder;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.OptionalLong;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

// Códigos de un solo uso basados en el tiempo (paso 6, Seguridad III), sin librerías: solo
// javax.crypto. Compatible con Google Authenticator, Aegis, Microsoft Authenticator, etc.
//
// - RFC 6238 (TOTP) sobre RFC 4226 (HOTP).
// - HMAC-SHA1: el algoritmo por defecto de RFC 6238 §1.2 y el único que aceptan todas las apps.
//   NIST SP 800-131A Rev. 2 permite HMAC-SHA1; el borrador de la Rev. 3 lo marca como obsoleto
//   hasta 2030 (decisión anotada en AGENTS.md: revisar antes de esa fecha).
public final class Totp {

    public static final int DIGITOS = 6;            // RFC 4226 §5.3: al menos 6 dígitos
    public static final int SEGUNDOS_POR_PASO = 30; // RFC 6238 §5.2: intervalo recomendado de 30 s
    public static final int BYTES_CLAVE = 20;       // RFC 4226 §4 (R6): 160 bits recomendados
    // RFC 6238 §5.2 y §6: se tolera un paso de diferencia de reloj, hacia atrás o hacia adelante
    private static final int PASOS_DE_TOLERANCIA = 1;

    private static final String ALGORITMO = "HmacSHA1";
    private static final String BASE32 = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567";   // RFC 4648 §6
    private static final SecureRandom AZAR = new SecureRandom();

    private Totp() { }

    // RFC 4226 §4 (R7): la clave sale de un generador aleatorio criptográficamente seguro
    public static byte[] nuevaClave() {
        byte[] clave = new byte[BYTES_CLAVE];
        AZAR.nextBytes(clave);
        return clave;
    }

    // RFC 6238 §4.2: T = (tiempo Unix - T0) / X, con T0 = 0 y X = 30 segundos
    public static long paso(Instant momento) {
        return Math.floorDiv(momento.getEpochSecond(), SEGUNDOS_POR_PASO);
    }

    // RFC 4226 §5.3 (HOTP): HMAC, truncado dinámico y los últimos 6 dígitos
    public static String codigo(byte[] clave, long paso) {
        try {
            Mac mac = Mac.getInstance(ALGORITMO);
            mac.init(new SecretKeySpec(clave, ALGORITMO));
            // RFC 4226 §5.2: el contador como 8 bytes, el más significativo primero
            byte[] h = mac.doFinal(ByteBuffer.allocate(Long.BYTES).putLong(paso).array());
            int desplazamiento = h[h.length - 1] & 0x0f;
            int binario = ((h[desplazamiento] & 0x7f) << 24)
                    | ((h[desplazamiento + 1] & 0xff) << 16)
                    | ((h[desplazamiento + 2] & 0xff) << 8)
                    | (h[desplazamiento + 3] & 0xff);
            int valor = binario % 1_000_000;   // 10^DIGITOS
            // Locale.ROOT: con otros idiomas, %d podría dar dígitos que no son 0-9
            return String.format(java.util.Locale.ROOT, "%06d", valor);
        } catch (GeneralSecurityException e) {
            // HmacSHA1 está en toda JVM (lo exige la especificación de Java SE)
            throw new IllegalStateException("No está disponible HmacSHA1", e);
        }
    }

    // Devuelve el paso del código si es válido y posterior a ultimoPaso; vacío si no.
    // RFC 6238 §5.2: "the verifier MUST NOT accept the second attempt of the same OTP after the
    // successful validation has been issued for the first OTP": quien llama guarda el paso
    // devuelto y lo pasa como ultimoPaso la próxima vez.
    public static OptionalLong verificar(byte[] clave, String escrito, long pasoActual, long ultimoPaso) {
        OptionalLong paso = pasoQueCoincide(clave, escrito, pasoActual);
        return paso.isPresent() && paso.getAsLong() > ultimoPaso ? paso : OptionalLong.empty();
    }

    // True si el código es correcto pero ya se usó (su paso no es posterior a ultimoPaso).
    // Sirve para explicar el rechazo ("espera el siguiente"); no da pistas sobre un código
    // equivocado, porque solo es true con un código que ya fue aceptado antes.
    public static boolean yaUsado(byte[] clave, String escrito, long pasoActual, long ultimoPaso) {
        OptionalLong paso = pasoQueCoincide(clave, escrito, pasoActual);
        return paso.isPresent() && paso.getAsLong() <= ultimoPaso;
    }

    // El paso (dentro de la tolerancia) cuyo código es el escrito; vacío si ninguno
    private static OptionalLong pasoQueCoincide(byte[] clave, String escrito, long pasoActual) {
        String codigo = escrito == null ? "" : escrito.replace(" ", "").strip();
        if (clave == null || codigo.length() != DIGITOS || !codigo.chars().allMatch(c -> c >= '0' && c <= '9')) {
            return OptionalLong.empty();
        }
        byte[] bytesEscritos = codigo.getBytes(StandardCharsets.US_ASCII);
        OptionalLong encontrado = OptionalLong.empty();
        // Se prueban todos los pasos sin cortar antes, y se compara en tiempo constante
        // (MessageDigest.isEqual): el tiempo de respuesta no da pistas sobre el código.
        // Se queda con el paso más reciente que coincida (en la práctica, a lo sumo uno).
        for (long p = pasoActual - PASOS_DE_TOLERANCIA; p <= pasoActual + PASOS_DE_TOLERANCIA; p++) {
            boolean igual = MessageDigest.isEqual(bytesEscritos,
                    codigo(clave, p).getBytes(StandardCharsets.US_ASCII));
            if (igual) {
                encontrado = OptionalLong.of(p);
            }
        }
        return encontrado;
    }

    // RFC 4648 §6 (Base32, sin relleno "="): el formato en que las apps piden la clave
    public static String base32(byte[] datos) {
        StringBuilder texto = new StringBuilder();
        int buffer = 0;
        int bits = 0;
        for (byte b : datos) {
            buffer = (buffer << 8) | (b & 0xff);
            bits += 8;
            while (bits >= 5) {
                texto.append(BASE32.charAt((buffer >> (bits - 5)) & 0x1f));
                bits -= 5;
            }
        }
        if (bits > 0) {
            texto.append(BASE32.charAt((buffer << (5 - bits)) & 0x1f));
        }
        return texto.toString();
    }

    // Para escribirla a mano: grupos de 4 ("JBSW Y3DP ...")
    public static String base32EnGrupos(byte[] clave) {
        return base32(clave).replaceAll("(.{4})(?!$)", "$1 ");
    }

    // Enlace otpauth:// (formato "Key Uri Format" que usan las apps de autenticación).
    // No se muestra como texto: va dentro del código QR (util/CodigoQr).
    public static String enlace(String emisor, String usuario, byte[] clave) {
        String etiqueta = codificar(emisor) + ":" + codificar(usuario);
        return "otpauth://totp/" + etiqueta + "?secret=" + base32(clave) + "&issuer=" + codificar(emisor)
                + "&algorithm=SHA1&digits=" + DIGITOS + "&period=" + SEGUNDOS_POR_PASO;
    }

    private static String codificar(String texto) {
        return URLEncoder.encode(texto, StandardCharsets.UTF_8).replace("+", "%20");
    }
}
