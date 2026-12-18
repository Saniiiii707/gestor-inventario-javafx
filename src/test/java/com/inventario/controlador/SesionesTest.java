package com.inventario.controlador;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

// Revisión de los pasos 4-6 (4.1): un aviso abierto cuando la sesión se cierra por inactividad
// no debe abrir la ventana principal al cerrarse
class SesionesTest {

    private final Sesiones sesiones = new Sesiones();
    private final AtomicInteger ventanasPrincipales = new AtomicInteger();

    @Test
    void siLaSesionSigueDespuesDelAvisoContinua() {
        sesiones.despuesDe(() -> { }, ventanasPrincipales::incrementAndGet);
        assertEquals(1, ventanasPrincipales.get());
    }

    @Test
    void siLaSesionSeCerroDuranteElAvisoNoContinua() {
        // Mientras el aviso está abierto vence la inactividad: cerrarSesion vuelve al login
        sesiones.despuesDe(sesiones::terminar, ventanasPrincipales::incrementAndGet);
        assertEquals(0, ventanasPrincipales.get());
    }

    // S1: el aviso de "entraste con un código de recuperación" se muestra con la sesión ya
    // empezada (con su cierre por inactividad), nunca antes
    @Test
    void elAvisoDeRecuperacionSeMuestraConLaSesionYaIniciada() {
        java.util.List<String> orden = new java.util.ArrayList<>();
        sesiones.iniciarConAviso(() -> orden.add("empezar"), () -> orden.add("aviso"), () -> orden.add("continuar"));
        assertEquals(java.util.List.of("empezar", "aviso", "continuar"), orden);
    }

    @Test
    void siLaSesionVenceDuranteElAvisoDeRecuperacionNoSeAbreLaVentana() {
        sesiones.iniciarConAviso(() -> { }, sesiones::terminar, ventanasPrincipales::incrementAndGet);
        assertEquals(0, ventanasPrincipales.get());
    }

    @Test
    void unaAccionDeOtraSesionNoSeEjecuta() {
        Runnable volver = sesiones.soloEnEsta(ventanasPrincipales::incrementAndGet);
        int sesion = sesiones.actual();
        sesiones.terminar();
        volver.run();
        assertEquals(0, ventanasPrincipales.get());
        assertFalse(sesiones.sigue(sesion));

        Runnable ahora = sesiones.soloEnEsta(ventanasPrincipales::incrementAndGet);
        ahora.run();
        assertEquals(1, ventanasPrincipales.get());
        assertTrue(sesiones.sigue(sesiones.actual()));
    }
}
