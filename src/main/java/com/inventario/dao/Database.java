package com.inventario.dao;

import com.inventario.modelo.Producto;
import com.inventario.util.Moneda;
import com.inventario.util.RutasApp;
import com.inventario.util.Validaciones;
import java.io.IOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.logging.Level;
import java.util.logging.Logger;

public class Database{
    private static final Logger LOG = Logger.getLogger(Database.class.getName());

    // SQLite no sobrescribe lo que borra o reemplaza: los bytes viejos (por ejemplo, hashes de
    // contraseñas anteriores) quedan en el archivo hasta que se reutiliza ese espacio.
    // secure_delete los sobrescribe con ceros. Se configura por conexión, como foreign_keys.
    private static final String OPCIONES = "?foreign_keys=on&secure_delete=on";

    private static Path archivo;
    private static String url;

    // Se llama una vez al iniciar, antes de cualquier consulta (ver App). Las pruebas pueden
    // apuntarla a una base temporal.
    public static void configurar(Path archivoBase){
        archivo = archivoBase.toAbsolutePath();
        url = "jdbc:sqlite:" + archivo + OPCIONES;
    }

    public static Path getArchivo(){
        if (archivo == null){
            throw new IllegalStateException("La base de datos no está configurada.");
        }
        return archivo;
    }

    public static Connection getConnection() throws SQLException{
        if (url == null){
            throw new IllegalStateException("La base de datos no está configurada.");
        }
        return abrir(url);
    }

    // Toda conexión de la app se abre aquí (también la de CopiasSeguridad)
    static Connection abrir(String url) throws SQLException {
        return proteger(DriverManager.getConnection(url));
    }

    // trusted_schema=OFF: una vista, un trigger o un CHECK de una base preparada por otro no puede usar
    // funciones ni tablas virtuales peligrosas. Lo recomienda https://sqlite.org/security.html. Es una
    // defensa adicional: no corrige las fallas de SQLite. Si el PRAGMA falla, la conexión se cierra.
    static Connection proteger(Connection conn) throws SQLException {
        try (Statement st = conn.createStatement()) {
            st.execute("PRAGMA trusted_schema=OFF");
            return conn;
        } catch (SQLException | RuntimeException e) {
            try {
                conn.close();
            } catch (SQLException errorAlCerrar) {
                e.addSuppressed(errorAlCerrar);
            }
            throw e;
        }
    }

    // Esquema actual de productos. Lo usan la creación y la migración del precio (que arma una
    // tabla con otro nombre). El precio va en guaraníes enteros: el typeof impide que entre un
    // decimal, porque SQLite guardaría 12.5 tal cual aunque la columna sea INTEGER.
    private static String tablaProductos(String nombre, boolean siNoExiste){
        return "CREATE TABLE " + (siNoExiste ? "IF NOT EXISTS " : "") + nombre + """
             (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                nombre TEXT NOT NULL,
                precio INTEGER NOT NULL CHECK (typeof(precio) = 'integer' AND precio >= 0),
                stock_actual INTEGER NOT NULL DEFAULT 0,
                stock_minimo INTEGER NOT NULL DEFAULT 5,
                categoria_id INTEGER NOT NULL,
                proveedor_id INTEGER,
                FOREIGN KEY (categoria_id) REFERENCES categorias(id),
                FOREIGN KEY (proveedor_id) REFERENCES proveedores(id)
            )
            """;
    }

    // Crea las tablas que falten y migra las viejas. Devuelve los precios que se redondearon al
    // pasar el precio a enteros (vacía si no hubo migración o ningún precio tenía decimales).
    // Si hay que migrar el precio, antes guarda una copia en copiaAntesDeMigrarPrecio (si ya existe,
    // no la pisa: es la de un intento anterior, con los precios originales).
    // Lanza MigracionCanceladaException, con los datos sin cambios, si no se puede hacer esa copia o
    // un precio no se puede convertir.
    public static List<PrecioRedondeado> inicializar(Path copiaAntesDeMigrarPrecio){
        return inicializar(copiaAntesDeMigrarPrecio, () -> { });
    }

    // Las pruebas pasan en despuesDeBorrarTablaVieja algo que falle, para comprobar el rollback
    // cuando la migración ya escribió (con la tabla vieja borrada y la nueva sin renombrar).
    static List<PrecioRedondeado> inicializar(Path copiaAntesDeMigrarPrecio, Runnable despuesDeBorrarTablaVieja){
        List<String> tablas = List.of(
        """
            CREATE TABLE IF NOT EXISTS usuarios (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                username TEXT NOT NULL UNIQUE,
                password_hash TEXT NOT NULL,
                rol TEXT NOT NULL CHECK (rol IN ('ADMIN', 'VENDEDOR')),
                activo INTEGER NOT NULL DEFAULT 1 CHECK (activo IN (0, 1)),
                intentos_fallidos INTEGER NOT NULL DEFAULT 0 CHECK (intentos_fallidos >= 0),
                bloqueado_hasta TEXT,
                debe_cambiar_contrasena INTEGER NOT NULL DEFAULT 0 CHECK (debe_cambiar_contrasena IN (0, 1))
            )
            """,
            """
            CREATE TABLE IF NOT EXISTS categorias (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                nombre TEXT NOT NULL UNIQUE,
                nombre_normalizado TEXT
            )
            """,
            """
            CREATE TABLE IF NOT EXISTS proveedores (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                nombre TEXT NOT NULL,
                telefono TEXT,
                nombre_normalizado TEXT
            )
            """,
            tablaProductos("productos", true),
            """
            CREATE TABLE IF NOT EXISTS movimientos (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                producto_id INTEGER NOT NULL,
                usuario_id INTEGER NOT NULL,
                tipo TEXT NOT NULL CHECK (tipo IN ('ENTRADA', 'SALIDA', 'AJUSTE')),
                cantidad INTEGER NOT NULL,
                fecha TEXT NOT NULL DEFAULT (datetime('now', 'localtime')),
                descripcion TEXT,
                stock_anterior INTEGER,
                stock_resultante INTEGER,
                FOREIGN KEY (producto_id) REFERENCES productos(id),
                FOREIGN KEY (usuario_id) REFERENCES usuarios(id)
            )
            """,
            """
            CREATE TABLE IF NOT EXISTS registro_accesos(
            """ + COLUMNAS_REGISTRO_ACCESOS + ")",
            // Paso 6: códigos de recuperación del doble factor. El prefijo (4 caracteres) va en
            // claro solo para encontrar la fila; el código entero se guarda con BCrypt.
            // usado_el: fecha de uso (NULL = sin usar); no se borran al usarse.
            """
            CREATE TABLE IF NOT EXISTS codigos_recuperacion (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                usuario_id INTEGER NOT NULL,
                prefijo TEXT NOT NULL,
                hash TEXT NOT NULL,
                usado_el TEXT,
                UNIQUE (usuario_id, prefijo),
                FOREIGN KEY (usuario_id) REFERENCES usuarios(id)
            )
            """,
            // Paso 4 (Seguridad I): parámetros de seguridad. Una sola fila (id = 1); los CHECK
            // repiten los rangos de Parametros para que tampoco se puedan romper editando la base.
            """
            CREATE TABLE IF NOT EXISTS configuracion (
                id INTEGER PRIMARY KEY CHECK (id = 1),
                largo_minimo INTEGER NOT NULL DEFAULT 15 CHECK (largo_minimo BETWEEN 8 AND 64),
                exigir_mayuscula INTEGER NOT NULL DEFAULT 0 CHECK (exigir_mayuscula IN (0, 1)),
                exigir_minuscula INTEGER NOT NULL DEFAULT 0 CHECK (exigir_minuscula IN (0, 1)),
                exigir_numero INTEGER NOT NULL DEFAULT 0 CHECK (exigir_numero IN (0, 1)),
                exigir_simbolo INTEGER NOT NULL DEFAULT 0 CHECK (exigir_simbolo IN (0, 1)),
                minutos_inactividad INTEGER NOT NULL DEFAULT 15 CHECK (minutos_inactividad BETWEEN 1 AND 120)
            )
            """,
            "INSERT OR IGNORE INTO configuracion (id) VALUES (1)",
            // Paso 5 (Seguridad II): auditoría. Sin CHECK en accion, para que el paso 6 pueda
            // agregar acciones sin reconstruir la tabla (los valores válidos: AccionAuditada).
            // AUTOINCREMENT: los ids nunca se reutilizan, así el archivado borra por id sin riesgo.
            """
            CREATE TABLE IF NOT EXISTS auditoria (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                fecha TEXT NOT NULL DEFAULT (datetime('now', 'localtime')),
                usuario_id INTEGER,
                accion TEXT NOT NULL,
                entidad TEXT,
                entidad_id INTEGER,
                entidad_nombre TEXT,
                valor_anterior TEXT,
                valor_nuevo TEXT,
                FOREIGN KEY (usuario_id) REFERENCES usuarios(id)
            )
            """,
            // La auditoría no se modifica nunca
            """
            CREATE TRIGGER IF NOT EXISTS auditoria_sin_update BEFORE UPDATE ON auditoria
            BEGIN
                SELECT RAISE(ABORT, 'La auditoría no se puede modificar.');
            END
            """,
            // Y solo se borra al archivarla: ArchivoRegistros pone esta fila dentro de su
            // transacción y la quita antes del commit. No frena a quien edite el archivo por fuera
            // (puede borrar el trigger), pero sí a un error de la propia aplicación.
            "CREATE TABLE IF NOT EXISTS archivado_en_curso (id INTEGER PRIMARY KEY CHECK (id = 1))",
            """
            CREATE TRIGGER IF NOT EXISTS auditoria_sin_delete BEFORE DELETE ON auditoria
            WHEN NOT EXISTS (SELECT 1 FROM archivado_en_curso)
            BEGIN
                SELECT RAISE(ABORT, 'La auditoría solo se borra al archivarla.');
            END
            """,
            // Si la app se cortó a mitad de un archivado, SQLite deshizo la transacción entera
            // (fila incluida); esto es solo una defensa
            "DELETE FROM archivado_en_curso"
        );

        try (Connection conn = getConnection();
            Statement stmt = conn.createStatement()){
            for (String sql : tablas){
                stmt.execute(sql);
            }

            agregarColumnaSiFalta(conn, "movimientos", "stock_anterior", "INTEGER");
            agregarColumnaSiFalta(conn, "movimientos", "stock_resultante", "INTEGER");

            // Login: estado de la cuenta y bloqueo temporal tras intentos fallidos
            agregarColumnaSiFalta(conn, "usuarios", "activo",
                    "INTEGER NOT NULL DEFAULT 1 CHECK (activo IN (0, 1))");
            agregarColumnaSiFalta(conn, "usuarios", "intentos_fallidos",
                    "INTEGER NOT NULL DEFAULT 0 CHECK (intentos_fallidos >= 0)");
            agregarColumnaSiFalta(conn, "usuarios", "bloqueado_hasta", "TEXT");
            // Fallos seguidos (NIST SP 800-63B-4 §3.2.2, máximo 100): no vuelve a 0 al bloquear,
            // solo al entrar bien o al desbloquear la cuenta (ver UsuarioDAO.registrarFallo)
            agregarColumnaSiFalta(conn, "usuarios", "fallos_seguidos",
                    "INTEGER NOT NULL DEFAULT 0 CHECK (fallos_seguidos >= 0)");
            agregarColumnaSiFalta(conn, "usuarios", "debe_cambiar_contrasena",
                    "INTEGER NOT NULL DEFAULT 0 CHECK (debe_cambiar_contrasena IN (0, 1))");
            // Paso 4: fecha de vencimiento de la cuenta (AAAA-MM-DD; NULL = no vence).
            // date(x) IS x solo se cumple con una fecha válida escrita en ese formato. Con "=" no
            // serviría: date('31/12/2027') da NULL, y un CHECK que da NULL se considera cumplido.
            agregarColumnaSiFalta(conn, "usuarios", "vence_el",
                    "TEXT CHECK (vence_el IS NULL OR vence_el IS date(vence_el))");
            // Paso 5: cada cuánto se archivan auditoria y registro_accesos
            agregarColumnaSiFalta(conn, "configuracion", "rotacion",
                    "TEXT NOT NULL DEFAULT 'MENSUAL' CHECK (rotacion IN ('DIARIA', 'SEMANAL', 'MENSUAL'))");
            // Paso 5: nombre del registro en el momento del evento (para bases creadas antes)
            agregarColumnaSiFalta(conn, "auditoria", "entidad_nombre", "TEXT");
            // Paso 6: doble factor. La clave TOTP va sin cifrar (decidido con el auditor): NIST
            // SP 800-63B-4 §3.1.5.2 pide proteger la clave con control de acceso (la base tiene
            // permisos 600) y RFC 6238 §5.1 solo recomienda cifrarla con hardware resistente a la
            // manipulación, que una app de escritorio no tiene. Cifrarla con una clave guardada
            // en la misma PC no protegería nada (por lo mismo se descartó SQLCipher).
            agregarColumnaSiFalta(conn, "usuarios", "totp_clave",
                    "BLOB CHECK (totp_clave IS NULL OR length(totp_clave) = 20)");
            // Último intervalo de 30 s aceptado: RFC 6238 §5.2, un código no vale dos veces
            agregarColumnaSiFalta(conn, "usuarios", "totp_ultimo_paso", "INTEGER");
            ampliarResultadosDeAcceso(conn);

            List<PrecioRedondeado> redondeados =
                    migrarPrecioAEnteros(conn, copiaAntesDeMigrarPrecio, despuesDeBorrarTablaVieja);

            stmt.execute("DROP INDEX IF EXISTS idx_proveedores_nombre");
            migrarNombreNormalizado(conn, "categorias");
            migrarNombreNormalizado(conn, "proveedores");
            stmt.execute("""
                INSERT OR IGNORE INTO usuarios (id, username, password_hash, rol)
                VALUES (1, 'admin', 'provisorio', 'ADMIN')
                """);

            // Registros de antes del cambio: si el usuario no existía, lo escrito pudo ser una
            // contraseña en el campo equivocado. Se borra; si ya no queda ninguno, no hace nada.
            try (PreparedStatement ps = conn.prepareStatement("""
                    UPDATE registro_accesos SET usuario_intentado = ?
                    WHERE usuario_id IS NULL AND usuario_intentado <> ?
                    """)) {
                ps.setString(1, RegistroAccesoDAO.USUARIO_DESCONOCIDO);
                ps.setString(2, RegistroAccesoDAO.USUARIO_DESCONOCIDO);
                ps.executeUpdate();
            }
            LOG.info("Base de datos lista: " + archivo);
            return redondeados;
        }catch(SQLException e){
            throw new RuntimeException("Error al crear las tablas", e);
        }
    }

    // Columnas de registro_accesos (paso 6: se agrega CODIGO_INCORRECTO al CHECK). Los valores
    // del CHECK son los de modelo/ResultadoAcceso (RegistroAccesoTest prueba que coincidan).
    private static final String COLUMNAS_REGISTRO_ACCESOS = """
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                fecha TEXT NOT NULL DEFAULT (datetime('now','localtime')),
                usuario_intentado TEXT NOT NULL,
                usuario_id INTEGER,
                resultado TEXT NOT NULL CHECK (resultado IN ('CORRECTO', 'CONTRASENA_INCORRECTA',
                    'BLOQUEO_ACTIVADO', 'CUENTA_BLOQUEADA', 'CUENTA_INACTIVA', 'USUARIO_INEXISTENTE',
                    'CODIGO_INCORRECTO')),
                FOREIGN KEY (usuario_id) REFERENCES usuarios(id)
            """;

    // Paso 6: SQLite no puede cambiar un CHECK, así que registro_accesos se rehace siguiendo
    // sqlite.org/lang_altertable.html, sección 7, en una transacción: tabla nueva (sin IF NOT
    // EXISTS), copia con las columnas nombradas, borrar, renombrar y restaurar el contador de ids
    // (los archivos de archivo/ tienen los ids viejos: no deben repetirse). Ninguna tabla apunta
    // a registro_accesos, así que foreign_keys puede seguir activo. Si algo falla, rollback (la
    // tabla queda como estaba) y la excepción sigue hasta App.prepararDatos, que cierra la app
    // como con cualquier otro fallo al preparar la base: abierta, cada código equivocado violaría
    // el CHECK viejo y el segundo paso del login fallaría.
    private static void ampliarResultadosDeAcceso(Connection conn) throws SQLException {
        try (Statement st = conn.createStatement();
             ResultSet rs = st.executeQuery(
                     "SELECT sql FROM sqlite_master WHERE type = 'table' AND name = 'registro_accesos'")) {
            if (!rs.next() || rs.getString(1).contains("'CODIGO_INCORRECTO'")) {
                return;   // ya tiene el valor nuevo
            }
        }
        conn.setAutoCommit(false);
        boolean transaccionCerrada = true;
        try {
            Long contador = contadorDeIds(conn, "registro_accesos");
            try (Statement st = conn.createStatement()) {
                st.execute("CREATE TABLE registro_accesos_nueva (" + COLUMNAS_REGISTRO_ACCESOS + ")");
                st.execute("""
                    INSERT INTO registro_accesos_nueva (id, fecha, usuario_intentado, usuario_id, resultado)
                    SELECT id, fecha, usuario_intentado, usuario_id, resultado FROM registro_accesos
                    """);
                st.execute("DROP TABLE registro_accesos");
                st.execute("ALTER TABLE registro_accesos_nueva RENAME TO registro_accesos");
            }
            restaurarContadorDeIds(conn, "registro_accesos", contador);
            conn.commit();
            LOG.info("registro_accesos acepta ahora el resultado CODIGO_INCORRECTO.");
        } catch (SQLException | RuntimeException e) {
            try {
                conn.rollback();
            } catch (SQLException errorRollback) {
                e.addSuppressed(errorRollback);
                transaccionCerrada = false;   // sin setAutoCommit(true): haría COMMIT de lo pendiente
            }
            throw e;
        } finally {
            if (transaccionCerrada) {
                conn.setAutoCommit(true);
            }
        }
    }

    // Paso 3 (Calidad II): productos.precio pasa de REAL a INTEGER (guaraníes sin céntimos).
    // SQLite no puede cambiar el tipo de una columna, así que se rehace la tabla siguiendo el
    // procedimiento oficial (sqlite.org/lang_altertable.html, sección 7): foreign_keys apagado,
    // tabla nueva, copia, borrar la vieja, renombrar, foreign_key_check, todo en una transacción.
    private static List<PrecioRedondeado> migrarPrecioAEnteros(Connection conn, Path copiaPrevia,
            Runnable despuesDeBorrarTablaVieja) throws SQLException {
        if (!precioEsReal(conn)) {
            return List.of();   // base nueva o ya migrada
        }
        rechazarObjetosDeProductos(conn);
        Set<String> rotasAntes = referenciasRotas(conn);
        avisarReferenciasRotasPrevias(rotasAntes);
        guardarCopiaPrevia(copiaPrevia);

        try (Statement st = conn.createStatement()) {
            // Se cambia fuera de la transacción: dentro, SQLite lo ignora
            st.execute("PRAGMA foreign_keys = OFF");
        }
        conn.setAutoCommit(false);
        // Si el rollback falla, la transacción puede seguir abierta. Entonces no hay que llamar a
        // setAutoCommit(true): según JDBC (y sqlite-jdbc lo hace) eso haría COMMIT de lo pendiente.
        // La conexión se cierra después en inicializar, y SQLite deshace la transacción abierta.
        boolean transaccionCerrada = true;
        try {
            List<PrecioRedondeado> redondeados = redondearPrecios(conn);
            Long contador = contadorDeIds(conn, "productos");

            try (Statement st = conn.createStatement()) {
                // Sin IF NOT EXISTS: una tabla sobrante con este nombre no se reutiliza
                st.execute(tablaProductos("productos_nueva", false));
                // Columnas nombradas una por una, no SELECT *. Los precios ya son enteros
                // (redondearPrecios los dejó como 16.0), el CAST solo cambia el tipo.
                st.execute("""
                    INSERT INTO productos_nueva
                        (id, nombre, precio, stock_actual, stock_minimo, categoria_id, proveedor_id)
                    SELECT id, nombre, CAST(precio AS INTEGER), stock_actual, stock_minimo,
                           categoria_id, proveedor_id
                    FROM productos
                    """);
                st.execute("DROP TABLE productos");
                despuesDeBorrarTablaVieja.run();
                st.execute("ALTER TABLE productos_nueva RENAME TO productos");
            }
            restaurarContadorDeIds(conn, "productos", contador);

            // Solo cancelan las referencias rotas que aparecieron con la migración
            Set<String> nuevas = referenciasRotas(conn);
            nuevas.removeAll(rotasAntes);
            if (!nuevas.isEmpty()) {
                throw new MigracionCanceladaException("Al rehacer la tabla de productos aparecieron "
                        + nuevas.size() + " referencias rotas nuevas (por ejemplo: " + nuevas.iterator().next()
                        + "). No se convirtieron los precios.");
            }
            conn.commit();
            LOG.info("Precio de productos migrado a enteros (" + redondeados.size() + " redondeados).");
            return redondeados;
        } catch (SQLException | RuntimeException e) {
            try {
                conn.rollback();
            } catch (SQLException errorRollback) {
                e.addSuppressed(errorRollback);
                transaccionCerrada = false;
            }
            throw e;
        } finally {
            if (transaccionCerrada) {
                volverAModoNormal(conn);
            }
        }
    }

    // Después del commit o del rollback. Un fallo aquí no debe tapar el resultado (ni la lista de
    // redondeados ni la excepción original): las demás conexiones abren con foreign_keys=on.
    private static void volverAModoNormal(Connection conn) {
        try {
            conn.setAutoCommit(true);
            try (Statement st = conn.createStatement()) {
                st.execute("PRAGMA foreign_keys = ON");
            }
        } catch (SQLException e) {
            LOG.log(Level.WARNING, "No se pudo volver a activar foreign_keys tras migrar el precio", e);
        }
    }

    // Copia obligatoria antes de migrar, fuera de la rotación de las automáticas (que solo borra
    // inventario-*.db). Si no se puede hacer, no se migra.
    private static void guardarCopiaPrevia(Path copiaPrevia) {
        if (copiaPrevia == null) {
            throw new MigracionCanceladaException("No se indicó dónde guardar la copia previa a la conversión de precios.");
        }
        if (Files.exists(copiaPrevia)) {
            LOG.info("La copia previa a la conversión de precios ya existía; no se sobrescribe: " + copiaPrevia);
            return;
        }
        try {
            Path carpetaCopia = copiaPrevia.toAbsolutePath().getParent();
            if (carpetaCopia != null) {   // solo es null si la ruta es la raíz del disco
                RutasApp.crearCarpetaPrivada(carpetaCopia);
            }
            CopiasSeguridad.copiar(getArchivo(), copiaPrevia);
        } catch (IOException | SQLException | RuntimeException e) {
            throw new MigracionCanceladaException("No se pudo guardar la copia de seguridad previa en "
                    + copiaPrevia + ". Sin esa copia no se convierten los precios.", e);
        }
        LOG.info("Copia previa a la conversión de precios guardada en " + copiaPrevia);
    }

    // Cada referencia rota como "tabla fila N -> tabla padre (fk M)"
    private static Set<String> referenciasRotas(Connection conn) throws SQLException {
        Set<String> rotas = new LinkedHashSet<>();
        try (Statement st = conn.createStatement();
             ResultSet rs = st.executeQuery("PRAGMA foreign_key_check")) {
            while (rs.next()) {
                rotas.add(rs.getString("table") + " fila " + rs.getString("rowid") + " -> "
                        + rs.getString("parent") + " (fk " + rs.getString("fkid") + ")");
            }
        }
        return rotas;
    }

    // Las referencias rotas que ya estaban no las causa la migración ni la impiden: se registran
    private static void avisarReferenciasRotasPrevias(Set<String> rotas) {
        if (rotas.isEmpty()) {
            return;
        }
        LOG.warning("La base ya tenía " + rotas.size() + " referencias rotas antes de convertir el precio;"
                + " la conversión sigue y no las toca.");
        rotas.stream().limit(20).forEach(r -> LOG.warning("Referencia rota previa: " + r));
    }

    private static boolean precioEsReal(Connection conn) throws SQLException {
        try (Statement st = conn.createStatement();
             ResultSet rs = st.executeQuery("""
                 SELECT count(*) FROM pragma_table_info('productos')
                 WHERE name = 'precio' AND upper(type) = 'REAL'
                 """)) {
            return rs.next() && rs.getInt(1) > 0;
        }
    }

    // El procedimiento oficial obliga a rehacer a mano los índices, triggers y vistas de la tabla.
    // La app no crea ninguno; si alguien los agregó por fuera, mejor no adivinar y no migrar.
    // Tampoco se sigue si ya existe algo llamado productos_nueva (el nombre de la tabla temporal).
    private static void rechazarObjetosDeProductos(Connection conn) throws SQLException {
        try (Statement st = conn.createStatement();
             ResultSet rs = st.executeQuery("""
                 SELECT type, name FROM sqlite_master
                 WHERE name = 'productos_nueva'
                    OR (sql IS NOT NULL
                        AND ((type IN ('index', 'trigger') AND tbl_name = 'productos')
                             OR (type IN ('view', 'trigger') AND sql LIKE '%productos%')))
                 ORDER BY type, name
                 """)) {
            if (rs.next()) {
                throw new MigracionCanceladaException("La tabla de productos tiene objetos que la"
                        + " aplicación no creó (" + rs.getString("type") + " \"" + rs.getString("name")
                        + "\"). No se puede convertir el precio a guaraníes enteros sin rehacerlos a mano.");
            }
        }
    }

    // Redondea en la misma tabla los precios con decimales (de ,50 para arriba se sube) y
    // devuelve cuáles cambiaron. Se leen con getDouble: getLong truncaría 15,99 a 15.
    private static List<PrecioRedondeado> redondearPrecios(Connection conn) throws SQLException {
        List<PrecioRedondeado> redondeados = new ArrayList<>();
        BigDecimal maximo = BigDecimal.valueOf(Producto.MAX_PRECIO);
        try (Statement st = conn.createStatement();
             ResultSet rs = st.executeQuery(
                     "SELECT id, nombre, precio, typeof(precio) AS tipo FROM productos ORDER BY id")) {
            while (rs.next()) {
                int id = rs.getInt("id");
                String nombre = rs.getString("nombre");
                String tipo = rs.getString("tipo");
                double precio = rs.getDouble("precio");
                if (!("real".equals(tipo) || "integer".equals(tipo)) || !Double.isFinite(precio) || precio < 0) {
                    throw precioInconvertible(id, nombre, "no es un número válido");
                }
                BigDecimal redondeado = BigDecimal.valueOf(precio).setScale(0, RoundingMode.HALF_UP);
                if (redondeado.compareTo(maximo) > 0) {
                    throw precioInconvertible(id, nombre, "supera el máximo de " + Moneda.formatear(Producto.MAX_PRECIO));
                }
                long nuevo = redondeado.longValueExact();
                if (BigDecimal.valueOf(precio).compareTo(redondeado) != 0) {
                    redondeados.add(new PrecioRedondeado(id, nombre, precio, nuevo));
                }
            }
        }
        // Se actualiza después de terminar la lectura, no mientras se recorre la misma tabla
        try (PreparedStatement ps = conn.prepareStatement("UPDATE productos SET precio = ? WHERE id = ?")) {
            for (PrecioRedondeado r : redondeados) {
                ps.setLong(1, r.nuevo());
                ps.setInt(2, r.id());
                ps.executeUpdate();
            }
        }
        return redondeados;
    }

    private static MigracionCanceladaException precioInconvertible(int id, String nombre, String motivo) {
        return new MigracionCanceladaException("El precio del producto \"" + nombre + "\" (id " + id
                + ") " + motivo + ".");
    }

    // AUTOINCREMENT guarda el último id usado en sqlite_sequence. Al borrar la tabla vieja se
    // pierde, y la nueva lo calcularía con el id más alto que queda: si se había borrado el
    // último producto, se reutilizaría su id. Por eso se guarda y se restaura.
    private static Long contadorDeIds(Connection conn, String tabla) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement("SELECT seq FROM sqlite_sequence WHERE name = ?")) {
            ps.setString(1, tabla);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getLong(1) : null;
            }
        }
    }

    private static void restaurarContadorDeIds(Connection conn, String tabla, Long contador) throws SQLException {
        if (contador == null) {
            return;
        }
        try (PreparedStatement ps = conn.prepareStatement("UPDATE sqlite_sequence SET seq = ? WHERE name = ?")) {
            ps.setLong(1, contador);
            ps.setString(2, tabla);
            if (ps.executeUpdate() > 0) {
                return;
            }
        }
        try (PreparedStatement ps = conn.prepareStatement("INSERT INTO sqlite_sequence (name, seq) VALUES (?, ?)")) {
            ps.setString(1, tabla);
            ps.setLong(2, contador);
            ps.executeUpdate();
        }
    }


    private static boolean columnaExiste(Connection conn, String tabla, String columna) throws SQLException {
        try (Statement st = conn.createStatement();
             ResultSet rs = st.executeQuery("PRAGMA table_info(" + tabla + ")")) {
            while (rs.next()) {
                if (rs.getString("name").equalsIgnoreCase(columna)) {
                    return true;
                }
            }
        }
        return false;
    }

    private static void agregarColumnaSiFalta(Connection conn, String tabla, String columna,
                                              String tipo) throws SQLException {
        if (!columnaExiste(conn, tabla, columna)) {
            try (Statement st = conn.createStatement()) {
                st.execute("ALTER TABLE " + tabla + " ADD COLUMN " + columna + " " + tipo);
            }
        }
    }


    private static void migrarNombreNormalizado(Connection conn, String tabla) throws SQLException {
        agregarColumnaSiFalta(conn, tabla, "nombre_normalizado", "TEXT");


        Map<Integer, String> pendientes = new LinkedHashMap<>();
        try (PreparedStatement ps = conn.prepareStatement(
                "SELECT id, nombre FROM " + tabla + " WHERE nombre_normalizado IS NULL");
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                pendientes.put(rs.getInt("id"), rs.getString("nombre"));
            }
        }


        if (!pendientes.isEmpty()) {
            conn.setAutoCommit(false);
            try (PreparedStatement ps = conn.prepareStatement(
                    "UPDATE " + tabla + " SET nombre_normalizado = ? WHERE id = ?")) {
                for (Map.Entry<Integer, String> fila : pendientes.entrySet()) {
                    ps.setString(1, Validaciones.normalizarNombre(fila.getValue()));
                    ps.setInt(2, fila.getKey());
                    ps.executeUpdate();
                }
                conn.commit();
            } catch (SQLException e) {
                conn.rollback();
                throw e;
            } finally {
                conn.setAutoCommit(true);
            }
        }

        try (Statement st = conn.createStatement()) {
            st.execute("CREATE UNIQUE INDEX IF NOT EXISTS idx_" + tabla + "_nombre_normalizado "
                    + "ON " + tabla + "(nombre_normalizado)");
        } catch (SQLException e) {
            throw new SQLException("Hay nombres repetidos en la tabla " + tabla
                    + " (mismo nombre con distintas mayúsculas o tildes). Corrígelos antes de iniciar.", e);
        }
    }
}
