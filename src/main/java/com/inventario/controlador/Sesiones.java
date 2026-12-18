package com.inventario.controlador;

// Número de la sesión: cambia cada vez que se vuelve al login. Lo que quedó pendiente de una
// sesión anterior (un diálogo de archivo abierto, un "volver" de otra pantalla, un aviso abierto
// cuando venció la inactividad) lo compara y no hace nada si esa sesión ya terminó.
// Sin JavaFX, para poder probarlo (SesionesTest).
public final class Sesiones {

    private int numero;

    public int actual() {
        return numero;
    }

    // Al volver al login
    public void terminar() {
        numero++;
    }

    public boolean sigue(int sesion) {
        return sesion == numero;
    }

    // Envuelve una acción para que solo se ejecute si sigue la misma sesión que al envolverla
    public Runnable soloEnEsta(Runnable accion) {
        int sesion = numero;
        return () -> {
            if (sigue(sesion)) {
                accion.run();
            }
        };
    }

    // Muestra un aviso y después sigue, solo si la sesión no terminó mientras tanto. Un aviso
    // (showAndWait) deja correr los eventos: si en ese rato vence la inactividad, la sesión se
    // cierra y vuelve al login, y al cerrarse el aviso no hay que abrir la ventana principal.
    public void despuesDe(Runnable aviso, Runnable siSigue) {
        int sesion = numero;
        aviso.run();
        if (sigue(sesion)) {
            siSigue.run();
        }
    }

    // Empieza la sesión (con su cierre por inactividad) y recién después muestra el aviso, con
    // despuesDe. Para el aviso de "entraste con un código de recuperación": antes se mostraba sin
    // sesión ni límite de tiempo, y quien llegara a la PC podía cerrarlo y entrar como ADMIN.
    public void iniciarConAviso(Runnable empezar, Runnable aviso, Runnable continuar) {
        empezar.run();
        despuesDe(aviso, continuar);
    }
}
