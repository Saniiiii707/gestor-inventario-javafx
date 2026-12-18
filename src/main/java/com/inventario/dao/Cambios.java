package com.inventario.dao;

import java.util.Objects;

// Arma los textos "valor anterior" y "valor nuevo" de la auditoría, campo por campo.
// Solo recibe los campos que se le pasan explícitamente: nunca una fila entera. Por eso no se
// cuela una contraseña, un hash, una clave TOTP ni un código de recuperación (paso 5).
final class Cambios {

    private final StringBuilder anterior = new StringBuilder();
    private final StringBuilder nuevo = new StringBuilder();

    // Un campo que se compara: solo se anota si cambió
    Cambios campo(String nombre, Object antes, Object despues) {
        if (!Objects.equals(antes, despues)) {
            agregar(anterior, nombre, antes);
            agregar(nuevo, nombre, despues);
        }
        return this;
    }

    // Un campo de un alta (solo valor nuevo)
    Cambios nuevo(String nombre, Object valor) {
        agregar(nuevo, nombre, valor);
        return this;
    }

    // Un campo de una baja (solo valor anterior)
    Cambios anterior(String nombre, Object valor) {
        agregar(anterior, nombre, valor);
        return this;
    }

    boolean hayCambios() {
        return anterior.length() > 0 || nuevo.length() > 0;
    }

    String textoAnterior() {
        return anterior.length() == 0 ? null : anterior.toString();
    }

    String textoNuevo() {
        return nuevo.length() == 0 ? null : nuevo.toString();
    }

    private static void agregar(StringBuilder texto, String nombre, Object valor) {
        if (texto.length() > 0) {
            texto.append("; ");
        }
        texto.append(nombre).append(": ").append(valor == null ? "(vacío)" : valor);
    }
}
