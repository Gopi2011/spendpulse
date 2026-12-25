package com.spendpulse.ui

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.spendpulse.auth.Account
import java.io.File
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** The person's picture, or the first letter of their name. */
@Composable
internal fun Avatar(photo: File?, name: String, size: Dp, modifier: Modifier = Modifier) {
    Box(
        modifier.size(size).clip(CircleShape).background(MaterialTheme.colorScheme.onSurface),
        contentAlignment = Alignment.Center
    ) {
        if (photo != null) key(ProfilePhoto.version) {
            AsyncImage(photo, "Profile photo", Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        } else Text(
            name.trim().take(1).uppercase().ifEmpty { "\u20B9" }, fontSize = (size.value * .42f).sp,
            fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.surface
        )
    }
}

/** 4500000 shown as 45,00,000 while typing; what is stored stays plain digits. */
private val indianDigits = VisualTransformation { text ->
    val raw = text.text
    val shown = StringBuilder()
    // offsets[i] is where the i-th typed position lands in the shown text.
    val offsets = IntArray(raw.length + 1)
    raw.forEachIndexed { i, c ->
        offsets[i] = shown.length
        shown.append(c)
        val left = raw.length - i - 1
        if (left == 3 || (left > 3 && (left - 3) % 2 == 0)) shown.append(',')
    }
    offsets[raw.length] = shown.length
    TransformedText(AnnotatedString(shown.toString()), object : OffsetMapping {
        override fun originalToTransformed(offset: Int) = offsets[offset.coerceIn(0, raw.length)]
        override fun transformedToOriginal(offset: Int) = offsets.indexOfLast { it <= offset }.coerceAtLeast(0)
    })
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun EditProfileSheet(
    photo: File?, startName: String, startIncome: String,
    onPickPhoto: () -> Unit, onRemovePhoto: () -> Unit,
    onSave: (name: String, income: String) -> Unit, onDone: () -> Unit
) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var name by remember { mutableStateOf(startName) }
    var income by remember { mutableStateOf(startIncome) }
    var saved by remember { mutableStateOf(false) }
    var signingOut by remember { mutableStateOf(false) }
    val email = remember { Account.email(ctx) }
    val scheme = MaterialTheme.colorScheme
    val soft = scheme.primaryContainer.copy(alpha = .35f)

    ModalBottomSheet(
        onDismissRequest = onDone,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        dragHandle = null
    ) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).imePadding()) {
            Box(Modifier.fillMaxWidth().height(152.dp)) {
                Box(Modifier.fillMaxWidth().height(100.dp).background(soft))
                Column(Modifier.padding(start = 24.dp, top = 20.dp)) {
                    Text("Edit profile", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    Text("Stays on this phone", style = MaterialTheme.typography.bodySmall)
                }
                IconButton(
                    onClick = onDone,
                    modifier = Modifier.align(Alignment.TopEnd).padding(12.dp).background(scheme.surface, CircleShape)
                ) { Icon(Icons.Filled.Close, "Close") }
                Box(Modifier.align(Alignment.BottomCenter).size(104.dp).clickable(onClick = onPickPhoto)) {
                    Avatar(photo, name, 104.dp, Modifier.border(5.dp, scheme.primaryContainer.copy(alpha = .6f), CircleShape))
                    Box(
                        Modifier.align(Alignment.BottomEnd).size(32.dp).background(scheme.primaryContainer, CircleShape),
                        Alignment.Center
                    ) { Icon(Icons.Filled.PhotoCamera, null, Modifier.size(17.dp), tint = scheme.onPrimaryContainer) }
                }
            }
            Column(
                Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, bottom = 28.dp).animateContentSize(),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(onClick = onPickPhoto) { Text(if (photo == null) "Add photo" else "Change photo") }
                    if (photo != null) TextButton(onClick = onRemovePhoto) { Text("Remove") }
                }
                if (email != null) Row(
                    Modifier.fillMaxWidth().border(1.dp, scheme.outline, RoundedCornerShape(18.dp))
                        .padding(start = 16.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Filled.Email, null)
                    Column(Modifier.weight(1f).padding(start = 14.dp)) {
                        Text("Email \u00B7 from sign-in", style = MaterialTheme.typography.labelSmall)
                        Text(email, style = MaterialTheme.typography.titleSmall, maxLines = 1)
                    }
                    TextButton(onClick = { signingOut = true }) { Text("Sign out", color = scheme.error) }
                }
                TextField(
                    name, { name = it.take(30) }, Modifier.fillMaxWidth(), singleLine = true,
                    label = { Text("Your name") }, leadingIcon = { Icon(Icons.Filled.Person, null) },
                    shape = RoundedCornerShape(18.dp), colors = profileFieldColors()
                )
                TextField(
                    income, { income = it.filter(Char::isDigit).take(9) }, Modifier.fillMaxWidth(), singleLine = true,
                    label = { Text("Monthly income") },
                    leadingIcon = { Text("\u20B9", style = MaterialTheme.typography.titleLarge) },
                    visualTransformation = indianDigits,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    shape = RoundedCornerShape(18.dp), colors = profileFieldColors()
                )
                Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
                    listOf("25000" to "\u20B925,000", "45000" to "\u20B945,000", "60000" to "\u20B960,000").forEach { (value, label) ->
                        FilterChip(
                            selected = income == value, onClick = { income = value },
                            modifier = Modifier.weight(1f), shape = CircleShape,
                            label = { Text(label, Modifier.fillMaxWidth(), textAlign = androidx.compose.ui.text.style.TextAlign.Center) }
                        )
                    }
                }
                // Save shrinks into a tick, then the sheet closes.
                Button(
                    onClick = {
                        if (!saved) {
                            saved = true
                            onSave(name, income)
                            scope.launch { delay(650); onDone() }
                        }
                    },
                    modifier = Modifier.padding(top = 6.dp).animateContentSize()
                        .then(if (saved) Modifier.size(56.dp) else Modifier.fillMaxWidth().height(56.dp)),
                    shape = CircleShape, contentPadding = PaddingValues(0.dp)
                ) {
                    if (saved) Icon(Icons.Filled.Check, "Saved")
                    else Text("Save", fontWeight = FontWeight.Bold)
                }
            }
        }
    }

    if (signingOut) SignOutDialog({ signingOut = false }) { onDone() }
}

@Composable
private fun profileFieldColors() = TextFieldDefaults.colors(
    focusedContainerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = .35f),
    unfocusedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
    focusedIndicatorColor = Color.Transparent,
    unfocusedIndicatorColor = Color.Transparent
)

/** Asks before signing out, then goes back to the sign-in screen. */
@Composable
internal fun SignOutDialog(onDismiss: () -> Unit, onSignedOut: () -> Unit = {}) {
    val ctx = LocalContext.current
    val activity = ctx.findMainActivity()
    val scope = rememberCoroutineScope()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Sign out?") },
        text = { Text("Your payments and settings stay on this phone.") },
        confirmButton = {
            TextButton(onClick = {
                // Run on the activity: this dialog and its sheet are gone before sign-out finishes.
                activity?.signOut()
                onDismiss()
                onSignedOut()
            }) { Text("Sign out") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

/** A dialog or sheet may wrap the activity's context. */
internal tailrec fun android.content.Context.findMainActivity(): MainActivity? = when (this) {
    is MainActivity -> this
    is android.content.ContextWrapper -> baseContext.findMainActivity()
    else -> null
}
