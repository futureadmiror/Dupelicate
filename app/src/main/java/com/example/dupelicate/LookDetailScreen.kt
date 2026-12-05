package com.example.dupelicate

import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import java.util.Locale

data class Dupe(
    val title: String,
    val price: Double,
    val link: String,
    val thumbnail: String,
    val source: String
)

// A dupe someone else asked the owner to approve
data class Suggestion(
    val id: String,
    val title: String,
    val price: Double,
    val link: String,
    val thumbnail: String,
    val source: String,
    val byName: String
)

data class LookItem(
    val id: String,
    val name: String,
    val brand: String,
    val category: String,
    val shade: String,
    val price: Double,
    val link: String,
    val imageUrl: String,
    val dupes: List<Dupe>,
    val suggestions: List<Suggestion>
)

private fun money(v: Double) = "$" + String.format(Locale.US, "%.2f", v)

private fun openLink(handler: UriHandler, link: String) {
    val url = if (link.startsWith("http")) link else "https://$link"
    try { handler.openUri(url) } catch (_: Exception) { }
}

// Deletes a look and everything under it. Firestore does not remove sub-collections on its own,
// so dupe suggestions, items, and comments are deleted first, then the look itself.
// The photo stays in Cloudinary: deleting there needs your secret key, which must never be in the app.
suspend fun deleteLookEverywhere(lookId: String) {
    val db = FirebaseFirestore.getInstance()
    val lookRef = db.collection("looks").document(lookId)

    // Suggestions live under each item
    lookRef.collection("items").get().await().documents.forEach { item ->
        val suggestions = item.reference.collection("suggestions").get().await().documents
        suggestions.chunked(400).forEach { chunk ->
            val batch = db.batch()
            chunk.forEach { batch.delete(it.reference) }
            batch.commit().await()
        }
    }

    for (sub in listOf("items", "comments")) {
        val docs = lookRef.collection(sub).get().await().documents
        docs.chunked(400).forEach { chunk ->
            val batch = db.batch()
            chunk.forEach { batch.delete(it.reference) }
            batch.commit().await()
        }
    }

    // The owner's own bookmark (other people's bookmarks clean themselves up in their Saved list)
    FirebaseAuth.getInstance().currentUser?.uid?.let { uid ->
        db.collection("users").document(uid).collection("saved").document(lookId).delete().await()
    }

    lookRef.delete().await()
}

// One product line: photo, title, details, price, and a View button
// ITEM PHOTO PLACEHOLDER: res/drawable/item_placeholder.xml is shown when there is no photo
@Composable
private fun ProductRow(
    imageUrl: String,
    title: String,
    details: String,
    priceLine: String,
    highlight: Boolean,
    onView: (() -> Unit)?
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        AsyncImage(
            model = imageUrl.ifBlank { null },
            contentDescription = title,
            contentScale = ContentScale.Crop,
            placeholder = painterResource(R.drawable.item_placeholder),
            error = painterResource(R.drawable.item_placeholder),
            fallback = painterResource(R.drawable.item_placeholder),
            modifier = Modifier.size(80.dp).clip(RoundedCornerShape(8.dp))
        )
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(title, fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (details.isNotBlank()) Text(details, fontSize = 14.sp)
            Text(priceLine, color = if (highlight) DupColors.Navy else Color.Black)
        }
        if (onView != null) {
            TextButton(onClick = onView) { Text(stringResource(R.string.action_view), color = DupColors.Navy) }
        }
    }
}

@Composable
fun LookDetailScreen(
    lookId: String,
    nav: NavActions,
    onBack: () -> Unit,
    onFindDupes: (String) -> Unit,
    onRequestDupe: (String) -> Unit,
    onEditLook: () -> Unit,
    onDeleted: () -> Unit
) {
    var look by remember { mutableStateOf<Look?>(null) }
    var items by remember { mutableStateOf<List<LookItem>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var actionError by remember { mutableStateOf<String?>(null) }
    val uriHandler = LocalUriHandler.current
    val myUid = FirebaseAuth.getInstance().currentUser?.uid
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var showDeleteDialog by remember { mutableStateOf(false) }
    var menuOpen by remember { mutableStateOf(false) }
    var manualItemId by remember { mutableStateOf<String?>(null) }
    var deleting by remember { mutableStateOf(false) }
    var deleteError by remember { mutableStateOf<String?>(null) }

    // Reloads each time this screen is shown, so new dupes and suggestions appear
    LaunchedEffect(lookId) {
        try {
            val db = FirebaseFirestore.getInstance()
            val lookDoc = db.collection("looks").document(lookId).get().await()
            val loaded = lookDoc.toLook()
            look = loaded
            val ownerView = myUid != null && myUid == loaded.ownerId

            val itemDocs = db.collection("looks").document(lookId).collection("items")
                .orderBy("createdAt", Query.Direction.ASCENDING)
                .get().await()
            items = itemDocs.documents.map { d ->
                val dupes = (d.get("dupes") as? List<*>)?.mapNotNull { entry ->
                    (entry as? Map<*, *>)?.let { m ->
                        Dupe(
                            title = m["title"] as? String ?: "",
                            price = (m["price"] as? Number)?.toDouble() ?: 0.0,
                            link = m["link"] as? String ?: "",
                            thumbnail = m["thumbnail"] as? String ?: "",
                            source = m["source"] as? String ?: ""
                        )
                    }
                } ?: emptyList()

                // Only the owner sees (and can approve) suggestions from other people
                val suggestions = if (ownerView) {
                    try {
                        d.reference.collection("suggestions")
                            .orderBy("createdAt", Query.Direction.ASCENDING)
                            .get().await().documents.map { s ->
                                Suggestion(
                                    id = s.id,
                                    title = s.getString("title") ?: "",
                                    price = s.getDouble("price") ?: 0.0,
                                    link = s.getString("link") ?: "",
                                    thumbnail = s.getString("thumbnail") ?: "",
                                    source = s.getString("source") ?: "",
                                    byName = s.getString("suggestedByName") ?: ""
                                )
                            }
                    } catch (e: Exception) {
                        emptyList()
                    }
                } else emptyList()

                LookItem(
                    id = d.id,
                    name = d.getString("name") ?: "",
                    brand = d.getString("brand") ?: "",
                    category = d.getString("category") ?: "",
                    shade = d.getString("shade") ?: "",
                    price = d.getDouble("price") ?: 0.0,
                    link = d.getString("link") ?: "",
                    imageUrl = d.getString("imageUrl") ?: "",
                    dupes = dupes,
                    suggestions = suggestions
                )
            }
        } catch (e: Exception) {
            error = e.message ?: context.getString(R.string.error_load_look)
        }
        loading = false
    }

    // Approve: the suggestion becomes a real dupe on the item, then the request is removed
    val approveSuggestion: (String, Suggestion) -> Unit = { itemId, s ->
        scope.launch {
            try {
                val itemRef = FirebaseFirestore.getInstance()
                    .collection("looks").document(lookId)
                    .collection("items").document(itemId)
                itemRef.update(
                    "dupes",
                    FieldValue.arrayUnion(
                        hashMapOf<String, Any>(
                            "title" to s.title,
                            "price" to s.price,
                            "link" to s.link,
                            "thumbnail" to s.thumbnail,
                            "source" to s.source
                        )
                    )
                ).await()
                itemRef.collection("suggestions").document(s.id).delete().await()
                items = items.map {
                    if (it.id == itemId) it.copy(
                        dupes = it.dupes + Dupe(s.title, s.price, s.link, s.thumbnail, s.source),
                        suggestions = it.suggestions.filter { x -> x.id != s.id }
                    ) else it
                }
            } catch (e: Exception) {
                actionError = e.message ?: context.getString(R.string.error_approve_dupe)
            }
        }
    }

    // Decline: just remove the request
    val declineSuggestion: (String, Suggestion) -> Unit = { itemId, s ->
        scope.launch {
            try {
                FirebaseFirestore.getInstance()
                    .collection("looks").document(lookId)
                    .collection("items").document(itemId)
                    .collection("suggestions").document(s.id).delete().await()
                items = items.map {
                    if (it.id == itemId) it.copy(suggestions = it.suggestions.filter { x -> x.id != s.id })
                    else it
                }
            } catch (e: Exception) {
                actionError = e.message ?: context.getString(R.string.error_decline_dupe)
            }
        }
    }

    // Owner types in a dupe by hand: it is added to the item right away
    val addManualDupe: (String, String, String, Double, String) -> Unit = { itemId, name, store, price, link ->
        scope.launch {
            try {
                FirebaseFirestore.getInstance()
                    .collection("looks").document(lookId)
                    .collection("items").document(itemId)
                    .update(
                        "dupes",
                        FieldValue.arrayUnion(
                            hashMapOf<String, Any>(
                                "title" to name,
                                "price" to price,
                                "link" to link,
                                "thumbnail" to "",
                                "source" to store
                            )
                        )
                    ).await()
                items = items.map {
                    if (it.id == itemId) it.copy(dupes = it.dupes + Dupe(name, price, link, "", store)) else it
                }
            } catch (e: Exception) {
                actionError = e.message ?: context.getString(R.string.error_add_dupe)
            }
        }
    }

    DupScaffold(nav = nav, selected = null, onBack = onBack) {
        Column(modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
            if (loading) {
                LoadingSpinner()
                return@Column
            }
            error?.let {
                Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(24.dp))
                return@Column
            }

            look?.let { l ->
                val isOwner = myUid != null && myUid == l.ownerId

                // The full, original photo. The owner gets a menu (3 lines) at the top left.
                Box(modifier = Modifier.fillMaxWidth()) {
                    AsyncImage(
                        model = l.imageUrl.ifBlank { null },
                        contentDescription = l.caption,
                        contentScale = ContentScale.FillWidth,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 240.dp)
                            .clip(RoundedCornerShape(24.dp))
                    )
                    if (isOwner) {
                        Box(modifier = Modifier.align(Alignment.TopStart).padding(12.dp)) {
                            IconButton(
                                onClick = { menuOpen = true },
                                modifier = Modifier.background(Color.White.copy(alpha = 0.85f), CircleShape)
                            ) {
                                // MENU ICON: res/drawable/ic_menu.xml
                                Icon(painterResource(R.drawable.ic_menu), stringResource(R.string.menu_edit_or_delete), Modifier.size(28.dp))
                            }
                            DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.edit_look)) },
                                    onClick = {
                                        menuOpen = false
                                        onEditLook()
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.delete_look), color = Color(0xFFB00020)) },
                                    onClick = {
                                        menuOpen = false
                                        showDeleteDialog = true
                                    }
                                )
                            }
                        }
                    }
                }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(DupColors.Panel, RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp))
                        .padding(16.dp)
                ) {
                    CaptionBar(l, onTagClick = nav.onTag)
                    if (l.ownerName.isNotBlank()) {
                        // Tap the name to see everything this person has posted
                        Text(
                            "@${l.ownerName}",
                            color = DupColors.Navy,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier
                                .padding(top = 8.dp)
                                .clickable { nav.onTag("@${l.ownerName}") }
                        )
                    }
                    if (l.inspiredBy.isNotBlank()) {
                        Text(stringResource(R.string.inspired_by_line, l.inspiredBy), modifier = Modifier.padding(top = 8.dp))
                    }
                    actionError?.let {
                        Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(top = 8.dp))
                    }

                    Spacer(Modifier.height(16.dp))
                    Text(stringResource(R.string.items_in_look), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(8.dp))

                    if (items.isEmpty()) Text(stringResource(R.string.no_items_tagged))

                    items.forEach { item ->
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 12.dp)
                                .background(DupColors.CardPanel, RoundedCornerShape(16.dp))
                                .padding(12.dp)
                        ) {
                            ProductRow(
                                imageUrl = item.imageUrl,
                                title = item.name,
                                details = listOf(item.brand, categoryLabel(item.category), item.shade)
                                    .filter { it.isNotBlank() }.joinToString(" \u2022 "),
                                priceLine = money(item.price),
                                highlight = false,
                                onView = if (item.link.isNotBlank()) {
                                    { openLink(uriHandler, item.link) }
                                } else null
                            )

                            if (item.dupes.isNotEmpty()) {
                                Text(stringResource(R.string.dupes_label), fontSize = 14.sp, modifier = Modifier.padding(top = 4.dp))
                                item.dupes.forEach { d ->
                                    val save = item.price - d.price
                                    ProductRow(
                                        imageUrl = d.thumbnail,
                                        title = d.title,
                                        details = "",
                                        priceLine = money(d.price) +
                                                if (save > 0) stringResource(R.string.save_amount, money(save)) else "",
                                        highlight = true,
                                        onView = { openLink(uriHandler, d.link) }
                                    )
                                }
                            }

                            // Dupes other people asked the owner to add
                            if (isOwner && item.suggestions.isNotEmpty()) {
                                Text(
                                    stringResource(R.string.waiting_approval),
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(top = 8.dp)
                                )
                                item.suggestions.forEach { s ->
                                    val save = item.price - s.price
                                    ProductRow(
                                        imageUrl = s.thumbnail,
                                        title = s.title,
                                        details = if (s.byName.isNotBlank()) stringResource(R.string.suggested_by, s.byName) else "",
                                        priceLine = money(s.price) +
                                                if (save > 0) stringResource(R.string.save_amount, money(save)) else "",
                                        highlight = true,
                                        onView = { openLink(uriHandler, s.link) }
                                    )
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.End,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        TextButton(onClick = { declineSuggestion(item.id, s) }) {
                                            Text(stringResource(R.string.action_decline), color = Color(0xFFB00020))
                                        }
                                        PillButton(
                                            text = stringResource(R.string.action_approve),
                                            color = DupColors.Navy,
                                            onClick = { approveSuggestion(item.id, s) }
                                        )
                                    }
                                }
                            }

                            Spacer(Modifier.height(8.dp))
                            if (isOwner) {
                                PillButton(
                                    text = if (item.dupes.isEmpty()) stringResource(R.string.find_dupes) else stringResource(R.string.find_another_dupe),
                                    color = DupColors.Navy,
                                    modifier = Modifier.align(Alignment.CenterHorizontally),
                                    onClick = { onFindDupes(item.id) }
                                )
                                TextButton(
                                    onClick = { manualItemId = item.id },
                                    modifier = Modifier.align(Alignment.CenterHorizontally)
                                ) { Text(stringResource(R.string.add_dupe_manually), color = DupColors.Navy) }
                            } else {
                                PillButton(
                                    text = stringResource(R.string.request_dupe),
                                    color = DupColors.Navy,
                                    modifier = Modifier.align(Alignment.CenterHorizontally),
                                    onClick = { onRequestDupe(item.id) }
                                )
                            }
                        }
                    }

                    if (items.isNotEmpty()) {
                        val total = items.sumOf { it.price }
                        val dupeTotal = items.sumOf { item ->
                            val best = item.dupes.minOfOrNull { it.price }
                            if (best != null && best < item.price) best else item.price
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(stringResource(R.string.total_line, money(total)), fontWeight = FontWeight.Bold)
                            if (dupeTotal < total) {
                                Text(stringResource(R.string.dupe_total_line, money(dupeTotal)), fontWeight = FontWeight.Bold)
                            }
                        }
                    }

                    deleteError?.let {
                        Spacer(Modifier.height(8.dp))
                        Text(it, color = MaterialTheme.colorScheme.error)
                    }
                }

                if (showDeleteDialog) {
                    AlertDialog(
                        onDismissRequest = { if (!deleting) showDeleteDialog = false },
                        containerColor = Color.White,
                        titleContentColor = Color.Black,
                        textContentColor = Color.Black,
                        title = { Text(stringResource(R.string.delete_look_title)) },
                        text = {
                            Text(stringResource(R.string.delete_look_message))
                        },
                        confirmButton = {
                            TextButton(
                                enabled = !deleting,
                                onClick = {
                                    deleting = true
                                    deleteError = null
                                    scope.launch {
                                        try {
                                            deleteLookEverywhere(lookId)
                                            showDeleteDialog = false
                                            onDeleted()
                                        } catch (e: Exception) {
                                            deleting = false
                                            showDeleteDialog = false
                                            deleteError = e.message ?: context.getString(R.string.error_delete_look)
                                        }
                                    }
                                }
                            ) {
                                Text(if (deleting) stringResource(R.string.deleting) else stringResource(R.string.action_delete), color = Color(0xFFB00020))
                            }
                        },
                        dismissButton = {
                            TextButton(enabled = !deleting, onClick = { showDeleteDialog = false }) {
                                Text(stringResource(R.string.action_cancel))
                            }
                        }
                    )
                }

                manualItemId?.let { itemId ->
                    ManualDupeDialog(
                        onDismiss = { manualItemId = null },
                        onSave = { name, store, price, link ->
                            manualItemId = null
                            addManualDupe(itemId, name, store, price, link)
                        }
                    )
                }

                CommentsSection(lookId = lookId)
            }
        }
    }
}