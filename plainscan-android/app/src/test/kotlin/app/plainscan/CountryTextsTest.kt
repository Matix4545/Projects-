package app.plainscan

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.plainscan.data.AppLanguage
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** That a phone from each country gets the texts written for it. */
@RunWith(AndroidJUnit4::class)
class CountryTextsTest {
  @After
  fun backToMexico() {
    AppLanguage.current = AppLanguage.SPANISH
    AppLanguage.country = "MX"
  }

  private fun expect(country: String, idCard: String, portal: String) {
    val container = ApplicationProvider.getApplicationContext<TestApp>().container
    assertEquals(idCard, container.getString(R.string.errand_id_card))
    assertEquals(portal, container.getString(R.string.size_portal_short))
    assertEquals(country, AppLanguage.country)
  }

  @Test @Config(qualifiers = "es-rMX") fun mexico() = expect("MX", "INE lista para entregar", "SAT / IMSS")

  /** Many phones sold in Mexico come set to one of these. */
  @Test @Config(qualifiers = "es-rUS") fun spanishOfTheUnitedStates() = expect("MX", "INE lista para entregar", "SAT / IMSS")

  @Test @Config(qualifiers = "b+es+419") fun spanishOfLatinAmerica() = expect("MX", "INE lista para entregar", "SAT / IMSS")

  @Test @Config(qualifiers = "es-rCO") fun colombia() = expect("CO", "Cédula o DNI para entregar", "Portales")

  @Test @Config(qualifiers = "es-rAR") fun argentina() = expect("AR", "Cédula o DNI para entregar", "Portales")

  @Test @Config(qualifiers = "es-rES") fun spain() = expect("ES", "Cédula o DNI para entregar", "Portales")

  @Test @Config(qualifiers = "pt-rBR") fun brazil() = expect("BR", "RG ou CNH para entregar", "Portais")

  @Test @Config(qualifiers = "pt-rPT") fun portugal() = expect("BR", "RG ou CNH para entregar", "Portais")

  @Test @Config(qualifiers = "en-rUS") fun unitedStates() = expect("US", "ID copy, ready to hand in", "Uploads")

  /** A language the app doesn't speak. */
  @Test @Config(qualifiers = "fr-rFR") fun france() = expect("FR", "ID copy, ready to hand in", "Uploads")
}
