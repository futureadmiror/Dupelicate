package com.example.dupelicate

import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import coil.compose.AsyncImage
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.SetOptions
import kotlinx.coroutines.launch
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.tasks.await

private val PROFILE_CATEGORIES = listOf("Clothing", "Shoes", "Accessories", "Makeup", "Skincare")

@Composable
fun ProfileScreen(
    nav: NavActions,
    onOpenLook: (String) -> Unit,
    onSaved: () -> Unit,
    onSignOut: () -> Unit
) {
    val db = FirebaseFirestore.getInstance()
    val uid = FirebaseAuth.getInstance().currentUser?.uid

    var username by remember { mutableStateOf("") }
    var looks by remember { mutableStateOf<List<Look>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var filter by remember { mutableStateOf<String?>(null) }
    var menuOpen by remember { mutableStateOf(false) }
    var photoUrl by remember { mutableStateOf("") }
    var uploading by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    // Pick a new profile photo upload it and save it on the user's profile
    val photoPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null && uid != null) {
            uploading = true
            scope.launch {
                try {
                    val url = uploadToCloudinary(context, uri)
                    db.collection("users").document(uid)
                        .set(mapOf("photoUrl" to url), SetOptions.merge()).await()
                    photoUrl = url
                } catch (e: Exception) {
                    error = e.message ?: context.getString(R.string.error_update_photo)
                }
                uploading = false
            }
        }
    }

    LaunchedEffect(uid) {
        if (uid == null) {
            loading = false
            return@LaunchedEffect
        }
        try {
            val userDoc = db.collection("users").document(uid).get().await()
            username = userDoc.getString("username") ?: ""
            photoUrl = userDoc.getString("photoUrl") ?: ""
            looks = db.collection("looks").whereEqualTo("ownerId", uid)
                .get().await().documents
                .sortedByDescending { it.getTimestamp("createdAt")?.seconds ?: 0L }
                .map { it.toLook() }
        } catch (e: Exception) {
            error = e.message ?: context.getString(R.string.error_load_profile)
        }
        loading = false
    }

    // Looks that contain at least one item in the chosen category
    val shown = filter?.let { f -> looks.filter { look -> look.categories.any { it.equals(f, true) } } } ?: looks

    DupScaffold(
        nav = nav,
        selected = NavTab.Profile,
        topActions = {
            Box {
                IconButton(onClick = { menuOpen = true }) {
                    // MENU ICON
                    Icon(painterResource(R.drawable.ic_menu), stringResource(R.string.menu_desc), Modifier.size(32.dp))
                }
                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.saved_looks)) },
                        onClick = {
                            menuOpen = false
                            onSaved()
                        }
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.menu_sign_out)) },
                        onClick = {
                            menuOpen = false
                            onSignOut()
                        }
                    )
                }
            }
        }
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier.padding(16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    // PROFILE PHOTO
                    AsyncImage(
                        model = photoUrl.ifBlank { null },
                        contentDescription = stringResource(R.string.profile_photo),
                        contentScale = ContentScale.Crop,
                        placeholder = painterResource(R.drawable.avatar_placeholder),
                        error = painterResource(R.drawable.avatar_placeholder),
                        fallback = painterResource(R.drawable.avatar_placeholder),
                        modifier = Modifier
                            .size(88.dp)
                            .clip(CircleShape)
                            .clickable(enabled = !uploading) {
                                photoPicker.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                )
                            }
                    )
                    Text(
                        if (uploading) stringResource(R.string.uploading) else stringResource(R.string.change_photo),
                        fontSize = 12.sp,
                        color = DupColors.Navy
                    )
                }
                Spacer(Modifier.width(16.dp))
                Column {
                    Text(
                        if (username.isNotBlank()) "@$username" else stringResource(R.string.your_profile),
                        style = MaterialTheme.typography.headlineSmall
                    )
                    if (loading || uploading) {
                        CircularProgressIndicator(modifier = Modifier.size(24.dp), color = DupColors.Navy)
                    } else {
                        Text(stringResource(R.string.looks_count, shown.size))
                    }
                    filter?.let {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(stringResource(R.string.showing_filter, categoryLabel(it)))
                            TextButton(onClick = { filter = null }) { Text(stringResource(R.string.action_clear)) }
                        }
                    }
                    error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                }
            }

            // Three-column photo grid on black lines, like the design
            Box(
                modifier = Modifier.weight(1f).fillMaxWidth().background(Color.Black)
            ) {
                if (!loading && shown.isEmpty()) {
                    Text(
                        if (filter == null) stringResource(R.string.profile_empty)
                        else stringResource(R.string.feed_empty_filter, categoryLabel(filter ?: "")),
                        color = Color.White,
                        modifier = Modifier.padding(24.dp)
                    )
                } else {
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(3),
                        contentPadding = PaddingValues(6.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        items(shown, key = { it.id }) { look ->
                            LookImage(
                                url = look.shownUrl,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .aspectRatio(0.7f)
                                    .clickable { onOpenLook(look.id) }
                            )
                        }
                    }
                }
            }
        }
    }
}