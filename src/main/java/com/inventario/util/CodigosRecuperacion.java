package com.inventario.util;

import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

// Códigos de recuperación del doble factor (paso 6): "K7P2-9XQM-4TRW-HC3D-8VNB".
//
// - 20 caracteres del alfabeto Crockford Base32 (5 bits cada uno). Los 4 primeros son un
//   prefijo que se guarda en claro solo para encontrar la fila: así se comprueba un único hash
//   BCrypt (~0,3 s) en lugar de los 10 (~3,3 s medidos con costo 12).
// - Los 16 restantes son el secreto: 80 bits. NIST SP 800-63B-4 §4.2.1.1 exige al menos 64 bits
//   para los códigos de recuperación (corrección del auditor: con 12 secretos eran 60 bits).
// - NIST SP 800-63B-4 §3.1.2.2 (verificador de "look-up secrets"): con menos de 112 bits se
//   guardan con un hash lento con sal (aquí BCrypt costo 12, el de las contraseñas) y con límite
//   de intentos (el mismo bloqueo de 5 intentos del inicio de sesión).
// - Crockford no usa I, L, O ni U: al escribirlo, la O se toma como 0 y la I o la L como 1.
public final class CodigosRecuperacion {

    public static final int CANTIDAD = 10;
    public static final int LARGO_PREFIJO = 4;
    public static final int LARGO_SECRETO = 16;
    public static final int LARGO = LARGO_PREFIJO + LARGO_SECRETO;

    private static final String ALFABETO = "0123456789ABCDEFGHJKMNPQRSTVWXYZ";   // Crockford
    private static final SecureRandom AZAR = new SecureRandom();

    private CodigosRecuperacion() { }

    // Diez códigos normalizados (sin guiones), con prefijos distintos entre sí
    public static List<String> generar() {
        List<String> codigos = new ArrayList<>();
        Set<String> prefijos = new HashSet<>();
        while (codigos.size() < CANTIDAD) {
            StringBuilder codigo = new StringBuilder(LARGO);
            for (int i = 0; i < LARGO; i++) {
                codigo.append(ALFABETO.charAt(AZAR.nextInt(ALFABETO.length())));
            }
            if (prefijos.add(prefijo(codigo.toString()))) {
                codigos.add(codigo.toString());
            }
        }
        return codigos;
    }

    // Lo que escribió la persona, en la forma guardada; null si no puede ser un código
    public static String normalizar(String escrito) {
        if (escrito == null) {
            return null;
        }
        // Mayúsculas a mano y solo para a-z: con toUpperCase, un carácter de otro idioma (como
        // la "ı" turca, que pasa a "I") se convertiría en una letra válida. Así se rechaza.
        StringBuilder texto = new StringBuilder(LARGO);
        for (int i = 0; i < escrito.length(); i++) {
            char c = escrito.charAt(i);
            if (c == '-' || c == ' ') {
                continue;
            }
            if (c >= 'a' && c <= 'z') {
                c = (char) (c - 'a' + 'A');
            }
            c = switch (c) {
                case 'O' -> '0';
                case 'I', 'L' -> '1';
                default -> c;
            };
            if (ALFABETO.indexOf(c) < 0) {
                return null;
            }
            texto.append(c);
        }
        return texto.length() == LARGO ? texto.toString() : null;
    }

    public static String prefijo(String normalizado) {
        return normalizado.substring(0, LARGO_PREFIJO);
    }

    // Para mostrar: grupos de 4 separados por guiones
    public static String conGuiones(String normalizado) {
        return normalizado.replaceAll("(.{4})(?!$)", "$1-");
    }
}
