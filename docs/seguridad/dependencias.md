# Dependencias

Registro del paso 8. Dos rondas de `herramientas` y una de `distribuido`, el 2026-12-25, y las dos
pasadas finales, el 2026-12-28, ya con Maven 3.10.3 y ZXing 3.6.0.

## OWASP Dependency-Check 13.1.0

Herramienta de desarrollo: no se distribuye con la app. Está en el perfil `dependencias` del
`pom.xml`, que `./mvnw verify` no activa.

### Origen y firma (comprobado el 2026-12-24)

- Descargado de Maven Central.
- Clave de firma: `259A55407DD6C00299E6607EFFDE55BE73A2D1ED`, publicada en
  <https://github.com/jeremylong.gpg>. OWASP nombra a Jeremy Long como líder del proyecto
  (<https://owasp.org/www-project-dependency-check/>).
- Firma válida, con `gpg --verify`, en los tres módulos:

| Módulo | SHA-256 del jar |
|---|---|
| `dependency-check-maven` | `4d36cf8511ef21acac25c781bfec8aa8296c1ba9c010fb7809fe69b9ad0fa077` |
| `dependency-check-core` | `fe26198bf9d3017f7560589828409de85920b5c8b7b20a106f888cca6b061926` |
| `dependency-check-utils` | `603a14661ee91dc5536714f01e1f04b3004fc0bf5865ff6ccff478586916dd32` |

### Aviso de uso, apagado

Al correr `check`, el plugin avisa a `dependency-check.gateway.scarf.sh` con su nombre y su
versión (`CheckMojo` y `TelemetryCollector`, código de la 13.1.0). No hace falta para el
análisis, así que `.mvn/jvm.config` lo apaga con `-DDO_NOT_TRACK=true`. Esa línea solo la lee
Maven: no cambia la app.

### Límites del análisis

- **FindSecBugs 1.14.0** se declara dentro de la configuración de SpotBugs y `scanPlugins` no
  lo ve: se revisa a mano (abajo).
- **SQLite nativo**, incluido en sqlite-jdbc: se revisa a mano (abajo).
- **Segunda pasada (`herramientas`):** con `scanPlugins`, el plugin pierde los errores de las
  dependencias que no pudo resolver y `failOnError` no los detecta. La lista del informe se
  compara con la de Maven y se anota la diferencia.

## Primera ronda (2026-12-25)

Datos del NVD consultados ese día. Informes fuera del repositorio, en
`~/informes-inventario-app/dependency-check/`.

| Pasada | Resultado | Elementos | Marcados |
|---|---|---|---|
| `distribuido` | SUCCESS | 16 | 0 |
| `herramientas` | FAILURE (CVSS de 7 o más) | 539 | 34 |

**Dependency-Check no encontró vulnerabilidades conocidas en lo distribuido**, al 2026-12-25. La
revisión manual sí encontró cinco en SQLite, que la app no usa (ver "Revisión manual"). Límites:

- bcrypt, bytes y ZXing quedaron sin identificador CPE, y OpenPDF con uno equivocado
  (`modern:modern`). Para esas cuatro, el apoyo es la consulta a OSV.
- El análisis solo encuentra fallas ya publicadas.
- Las DLL de SQLite no se analizaron por dentro (haría falta .NET, que no se instala).

En `herramientas`, la lista difiere en 15 archivos de la de `dependency:resolve-plugins`: 13 son
del motor PMD 7.17, que el `pom.xml` reemplaza por el 7.30, y 2 son jars `no_aop` con otro nombre.

`dependency:resolve-plugins` muestra además httpclient5 y httpcore5 5.1.3, que vienen con PMD 7.17 y
tienen avisos en OSV (CVE-2026-64607, CVE-2026-54399 y CVE-2026-54428). No se cargan: comprobado con
`-X` en `pmd:pmd`, que usa el motor 7.30.0 sin esas librerías (2026-12-25).

### Revisión manual (2026-12-25)

**FindSecBugs 1.14.0** (herramienta de desarrollo, no se distribuye). Es la última versión publicada.
Sin avisos en OSV ni en su repositorio de GitHub. El jar solo trae sus propias clases, sin otras
librerías adentro.

**SQLite 3.55.0** (se distribuye dentro de sqlite-jdbc 3.55.0.0). Versión comprobada con
`sqlite_version()`; es la última publicada (2026-12-07). Se leyeron la tabla de
<https://sqlite.org/cves.html> y las 153 entradas del NVD que mencionan SQLite, de septiembre a
diciembre de 2026.

Cinco fallas alcanzan a la 3.55.0 y **todavía no hay una versión que las corrija**. Dependency-Check no
las ve porque el NVD no les asignó producto, y la tabla de sqlite.org aún no las trae:

| CVE | Falla en FTS5 (búsqueda de texto) | CVSS 4.0 | CVSS 3.1 |
|---|---|---|---|
| CVE-2026-154739 | Escritura fuera de memoria con una consulta NEAR | 8,5 | 7,8 |
| CVE-2026-154740 | Escritura fuera de memoria con un índice preparado | 8,5 | 7,8 |
| CVE-2026-152923 | Lectura de memoria liberada | 4,8 | 4,4 |
| CVE-2026-154741 | Lectura de memoria liberada con una vista preparada | 4,8 | 4,4 |
| CVE-2026-154742 | Lectura fuera de memoria con `secure-delete` | 4,8 | 4,4 |

- **Por qué la app no las alcanza en su uso normal:** exigen ejecutar SQL propio o abrir una base
  preparada. La app no usa FTS5 y todo dato va como parámetro (`InyeccionSqlTest`).
- **Qué queda:** FTS5 viene compilado en sqlite-jdbc. Quien pueda reemplazar `inventario.db` podría
  poner una base preparada, pero ya tiene la cuenta del sistema (fuera del
  [modelo de amenazas](modelo-de-amenazas.md)).
- **Defensa adicional:** `PRAGMA trusted_schema=OFF` en cada conexión, como recomienda
  <https://sqlite.org/security.html>. Impide que una vista, un trigger o un `CHECK` de una base
  preparada use funciones como `highlight()` (`EsquemaNoConfiableTest`). **No corrige las cinco fallas.**
- **Seguimiento:** actualizar sqlite-jdbc cuando incluya la corrección; revisar antes del Cierre.

CVE-2026-69867 ("SQLite" en su descripción) es de Windows, según los productos que le asigna el NVD.

### Corregido: plugins actualizados

Versiones confirmadas en <https://maven.apache.org/plugins/> y Maven Central, todas estables. Firma
de cada jar comprobada con `gpg --verify` y las claves de <https://downloads.apache.org/maven/KEYS>.

| Plugin | Antes | Ahora | Qué quita |
|---|---|---|---|
| Compiler | 3.13.0 | 3.16.0 | commons-io 2.11.0, plexus-utils 4.0.0 |
| Surefire | 3.6.1 | 3.7.0 | nada marcado; última versión |
| Resources | 3.4.0 | 3.5.0 | nada: pasa a plexus-utils 3.6.0, con la misma falla |
| Jar | 3.5.0 | 3.5.1 | aircompressor 0.27, plexus-utils 4.0.2 |
| Clean | 3.2.0 | 3.5.0 | commons-io 2.6; trae plexus-utils 4.0.2 |
| Site | 3.12.1 | 3.22.0 | los 14 que solo venían de él, salvo lo que se acepta abajo |
| Install y Deploy | 3.1.4 | 3.2.0 | plexus-utils 4.0.1 |

Resources, Jar, Clean, Site, Install y Deploy se fijan en `pluginManagement`: antes los elegía Maven.

- **CVE-2023-44487 (Jetty, explotada según CISA KEV): corregida.** Está en el módulo HTTP/2 de
  Jetty, que Site no trae, y se arregló en la 9.4.53
  (<https://github.com/advisories/GHSA-qppj-fm5r-hxr3>). Site 3.22.0 usa la 9.4.58.
- **CVE de TWiki en `doxia-module-twiki`:** eran falsos positivos (TWiki es un wiki en Perl; esto es
  un lector de su formato). Site 3.22.0 ya no trae ese archivo, así que no hace falta suprimirlos.

### Suprimido: falsos positivos

En `dependency-check-suppressions.xml`, por SHA-1 del archivo y CVE exactos: CVE-2019-7722 y
CVE-2026-28338 en `maven-pmd-plugin` 3.28.0, y CVE-2026-28338 en `pmd-jsp` y `pmd-javascript` 7.17.0.
El motivo y la fuente de cada una están en ese archivo.

### Aceptado: sin arreglo en la última versión del plugin

Son fallas reales de herramientas de desarrollo, y no se suprimen: la pasada `herramientas` **va a
seguir en FAILURE**. Ninguna se distribuye con la app. "Cargado" se comprobó con el registro `-X` de
Maven. Las marcadas con (OSV) salen de esa consulta, no de la primera ronda.

**`javafx-maven-plugin` 0.0.8** (última publicada). Se ejecuta solo a mano, con `javafx:run`;
`verify` no lo usa. No recibe datos de terceros: abre la app con las clases del proyecto.

| Archivo | CVE | Por qué se acepta |
|---|---|---|
| maven-core 3.6.0 | CVE-2021-26291 | No se carga: se usa el del Maven instalado (3.10.3) |
| maven-shared-utils 3.2.1 | CVE-2022-29599 | Lo trae maven-core, que no se carga; el plugin no lo llama |
| plexus-archiver 3.6.0 | CVE-2023-37460 | Falla al descomprimir; el plugin solo comprime, y solo en `jlink`, que no usamos |
| commons-compress 1.16.1 | CVE-2018-11771, CVE-2019-12402, CVE-2021-35515, CVE-2021-35516, CVE-2021-35517, CVE-2021-36090, CVE-2024-25710 | Fallas al leer archivos comprimidos preparados; no lee ninguno |
| plexus-utils 3.1.0 | CVE-2025-67030 | Está en `Expand` (descomprimir), que el plugin no usa |
| guava 25.1-android | CVE-2020-8908, CVE-2023-2976, CVE-2026-102554 (OSV) | Igual: viene de maven-core |
| commons-io 2.6 | CVE-2021-29425, CVE-2024-47554 | El plugin no lo llama; lo trae plexus-archiver, que solo se usa en `jlink` |
| commons-lang3 3.8.1 | CVE-2025-48924 | Igual: viene de maven-core |

**Plugins que sí corren en `./mvnw verify`** (Clean, con `clean`). Solo procesan el código y los
archivos de este proyecto, no datos de terceros.

| Archivo | Plugin | CVE | Por qué se acepta |
|---|---|---|---|
| plexus-utils 3.6.0 y 4.0.2 | Resources 3.5.0; Clean 3.5.0 y PMD 3.28.0 | CVE-2025-67030 | Está en `Expand`, que esos plugins no usan |
| commons-beanutils 1.9.4 | PMD 3.28.0 y Site 3.22.0 | CVE-2025-48734 | Exige rutas de propiedades elegidas por un atacante; aquí las ponen las plantillas del informe |
| rhino 1.7.15 | PMD 3.28.0 | CVE-2025-66453 | Es del analizador de JavaScript; solo se analiza Java |
| snappy 0.4 | PMD 3.28.0, SpotBugs 4.10.5.0 y JavaFX 0.0.8 | CVE-2024-36124 | Falla al descomprimir datos Snappy; no se descomprime ninguno |

**`maven-site-plugin` 3.22.0** (última estable). No lo usamos: `verify` no lo ejecuta.

| Archivo | CVE | Por qué se acepta |
|---|---|---|
| Jetty 9.4.58 | CVE-2026-2332, CVE-2026-10050, CVE-2026-5795, CVE-2025-11143, CVE-2026-6790, CVE-2024-6763 (OSV) | Es un servidor que solo se abre con `site:run`, por defecto en `localhost` |
| jsoup 1.22.1 | CVE-2026-75140 (OSV), CVE-2026-71497 (OSV) | Solo lee la documentación propia al generar un sitio, que no generamos |

**`dependency-check-maven` 13.1.0** (última publicada). Se ejecuta a mano, con el perfil
`dependencias`. Sí descarga datos de terceros (los del NVD, entre otros).

| Archivo | CVE | Por qué se acepta |
|---|---|---|
| jQuery 1.9.1 | CVE-2020-11023 (**explotada según CISA KEV**), CVE-2015-9251, CVE-2019-11358, y los avisos 11974 y 162 de RetireJS | Es un archivo de las pruebas de `stupid-table-plugin` (`tests/jquery.js`): viene dentro del jar y nada lo ejecuta. El informe HTML usa jQuery 3.7.1 |
| underscore 1.5.2 | CVE-2021-23358, CVE-2026-27601 | Igual: `tests/underscore.js` |

Se revisa en cada versión nueva de estos plugins y, como tarde, en el Cierre (paso 11).

## Segunda ronda de `herramientas` (2026-12-25, 08:42)

Después de actualizar los plugins. FAILURE esperado, por lo aceptado arriba.

| | Primera | Segunda |
|---|---|---|
| Elementos | 539 | 479 |
| Marcados | 34 | 18 |

- CVE-2023-44487 (Jetty) y los CVE de TWiki ya no aparecen.
- Las supresiones de `maven-pmd-plugin` y `pmd-jsp` se aplicaron: tres, contando por CVE.
- De los 18 marcados, 17 son los aceptados arriba.
- El otro es `pmd-javascript-7.17.0.jar`, con CVE-2026-28338. En la primera ronda venía agrupado con
  `pmd-jsp`. Es el mismo falso positivo: el jar no contiene ninguna clase `Renderer` y el motor que se
  carga es el 7.30.0. Se suprimió después de esta ronda; la pasada final
  lo confirmó: quedaron 17.
- Comparado con `dependency:resolve-plugins`, en el informe faltan 14 archivos, todos del motor PMD
  7.17, que el `pom.xml` reemplaza por el 7.30.

## Maven del wrapper: 3.9.16 → 3.10.3 (2026-12-25)

- SHA-512 del zip igual al publicado en Maven Central y en downloads.apache.org. Firma correcta, con
  las claves de <https://downloads.apache.org/maven/KEYS>.
- `distributionSha256Sum` se calculó después de esa comprobación (Apache no publica SHA-256).
- Los cambios que podían afectar (`pom.xml` más estricto y otro orden del classpath, según
  <https://maven.apache.org/docs/3.10.3/release-notes.html>) no rompen nada: 531 pruebas, 0 fallas, y
  SpotBugs, FindSecBugs y PMD en 0.
- Las rondas de Dependency-Check del 2026-12-25 se corrieron con 3.9.16; las finales, con 3.10.3.

## ZXing core: 3.5.4 → 3.6.0 (2026-12-28)

Se distribuye con la app: genera el código QR del doble factor. La 3.5.4 no tenía avisos conocidos; se
actualiza para no quedar en una versión vieja.

**Origen**

- Versión estable, publicada el 2026-12-19 (no es preliminar):
  <https://github.com/zxing/zxing/releases/tag/zxing-3.6.0>. También es la última en Maven Central.
- SHA-1 del jar, igual al publicado en Maven Central: `ffda31dc7155305dcde40b000f1d9d44d649e6e3`.
  Maven Central no publica SHA-256; el calculado es
  `79f35eddfe9d72b3a0c84324a712d6fd4c14263e34cff15cb2ab1f3fad6e5392`.
- Firma del jar, del `pom` y de las fuentes correcta, con `gpg --verify`. Clave
  `CE3285F320685193D11FEA01F6CE9695C9318406`, a nombre de "Sean Owen (ZXing)". Es la misma que firmó la
  3.5.4.
- De quién es la clave: GitHub la tiene registrada en la cuenta `srowen` (identificador
  `F6CE9695C9318406`), que publicó las dos versiones y es quien más cambios hizo en el proyecto. **Límite:**
  GitHub muestra el identificador, pero no entrega la clave; se bajó de keyserver.ubuntu.com, que no
  comprueba identidades. La etiqueta de git no está firmada.
- Las fuentes firmadas son iguales a las de la etiqueta `zxing-3.6.0` de GitHub. No se recompiló el jar
  para compararlo con ellas.

**Avisos y licencia**

- Sin avisos en OSV, en GitHub Advisories ni en el repositorio de ZXing.
- Apache 2.0, con `LICENSE` y `NOTICE` iguales a los de la 3.5.4. Sin dependencias nuevas (solo JUnit,
  para sus pruebas). Sigue compilada para Java 8. `NOTICE` de la app no menciona la versión: no cambia.

**Cambios en lo que usa `CodigoQr`**

- Iguales: `BarcodeFormat`, `WriterException` y `ErrorCorrectionLevel`.
- `EncodeHintType`: solo un comentario.
- `QRCodeWriter`: rechaza márgenes negativos o enormes (la app usa 4).
- `BitMatrix`, y por dentro `Encoder`, `BitArray` y Reed-Solomon: optimizaciones y validaciones.
- El resto de las notas trata sobre todo de lectores y de otros códigos, que la app no usa.

**Pruebas**

- 561 pruebas, 0 fallas, 0 omitidas. SpotBugs con FindSecBugs y PMD: 0 hallazgos. Se corrieron
  repartidas en copias del proyecto, a la vez.
- 3.001 enlaces `otpauth://` de prueba: la 3.5.4 y la 3.6.0 generan **exactamente el mismo QR**.
- Leídos directamente (`PURE_BARCODE`), los 3.001 devuelven el texto exacto, con los dos lectores.
- **Límite del lector de ZXing:** cuando tiene que buscar el QR en la imagen, a veces no reconoce uno
  correcto. Nunca devolvió un texto distinto. La frecuencia depende del enlace:
  - Muestra de 3.001 enlaces, con usuarios y claves al azar: 38 sin reconocer (con la 3.5.4, 62).
  - Medición del auditor, con 10.000 claves por usuario y la 3.6.0: entre 0,01 % y 0,23 %. Con el enlace
    de `CodigoQrTest`: 0,06 % (0,89 % con la 3.5.4).
  - `CodigoQrTest` buscaba el QR en la imagen, con una clave al azar, y podía fallar por esto. Ahora lee
    con `PURE_BARCODE` y sigue comparando el texto exacto.
- **Teléfono real:** el usuario leyó el QR con su teléfono y el código sirvió para entrar.

**Revisión del auditor:** revisó la 3.6.0 por su cuenta y la aprobó.

## Pasadas finales (2026-12-28)

Corridas por el usuario con Maven 3.10.3 y ZXing 3.6.0.

| Pasada | Resultado | Elementos | Marcados |
|---|---|---|---|
| `distribuido` | SUCCESS | 16 | 0 |
| `herramientas` | FAILURE, esperado (CVSS de 7 o más) | 478 | 17 |

- Los 17 marcados son los ya aceptados arriba. No hay ninguno nuevo.
- Valen los mismos límites que en la primera ronda: Dependency-Check no ve las fallas conocidas de SQLite.

## Dependabot

Configurado en `.github/dependabot.yml`: solo propone.

- Ninguna propuesta se prueba ni se acepta antes de la revisión del auditor. No hay auto-merge
  ni workflows que aprueben o acepten propuestas.
- La espera de 7 días vale para las versiones nuevas. GitHub no la aplica a las actualizaciones
  de seguridad.
- **El Maven del wrapper se revisa a mano.** La documentación de GitHub solo menciona los
  `pom.xml`. El código de Dependabot tiene además soporte para el wrapper, detrás de una opción
  experimental (visto el 2026-12-24). Si llegara una propuesta así, no se acepta sin verificar el
  SHA-512 oficial y calcular después `distributionSha256Sum`.
