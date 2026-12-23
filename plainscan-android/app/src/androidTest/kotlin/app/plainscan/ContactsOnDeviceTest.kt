package app.plainscan

import android.content.Context
import android.content.Intent
import android.view.accessibility.AccessibilityNodeInfo
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.plainscan.contact.BusinessCard
import app.plainscan.contact.CardPhone
import app.plainscan.share.Contacts
import org.junit.Assert.assertEquals
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

/** That the phone's own Contacts app understands what [Contacts.insert] hands it. Needs a phone that has one. */
@RunWith(AndroidJUnit4::class)
class ContactsOnDeviceTest {
  private val automation = InstrumentationRegistry.getInstrumentation().uiAutomation

  private fun texts(node: AccessibilityNodeInfo?): List<String> =
    if (node == null) emptyList() else listOfNotNull(node.text?.toString()) + (0 until node.childCount).flatMap { texts(node.getChild(it)) }

  @Test
  fun theContactsAppOpensWithTheCardFilledIn() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val card =
      BusinessCard(
        name = "Ana López García",
        company = "Constructora del Valle",
        jobTitle = "Directora de Proyectos",
        phones = listOf(CardPhone("55 5555 0100,12", CardPhone.Kind.WORK), CardPhone("55 5555 0199", CardPhone.Kind.MOBILE)),
        emails = listOf("ana.lopez@delvalle.example.com"),
        website = "www.delvalle.example.com",
        address = "Av. Ejemplo 123, Piso 4",
      )
    val intent = Contacts.insert(card).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    assumeTrue(intent.resolveActivity(context.packageManager) != null)
    context.startActivity(intent)

    // Fields further down may need scrolling to; these are at the top on any phone.
    // Many Contacts apps split the name into several fields.
    val expected = card.name.split(" ") + card.company + card.jobTitle
    val deadline = System.currentTimeMillis() + 60_000
    var seen: List<String>
    do {
      Thread.sleep(500)
      seen = texts(automation.rootInActiveWindow)
    } while (!expected.all { it in seen.joinToString("\n") } && System.currentTimeMillis() < deadline)
    assertEquals("On screen: $seen", expected, expected.filter { it in seen.joinToString("\n") })
  }
}
