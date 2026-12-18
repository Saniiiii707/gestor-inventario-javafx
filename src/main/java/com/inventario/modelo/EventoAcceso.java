package com.inventario.modelo;

// Una fila de registro_accesos (intentos de inicio de sesión), para mostrar
public record EventoAcceso(long id, String fecha, String usuarioIntentado, ResultadoAcceso resultado) { }
