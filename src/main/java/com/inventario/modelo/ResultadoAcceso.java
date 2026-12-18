package com.inventario.modelo;

public enum ResultadoAcceso{
    CORRECTO,
    CONTRASENA_INCORRECTA,
    BLOQUEO_ACTIVADO,
    CUENTA_BLOQUEADA,
    CUENTA_INACTIVA,
    USUARIO_INEXISTENTE,
    CODIGO_INCORRECTO   // paso 6: contraseña correcta, código del doble factor equivocado
}