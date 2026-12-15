# Cómo publicar EscaneaYA en Google Play

Guía paso a paso para la primera publicación. Los textos de la ficha están en
[`play-store-es.md`](play-store-es.md) y las imágenes en [`play/`](play/).

## Lo que ya está listo

| Archivo | Para qué |
| --- | --- |
| `EscaneaYA-1.2.1.aab` | El paquete que se sube a Play (ID `com.escaneaya.app`, versión 1.2.1, código 6). |
| `escaneaya-upload.jks` + `LEEME-llave.txt` | Tu **llave de subida** y su contraseña. Guárdalas; no las subas a GitHub ni las compartas. |
| `docs/play-store-icon-512.png` | Ícono de alta resolución (512 × 512). |
| `docs/play/grafico-destacado-1024x500.png` | Gráfico destacado (1024 × 500). |
| `docs/play/captura-1.png` … `captura-6.png` | Capturas para teléfono (1080 × 1920). |
| `docs/privacidad.md` / `docs/privacidad.html` | Aviso de privacidad (Play exige un enlace público). |

> El `.apk` con la misma firma sirve para instalarlo a mano en tu celular y probarlo. A Play se
> sube el `.aab`.

---

## 1. Crea tu cuenta de desarrollador (una sola vez)

1. Entra a **play.google.com/console/signup** con la cuenta de Google que quieras usar para tus apps.
2. Elige **«Para ti» (cuenta personal)**. La cuenta de organización pide número D-U-N-S.
3. Paga la cuota única de **25 USD** con tarjeta.
4. Verifica tu identidad (INE o pasaporte), tu correo y tu teléfono. Google puede pedirte también
   que confirmes que tienes un celular Android con la app **Google Play Console**.
5. El **correo de contacto del desarrollador** que pongas será público en la ficha. Usa uno que no
   te importe mostrar (puedes crear un Gmail solo para la app).

La verificación de identidad tarda de unas horas a unos días.

## 2. Crea la app

**Inicio → Crear app**:

- Nombre: `EscaneaYA: Escáner INE y PDF`
- Idioma predeterminado: **Español (Latinoamérica) – es-419**
- App o juego: **App** · Gratis o de pago: **Gratis**
- Acepta las dos declaraciones (políticas del programa y leyes de exportación de EE. UU.).

> «Gratis» ya no se puede cambiar a «De pago» después. Las compras dentro de la app (un Pro en el
> futuro) sí se pueden agregar.

## 3. Publica el aviso de privacidad

Play pide un enlace público que no se pueda editar por cualquiera. Opciones, de la más rápida a la
más formal:

1. **La página que ya está hecha en claude.ai** (enlace en el mensaje del chat). Ábrela, toca
   **Compartir** y publícala con enlace público; copia ese enlace.
2. **GitHub:** el archivo `docs/privacidad.md` de este repositorio, que es público:
   `https://github.com/matix4545/projects-/blob/claude/adoring-ride-3ek3zj/plainscan-android/docs/privacidad.md`
   (sirve mientras exista esa rama; si la unes a `main`, cambia el enlace a la versión de `main`).
3. **Google Sites** (sites.google.com): crea un sitio, pega el texto de `privacidad.md` y toca
   **Publicar**.

En la sección «Contacto» el aviso remite al correo de la ficha de Play. Si quieres, escribe ahí tu
correo directamente.

## 4. Contenido de la app

**Política → Contenido de la app**. Responde así:

| Sección | Respuesta |
| --- | --- |
| Política de privacidad | El enlace del paso 3. |
| Acceso a la app | **Toda la funcionalidad está disponible sin restricciones especiales** (no hay inicio de sesión). |
| Anuncios | **No, mi app no contiene anuncios.** |
| Clasificación del contenido | Correo de contacto → categoría **«Todas las demás apps» (utilidad/productividad)** → responde **No** a violencia, sexo, lenguaje, drogas, apuestas, interacción entre usuarios, compartir ubicación y compras digitales. Resultado esperado: **para todo público (3+)**. |
| Público objetivo | **18 años o más** (así no aplica la política de Familias). |
| Seguridad de los datos | Ver la tabla de abajo. |
| ID de publicidad | **No** (la app no lo usa; no tiene el permiso `AD_ID`). |
| Apps gubernamentales | **No** (no la desarrolla ni la encarga una dependencia de gobierno). |
| Funciones financieras | **Mi app no ofrece ninguna de estas funciones.** |
| Salud | **Mi app no tiene funciones de salud.** |
| Noticias | **No.** |

### Seguridad de los datos

La app no recopila nada por sí misma, pero el escáner y el lector de texto de Google Play Services
(ML Kit) envían a Google datos técnicos de diagnóstico, y Google pide declararlos.

1. ¿Tu app recopila o comparte alguno de los tipos de datos obligatorios? **Sí.**
2. ¿Todos los datos recopilados se encriptan en tránsito? **Sí.**
3. ¿Ofreces una forma de solicitar que se borren los datos? **No** (no hay cuentas ni servidores).
4. Tipos de datos: marca solo estos dos.

| Tipo de dato | Recopilado | Compartido | Efímero | Obligatorio | Propósito |
| --- | --- | --- | --- | --- | --- |
| Información y rendimiento de la app → **Diagnóstico** | Sí | No | No | Obligatorio | **Estadísticas** |
| **ID del dispositivo u otros ID** | Sí | No | No | Obligatorio | **Estadísticas** |

No marques fotos, archivos ni documentos: las imágenes se procesan dentro del celular y nunca se
envían.

## 5. Ficha de Play Store

**Crecimiento → Presencia en la tienda → Ficha principal de Play Store**:

- **Nombre, descripción breve y descripción completa:** cópialos de `play-store-es.md`.
- **Ícono:** `docs/play-store-icon-512.png`.
- **Gráfico destacado:** `docs/play/grafico-destacado-1024x500.png`.
- **Capturas de teléfono:** `docs/play/captura-1.png` a `captura-6.png`, en ese orden.
- Tablets y Chromebook: no son obligatorias; déjalas vacías.

**Configuración de la tienda**: categoría **Productividad**, etiquetas «Escáner de documentos» y
«PDF», y el correo de contacto.

## 6. Prueba cerrada: 12 personas durante 14 días (obligatoria)

Las cuentas personales nuevas no pueden publicar en producción hasta hacer una prueba cerrada con
**al menos 12 testers que la tengan aceptada 14 días seguidos**.

1. **Pruebas → Prueba cerrada → Alpha → Administrar pista**.
2. **Testers → Crear lista de correos**: agrega los Gmail de tus testers. Junta **15 a 20** para
   tener margen; si alguien se sale, el conteo de 14 días se cae por debajo de 12.
3. **Crear versión**:
   - Cuando lo pida, acepta **Firma de apps de Google Play** (opción recomendada). Google guarda la
     llave final de la app; tú solo usas la de subida.
   - Sube `EscaneaYA-1.2.1.aab`.
   - Nombre de la versión: `1.2.1`.
   - Notas de la versión (es-419):
     ```
     Primera versión en Google Play: escaneos que se limpian solos, «Mejorar» para recibos viejos, INE por los dos lados en una hoja y envío directo por WhatsApp.
     ```
4. **Países**: México y los de Latinoamérica que quieras.
5. **Revisar versión → Iniciar lanzamiento en Alpha**. Google la revisa (de horas a unos días).
6. Cuando esté aprobada, copia el **enlace para unirse** («Unirse en la Web») y mándalo a tus
   testers. Cada uno debe abrirlo con su Gmail, tocar **«Convertirse en verificador»** e instalar
   la app desde Play.

**Mensaje para tus testers (WhatsApp):**

```
¡Hola! Estoy por publicar mi app EscaneaYA (escáner de documentos, gratis y sin anuncios) y Google me pide 12 personas que la prueben 14 días. ¿Me ayudas? 🙏

1. Pásame el correo de Gmail que usas en tu celular.
2. Cuando te avise, abre este enlace y toca «Convertirse en verificador»: [ENLACE]
3. Instálala desde Play Store, úsala un par de veces y no la desinstales en 14 días.

Si algo no te gusta o falla, dímelo. ¡Gracias!
```

Durante los 14 días puedes subir versiones nuevas (por ejemplo, la de estados de cuenta a Excel):
los testers las reciben como actualización y el conteo no se reinicia.

## 7. Solicita acceso a producción

Al cumplir los 14 días aparece **Panel → Solicitar acceso a producción**. Google pregunta:

- cómo reclutaste a los testers y qué tan fácil fue;
- qué comentarios te dieron y qué cambiaste por ellos;
- para quién es la app y qué valor ofrece (por ejemplo: «Escanear y mandar documentos para
  trámites en México, sin anuncios ni marca de agua, todo en el celular»);
- cómo sabes que está lista para publicarse.

Responde con detalle y honestidad; respuestas de una línea son la causa más común de rechazo. La
respuesta llega en unos 7 días o menos.

Con el acceso aprobado: **Producción → Crear versión → Agregar de la biblioteca** (el mismo `.aab`)
o sube uno más nuevo, elige países y lanza. La revisión tarda de horas a unos días.

## 8. Actualizaciones

- Cada `.aab` nuevo debe tener un **código de versión mayor** (7, 8, …) y firmarse con la **misma
  llave de subida**. Pídeme la versión y la armo.
- Lo que digan las notas de la versión es lo que los usuarios ven en «Novedades».

## 9. Cuida la llave de subida

- Guarda `escaneaya-upload.jks` y `LEEME-llave.txt` en **dos lugares** (por ejemplo, Google Drive y
  una memoria USB).
- Si la pierdes, no se pierde la app: en **Configuración → Integridad de la app → Firma de apps**
  puedes pedir a Google que **restablezca la llave de subida** con una nueva.
- Nunca la subas al repositorio (es público) ni la mandes por chat.

## 10. La versión que tienes instalada a mano

Las versiones 1.0 a 1.2.0 que instalaste con el APK usan otro ID (`app.plainscan`), así que la de
Play se instala aparte y verás dos íconos. Antes de borrar la vieja, comparte o guarda los
documentos que quieras conservar; después desinstálala.

## Por qué Play podría rechazarla, y cómo ya se cuidó

| Riesgo | Qué se hizo |
| --- | --- |
| Mencionar INE, SAT o IMSS sin aclarar que no eres gobierno | La descripción completa dice que la app no está afiliada a ninguna dependencia. |
| Aviso de privacidad que no coincide con «Seguridad de los datos» | Ambos declaran lo mismo: diagnóstico de Google Play Services, nada más. |
| Pedir permisos sensibles | Solo pide el permiso interno de Android para recibir avisos de su propio proceso; ni cámara, ni internet, ni archivos. |
| Capturas que no muestran la app real | Son pantallas reales de la app con documentos de ejemplo. |
| targetSdk viejo | targetSdk 37, el más reciente. |
