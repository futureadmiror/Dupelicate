package com.example.dupelicate

import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.google.firebase.Timestamp
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.launch
import java.util.Locale

private val CATEGORIES = listOf("Clothing", "Shoes", "Accessories", "Makeup", "Skincare")

@Composable
fun TagItemsScreen(lookId: String, nav: NavActions, onDone: () -> Unit) {
    val db = FirebaseFirestore.getInstance()
    val scope = rememberCoroutineScope()
    val context = LocalContext.current

    var name by remember { mutableStateOf("") }
    var brand by remember { mutableStateOf("") }
    var category by remember { mutableStateOf(CATEGORIES[0]) }
    var shade by remember { mutableStateOf("") }
    var price by remember { mutableStateOf("") }
    var link by remember { mutableStateOf("") }
    var itemImage by remember { mutableStateOf("") }
    var menuOpen by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var saving by remember { mutableStateOf(false) }
    val added = remember { mutableStateListOf<String>() }

    // "Search for item online" panel
    var showSearch by remember { mutableStateOf(false) }
    var onlineQuery by remember { mutableStateOf("") }
    var onlineResults by remember { mutableStateOf<List<ShopResult>>(emptyList()) }
    var onlineLoading by remember { mutableStateOf(false) }
    var onlineSearched by remember { mutableStateOf(false) }
    var onlineError by remember { mutableStateOf<String?>(null) }
    var autoNote by remember { mutableStateOf<String?>(null) }

    val runOnlineSearch: () -> Unit = {
        if (onlineQuery.isBlank()) {
            onlineError = context.getString(R.string.error_describe_item)
        } else {
            onlineLoading = true
            onlineError = null
            scope.launch {
                try {
                    onlineResults = searchShopping(onlineQuery.trim())
                    onlineSearched = true
                } catch (e: Exception) {
                    onlineError = e.message ?: context.getString(R.string.error_search_failed)
                }
                onlineLoading = false
            }
        }
    }

    DupScaffold(nav = nav, selected = NavTab.Post) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(16.dp)
        ) {
            // The gray "Search for item online" box from the design
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color(0xFFC8CFDA))
                    .clickable { showSearch = !showSearch }
                    .padding(vertical = 16.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(stringResource(R.string.search_item_online), fontSize = 18.sp)
            }

            if (showSearch) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp)
                        .background(Color.White, RoundedCornerShape(12.dp))
                        .padding(12.dp)
                ) {
                    OutlinedTextField(
                        value = onlineQuery,
                        onValueChange = { onlineQuery = it },
                        placeholder = { Text(stringResource(R.string.hint_online_search)) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = { runOnlineSearch() }),
                        enabled = !saving,
                        colors = dupFieldColors(),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(8.dp))
                    PillButton(
                        text = if (onlineLoading) stringResource(R.string.searching) else stringResource(R.string.action_search),
                        enabled = !onlineLoading,
                        color = DupColors.Navy,
                        modifier = Modifier.fillMaxWidth(),
                        onClick = runOnlineSearch
                    )
                    if (onlineLoading) LoadingSpinner()
                    onlineError?.let {
                        Spacer(Modifier.height(8.dp))
                        Text(it, color = MaterialTheme.colorScheme.error)
                    }
                    if (onlineSearched && onlineResults.isEmpty()) {
                        Spacer(Modifier.height(8.dp))
                        Text(stringResource(R.string.no_results_prices))
                    }
                    onlineResults.forEach { r ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    // Tap a result to fill in the form
                                    name = r.title.take(60)
                                    brand = r.source
                                    price = String.format(Locale.US, "%.2f", r.price)
                                    link = r.link
                                    itemImage = r.thumbnail
                                    autoNote = context.getString(R.string.filled_from, r.source)
                                    showSearch = false
                                }
                                .padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            AsyncImage(
                                model = r.thumbnail.ifBlank { null },
                                contentDescription = r.title,
                                contentScale = ContentScale.Crop,
                                placeholder = painterResource(R.drawable.item_placeholder),
                                error = painterResource(R.drawable.item_placeholder),
                                fallback = painterResource(R.drawable.item_placeholder),
                                modifier = Modifier.size(56.dp).clip(RoundedCornerShape(8.dp))
                            )
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(r.title, maxLines = 2, overflow = TextOverflow.Ellipsis, fontSize = 14.sp)
                                Text(
                                    "${r.source}  \u2022  ${r.priceText.ifBlank { r.price.toString() }}",
                                    fontSize = 13.sp,
                                    color = DupColors.Navy
                                )
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(8.dp))

            // The item form
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color.White, RoundedCornerShape(16.dp))
                    .padding(16.dp)
            ) {
                Text(stringResource(R.string.tag_items_intro))
                autoNote?.let {
                    Spacer(Modifier.height(4.dp))
                    Text(it, color = DupColors.Navy, fontSize = 13.sp)
                }
                if (added.isNotEmpty()) {
                    Spacer(Modifier.height(8.dp))
                    Text(stringResource(R.string.added_so_far), fontWeight = FontWeight.Medium)
                    added.forEach { Text("\u2022 $it") }
                }

                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(stringResource(R.string.hint_item_name)) },
                    singleLine = true,
                    enabled = !saving,
                    colors = dupFieldColors(),
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    value = brand,
                    onValueChange = { brand = it },
                    label = { Text(stringResource(R.string.hint_brand)) },
                    singleLine = true,
                    enabled = !saving,
                    colors = dupFieldColors(),
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(12.dp))

                Box {
                    OutlinedButton(onClick = { menuOpen = true }, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.category_label, categoryLabel(category)))
                    }
                    DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                        CATEGORIES.forEach { option ->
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
                Spacer(Modifier.height(12.dp))

                OutlinedTextField(
                    value = shade,
                    onValueChange = { shade = it },
                    placeholder = { Text(stringResource(R.string.hint_shade_makeup)) },
                    singleLine = true,
                    enabled = !saving,
                    colors = dupFieldColors(),
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    value = price,
                    onValueChange = { price = it },
                    label = { Text(stringResource(R.string.hint_price)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    enabled = !saving,
                    colors = dupFieldColors(),
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    value = link,
                    onValueChange = { link = it },
                    placeholder = { Text(stringResource(R.string.hint_store_link)) },
                    singleLine = true,
                    enabled = !saving,
                    colors = dupFieldColors(),
                    modifier = Modifier.fillMaxWidth()
                )

                error?.let {
                    Spacer(Modifier.height(8.dp))
                    Text(it, color = MaterialTheme.colorScheme.error)
                }

                Spacer(Modifier.height(16.dp))
                PillButton(
                    text = if (saving) stringResource(R.string.saving) else stringResource(R.string.add_item),
                    enabled = !saving,
                    color = DupColors.Navy,
                    modifier = Modifier.fillMaxWidth(),
                    onClick = {
                        val priceValue = price.trim().toDoubleOrNull()
                        if (name.isBlank()) {
                            error = context.getString(R.string.error_need_name)
                        } else if (priceValue == null) {
                            error = context.getString(R.string.error_need_price)
                        } else {
                            saving = true
                            error = null

                            val item = hashMapOf<String, Any>(
                                "name" to name.trim(),
                                "brand" to brand.trim(),
                                "category" to category,
                                "shade" to shade.trim(),
                                "price" to priceValue,
                                "link" to link.trim(),
                                "imageUrl" to itemImage,
                                "createdAt" to Timestamp.now()
                            )
                            val lookRef = db.collection("looks").document(lookId)
                            lookRef.collection("items").add(item)
                                .addOnSuccessListener {
                                    // Remember which categories this look contains (used by the profile filter)
                                    lookRef.update("categories", FieldValue.arrayUnion(category))
                                    added.add("${name.trim()} - $" + String.format(Locale.US, "%.2f", priceValue))
                                    name = ""; brand = ""; shade = ""; price = ""; link = ""
                                    itemImage = ""; autoNote = null
                                    saving = false
                                }
                                .addOnFailureListener { e ->
                                    saving = false
                                    error = e.message ?: context.getString(R.string.error_save_item)
                                }
                        }
                    }
                )

                if (saving) LoadingSpinner()
                Spacer(Modifier.height(8.dp))
                OutlinedButton(onClick = onDone, enabled = !saving, modifier = Modifier.fillMaxWidth()) {
                    Text(if (added.isEmpty()) stringResource(R.string.skip_for_now) else stringResource(R.string.action_done))
                }
            }
        }
    }
}