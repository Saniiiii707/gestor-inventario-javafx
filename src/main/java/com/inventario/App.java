package com.inventario;

import com.inventario.controlador.ActivarDobleFactorController;
import com.inventario.controlador.Auditar;
import com.inventario.controlador.AuditoriaController;
import com.inventario.controlador.CambiarContrasenaController;
import com.inventario.controlador.CategoriasController;
import com.inventario.controlador.ConfiguracionInicialController;
import com.inventario.controlador.LoginController;
import com.inventario.controlador.MovimientosController;
import com.inventario.controlador.ParametrosController;
import com.inventario.controlador.ProductosController;
import com.inventario.controlador.ProveedoresController;
import com.inventario.controlador.SegundoFactorController;
import com.inventario.controlador.Sesiones;
import com.inventario.controlador.UsuariosController;
import com.inventario.dao.ArchivoRegistros;
import com.inventario.dao.ConfiguracionDAO;
import com.inventario.dao.ContrasenaIncorrectaException;
import com.inventario.dao.CopiasSeguridad;
import com.inventario.dao.Database;
import com.inventario.dao.DobleFactorDAO;
import com.inventario.dao.MigracionCanceladaException;
import com.inventario.dao.PrecioRedondeado;
import com.inventario.dao.UsuarioDAO;
import com.inventario.modelo.AccionAuditada;
import com.inventario.modelo.Usuario;
import com.inventario.util.CodigosRecuperacion;
import com.inventario.vista.ActivarDobleFactorView;
import com.inventario.vista.AuditoriaView;
import com.inventario.vista.CambiarContrasenaView;
import com.inventario.vista.CategoriasView;
import com.inventario.vista.CodigoView;
import com.inventario.vista.CodigosRecuperacionView;
import com.inventario.vista.ConfiguracionInicialView;
import com.inventario.vista.LoginView;
import com.inventario.vista.Mensajes;
import com.inventario.vista.MovimientosView;
import com.inventario.vista.ParametrosView;
import com.inventario.vista.VigilanteInactividad;
import com.inventario.vista.ProductosView;
import com.inventario.vista.ProveedoresView;
import com.inventario.util.Registro;
import com.inventario.util.RutasApp;
import com.inventario.vista.UsuariosView;
import java.io.File;
import java.io.IOException;
import java.nio.file.Path;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.util.List;
import java.util.logging.Level;
import java.util.logging.Logger;
import javafx.application.Application;
import javafx.animation.PauseTransition;
import javafx.application.Platform;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Scene;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.Tab;
import javafx.scene.control.TabPane;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.stage.FileChooser;
import javafx.stage.Screen;
import javafx.stage.Stage;
import javafx.util.Duration;

public class App extends Application {

    private static final Logger LOG = Logger.getLogger(App.class.getName());

    private Stage stage; // una sola ventana: se cambia su contenido (escena) según la etapa

    // Sesión: cada vez que se vuelve al login, el número cambia (ver Sesiones)
    private final Sesiones sesiones = new Sesiones();
    private VigilanteInactividad vigilante;
    private Usuario usuarioSesion;   // quien tiene la sesión abierta (null en el login)

    @Override
    public void start(Stage stage) {
        this.stage = stage;
        if (!prepararDatos()) {
            Platform.exit();
            return;
        }
        stage.setTitle("Gestor de inventario");

        // Primera vez: crear el administrador. Si no, iniciar sesión.
        if (new UsuarioDAO().necesitaConfiguracionInicial()) {
            mostrarConfiguracionInicial();
        } else {
            mostrarLogin();
        }
        stage.show();
    }

    // Ubica la base en la carpeta privada del usuario, arranca el registro de errores, trae la base
    // vieja si hace falta, hace la copia automática y recién después crea o migra las tablas.
    // Devuelve false si la app no puede seguir.
    private boolean prepararDatos() {
        Path carpeta = RutasApp.carpetaDatos();
        try {
            RutasApp.crearCarpetaPrivada(carpeta);
        } catch (IOException | RuntimeException e) {
            Mensajes.mostrar(Alert.AlertType.ERROR, "No se pudo crear la carpeta de datos " + carpeta + ": " + e.getMessage());
            return false;
        }
        Registro.iniciar(carpeta.resolve("logs"));
        Path base = carpeta.resolve("inventario.db");
        Database.configurar(base);

        // Si esto falla no se sigue: arrancar con una base vacía haría que la vieja no se copie nunca
        Path antigua = Path.of("inventario.db").toAbsolutePath();
        try {
            if (CopiasSeguridad.migrarSiHaceFalta(antigua, base)) {
                Mensajes.mostrar(Alert.AlertType.INFORMATION, "Los datos ahora se guardan en:\n" + base
                        + "\n\nSe copió la base que estaba en:\n" + antigua
                        + "\nSu contenido quedó sin cambios."
                        + "\n\nCuando compruebes que todo funciona bien, puedes borrarlo: tiene una copia"
                        + " de tus datos, incluidas las contraseñas de los usuarios (guardadas como hash).");
            }
        } catch (IOException | SQLException | RuntimeException e) {
            LOG.log(Level.SEVERE, "No se pudo copiar la base desde " + Registro.limpiar(antigua), e);
            Mensajes.mostrar(Alert.AlertType.ERROR, "No se pudo copiar la base de datos desde " + antigua
                    + ". La aplicación se cerrará para no empezar con una base vacía.");
            return false;
        }

        // Sin copia automática la app puede seguir, pero se avisa
        Path copias = carpeta.resolve("copias");
        boolean hayCopiaNueva = false;
        try {
            CopiasSeguridad.copiaAutomatica(base, copias);
            hayCopiaNueva = true;
        } catch (IOException | SQLException | RuntimeException e) {
            LOG.log(Level.WARNING, "No se pudo crear la copia automática", e);
            Mensajes.mostrar(Alert.AlertType.WARNING, "No se pudo crear la copia de seguridad automática. "
                    + "La aplicación seguirá funcionando; el detalle quedó en el registro de errores.");
        }

        // Si hay que pasar el precio a enteros, antes se guarda esta copia, que la rotación no
        // borra. Sin ella no se migra (aunque la copia automática de arriba haya salido bien).
        Path copiaAntesDePrecio = copias.resolve("antes-precio-enteros.db");
        List<PrecioRedondeado> redondeados;
        try {
            redondeados = Database.inicializar(copiaAntesDePrecio);
            RutasApp.soloDueno(base);
        } catch (MigracionCanceladaException e) {
            // El mensaje puede traer el nombre de un producto (lo escribió el usuario)
            LOG.severe("Migración del precio cancelada, la base no cambió: " + Registro.limpiar(e.getMessage()));
            Mensajes.mostrar(Alert.AlertType.ERROR, "No se pudieron convertir los precios a guaraníes enteros.\n\n"
                    + e.getMessage()
                    + "\n\nLos datos de la base no se modificaron:\n" + base
                    + "\n\nLas copias de seguridad están en:\n" + copias
                    + (hayCopiaNueva ? "" : "\n(La copia automática de hoy no se pudo crear; la más reciente es de antes.)")
                    + "\n\nHay que resolver el problema antes de volver a abrir la aplicación."
                    + " La aplicación se cerrará.");
            return false;
        } catch (IOException | RuntimeException e) {
            LOG.log(Level.SEVERE, "No se pudo preparar la base de datos", e);
            Mensajes.mostrar(Alert.AlertType.ERROR,
                    "No se pudo abrir la base de datos. El detalle quedó en el registro de errores.");
            return false;
        }

        if (!redondeados.isEmpty()) {
            for (PrecioRedondeado r : redondeados) {
                LOG.warning("Precio redondeado al pasar a guaraníes enteros: " + Registro.limpiar(r.descripcion()));
            }
            Mensajes.mostrar(Alert.AlertType.INFORMATION, avisoPreciosRedondeados(redondeados));
        }

        archivarRegistros(carpeta.resolve("archivo"));
        return true;
    }

    // Rotación (paso 5): auditoría y accesos de periodos cerrados pasan a archivo/.
    // Si falla no se borra nada de la base y la app sigue; se reintenta al próximo inicio.
    private static void archivarRegistros(Path carpetaArchivo) {
        try {
            for (ArchivoRegistros.Resultado r : ArchivoRegistros.archivar(
                    carpetaArchivo, new ConfiguracionDAO().leer().rotacion(), LocalDateTime.now())) {
                LOG.info("Archivados " + r.filas() + " registros de " + r.tabla() + " en "
                        + r.archivo().getFileName() + " (SHA-256 " + r.sha256() + ")");
            }
        } catch (IOException | RuntimeException e) {
            LOG.log(Level.WARNING, "No se pudieron archivar los registros", e);
            Mensajes.mostrar(Alert.AlertType.WARNING, "No se pudieron archivar los registros viejos de "
                    + "auditoría y de accesos. No se borró nada de la base; se volverá a intentar la próxima "
                    + "vez que se abra la aplicación. El detalle quedó en el registro de errores.");
        }
    }

    // Lista para el aviso. Con muchos productos el diálogo no entraría en pantalla: se muestran
    // los primeros y el resto queda en el registro (que tiene la lista completa).
    private static String avisoPreciosRedondeados(List<PrecioRedondeado> redondeados) {
        final int maximo = 20;
        StringBuilder texto = new StringBuilder("Los precios ahora se guardan en guaraníes enteros, sin decimales.\n"
                + "Estos productos tenían decimales y se redondearon (de ,50 para arriba se sube):\n");
        for (int i = 0; i < Math.min(maximo, redondeados.size()); i++) {
            texto.append("\n- ").append(redondeados.get(i).descripcion());
        }
        if (redondeados.size() > maximo) {
            texto.append("\n\n... y ").append(redondeados.size() - maximo)
                    .append(" más. La lista completa quedó en el registro de la aplicación.");
        }
        texto.append("\n\nRevisa esos precios en la pestaña Productos.");
        return texto.toString();
    }

    // Solo ADMIN: guarda una copia de la base donde elija (por ejemplo, un pendrive)
    private void guardarCopiaDeSeguridad(Usuario usuario) {
        // Defensa en profundidad: el botón solo existe para quien puede, pero se vuelve a comprobar
        if (!usuario.puedeHacerCopiasDeSeguridad()) {
            Mensajes.mostrar(Alert.AlertType.WARNING, "No tienes permiso para hacer copias de seguridad.");
            return;
        }
        int sesion = sesiones.actual();
        FileChooser selector = new FileChooser();
        selector.setTitle("Guardar copia de seguridad");
        selector.setInitialFileName("inventario-copia-" + LocalDateTime.now().format(CopiasSeguridad.SELLO) + ".db");
        selector.getExtensionFilters().add(new FileChooser.ExtensionFilter("Base de datos SQLite (*.db)", "*.db"));
        File elegido = selector.showSaveDialog(stage);
        // El diálogo de archivos es del sistema y el cierre por inactividad no puede cerrarlo:
        // si la sesión terminó mientras estaba abierto, no se guarda nada
        if (elegido == null || !sesiones.sigue(sesion)) {
            return;
        }

        Path destino = elegido.toPath().toAbsolutePath().normalize();
        if (destino.equals(Database.getArchivo().normalize())) {
            Mensajes.mostrar(Alert.AlertType.WARNING, "Ese es el archivo de la base en uso. Elige otro lugar o nombre.");
            return;
        }
        try {
            CopiasSeguridad.copiar(Database.getArchivo(), destino);
            LOG.info("Copia de seguridad manual guardada en " + Registro.limpiar(destino));
            Auditar.accion(usuario, AccionAuditada.COPIA_SEGURIDAD_MANUAL, "archivo: " + destino);
            Mensajes.mostrar(Alert.AlertType.INFORMATION, "Copia guardada en:\n" + destino);
        } catch (IOException | SQLException | RuntimeException e) {
            LOG.log(Level.SEVERE, "No se pudo guardar la copia manual en " + Registro.limpiar(destino), e);
            Mensajes.mostrar(Alert.AlertType.ERROR,
                    "No se pudo guardar la copia. El detalle quedó en el registro de errores.");
        }
    }

    private void mostrarConfiguracionInicial() {
        ConfiguracionInicialView vista = new ConfiguracionInicialView();
        new ConfiguracionInicialController(vista, admin -> {
            empezarSesion(admin);
            continuarSesion(admin);   // como es ADMIN, primero activa el doble factor
        });
        stage.setScene(new Scene(vista, 380, 520));
    }

    private void mostrarLogin() {
        mostrarLogin(null);
    }

    private void mostrarLogin(String aviso) {
        terminarSesion();
        LoginView vista = new LoginView();
        if (aviso != null) {
            vista.setAviso(aviso);
        }
        new LoginController(vista, this::alIniciarSesion, this::mostrarCodigo);
        stage.setScene(new Scene(vista, 340, 260));
        stage.setTitle("Gestor de inventario");
        stage.sizeToScene();
        stage.centerOnScreen();
    }

    // Desde que alguien entra (incluida la pantalla de cambio obligatorio) hasta que vuelve al login
    private void empezarSesion(Usuario usuario) {
        usuarioSesion = usuario;
        int minutos = new ConfiguracionDAO().leer().minutosInactividad();
        vigilante = new VigilanteInactividad(stage, Duration.minutes(minutos),
                () -> cerrarSesion(AccionAuditada.SESION_EXPIRADA,
                        "La sesión se cerró por inactividad. Vuelve a iniciar sesión."));
        vigilante.iniciar();
    }

    // Cierra la sesión dejándolo en la auditoría (a mano o por inactividad) y vuelve al login
    private void cerrarSesion(AccionAuditada motivo, String aviso) {
        if (usuarioSesion != null) {
            Auditar.accion(usuarioSesion, motivo, null);
            usuarioSesion = null;
        }
        mostrarLogin(aviso);
    }

    private void terminarSesion() {
        if (vigilante != null) {
            vigilante.detener();
            vigilante = null;
        }
        sesiones.terminar();
    }

    // Envuelve una acción para que solo se ejecute si sigue la misma sesión
    private Runnable soloEnEstaSesion(Runnable accion) {
        return sesiones.soloEnEsta(accion);
    }

    // Demasiadas contraseñas equivocadas con la sesión abierta: la cuenta quedó bloqueada
    private Runnable alBloquearse() {
        return soloEnEstaSesion(() -> cerrarSesion(AccionAuditada.SESION_CERRADA,
                ContrasenaIncorrectaException.MENSAJE_BLOQUEO));
    }

    private void alIniciarSesion(Usuario usuario) {
        empezarSesion(usuario);
        continuarSesion(usuario);
    }

    // Lo que falta antes de la ventana principal, en orden: cambiar la contraseña que eligió un
    // administrador y, si es ADMIN sin doble factor, activarlo (paso 6, obligatorio)
    private void continuarSesion(Usuario usuario) {
        continuarSesion(usuario, true);
    }

    // avisarPocosCodigos: false si ya se avisó cuántos códigos quedan (entró con uno de recuperación)
    private void continuarSesion(Usuario usuario, boolean avisarPocosCodigos) {
        if (new UsuarioDAO().debeCambiarContrasena(usuario.getId())) {
            mostrarCambioContrasena(usuario, true);
            return;
        }
        DobleFactorDAO dobleFactor = new DobleFactorDAO();
        if (usuario.debeUsarDobleFactor()) {
            if (!dobleFactor.estaActivado(usuario.getId())) {
                mostrarActivacionDobleFactor(usuario, true);
                return;
            }
            int restantes = dobleFactor.codigosSinUsar(usuario.getId());
            if (avisarPocosCodigos && restantes <= 2) {
                // Si la sesión se cierra por inactividad con el aviso abierto, no se abre la
                // ventana principal al cerrarlo (revisión del paso 6)
                sesiones.despuesDe(() -> Mensajes.mostrar(Alert.AlertType.WARNING, "Te quedan " + restantes
                        + " códigos de recuperación. Usa \"Doble factor\" en la barra superior para "
                        + "configurarlo de nuevo y obtener códigos nuevos."),
                        () -> mostrarVentanaPrincipal(usuario));
                return;
            }
        }
        mostrarVentanaPrincipal(usuario);
    }

    // Segundo paso del inicio de sesión (paso 6). Si en 2 minutos no se escribe el código, se
    // vuelve al login (aprobado con el auditor): todavía no hay sesión, así que el vigilante de
    // inactividad no corre.
    private void mostrarCodigo(Usuario usuario) {
        CodigoView vista = new CodigoView(usuario.getUsername());
        Scene escena = new Scene(vista, 380, 320);
        PauseTransition limite = new PauseTransition(Duration.minutes(2));
        new SegundoFactorController(vista, usuario, resultado -> {
            limite.stop();
            Usuario entro = resultado.usuario();
            if (!resultado.conRecuperacion()) {
                alIniciarSesion(entro);
                return;
            }
            // La sesión (y su cierre por inactividad) empieza antes del aviso: si nadie lo atiende,
            // se cierra la sesión y al cerrarse el aviso no se abre nada. Este aviso ya dice cuántos
            // códigos quedan, así que después no se repite el de "Te quedan N".
            sesiones.iniciarConAviso(() -> empezarSesion(entro),
                    () -> Mensajes.mostrar(Alert.AlertType.INFORMATION, "Entraste con un código de recuperación; "
                            + "ese código ya no sirve. Te quedan " + resultado.restantes() + ".\n\n"
                            + "Si perdiste el teléfono, usa \"Doble factor\" en la barra superior para configurarlo "
                            + "en otro teléfono. Eso también te da códigos nuevos."),
                    () -> continuarSesion(entro, false));
        }, () -> {
            limite.stop();
            mostrarLogin();
        });
        limite.setOnFinished(e -> {
            if (stage.getScene() == escena) {
                mostrarLogin("Pasaron 2 minutos sin escribir el código. Vuelve a iniciar sesión.");
            }
        });
        stage.setScene(escena);
        stage.sizeToScene();
        stage.centerOnScreen();
        limite.play();
    }

    // Activar el doble factor (obligatorio para un ADMIN que no lo tiene) o configurarlo de nuevo
    // desde la barra (voluntario: por ejemplo, con un teléfono nuevo)
    private void mostrarActivacionDobleFactor(Usuario usuario, boolean obligatorio) {
        Scene anterior = stage.getScene();
        Runnable despues = soloEnEstaSesion(obligatorio ? () -> continuarSesion(usuario) : () -> volverA(anterior));
        Runnable alCancelar = soloEnEstaSesion(obligatorio
                ? () -> cerrarSesion(AccionAuditada.SESION_CERRADA, null)
                : () -> volverA(anterior));

        ActivarDobleFactorView vista = new ActivarDobleFactorView();
        new ActivarDobleFactorController(vista, usuario, obligatorio,
                codigos -> mostrarCodigosRecuperacion(codigos, despues), alCancelar, alBloquearse());
        // Con el QR la pantalla es alta. La ventana nace con el alto que entra en la pantalla (en
        // una de 1366x768 no entran 760 px: el gestor de ventanas la achicaba al abrirse un aviso,
        // prueba manual 2026-12-18) y lo que no entra se desplaza.
        ScrollPane desplazable = new ScrollPane(vista);
        desplazable.setFitToWidth(true);
        double altoDisponible = Screen.getPrimary().getVisualBounds().getHeight() - MARGEN_BARRA_TITULO;
        stage.setScene(new Scene(desplazable, 580, Math.min(ALTO_ACTIVACION, altoDisponible)));
        stage.sizeToScene();
        stage.centerOnScreen();
    }

    private static final double ALTO_ACTIVACION = 800;
    private static final double MARGEN_BARRA_TITULO = 40;   // la barra de título de la ventana

    // Los códigos de recuperación, una sola vez
    private void mostrarCodigosRecuperacion(List<String> codigos, Runnable despues) {
        CodigosRecuperacionView vista = new CodigosRecuperacionView(
                codigos.stream().map(CodigosRecuperacion::conGuiones).toList());
        vista.setOnContinuar(despues);
        stage.setScene(new Scene(vista, 500, 560));
        stage.sizeToScene();
        stage.centerOnScreen();
    }

    private void mostrarCambioContrasena(Usuario usuario, boolean obligatorio) {
        Scene anterior = stage.getScene();   // en modo voluntario, se vuelve exactamente a donde estaba
        Runnable alTerminar = soloEnEstaSesion(
                obligatorio ? () -> continuarSesion(usuario) : () -> volverA(anterior));
        Runnable alCancelar = soloEnEstaSesion(obligatorio
                ? () -> cerrarSesion(AccionAuditada.SESION_CERRADA, null)
                : () -> volverA(anterior));

        CambiarContrasenaView vista = new CambiarContrasenaView();
        new CambiarContrasenaController(vista, usuario, obligatorio, alTerminar, alCancelar, alBloquearse());
        stage.setScene(new Scene(vista, 480, 500));
        stage.sizeToScene();
        stage.centerOnScreen();
    }

    private void volverA(Scene escena) {
        stage.setScene(escena);
        stage.sizeToScene();
        stage.centerOnScreen();
    }

    // Se ejecuta cuando alguien inicia sesión o termina de crear el administrador
    private void mostrarVentanaPrincipal(Usuario usuario) {
        TabPane pestanas = new TabPane();

        // Categorías y Proveedores: solo quien puede editar el catálogo.
        // Para el resto ni siquiera se crean, así que no hay forma de llegar a ellas.
        if (usuario.puedeEditarCatalogo()) {
            CategoriasView categoriasView = new CategoriasView();
            ProveedoresView proveedoresView = new ProveedoresView();
            new CategoriasController(categoriasView, usuario);
            new ProveedoresController(proveedoresView, usuario);

            Tab tabCategorias = new Tab("Categorías", categoriasView);
            Tab tabProveedores = new Tab("Proveedores", proveedoresView);
            tabCategorias.setClosable(false);
            tabProveedores.setClosable(false);
            pestanas.getTabs().addAll(tabCategorias, tabProveedores);
        }

        // Productos y Movimientos: todos
        ProductosView productosView = new ProductosView();
        MovimientosView movimientosView = new MovimientosView();
        ProductosController productosController = new ProductosController(productosView, usuario, sesiones);
        MovimientosController movimientosController = new MovimientosController(movimientosView, usuario, sesiones);

        Tab tabProductos = new Tab("Productos", productosView);
        Tab tabMovimientos = new Tab("Movimientos", movimientosView);
        tabProductos.setClosable(false);
        tabMovimientos.setClosable(false);
        pestanas.getTabs().addAll(tabProductos, tabMovimientos);
        recargarAlEntrar(tabProductos, productosController::recargar);
        recargarAlEntrar(tabMovimientos, movimientosController::alEntrar);

        // Usuarios: solo quien puede gestionarlos. Para el resto, la pestaña ni siquiera existe.
        if (usuario.puedeGestionarUsuarios()) {
            UsuariosView usuariosView = new UsuariosView();
            UsuariosController usuariosController = new UsuariosController(usuariosView, usuario);
            Tab tabUsuarios = new Tab("Usuarios", usuariosView);
            tabUsuarios.setClosable(false);
            pestanas.getTabs().add(tabUsuarios);
            recargarAlEntrar(tabUsuarios, usuariosController::recargar);
        }

        // Parámetros: solo quien puede cambiarlos. Para el resto, la pestaña ni siquiera existe.
        if (usuario.puedeCambiarParametros()) {
            ParametrosView parametrosView = new ParametrosView();
            ParametrosController parametrosController = new ParametrosController(parametrosView, usuario);
            Tab tabParametros = new Tab("Parámetros", parametrosView);
            tabParametros.setClosable(false);
            pestanas.getTabs().add(tabParametros);
            recargarAlEntrar(tabParametros, parametrosController::recargar);
        }

        // Auditoría: solo quien puede verla. Para el resto, la pestaña ni siquiera existe.
        if (usuario.puedeVerAuditoria()) {
            AuditoriaView auditoriaView = new AuditoriaView();
            AuditoriaController auditoriaController = new AuditoriaController(auditoriaView, usuario);
            Tab tabAuditoria = new Tab("Auditoría", auditoriaView);
            tabAuditoria.setClosable(false);
            pestanas.getTabs().add(tabAuditoria);
            recargarAlEntrar(tabAuditoria, auditoriaController::recargar);
        }

        BorderPane raiz = new BorderPane(pestanas);   // las pestañas en el centro
        raiz.setTop(crearBarraSesion(usuario));       // la barra arriba
        stage.setScene(new Scene(raiz, 820, 520));
        stage.setTitle("Gestor de inventario");
        stage.sizeToScene();   // la ventana toma el tamaño de la nueva escena
        stage.centerOnScreen();
    }

    // Barra superior: quién está trabajando y las acciones de la sesión
    private HBox crearBarraSesion(Usuario usuario) {
        Label lblSesion = new Label("Sesión: " + usuario.getUsername() + " (" + usuario.getRol() + ")");
        Region espacio = new Region();
        HBox.setHgrow(espacio, Priority.ALWAYS);   // empuja los botones hacia la derecha

        Button btnCambiar = new Button("Cambiar mi contraseña");
        btnCambiar.setOnAction(e -> mostrarCambioContrasena(usuario, false));

        Button btnCerrar = new Button("Cerrar sesión");
        btnCerrar.setOnAction(e -> {
            if (Mensajes.confirmar("¿Cerrar la sesión de \"" + usuario.getUsername() + "\"?")) {
                cerrarSesion(AccionAuditada.SESION_CERRADA, null);
            }
        });

        HBox barra = new HBox(10, lblSesion, espacio);
        if (usuario.puedeHacerCopiasDeSeguridad()) {
            Button btnCopia = new Button("Copia de seguridad");
            btnCopia.setOnAction(e -> guardarCopiaDeSeguridad(usuario));
            barra.getChildren().add(btnCopia);
        }
        if (usuario.debeUsarDobleFactor()) {
            Button btnDobleFactor = new Button("Doble factor");
            btnDobleFactor.setOnAction(e -> mostrarActivacionDobleFactor(usuario, false));
            barra.getChildren().add(btnDobleFactor);
        }
        barra.getChildren().addAll(btnCambiar, btnCerrar);
        barra.setAlignment(Pos.CENTER_LEFT);
        barra.setPadding(new Insets(8, 15, 8, 15));
        barra.setStyle("-fx-border-color: #d0d0d0; -fx-border-width: 0 0 1 0;");   // línea debajo
        return barra;
    }

    // Al entrar a una pestaña, se recargan sus datos por si cambiaron en otra
    private void recargarAlEntrar(Tab tab, Runnable recarga) {
        tab.setOnSelectionChanged(e -> {
            if (tab.isSelected()) {
                recarga.run();
            }
        });
    }

    public static void main(String[] args) {
        launch(args);
    }
}
