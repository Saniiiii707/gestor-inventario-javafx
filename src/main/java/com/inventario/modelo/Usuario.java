package com.inventario.modelo;

import com.inventario.util.Validaciones;
import java.time.LocalDate;

public final class Usuario {

    private int id;
    private String username;
    private Rol rol;
    private boolean activo;
    private LocalDate venceEl;   // null = la cuenta no vence
    private boolean dobleFactor; // tiene el doble factor activado (solo para mostrar)
    private boolean bloqueada;   // bloqueada por intentos fallidos, por un rato o por el tope (solo para mostrar)

    public Usuario(String username, Rol rol) {
        setUsername(username);
        setRol(rol);
        this.activo = true;
    }

    public Usuario(int id, String username, Rol rol, boolean activo) {
        this(id, username, rol, activo, null);
    }

    public Usuario(int id, String username, Rol rol, boolean activo, LocalDate venceEl) {
        this.id = id;
        this.username = username;
        this.rol = rol;
        this.activo = activo;
        this.venceEl = venceEl;
    }

    public int getId() { return id; }
    public void setId(int id) { this.id = id; }

    public String getUsername() { return username; }
    public void setUsername(String username) {
        this.username = Validaciones.usuarioValido(username);
    }

    public Rol getRol() { return rol; }
    public void setRol(Rol rol) {
        if (rol == null) {
            throw new IllegalArgumentException("Elige un rol.");
        }
        this.rol = rol;
    }

    public boolean isActivo() { return activo; }

    public LocalDate getVenceEl() { return venceEl; }
    public void setVenceEl(LocalDate venceEl) { this.venceEl = venceEl; }

    // La cuenta sirve hasta el día de vencimiento inclusive
    public boolean estaVencida(LocalDate hoy) {
        return venceEl != null && venceEl.isBefore(hoy);
    }

    public boolean isDobleFactor() { return dobleFactor; }
    public void setDobleFactor(boolean dobleFactor) { this.dobleFactor = dobleFactor; }
    public boolean isBloqueada() { return bloqueada; }
    public void setBloqueada(boolean bloqueada) { this.bloqueada = bloqueada; }

    public boolean esAdmin() { return rol == Rol.ADMIN; }

    // Paso 6: el doble factor es obligatorio para quien administra (plan aprobado 2026-12-18)
    public boolean debeUsarDobleFactor() { return esAdmin(); }

    public boolean puedeEditarCatalogo() { return esAdmin(); }

    public boolean puedeRegistrar(TipoMovimiento tipo){
        return tipo != TipoMovimiento.AJUSTE || esAdmin();
    }

    public boolean puedeGestionarUsuarios(){ return esAdmin(); }

    public boolean puedeHacerCopiasDeSeguridad(){ return esAdmin(); }

    public boolean puedeCambiarParametros(){ return esAdmin(); }

    public boolean puedeVerAuditoria(){ return esAdmin(); }

    // Exportar a CSV saca de una vez precios, proveedores e historial: solo ADMIN
    public boolean puedeExportar(){ return esAdmin(); }
}