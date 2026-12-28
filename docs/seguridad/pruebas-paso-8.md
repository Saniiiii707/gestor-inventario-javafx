# Pruebas de seguridad del paso 8

Fecha: 2026-12-25. Versión probada: commit `084b055` más los cambios del paso 8, todavía sin commit.
Guía: OWASP WSTG v4.2, adaptada a una app de escritorio. Todas usan una base temporal, nunca la real.

## Resumen

| Control | Resultado |
|---|---|
| JUnit | 584 pruebas, 0 fallas, 0 omitidas (antes del paso 8: 449) |
| SpotBugs 4.10.5 con FindSecBugs 1.14.0 | 0 hallazgos |
| PMD 7.30.0 | 0 hallazgos |
| Pruebas manuales (2026-12-28) | 16 de 16 aprobadas; la 14, solo en LibreOffice (lista al final) |

SpotBugs tiene exclusiones, cada una con su motivo, en `spotbugs-exclude.xml`. En este paso no se
agregó ninguna. Las dependencias están en [dependencias.md](dependencias.md).

## Pruebas automáticas

| Tema (WSTG) | Qué se intenta | Esperado | Obtenido | Prueba |
|---|---|---|---|---|
| Fuerza bruta (ATHN-03) | 100 códigos equivocados, reiniciando la app en cada ronda y con los bloqueos por tiempo ya vencidos, como si se adelantara el reloj | Como máximo 100 intentos; después no entra ni el código correcto | Cumple | `FuerzaBrutaYRelojTest`, `UsuarioDAOTest` |
| Reloj atrasado (ATHN-03) | Bloqueo que no vence | Otro ADMIN lo quita | Cumple | `FuerzaBrutaYRelojTest` |
| Reloj adelantado (ATHN-04) | Entrar con la hora un día adelantada y después corregirla | Un código no vale dos veces; se puede entrar con uno de recuperación | Cumple | `FuerzaBrutaYRelojTest` |
| Inyección SQL (INPV-05) | Textos hostiles en nombres, descripción, auditoría, filtros, inicio de sesión y ruta de la copia | Quedan como texto; tablas y cuentas iguales | Cumple | `InyeccionSqlTest` |
| Saltarse el rol (ATHZ-02, ATHZ-03) | 24 acciones de ADMIN pulsadas por un VENDEDOR, con el formulario bien cargado, y abrir la Auditoría. No incluye los botones "Copia de seguridad" ni "Doble factor", que están en `App`: que un VENDEDOR no los ve lo cubre la prueba manual 1 | Aviso y ningún cambio en la base | Cumple | `BotonesPorRolTest` |
| Las mismas 24 acciones con un ADMIN | Comprobar que el caso anterior mide el permiso | Actúa y queda registrado, o pide confirmar | Cumple | `BotonesPorRolTest` |
| Sesión vencida (SESS-07) | Que la sesión ya no siga al volver del diálogo de CSV o PDF, o de un aviso. Se prueban esas piezas por separado; `App`, `VigilanteInactividad` y los controladores de sesión no tienen pruebas automáticas y los cubren las manuales 4 a 11 | No guarda, no audita y no sigue a la pantalla siguiente | Cumple | `ExportarCsvTest`, `GenerarReportePdfTest`, `SesionesTest` |
| Entradas extremas (BUSL-01) | Un millón de letras en cada campo que se guarda y en el inicio de sesión | Rechazo rápido con un mensaje corto | **Falló en los nombres; corregido** | `EntradasExtremasTest`, `ValidacionesTest` |
| Errores (ERRH-01) | Errores inesperados de la base | Mensaje sin rutas ni SQL | Cumple | `MensajesTest` |
| Campos de búsqueda (BUSL-01) | Pegar un millón de letras en cada uno de los cinco, con 1.000 filas | Se recorta a 100 caracteres sin congelar la pantalla | **Falló; corregido** | `CamposBusquedaTest` |
| Caracteres invisibles (BUSL-01) | 15 caracteres de control, de formato y separadores, en nombres y descripción | Rechazo con un mensaje claro; tildes, ñ y emojis simples siguen sirviendo; lo ya guardado se lista | **Falló; corregido** | `ValidacionesTest`, `EntradasExtremasTest` |
| Base preparada (sqlite.org/security.html) | Una vista que llama a `highlight()` de FTS5 | SQLite la rechaza | **Falló; corregido** | `EsquemaNoConfiableTest` |
| Rotación de copias | Diez copias de fecha futura, diez manuales en la misma carpeta, archivos ajenos con nombre parecido y reloj atrasado | La copia nueva siempre queda; solo se borran copias automáticas | **Falló; corregido** | `CopiasSeguridadTest` |
| Copia que falla o con un `.tmp` ajeno | Copiar una base dañada; un `<nombre>.db.tmp` del usuario en el destino | La copia anterior y el archivo ajeno quedan intactos, sin temporales | **Falló con el `.tmp`; corregido** | `CopiasSeguridadTest` |
| Aislamiento | Cada cambio en una cuenta, un producto, una categoría o un proveedor, con otro al lado | El otro queda igual en todas sus columnas | Cumple | `AislamientoTest` |
| Fallos a mitad de camino | Movimiento que no se puede guardar y cambio de `registro_accesos` que no termina | Todo queda como estaba | Cumple | `AislamientoTest`, `RegistroAccesoTest` |
| Inyección en CSV (OWASP CSV Injection) | Fórmulas después de coma, `;`, tabulación, barra vertical y salto de línea | Quedan como texto | **Falló; corregido** | `ExportarCsvTest` |

`BotonesPorRolTest` y `CamposBusquedaTest` necesitan una sesión gráfica en Linux, aunque no abren
ventanas. Sin ella se omiten:
hay que mirar que diga `Skipped: 0`.

### Mutaciones

Se rompió el código a propósito, en una copia, para ver si las pruebas lo notan. Las once se detectan:

| Cambio | Pruebas que fallan |
|---|---|
| Quitar la comprobación de permisos de los controladores | 24 de 49 |
| Subir el tope de fallos de 100 a 1000 | 1 |
| Subir el máximo de los nombres de 100 a 101 | 2 |
| Contar unidades de UTF-16 en lugar de caracteres | 1 |
| Quitar la coma de la regla del CSV | 3 |
| Dejar `trusted_schema` encendido | 3 de 4 |
| Abrir la conexión de las copias sin esa protección | 2 de 4 |
| No cerrar la conexión si el PRAGMA falla | 1 |
| Dejar los "Buscar..." de los desplegables sin máximo | 2 de 2 |
| Aceptar los caracteres de formato | 8 |
| No revisar la descripción de los movimientos | 16 |

El 2026-12-28 se agregaron otras 28, una por una y cada una en su copia. Se detectan las 28:

- **Cuentas (8):** quitar el filtro por cuenta al reiniciar los intentos, desactivar, desbloquear, poner una
  contraseña temporal, cambiar la contraseña, borrar la clave o los códigos del doble factor y buscar un
  código de recuperación.
- **Stock y catálogo (8):** entrada, salida, ajuste, edición de un producto y baja de una categoría
  aplicados a todos; perder el proveedor o el teléfono; guardar el stock aunque falle el movimiento.
- **Base y copias (10):** guardar a medias el cambio de `registro_accesos`, borrar la copia anterior antes
  de tener la nueva, seis de la rotación y dos del archivo temporal.
- **Pruebas corregidas (2):** guardar una desactivación aunque falle la auditoría, y que de dos intentos a
  la vez con el mismo código no entre ninguno. La de los dos intentos exige ahora que entre exactamente
  uno; se corrió 50 veces seguidas, con la PC ocupada, sin fallas.

## Arreglos

En todos, la prueba del error se escribió primero y se la vio fallar.

1. **Nombres sin largo máximo.** Producto, categoría y proveedor aceptan ahora hasta 100 caracteres
   (`Validaciones.MAX_NOMBRE`), al crear y al editar. Un nombre más largo que ya estaba guardado se
   sigue viendo; al editarlo hay que acortarlo.
2. **Fórmulas en el CSV abierto con otro separador.** `Café,=1+1,z` abierto con coma daba la fórmula
   `=1+1`. `Csv.celda` pone ahora un apóstrofo delante de cada `=`, `+`, `-` o `@` (y sus variantes de
   ancho completo) que sigue a coma, `;`, tabulación, `|` o salto de línea. Comprobado en LibreOffice
   24.2.7 con 39 archivos y 6 separadores: solo quedan los límites aceptados, espacio y dos puntos
   (avisado en la guía de usuario). **No se comprobó en Excel.**
3. **Campos de búsqueda sin máximo.** `CampoBusqueda` recorta a 100 caracteres lo que se pega, antes de
   buscar. Lo usan los dos filtros de las tablas y los tres "Buscar..." de los desplegables. Medido con
   1.000 filas, tiempo por campo:

   | Letras pegadas | Antes | Después |
   |---|---|---|
   | 10.000 | 1,8 a 3,8 s | 19 a 59 ms |
   | 100.000 | 15 s (medido en un filtro) | no se midió aparte |
   | 1.000.000 | más de 20 s (se cortó la medición) | 20 a 72 ms |

4. **Caracteres invisibles.** Los nombres de producto, categoría y proveedor y la descripción de los
   movimientos rechazan los caracteres de control, los de formato (como U+202E, U+200B y U+200D) y los
   separadores de línea y párrafo. El mensaje dice cuál es. Al principio o al final, los de control se
   quitan solos, como los espacios. **Límite:** también se rechazan los emojis compuestos (por ejemplo,
   una familia), porque se unen con U+200D. Un nombre ya guardado se sigue viendo; al editar ese
   registro hay que corregirlo.
5. **`PRAGMA trusted_schema=OFF` en cada conexión**, también en la de las copias. Si el PRAGMA falla, la
   conexión se cierra y no se usa. Es una defensa adicional.
6. **Rotación de las copias automáticas** (2026-12-28). Con diez copias de fecha futura, o diez manuales
   en la misma carpeta, se borraba la copia recién hecha. Ahora solo rotan los nombres exactos
   `inventario-AAAAMMDD-HHMMSS.db` con una fecha que existe, y la nueva nunca se borra. Si sobran, primero
   se van las de fecha futura y después las demás, de la más vieja a la más nueva.
7. **Archivo temporal de las copias** (2026-12-28). Era siempre `<nombre>.tmp` y borraba uno ajeno que se
   llamara igual. Ahora es un archivo nuevo de nombre único, que en Linux nace con permisos `600`.
   **No se probó en Windows.**

## Riesgos encontrados y qué se decidió

Decidido con el auditor el 2026-12-25.

| Riesgo | Decisión |
|---|---|
| Filtros de búsqueda sin máximo | Corregido (arreglo 3) |
| Caracteres invisibles en nombres y descripciones | Corregido (arreglo 4) |
| Base preparada con vistas o triggers que usan funciones peligrosas | Defensa adicional (arreglo 5). Las cinco fallas de SQLite siguen sin versión corregida: ver [dependencias.md](dependencias.md) |
| Entrar con el reloj adelantado: al corregir la hora, los códigos del teléfono no sirven hasta llegar a esa hora | Explicado en la guía de usuario |
| Atrasar el reloj: una cuenta con vencimiento, todavía activa, sirve después de su fecha | Aceptado: motivo en [modelo-de-amenazas.md](modelo-de-amenazas.md) |

## Pruebas manuales

Hechas por el usuario el 2026-12-28, con una base de prueba. El auditor comprobó en esa base, en los
archivos y en el registro de errores las que dejan rastro. Se hicieron con ZXing 3.5.4, antes de pasar a
la 3.6.0 (ver [dependencias.md](dependencias.md)).

Para no tocar la base real, abrir la app así, desde la carpeta del proyecto (Linux):

```bash
XDG_DATA_HOME=$(mktemp -d) ./mvnw -o javafx:run
```

Si en esa carpeta hay un `inventario.db` viejo, la app lo copia a la base temporal; el original no
cambia. Hacen falta un ADMIN, otro ADMIN, un VENDEDOR y un producto. En Parámetros, poner **1 minuto**
de inactividad y volver a entrar.

| N.º | Pasos | Esperado | Resultado |
|---|---|---|---|
| 1 | Entrar como VENDEDOR | Solo Productos y Movimientos; sin Copia de seguridad, Doble factor, CSV ni PDF; sin el tipo AJUSTE | Aprobada |
| 2 | Como ADMIN, eliminar un producto sin movimientos, una categoría y un proveedor sin uso | Cada uno pide confirmar y aparece en Auditoría con tu usuario | Aprobada |
| 3 | En Usuarios: cambiar rol, vencimiento, desactivar, restablecer contraseña, reiniciar doble factor y desbloquear | Igual que el 2 | Aprobada |
| 4 | Dejar abierto un aviso y esperar 1 minuto | Se cierra y vuelve al inicio de sesión | Aprobada |
| 5 | Lo mismo con "¿Eliminar el producto…?" | Igual, y el producto sigue ahí | Aprobada |
| 6 | Lo mismo con las fechas del reporte de movimientos | Igual, sin PDF | Aprobada |
| 7 | Lo mismo con un desplegable abierto | Igual | Aprobada |
| 8 | Lo mismo con "Cambiar mi contraseña" y con "Doble factor" | Igual, sin cambios en la cuenta | Aprobada |
| 9 | Abrir "Guardar como" del CSV, esperar 1 minuto y después guardar | No se crea el archivo | Aprobada |
| 10 | Lo mismo con el PDF y con la copia de seguridad | No se crea el archivo | Aprobada |
| 11 | Lo mismo con la pregunta de reemplazar un archivo | El archivo anterior queda igual | Aprobada |
| 12 | Cerrar la sesión | Vuelve al inicio; ninguna ventana de la sesión sigue abierta | Aprobada: la sesión quedó auditada y el usuario confirmó que no quedó otra ventana abierta |
| 13 | Fallar 5 veces la contraseña, cerrar la app, abrirla con la misma base y poner la correcta | Sigue bloqueada | Aprobada |
| 14 | Crear el producto `Café,=1+1,z`, exportar el CSV y abrirlo con coma como separador en LibreOffice y en Excel | Se ve `'=1+1`, no `2` | Aprobada solo en LibreOffice, separando con coma y con "Calcular fórmulas" activado. Excel: no probado |
| 15 | Copiar un texto muy largo (por ejemplo, una página web entera) y pegarlo en cada campo de búsqueda | Quedan 100 caracteres y la pantalla no se congela | Aprobada |
| 16 | Guardar un CSV en una carpeta sin permiso de escritura | Aviso sin SQL ni detalles técnicos | Aprobada |

Para la 13, elegir una carpeta fija: `mkdir -p /tmp/prueba-app` y abrir las dos veces con
`XDG_DATA_HOME=/tmp/prueba-app ./mvnw -o javafx:run`.
