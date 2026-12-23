# La versión con anuncios (1.5.0)

La app se arma de dos formas, del mismo código:

| | Sin anuncios | Con anuncios |
| --- | --- | --- |
| Versión | 1.4.6 (código 14) | 1.5.0 (código 20) |
| Permiso de internet | No tiene | Sí, solo para los anuncios |
| Textos de la ficha y privacidad | `docs/` | esta carpeta |
| Se arma | siempre que no exista `admob.properties` | cuando existe `admob.properties` con tus códigos |

**Primero publica la 1.4.6.** AdMob revisa las apps que ya están en Google Play, y «sin anuncios» ayuda
a juntar las primeras opiniones. Después subes la 1.5.0 como actualización.

## Los dos anuncios

1. **Una tarjeta entre los documentos** de la página principal, cuando la persona ya tiene 3 o más.
   Dice «Anuncio» y está lejos del botón Escanear.
2. **Uno de pantalla completa**, al volver a la página principal después de mandar o guardar un PDF.
   Empieza con el tercer PDF que manda y sale **una vez al día** como máximo.

Nunca al abrir la app, nunca antes de escanear y nunca con Pro. Las reglas están en
`app/src/main/kotlin/app/plainscan/ads/Ads.kt`.

## Paso a paso en AdMob

1. Entra a **admob.google.com** con la misma cuenta de Google de tu Play Console y crea la cuenta: país
   México y moneda. El país y la moneda no se pueden cambiar después, así que revísalos.
2. **Apps → Agregar app → Android.** Si la 1.4.6 ya está publicada, di que sí está en una tienda y
   búscala por `com.escaneaya.app`; si no, di que no y la vinculas después.
3. **Bloques de anuncios → Agregar** (dos veces):
   - **Nativo avanzado**, nombre `lista`. Deja activadas las imágenes y el video.
   - **Intersticial**, nombre `pdf-enviado`.
4. Copia los tres códigos. No son secretos:
   - ID de la app: `ca-app-pub-0000000000000000~0000000000` (con `~`)
   - ID del bloque nativo: `ca-app-pub-0000000000000000/0000000000` (con `/`)
   - ID del bloque intersticial: igual, con `/`
5. **Mándame los tres** y armo la 1.5.0. Van en un archivo `admob.properties` junto a
   `settings.gradle.kts`:

   ```properties
   appId=ca-app-pub-0000000000000000~0000000000
   nativeId=ca-app-pub-0000000000000000/0000000000
   interstitialId=ca-app-pub-0000000000000000/0000000000
   ```

6. **Controles de bloqueo → Categorías sensibles:** bloquea apuestas, citas, contenido sexual, «hazte
   rico rápido» y préstamos. En una app de documentos dan mala imagen.
7. **Privacidad y mensajes:** crea el mensaje para **Europa** (si vas a publicar ahí) y el de **estados
   de EE. UU.** La app ya sabe mostrarlos; aparecen solo donde la ley los pide.
8. **app-ads.txt:** es un archivo de texto en tu página web que dice que tú eres el dueño de los
   anuncios. AdMob lo pide para verificar las apps de cuentas nuevas. Necesitas una página (una gratis
   de GitHub Pages o Firebase sirve), ponerla como **sitio web** en los datos de contacto de tu ficha de
   Play, y que `https://tu-pagina/app-ads.txt` contenga la línea que AdMob te da en **Apps → Ver todas
   las apps → app-ads.txt**. Se parece a esta:

   ```
   google.com, pub-0000000000000000, f08c47fec0942fa0, DIRECT
   ```

9. **Pagos:** agrega tus datos y tu cuenta de banco. Google paga cada mes cuando juntas el mínimo.

**Nunca toques tus propios anuncios ni pidas a otros que los toquen.** Google cancela la cuenta y no
paga lo juntado. Para probar usa `EscaneaYA-1.5.0-PRUEBA-anuncios.apk`, que muestra anuncios de ejemplo.

## Qué cambia en Play Console al subir la 1.5.0

Cámbialo **antes** de mandar la versión a revisión.

| Sección (Contenido de la app) | Respuesta |
| --- | --- |
| Anuncios | **Sí, mi app contiene anuncios.** |
| ID de publicidad | **Sí** → Publicidad o marketing, Estadísticas, y Prevención de fraudes. |
| Política de privacidad | La página nueva: `docs/con-anuncios/privacidad.html` (mismo enlace, contenido nuevo). |
| Público objetivo | **18 años o más**, igual que antes. |
| Seguridad de los datos | La tabla de abajo. |

### Seguridad de los datos

¿Recopila o comparte datos? **Sí** · ¿Encriptados en tránsito? **Sí** · ¿Se puede pedir que se borren?
**No**.

| Tipo de dato | Recopilado | Compartido | Obligatorio | Propósito |
| --- | --- | --- | --- | --- |
| Ubicación → **Ubicación aproximada** (por la dirección IP) | Sí | Sí | Obligatorio | Publicidad o marketing, Estadísticas, Prevención de fraudes |
| Actividad en la app → **Interacciones en la app** | Sí | Sí | Obligatorio | Publicidad o marketing, Estadísticas, Prevención de fraudes |
| Información y rendimiento de la app → **Diagnóstico** | Sí | Sí | Obligatorio | Publicidad o marketing, Estadísticas, Prevención de fraudes |
| **ID del dispositivo u otros ID** | Sí | Sí | Obligatorio | Publicidad o marketing, Estadísticas, Prevención de fraudes |

Son los datos que Google dice que recopila su biblioteca de anuncios:
<https://developers.google.com/admob/android/privacy/play-data-disclosure>. Revisa esa página antes de
llenar el formulario por si cambió. No marques fotos, documentos ni contactos: los anuncios no los ven.

## Qué cambia en la ficha

Todo lo demás se queda igual. **La ficha no puede decir «sin anuncios».**

### Español (la de México y la del resto de Latinoamérica)

| Donde dice | Pon |
| --- | --- |
| `★ Sin anuncios, sin marca de agua y sin crear cuenta.` | `★ Sin marca de agua y sin crear cuenta. Solo unos pocos anuncios, que se quitan con Pro.` |
| `MÁS CON ESCANEAYA PRO` | `MÁS CON ESCANEAYA PRO, Y SIN ANUNCIOS` |
| El párrafo «PRIVACIDAD DE VERDAD» | `Tus documentos se procesan en tu celular y no se suben a ningún servidor: solo salen cuando tú los compartes o guardas una copia. No pedimos cuenta. La versión gratis muestra unos pocos anuncios de Google, que nunca reciben tus documentos ni lo que dicen.` |

### Português (Brasil)

| Donde dice | Pon |
| --- | --- |
| `★ Sem anúncios, sem marca d’água e sem criar conta.` | `★ Sem marca d’água e sem criar conta. Só alguns poucos anúncios, que somem com o Pro.` |
| `MAIS COM O ESCANEAYA PRO` | `MAIS COM O ESCANEAYA PRO, E SEM ANÚNCIOS` |
| El párrafo «PRIVACIDADE DE VERDADE» | `Seus documentos são processados no seu celular e não vão para nenhum servidor: só saem quando você compartilha ou salva uma cópia. Não pedimos conta. A versão grátis mostra alguns poucos anúncios do Google, que nunca recebem seus documentos nem o que eles dizem.` |

### English (US)

| Donde dice | Pon |
| --- | --- |
| `★ No ads, no watermark and no account.` | `★ No watermark and no account. Just a few ads, which go away with Pro.` |
| `MORE WITH ESCANEAYA PRO` | `MORE WITH ESCANEAYA PRO, WITHOUT ADS` |
| El párrafo «REAL PRIVACY» | `Your documents are processed on your phone and aren’t uploaded to any server: they only leave it when you share them or save a backup. No account needed. The free version shows a few ads from Google, which never get your documents or what they say.` |

### Notas de la versión 1.5.0

```
<es-419>
Mejoras y correcciones. Para que escanear siga siendo gratis y sin límite, la versión gratis ahora muestra unos pocos anuncios. Con Pro no hay ninguno.
</es-419>
<pt-BR>
Melhorias e correções. Para que escanear continue grátis e sem limite, a versão grátis agora mostra alguns poucos anúncios. Com o Pro não há nenhum.
</pt-BR>
<en-US>
Improvements and fixes. To keep scanning free and unlimited, the free version now shows a few ads. With Pro there are none.
</en-US>
```
