package com.example.dupelicate

import androidx.compose.ui.res.stringResource
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import coil.compose.AsyncImage
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import java.io.File
import java.util.Locale

private val EDIT_CATEGORIES = listOf("Clothing", "Shoes", "Accessories", "Makeup", "Skincare")

data class EditableItem(
    val id: String,
    val name: String,
    val brand: String,
    val category: String,
    val shade: String,
    val price: Double,
    val link: String,
    val imageUrl: String
)

private suspend fun loadEditableItems(lookId: String): List<EditableItem> =
    FirebaseFirestore.getInstance().collection("looks").document(lookId).collection("items")
        .orderBy("createdAt", Query.Direction.ASCENDING)
        .get().await().documents.map { d ->
            EditableItem(
                id = d.id,
                name = d.getString("name") ?: "",
                brand = d.getString("brand") ?: "",
                category = d.getString("category") ?: EDIT_CATEGORIES[0],
                shade = d.getString("shade") ?: "",
                price = d.getDouble("price") ?: 0.0,
                link = d.getString("link") ?: "",
                imageUrl = d.getString("imageUrl") ?: ""
            )
        }

// Keeps the look's "categories" list in step with its items
private suspend fun syncCategories(lookId: String) {
    val db = FirebaseFirestore.getInstance()
    val categories = db.collection("looks").document(lookId).collection("items")
        .get().await().documents.mapNotNull { it.getString("category") }.distinct()
    db.collection("looks").document(lookId).update("categories", categories).await()
}

@Composable
private fun ItemEditorDialog(
    initial: EditableItem?,
    onSave: (EditableItem) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    var name by remember { mutableStateOf(initial?.name ?: "") }
    var brand by remember { mutableStateOf(initial?.brand ?: "") }
    var category by remember { mutableStateOf(initial?.category ?: EDIT_CATEGORIES[0]) }
    var shade by remember { mutableStateOf(initial?.shade ?: "") }
    var price by remember {
        mutableStateOf(initial?.let { String.format(Locale.US, "%.2f", it.price) } ?: "")
    }
    var link by remember { mutableStateOf(initial?.link ?: "") }
    var menuOpen by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Color.White,
        titleContentColor = Color.Black,
        textContentColor = Color.Black,
        title = { Text(if (initial == null) stringResource(R.string.add_an_item) else stringResource(R.string.edit_item)) },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                OutlinedTextField(
                    value = name, onValueChange = { name = it },
                    label = { Text(stringResource(R.string.hint_item_name_short)) }, singleLine = true,
                    colors = dupFieldColors(), modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = brand, onValueChange = { brand = it },
                    label = { Text(stringResource(R.string.hint_brand)) }, singleLine = true,
                    colors = dupFieldColors(), modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))
                Box {
                    OutlinedButton(onClick = { menuOpen = true }, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.category_label, categoryLabel(category)))
                    }
                    DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                        EDIT_CATEGORIES.forEach { option ->
                            DropdownMenuItem(
                                text = { Text(categoryLabel(option)) },
                                onClick = {
                                    category = option
                                    menuOpen = false
                                }
                            )
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = shade, onValueChange = { shade = it },
                    label = { Text(stringResource(R.string.hint_shade_optional)) }, singleLine = true,
                    colors = dupFieldColors(), modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = price, onValueChange = { price = it },
                    label = { Text(stringResource(R.string.hint_price)) }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    colors = dupFieldColors(), modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = link, onValueChange = { link = it },
                    label = { Text(stringResource(R.string.hint_store_link)) }, singleLine = true,
                    colors = dupFieldColors(), modifier = Modifier.fillMaxWidth()
                )
                error?.let {
                    Spacer(Modifier.height(8.dp))
                    Text(it, color = MaterialTheme.colorScheme.error)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val priceValue = price.trim().toDoubleOrNull()
                if (name.isBlank()) {
                    error = context.getString(R.string.error_need_name)
                } else if (priceValue == null) {
                    error = context.getString(R.string.error_need_price)
                } else {
                    onSave(
                        EditableItem(
                            id = initial?.id ?: "",
                            name = name.trim(),
                            brand = brand.trim(),
                            category = category,
                            shade = shade.trim(),
                            price = priceValue,
                            link = link.trim(),
                            imageUrl = initial?.imageUrl ?: ""
                        )
                    )
                }
            }) { Text(stringResource(R.string.action_save), color = DupColors.Navy) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } }
    )
}

@Composable
fun EditLookScreen(lookId: String, nav: NavActions, onDone: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val db = FirebaseFirestore.getInstance()

    var loading by remember { mutableStateOf(true) }
    var loadError by remember { mutableStateOf<String?>(null) }

    var currentImageUrl by remember { mutableStateOf("") }
    var newImageUri by remember { mutableStateOf<Uri?>(null) }
    var crop by remember { mutableStateOf<PhotoCrop?>(null) }
    var currentDisplayUrl by remember { mutableStateOf("") }
    var caption by remember { mutableStateOf("") }
    var inspiredBy by remember { mutableStateOf("") }
    var tagsText by remember { mutableStateOf("") }
    var items by remember { mutableStateOf<List<EditableItem>>(emptyList()) }

    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }

    var showEditor by remember { mutableStateOf(false) }
    var editorItem by remember { mutableStateOf<EditableItem?>(null) }
    var itemToDelete by remember { mutableStateOf<EditableItem?>(null) }

    // Photo picker and camera same as the Post screen
    val picker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri -> if (uri != null) newImageUri = uri }

    var cameraUri by remember { mutableStateOf<Uri?>(null) }
    val cameraLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.TakePicture()
    ) { success -> if (success) newImageUri = cameraUri }

    LaunchedEffect(lookId) {
        try {
            val doc = db.collection("looks").document(lookId).get().await()
            val look = doc.toLook()
            if (look.ownerId != FirebaseAuth.getInstance().currentUser?.uid) {
                loadError = context.getString(R.string.error_only_own)
            } else {
                currentImageUrl = look.imageUrl
                currentDisplayUrl = look.shownUrl
                caption = look.caption
                inspiredBy = look.inspiredBy
                tagsText = look.tags.joinToString(" ") { "#$it" }
                items = loadEditableItems(lookId)
            }
        } catch (e: Exception) {
            loadError = e.message ?: context.getString(R.string.error_load_look)
        }
        loading = false
    }

    DupScaffold(nav = nav, selected = null, onBack = onDone) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(16.dp)
        ) {
            if (loading) {
                LoadingSpinner()
                return@Column
            }
            loadError?.let {
                Text(it, color = MaterialTheme.colorScheme.error)
                return@Column
            }

            // ---- Look details ----
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color.White, RoundedCornerShape(16.dp))
                    .padding(16.dp)
            ) {
                Text(stringResource(R.string.edit_look), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(12.dp))

                val pickedPhoto = newImageUri
                if (pickedPhoto != null) {
                    PhotoPositioner(photo = pickedPhoto, onCropChange = { c -> crop = c })
                } else {
                    LookImage(
                        url = currentDisplayUrl,
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(FRAME_ASPECT)
                            .clip(RoundedCornerShape(12.dp))
                    )
                }
                Spacer(Modifier.height(8.dp))
                Row(modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(
                        onClick = {
                            picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                        },
                        modifier = Modifier.weight(1f)
                    ) { Text(stringResource(R.string.change_photo)) }
                    Spacer(Modifier.width(8.dp))
                    OutlinedButton(
                        onClick = {
                            val file = File(context.cacheDir, "look_${System.currentTimeMillis()}.jpg")
                            val uri = FileProvider.getUriForFile(
                                context, "${context.packageName}.fileprovider", file
                            )
                            cameraUri = uri
                            cameraLauncher.launch(uri)
                        },
                        modifier = Modifier.weight(1f)
                    ) { Text(stringResource(R.string.take_photo)) }
                }

                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    value = caption, onValueChange = { caption = it },
                    placeholder = { Text(stringResource(R.string.hint_caption)) },
                    colors = dupFieldColors(), modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    value = inspiredBy, onValueChange = { inspiredBy = it },
                    placeholder = { Text(stringResource(R.string.hint_inspired_by)) },
                    singleLine = true,
                    colors = dupFieldColors(), modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    value = tagsText, onValueChange = { tagsText = it },
                    placeholder = { Text(stringResource(R.string.hint_hashtags)) },
                    colors = dupFieldColors(), modifier = Modifier.fillMaxWidth()
                )

                Spacer(Modifier.height(16.dp))
                PillButton(
                    text = if (busy) stringResource(R.string.saving) else stringResource(R.string.save_changes),
                    enabled = !busy,
                    color = DupColors.Navy,
                    modifier = Modifier.fillMaxWidth(),
                    onClick = {
                        busy = true
                        error = null
                        message = null
                        scope.launch {
                            try {
                                // Upload only if a new photo was chosen
                                val pickedUri = newImageUri
                                val imageUrl =
                                    if (pickedUri != null) uploadToCloudinary(context, pickedUri)
                                    else currentImageUrl

                                val tags = tagsText.split(" ", ",")
                                    .map { it.trim().removePrefix("#").lowercase() }
                                    .filter { it.isNotBlank() }

                                val updates = hashMapOf<String, Any>(
                                    "imageUrl" to imageUrl,
                                    "caption" to caption.trim(),
                                    "inspiredBy" to inspiredBy.trim(),
                                    "tags" to tags
                                )
                                if (pickedUri != null) {
                                    // A new photo: keep how it was positioned
                                    val shown = crop?.let { positionedUrl(imageUrl, it) } ?: imageUrl
                                    updates["displayUrl"] = shown
                                    currentDisplayUrl = shown
                                }
                                db.collection("looks").document(lookId).update(updates).await()

                                currentImageUrl = imageUrl
                                newImageUri = null
                                message = context.getString(R.string.changes_saved)
                            } catch (e: Exception) {
                                error = e.message ?: context.getString(R.string.error_save_changes)
                            }
                            busy = false
                        }
                    }
                )
                message?.let {
                    Spacer(Modifier.height(8.dp))
                    Text(it, color = DupColors.Navy)
                }
                error?.let {
                    Spacer(Modifier.height(8.dp))
                    Text(it, color = MaterialTheme.colorScheme.error)
                }
            }

            Spacer(Modifier.height(16.dp))

            // ---- Items ----
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color.White, RoundedCornerShape(16.dp))
                    .padding(16.dp)
            ) {
                Text(stringResource(R.string.items_in_look), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(4.dp))
                if (items.isEmpty()) Text(stringResource(R.string.no_items_yet))

                items.forEach { item ->
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(item.name, fontWeight = FontWeight.Medium)
                            val details = listOf(item.brand, item.category, item.shade)
                                .filter { it.isNotBlank() }.joinToString(" \u2022 ")
                            if (details.isNotBlank()) Text(details)
                            Text("\$" + String.format(Locale.US, "%.2f", item.price))
                        }
                        TextButton(
                            enabled = !busy,
                            onClick = {
                                editorItem = item
                                showEditor = true
                            }
                        ) { Text(stringResource(R.string.action_edit), color = DupColors.Navy) }
                        TextButton(
                            enabled = !busy,
                            onClick = { itemToDelete = item }
                        ) { Text(stringResource(R.string.action_delete), color = Color(0xFFB00020)) }
                    }
                }

                Spacer(Modifier.height(8.dp))
                OutlinedButton(
                    enabled = !busy,
                    onClick = {
                        editorItem = null
                        showEditor = true
                    },
                    modifier = Modifier.fillMaxWidth()
                ) { Text(stringResource(R.string.add_an_item)) }
            }

            Spacer(Modifier.height(16.dp))
            if (busy) LoadingSpinner()
            PillButton(
                text = stringResource(R.string.action_done),
                modifier = Modifier.fillMaxWidth(),
                onClick = onDone
            )
            Spacer(Modifier.height(16.dp))
        }

        // Add / edit an item
        if (showEditor) {
            ItemEditorDialog(
                initial = editorItem,
                onDismiss = { showEditor = false },
                onSave = { item ->
                    showEditor = false
                    busy = true
                    error = null
                    scope.launch {
                        try {
                            val col = db.collection("looks").document(lookId).collection("items")
                            val fields = hashMapOf<String, Any>(
                                "name" to item.name,
                                "brand" to item.brand,
                                "category" to item.category,
                                "shade" to item.shade,
                                "price" to item.price,
                                "link" to item.link
                            )
                            if (item.id.isBlank()) {
                                fields["imageUrl"] = ""
                                fields["createdAt"] = Timestamp.now()
                                col.add(fields).await()
                            } else {
                                col.document(item.id).update(fields).await()
                            }
                            syncCategories(lookId)
                            items = loadEditableItems(lookId)
                        } catch (e: Exception) {
                            error = e.message ?: context.getString(R.string.error_save_item)
                        }
                        busy = false
                    }
                }
            )
        }

        // Confirm before deleting an item
        itemToDelete?.let { item ->
            AlertDialog(
                onDismissRequest = { itemToDelete = null },
                containerColor = Color.White,
                titleContentColor = Color.Black,
                textContentColor = Color.Black,
                title = { Text(stringResource(R.string.delete_item_title, item.name)) },
                text = { Text(stringResource(R.string.delete_item_message)) },
                confirmButton = {
                    TextButton(onClick = {
                        itemToDelete = null
                        busy = true
                        error = null
                        scope.launch {
                            try {
                                db.collection("looks").document(lookId)
                                    .collection("items").document(item.id).delete().await()
                                syncCategories(lookId)
                                items = loadEditableItems(lookId)
                            } catch (e: Exception) {
                                error = e.message ?: context.getString(R.string.error_delete_item)
                            }
                            busy = false
                        }
                    }) { Text(stringResource(R.string.action_delete), color = Color(0xFFB00020)) }
                },
                dismissButton = { TextButton(onClick = { itemToDelete = null }) { Text(stringResource(R.string.action_cancel)) } }
            )
        }
    }
}