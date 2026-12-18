package com.inventario.modelo;

// Una fila de la tabla auditoria, para mostrar. usuario es el nombre de quien lo hizo,
// o "Sistema" si lo hizo la propia aplicación (vencimientos, archivado). entidadNombre es el
// nombre del registro al momento del evento (null si no se conoce).
public record EventoAuditoria(long id, String fecha, String usuario, AccionAuditada accion,
                              String entidad, Integer entidadId, String entidadNombre,
                              String valorAnterior, String valorNuevo) { }
