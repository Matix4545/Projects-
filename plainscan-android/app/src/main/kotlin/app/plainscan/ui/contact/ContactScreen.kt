package app.plainscan.ui.contact

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import app.plainscan.R
import app.plainscan.contact.BusinessCard
import app.plainscan.contact.CardPhone
import app.plainscan.data.ScanDocument
import app.plainscan.ui.common.BottomPanel
import app.plainscan.ui.common.InkSurface
import app.plainscan.ui.common.InkTopBar
import app.plainscan.ui.common.MainButton
import app.plainscan.ui.common.PageImage
import app.plainscan.ui.common.PaperArt
import app.plainscan.ui.common.Pill
import app.plainscan.ui.common.ScanLine
import app.plainscan.ui.common.SideButton
import app.plainscan.ui.common.imageAspect
import app.plainscan.ui.library.sampleDocuments
import app.plainscan.ui.theme.PlainScanTheme
import app.plainscan.ui.theme.Tint
import app.plainscan.ui.theme.accents

/** What was read off a business card, next to its picture, to be corrected and saved as a contact. */
@Composable
fun ContactScreen(
  doc: ScanDocument,
  state: ContactState,
  busy: Boolean,
  snackbarHostState: SnackbarHostState,
  onBack: () -> Unit,
  onRetry: () -> Unit,
  onChange: (BusinessCard) -> Unit,
  onOpenPage: (Int) -> Unit,
  onSave: () -> Unit,
  onShare: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val ready = state as? ContactState.Ready
  Scaffold(
    modifier = modifier.imePadding(),
    topBar = {
      InkTopBar(
        title = stringResource(R.string.contact_title),
        subtitle = doc.title,
        onBack = onBack,
        busy = busy || state is ContactState.Reading,
        line = ready == null,
      )
    },
    bottomBar = {
      if (ready != null) {
        val useful = ready.card.tidy().let { it.title.isNotEmpty() || it.phones.isNotEmpty() || it.emails.isNotEmpty() }
        BottomPanel {
          Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            SideButton(R.drawable.ic_share, stringResource(R.string.contact_share), onShare, enabled = useful && !busy)
            MainButton(
              text = stringResource(R.string.contact_save),
              icon = R.drawable.ic_contact,
              onClick = onSave,
              enabled = useful,
              modifier = Modifier.weight(1f),
            )
          }
        }
      }
    },
    snackbarHost = { SnackbarHost(snackbarHostState) },
  ) { padding ->
    when (state) {
      ContactState.Reading -> Reading(Modifier.padding(padding))
      is ContactState.Failed -> Problem(stringResource(state.message), onRetry, Modifier.padding(padding))
      is ContactState.Ready ->
        Column(Modifier.padding(padding).fillMaxSize().verticalScroll(rememberScrollState())) {
          Header(doc, state.card, busy, onOpenPage)
          Text(
            stringResource(if (state.found) R.string.contact_check else R.string.contact_empty),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 8.dp),
          )
          Fields(state.card, onChange)
        }
    }
  }
}

@Composable
private fun Reading(modifier: Modifier) {
  Column(modifier.fillMaxSize().padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
    PaperArt(working = true)
    Spacer(Modifier.height(28.dp))
    Text(stringResource(R.string.contact_reading), style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
    Text(
      stringResource(R.string.statement_reading_body),
      style = MaterialTheme.typography.bodyMedium,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
      textAlign = TextAlign.Center,
      modifier = Modifier.padding(top = 6.dp, bottom = 22.dp),
    )
    LinearProgressIndicator(Modifier.fillMaxWidth())
  }
}

@Composable
private fun Problem(message: String, onRetry: () -> Unit, modifier: Modifier) {
  Column(modifier.fillMaxSize().padding(28.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
    Icon(painterResource(R.drawable.ic_alert), contentDescription = null, tint = MaterialTheme.accents.warn, modifier = Modifier.size(52.dp))
    Text(message, style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center, modifier = Modifier.padding(vertical = 18.dp))
    MainButton(stringResource(R.string.try_again), onRetry)
  }
}

/** The person as the contact will read, beside the card itself to compare. */
@Composable
private fun Header(doc: ScanDocument, card: BusinessCard, busy: Boolean, onOpenPage: (Int) -> Unit) {
  InkSurface {
    Column {
      Column(Modifier.padding(start = 18.dp, end = 18.dp, top = 4.dp, bottom = 18.dp)) {
        Text(
          card.title.ifBlank { stringResource(R.string.contact_tool) },
          style = MaterialTheme.typography.headlineMedium,
          maxLines = 2,
          overflow = TextOverflow.Ellipsis,
        )
        val about = listOf(card.jobTitle, card.company.takeIf { card.name.isNotBlank() }.orEmpty()).filter(String::isNotBlank)
        if (about.isNotEmpty()) {
          Text(about.joinToString(" · "), style = MaterialTheme.typography.bodyMedium, color = Tint.OnInkSoft, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        Row(Modifier.padding(top = 14.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
          val sides = doc.pages.take(2)
          sides.forEachIndexed { i, page ->
            val file = doc.pageFile(page)
            val shape = remember(file) { (1 / imageAspect(file)).coerceIn(0.4f, 2.5f) }
            Box(Modifier.weight(1f).height(if (sides.size == 1) 176.dp else 104.dp)) {
              PageImage(
                file = file,
                maxSide = 720,
                contentDescription = stringResource(R.string.page_number, i + 1),
                modifier = Modifier.aspectRatio(shape).clip(MaterialTheme.shapes.small).clickable { onOpenPage(i) },
              )
            }
          }
        }
      }
      ScanLine(busy = busy)
    }
  }
}

@Composable
private fun Fields(card: BusinessCard, onChange: (BusinessCard) -> Unit) {
  Column(Modifier.padding(horizontal = 16.dp).padding(bottom = 20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
    Field(R.string.contact_name, card.name, { onChange(card.copy(name = it)) }, words = true)
    Field(R.string.contact_company, card.company, { onChange(card.copy(company = it)) }, words = true)
    Field(R.string.contact_job, card.jobTitle, { onChange(card.copy(jobTitle = it)) }, words = true)
    card.phones.forEachIndexed { i, phone ->
      fun with(changed: CardPhone?) = onChange(card.copy(phones = card.phones.toMutableList().apply { if (changed == null) removeAt(i) else set(i, changed) }))
      Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Field(
          R.string.contact_phone,
          phone.number,
          { with(phone.copy(number = it)) },
          Modifier.weight(1f),
          keyboard = KeyboardType.Phone,
          note = if (',' in phone.number) R.string.contact_extension else null,
          onRemove = { with(null) },
        )
        KindPicker(phone.kind) { with(phone.copy(kind = it)) }
      }
    }
    card.emails.forEachIndexed { i, email ->
      Field(
        R.string.contact_email,
        email,
        { onChange(card.copy(emails = card.emails.toMutableList().apply { set(i, it) })) },
        keyboard = KeyboardType.Email,
        onRemove = { onChange(card.copy(emails = card.emails.filterIndexed { j, _ -> j != i })) },
      )
    }
    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
      AddButton(R.string.contact_add_phone) { onChange(card.copy(phones = card.phones + CardPhone("", CardPhone.Kind.MOBILE))) }
      AddButton(R.string.contact_add_email) { onChange(card.copy(emails = card.emails + "")) }
    }
    Field(R.string.contact_web, card.website, { onChange(card.copy(website = it)) }, keyboard = KeyboardType.Uri)
    Field(R.string.contact_address, card.address, { onChange(card.copy(address = it)) }, words = true, lines = 4)
  }
}

@Composable
private fun Field(
  label: Int,
  value: String,
  onChange: (String) -> Unit,
  modifier: Modifier = Modifier,
  words: Boolean = false,
  keyboard: KeyboardType = KeyboardType.Text,
  lines: Int = 1,
  note: Int? = null,
  onRemove: (() -> Unit)? = null,
) {
  OutlinedTextField(
    value = value,
    onValueChange = onChange,
    label = { Text(stringResource(label)) },
    supportingText = if (note == null) null else ({ Text(stringResource(note)) }),
    singleLine = lines == 1,
    maxLines = lines,
    shape = MaterialTheme.shapes.medium,
    keyboardOptions =
      KeyboardOptions(
        capitalization = if (words) KeyboardCapitalization.Words else KeyboardCapitalization.None,
        autoCorrectEnabled = false,
        keyboardType = keyboard,
        imeAction = if (lines == 1) ImeAction.Next else ImeAction.Default,
      ),
    trailingIcon =
      if (onRemove == null) null
      else
        ({
          IconButton(onClick = onRemove) {
            Icon(painterResource(R.drawable.ic_close), contentDescription = stringResource(R.string.contact_remove, value), modifier = Modifier.size(20.dp))
          }
        }),
    modifier = modifier.fillMaxWidth(),
  )
}

/** Mobile, work or fax: what the phone will be listed as. */
@Composable
private fun KindPicker(kind: CardPhone.Kind, onPick: (CardPhone.Kind) -> Unit) {
  var open by remember { mutableStateOf(false) }
  Box(Modifier.padding(top = 15.dp)) {
    Pill(stringResource(kind.label), selected = false, onClick = { open = true }, modifier = Modifier.width(98.dp).testTag("phone_kind"))
    DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
      for (option in CardPhone.Kind.entries) {
        DropdownMenuItem(
          text = { Text(stringResource(option.label)) },
          onClick = {
            open = false
            onPick(option)
          },
        )
      }
    }
  }
}

@Composable
private fun AddButton(label: Int, onClick: () -> Unit) {
  TextButton(onClick = onClick) {
    Icon(painterResource(R.drawable.ic_add), contentDescription = null, modifier = Modifier.size(18.dp))
    Spacer(Modifier.width(6.dp))
    Text(stringResource(label))
  }
}

@Preview(showBackground = true, widthDp = 400, heightDp = 900)
@Composable
private fun ContactPreview() {
  PlainScanTheme {
    ContactScreen(
      doc = sampleDocuments()[0],
      state =
        ContactState.Ready(
          BusinessCard(
            "Ana López García",
            "Constructora del Valle",
            "Directora de Proyectos",
            listOf(CardPhone("55 5555 0100", CardPhone.Kind.WORK)),
            listOf("ana@example.com"),
          ),
          found = true,
        ),
      busy = false,
      snackbarHostState = remember { SnackbarHostState() },
      onBack = {},
      onRetry = {},
      onChange = {},
      onOpenPage = {},
      onSave = {},
      onShare = {},
    )
  }
}
