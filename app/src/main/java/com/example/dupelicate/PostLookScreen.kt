package com.example.dupelicate

import androidx.compose.ui.res.stringResource
import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import coil.compose.AsyncImage
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.File
import java.io.IOException

// Uploads the picked image to Cloudinary and returns its public https URL

suspend fun uploadToCloudinary(context: Context, uri: Uri): String = withContext(Dispatchers.IO) {
    val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
        ?: throw IOException(context.getString(R.string.error_read_image))

    val body = MultipartBody.Builder()
        .setType(MultipartBody.FORM)
        .addFormDataPart("upload_preset", CloudinaryConfig.UPLOAD_PRESET)
        .addFormDataPart("file", "look.jpg", bytes.toRequestBody("image/jpeg".toMediaType()))
        .build()

    val request = Request.Builder()
        .url("https://api.cloudinary.com/v1_1/${CloudinaryConfig.CLOUD_NAME}/image/upload")
        .post(body)
        .build()

    OkHttpClient().newCall(request).execute().use { response ->
        val text = response.body?.string() ?: ""
        if (!response.isSuccessful) throw IOException(context.getString(R.string.error_upload_failed, text))
        JSONObject(text).getString("secure_url")
    }
}

@Composable
fun PostLookScreen(nav: NavActions, onPosted: (String) -> Unit, onCancel: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var imageUri by remember { mutableStateOf<Uri?>(null) }
    var crop by remember { mutableStateOf<PhotoCrop?>(null) }
    var caption by remember { mutableStateOf("") }
    var inspiredBy by remember { mutableStateOf("") }
    var tagsText by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var loading by remember { mutableStateOf(false) }

    // System photo picker
    val picker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri -> if (uri != null) imageUri = uri }

    // Camera: take a photo and save it to a temporary file we can upload
    var cameraUri by remember { mutableStateOf<Uri?>(null) }
    val cameraLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.TakePicture()
    ) { success -> if (success) imageUri = cameraUri }

    DupScaffold(nav = nav, selected = NavTab.Post) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(16.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color.White, RoundedCornerShape(16.dp))
                    .padding(16.dp)
            ) {
                imageUri?.let {
                    // Drag to position the photo and zoom with the slider
                    PhotoPositioner(photo = it, onCropChange = { c -> crop = c })
                    Spacer(Modifier.height(8.dp))
                }

                Row(modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(
                        onClick = {
                            picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                        },
                        enabled = !loading,
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(if (imageUri == null) stringResource(R.string.choose_photo) else stringResource(R.string.change_photo))
                    }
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
                        enabled = !loading,
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(stringResource(R.string.take_photo))
                    }
                }

                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    value = caption,
                    onValueChange = { caption = it },
                    placeholder = { Text(stringResource(R.string.hint_caption)) },
                    enabled = !loading,
                    colors = dupFieldColors(),
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    value = inspiredBy,
                    onValueChange = { inspiredBy = it },
                    placeholder = { Text(stringResource(R.string.hint_inspired_by)) },
                    singleLine = true,
                    enabled = !loading,
                    colors = dupFieldColors(),
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    value = tagsText,
                    onValueChange = { tagsText = it },
                    placeholder = { Text(stringResource(R.string.hint_hashtags)) },
                    enabled = !loading,
                    colors = dupFieldColors(),
                    modifier = Modifier.fillMaxWidth()
                )

                error?.let {
                    Spacer(Modifier.height(8.dp))
                    Text(it, color = MaterialTheme.colorScheme.error)
                }

                Spacer(Modifier.height(16.dp))
                PillButton(
                    text = if (loading) stringResource(R.string.posting) else stringResource(R.string.post_look_and_add_items),
                    enabled = !loading,
                    color = DupColors.Navy,
                    modifier = Modifier.fillMaxWidth(),
                    onClick = {
                        val uri = imageUri
                        if (uri == null) {
                            error = context.getString(R.string.error_choose_photo)
                        } else {
                            loading = true
                            error = null
                            scope.launch {
                                try {
                                    val imageUrl = uploadToCloudinary(context, uri)
                                    val ownerName = fetchMyUsername()
                                    // The original photo is kept. This is the version the poster positioned.
                                    val displayUrl = crop?.let { positionedUrl(imageUrl, it) } ?: imageUrl

                                    // "#Y2K, #drugstore" -> ["y2k", "drugstore"]
                                    val tags = tagsText.split(" ", ",")
                                        .map { it.trim().removePrefix("#").lowercase() }
                                        .filter { it.isNotBlank() }

                                    val look = hashMapOf<String, Any>(
                                        "ownerId" to FirebaseAuth.getInstance().currentUser!!.uid,
                                        "ownerName" to ownerName,
                                        "imageUrl" to imageUrl,
                                        "displayUrl" to displayUrl,
                                        "caption" to caption.trim(),
                                        "inspiredBy" to inspiredBy.trim(),
                                        "tags" to tags,
                                        "categories" to emptyList<String>(),
                                        "createdAt" to Timestamp.now()
                                    )
                                    val ref = FirebaseFirestore.getInstance()
                                        .collection("looks").add(look).await()
                                    loading = false
                                    onPosted(ref.id)
                                } catch (e: Exception) {
                                    loading = false
                                    error = e.message ?: context.getString(R.string.error_generic)
                                }
                            }
                        }
                    }
                )

                if (loading) LoadingSpinner(message = stringResource(R.string.uploading_look))

                TextButton(onClick = onCancel, enabled = !loading, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        }
    }
}