package com.inventario.modelo;

// Lo que queda en la tabla auditoria (paso 5, Seguridad II). La columna accion no tiene CHECK
// en la base: así el paso 6 puede agregar acciones sin reconstruir la tabla. Los valores
// válidos son estos.
public enum AccionAuditada {
    USUARIO_CREADO("Usuario creado"),
    ROL_CAMBIADO("Rol cambiado"),
    USUARIO_DESACTIVADO("Usuario desactivado"),
    USUARIO_REACTIVADO("Usuario reactivado"),
    VENCIMIENTO_CAMBIADO("Vencimiento cambiado"),
    CUENTA_VENCIDA("Cuenta vencida"),
    CONTRASENA_RESTABLECIDA("Contraseña restablecida"),
    CONTRASENA_CAMBIADA("Contraseña cambiada"),
    PARAMETROS_CAMBIADOS("Parámetros cambiados"),
    CATEGORIA_CREADA("Categoría creada"),
    CATEGORIA_EDITADA("Categoría editada"),
    CATEGORIA_ELIMINADA("Categoría eliminada"),
    PROVEEDOR_CREADO("Proveedor creado"),
    PROVEEDOR_EDITADO("Proveedor editado"),
    PROVEEDOR_ELIMINADO("Proveedor eliminado"),
    PRODUCTO_CREADO("Producto creado"),
    PRODUCTO_EDITADO("Producto editado"),
    PRODUCTO_ELIMINADO("Producto eliminado"),
    PRECIO_CAMBIADO("Precio cambiado"),
    COPIA_SEGURIDAD_MANUAL("Copia de seguridad manual"),
    EXPORTACION_CSV("Exportación a CSV"),
    REPORTE_PDF("Reporte PDF"),
    SESION_CERRADA("Sesión cerrada"),
    SESION_EXPIRADA("Sesión cerrada por inactividad"),
    REGISTROS_ARCHIVADOS("Registros archivados"),
    // Paso 6. Nunca llevan la clave TOTP ni los códigos (ni su prefijo)
    DOBLE_FACTOR_ACTIVADO("Doble factor activado"),
    DOBLE_FACTOR_REINICIADO("Doble factor reiniciado"),
    CODIGO_RECUPERACION_USADO("Código de recuperación usado"),
    // Una cuenta bloqueada por intentos fallidos (por un rato o por el tope de 100), desbloqueada
    // por otro ADMIN
    CUENTA_DESBLOQUEADA("Cuenta desbloqueada");

    private final String texto;

    AccionAuditada(String texto) {
        this.texto = texto;
    }

    @Override
    public String toString() {
        return texto;
    }
}
