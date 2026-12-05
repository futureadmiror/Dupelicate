package com.example.dupelicate

import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import java.util.Locale

// Opens when someone taps "Request dupe". They search online and ask the poster to approve a dupe.
@Composable
fun SuggestDupeScreen(lookId: String, itemId: String, nav: NavActions, onBack: () -> Unit) {
    val db = FirebaseFirestore.getInstance()
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    val myUid = FirebaseAuth.getInstance().currentUser?.uid

    var itemName by remember { mutableStateOf("") }
    var itemPrice by remember { mutableStateOf(0.0) }
    var query by remember { mutableStateOf("") }
    var results by remember { mutableStateOf<List<ShopResult>>(emptyList()) }
    var searching by remember { mutableStateOf(false) }
    var searched by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val sent = remember { mutableStateListOf<String>() }
    var showManual by remember { mutableStateOf(false) }
    var manualSent by remember { mutableStateOf(false) }

    LaunchedEffect(lookId, itemId) {
        try {
            val doc = db.collection("looks").document(lookId)
                .collection("items").document(itemId).get().await()
            itemName = doc.getString("name") ?: ""
            itemPrice = doc.getDouble("price") ?: 0.0
            // Start the search box with what the item is
            query = listOf(doc.getString("brand") ?: "", itemName).filter { it.isNotBlank() }.joinToString(" ")
        } catch (e: Exception) {
            error = e.message ?: context.getString(R.string.error_load_item)
        }
    }

    val runSearch: () -> Unit = {
        if (query.isBlank()) {
            error = context.getString(R.string.error_type_search)
        } else {
            searching = true
            error = null
            scope.launch {
                try {
                    results = searchShopping(query.trim())
                    searched = true
                } catch (e: Exception) {
                    error = e.message ?: context.getString(R.string.error_search_failed)
                }
                searching = false
            }
        }
    }

    DupScaffold(nav = nav, selected = null, onBack = onBack) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(16.dp)
        ) {
            Text(
                stringResource(R.string.suggest_dupe_for, itemName),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )
            if (itemPrice > 0) Text(stringResource(R.string.original_price, "\$" + String.format(Locale.US, "%.2f", itemPrice)))
            Spacer(Modifier.height(4.dp))
            Text(stringResource(R.string.suggest_explain))
            Spacer(Modifier.height(12.dp))

            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text(stringResource(R.string.hint_search_dupe)) },
                leadingIcon = {
                    androidx.compose.material3.Icon(
                        painterResource(R.drawable.ic_search), stringResource(R.string.nav_search), Modifier.size(24.dp)
                    )
                },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { runSearch() }),
                colors = dupFieldColors(),
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(8.dp))
            PillButton(
                text = if (searching) stringResource(R.string.searching) else stringResource(R.string.action_search),
                enabled = !searching,
                color = DupColors.Navy,
                modifier = Modifier.fillMaxWidth(),
                onClick = runSearch
            )
            if (searching) LoadingSpinner()
            TextButton(
                onClick = { showManual = true },
                modifier = Modifier.align(Alignment.CenterHorizontally)
            ) {
                Text(
                    if (manualSent) stringResource(R.string.manual_sent_add_another) else stringResource(R.string.or_add_yourself),
                    color = DupColors.Navy
                )
            }

            error?.let {
                Spacer(Modifier.height(8.dp))
                Text(it, color = MaterialTheme.colorScheme.error)
            }
            if (searched && results.isEmpty()) {
                Spacer(Modifier.height(8.dp))
                Text(stringResource(R.string.no_results_prices))
            }

            Spacer(Modifier.height(12.dp))
            results.forEach { r ->
                val key = r.link.ifBlank { r.title }
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 12.dp)
                        .background(Color.White, RoundedCornerShape(16.dp))
                        .padding(12.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        AsyncImage(
                            model = r.thumbnail.ifBlank { null },
                            contentDescription = r.title,
                            contentScale = ContentScale.Crop,
                            placeholder = painterResource(R.drawable.item_placeholder),
                            error = painterResource(R.drawable.item_placeholder),
                            fallback = painterResource(R.drawable.item_placeholder),
                            modifier = Modifier.size(80.dp).clip(RoundedCornerShape(8.dp))
                        )
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(r.title, maxLines = 2, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.Medium)
                            if (r.source.isNotBlank()) Text(r.source, fontSize = 14.sp)
                            Text(
                                r.priceText.ifBlank { "\$" + String.format(Locale.US, "%.2f", r.price) } +
                                        if (itemPrice > r.price) "  \u2022  Save \$" + String.format(Locale.US, "%.2f", itemPrice - r.price) else "",
                                color = DupColors.Navy
                            )
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (r.link.isNotBlank()) {
                            TextButton(onClick = {
                                try { uriHandler.openUri(r.link) } catch (_: Exception) { }
                            }) { Text(stringResource(R.string.action_view), color = DupColors.Navy) }
                        }
                        PillButton(
                            text = if (key in sent) stringResource(R.string.sent_check) else stringResource(R.string.ask_for_approval),
                            enabled = key !in sent && myUid != null,
                            color = DupColors.Navy,
                            onClick = {
                                scope.launch {
                                    try {
                                        val name = fetchMyUsername()
                                        db.collection("looks").document(lookId)
                                            .collection("items").document(itemId)
                                            .collection("suggestions")
                                            .add(
                                                hashMapOf<String, Any>(
                                                    "title" to r.title,
                                                    "price" to r.price,
                                                    "link" to r.link,
                                                    "thumbnail" to r.thumbnail,
                                                    "source" to r.source,
                                                    "suggestedBy" to (myUid ?: ""),
                                                    "suggestedByName" to name,
                                                    "createdAt" to Timestamp.now()
                                                )
                                            ).await()
                                        sent.add(key)
                                    } catch (e: Exception) {
                                        error = e.message ?: context.getString(R.string.error_send_suggestion)
                                    }
                                }
                            }
                        )
                    }
                }
            }
            Spacer(Modifier.height(16.dp))

            if (showManual) {
                ManualDupeDialog(
                    title = stringResource(R.string.suggest_a_dupe),
                    onDismiss = { showManual = false },
                    onSave = { name, store, price, link ->
                        showManual = false
                        scope.launch {
                            try {
                                val who = fetchMyUsername()
                                db.collection("looks").document(lookId)
                                    .collection("items").document(itemId)
                                    .collection("suggestions")
                                    .add(
                                        hashMapOf<String, Any>(
                                            "title" to name,
                                            "price" to price,
                                            "link" to link,
                                            "thumbnail" to "",
                                            "source" to store,
                                            "suggestedBy" to (myUid ?: ""),
                                            "suggestedByName" to who,
                                            "createdAt" to Timestamp.now()
                                        )
                                    ).await()
                                manualSent = true
                            } catch (e: Exception) {
                                error = e.message ?: context.getString(R.string.error_send_suggestion)
                            }
                        }
                    }
                )
            }
        }
    }
}