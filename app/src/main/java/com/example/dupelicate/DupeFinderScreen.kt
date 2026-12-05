package com.example.dupelicate

import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.IOException
import java.util.Locale
import kotlin.math.roundToInt

data class DupeMatch(
    val title: String,
    val price: Double,
    val priceText: String,
    val link: String,
    val thumbnail: String,
    val source: String
)

// Builds a Cloudinary URL that crops the photo using percentages (0.0 to 1.0) of the original
fun croppedUrl(url: String, x: Float, y: Float, w: Float, h: Float): String {
    fun f(v: Float) = String.format(Locale.US, "%.3f", v)
    val transform = "c_crop,g_north_west,x_${f(x)},y_${f(y)},w_${f(w)},h_${f(h)}"
    return url.replace("/upload/", "/upload/$transform/")
}

// Sends the cropped image URL to SerpApi's Google Lens engine and keeps matches that have a price
suspend fun searchDupes(imageUrl: String): List<DupeMatch> = withContext(Dispatchers.IO) {
    val url = HttpUrl.Builder()
        .scheme("https")
        .host("serpapi.com")
        .addPathSegments("search.json")
        .addQueryParameter("engine", "google_lens")
        .addQueryParameter("url", imageUrl)
        .addQueryParameter("api_key", SerpApiConfig.API_KEY)
        .build()

    OkHttpClient().newCall(Request.Builder().url(url).build()).execute().use { response ->
        val text = response.body?.string() ?: ""
        if (!response.isSuccessful) throw IOException("Search failed (${response.code}). $text")
        val json = JSONObject(text)
        if (json.has("error")) throw IOException(json.getString("error"))

        val matches = json.optJSONArray("visual_matches")
        val out = mutableListOf<DupeMatch>()
        if (matches != null) {
            for (i in 0 until matches.length()) {
                val m = matches.getJSONObject(i)
                val priceObj = m.optJSONObject("price") ?: continue
                val value = priceObj.optDouble("extracted_value", Double.NaN)
                if (value.isNaN()) continue
                out.add(
                    DupeMatch(
                        title = m.optString("title"),
                        price = value,
                        priceText = priceObj.optString("value"),
                        link = m.optString("link"),
                        thumbnail = m.optString("thumbnail"),
                        source = m.optString("source")
                    )
                )
            }
        }
        out
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DupeFinderScreen(lookId: String, itemId: String, onDone: () -> Unit) {
    val db = FirebaseFirestore.getInstance()
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    val density = LocalDensity.current

    var imageUrl by remember { mutableStateOf("") }
    var itemName by remember { mutableStateOf("") }
    var itemPrice by remember { mutableStateOf(0.0) }
    var existingItemImage by remember { mutableStateOf("") }
    var loadError by remember { mutableStateOf<String?>(null) }

    // Crop box, stored as fractions (0..1) of the photo
    var cropX by remember { mutableStateOf(0.25f) }
    var cropY by remember { mutableStateOf(0.25f) }
    var cropW by remember { mutableStateOf(0.5f) }
    var cropH by remember { mutableStateOf(0.5f) }
    var aspect by remember { mutableStateOf(0.75f) }
    var boxSize by remember { mutableStateOf(IntSize(1, 1)) }

    var searching by remember { mutableStateOf(false) }
    var searchError by remember { mutableStateOf<String?>(null) }
    var searched by remember { mutableStateOf(false) }
    var results by remember { mutableStateOf<List<DupeMatch>>(emptyList()) }
    val approved = remember { mutableStateListOf<String>() }

    LaunchedEffect(lookId, itemId) {
        try {
            val lookDoc = db.collection("looks").document(lookId).get().await()
            imageUrl = lookDoc.getString("imageUrl") ?: ""
            val itemDoc = db.collection("looks").document(lookId)
                .collection("items").document(itemId).get().await()
            itemName = itemDoc.getString("name") ?: ""
            itemPrice = itemDoc.getDouble("price") ?: 0.0
            existingItemImage = itemDoc.getString("imageUrl") ?: ""
        } catch (e: Exception) {
            loadError = e.message ?: context.getString(R.string.error_load_item)
        }
    }

    Scaffold(
        containerColor = DupColors.Lavender,
        contentColor = Color.Black,
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.find_dupes)) },
                navigationIcon = { TextButton(onClick = onDone) { Text(stringResource(R.string.nav_back)) } }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .padding(innerPadding)
                .padding(16.dp)
                .verticalScroll(rememberScrollState())
        ) {
            loadError?.let {
                Text(it, color = MaterialTheme.colorScheme.error)
                return@Column
            }
            if (imageUrl.isBlank()) {
                LoadingSpinner()
                return@Column
            }

            Text(
                stringResource(R.string.finding_dupe_for, itemName, "\$" + "%.2f".format(itemPrice)),
                style = MaterialTheme.typography.titleMedium
            )
            Spacer(Modifier.height(4.dp))
            Text(stringResource(R.string.finder_instructions))
            Spacer(Modifier.height(12.dp))

            // The photo with the draggable crop box on top of it
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(aspect)
                    .onSizeChanged { boxSize = it }
            ) {
                AsyncImage(
                    model = imageUrl,
                    contentDescription = stringResource(R.string.look_photo),
                    contentScale = ContentScale.FillBounds,
                    onSuccess = { state ->
                        val size = state.painter.intrinsicSize
                        if (size.width > 0f && size.height > 0f) aspect = size.width / size.height
                    },
                    modifier = Modifier.fillMaxSize()
                )
                Box(
                    modifier = Modifier
                        .offset {
                            IntOffset(
                                (cropX * boxSize.width).roundToInt(),
                                (cropY * boxSize.height).roundToInt()
                            )
                        }
                        .size(
                            width = with(density) { (cropW * boxSize.width).toDp() },
                            height = with(density) { (cropH * boxSize.height).toDp() }
                        )
                        .border(2.dp, Color.White)
                        .background(Color.White.copy(alpha = 0.15f))
                        .pointerInput(cropW, cropH, boxSize) {
                            detectDragGestures { change, drag: Offset ->
                                change.consume()
                                cropX = (cropX + drag.x / boxSize.width).coerceIn(0f, 1f - cropW)
                                cropY = (cropY + drag.y / boxSize.height).coerceIn(0f, 1f - cropH)
                            }
                        }
                )
            }

            Spacer(Modifier.height(8.dp))
            Text(stringResource(R.string.box_width))
            Slider(
                value = cropW,
                onValueChange = {
                    cropW = it
                    cropX = cropX.coerceAtMost(1f - cropW)
                },
                valueRange = 0.1f..0.95f
            )
            Text(stringResource(R.string.box_height))
            Slider(
                value = cropH,
                onValueChange = {
                    cropH = it
                    cropY = cropY.coerceAtMost(1f - cropH)
                },
                valueRange = 0.1f..0.95f
            )

            val cropUrl = croppedUrl(imageUrl, cropX, cropY, cropW, cropH)
            Text(stringResource(R.string.what_searched), style = MaterialTheme.typography.titleSmall)
            AsyncImage(
                model = cropUrl,
                contentDescription = stringResource(R.string.cropped_preview),
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxWidth().height(140.dp)
            )

            Spacer(Modifier.height(8.dp))
            Button(
                enabled = !searching,
                modifier = Modifier.fillMaxWidth(),
                onClick = {
                    searching = true
                    searchError = null
                    scope.launch {
                        try {
                            results = searchDupes(cropUrl)
                            searched = true
                        } catch (e: Exception) {
                            searchError = e.message ?: context.getString(R.string.error_search_failed)
                        }
                        searching = false
                    }
                }
            ) { Text(if (searching) stringResource(R.string.searching) else stringResource(R.string.search_for_dupes)) }
            if (searching) LoadingSpinner()

            searchError?.let {
                Spacer(Modifier.height(8.dp))
                Text(it, color = MaterialTheme.colorScheme.error)
            }

            if (searched && results.isEmpty() && searchError == null) {
                Spacer(Modifier.height(8.dp))
                Text(stringResource(R.string.no_matches_prices))
            }

            Spacer(Modifier.height(16.dp))
            results.forEach { match ->
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = Color.White, contentColor = Color.Black)
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        AsyncImage(
                            model = match.thumbnail,
                            contentDescription = match.title,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.size(80.dp)
                        )
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(match.title, maxLines = 2, style = MaterialTheme.typography.titleSmall)
                            if (match.source.isNotBlank()) Text(match.source)
                            Text(match.priceText.ifBlank { "$${"%.2f".format(match.price)}" })
                            if (itemPrice > 0 && match.price < itemPrice) {
                                Text(
                                    stringResource(R.string.saves_amount, "\$" + "%.2f".format(itemPrice - match.price)),
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                            Row {
                                TextButton(onClick = {
                                    try { uriHandler.openUri(match.link) } catch (_: Exception) { }
                                }) { Text(stringResource(R.string.action_view)) }
                                if (match.link in approved) {
                                    Text(
                                        stringResource(R.string.approved),
                                        modifier = Modifier.padding(top = 12.dp),
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                } else {
                                    OutlinedButton(onClick = {
                                        scope.launch {
                                            try {
                                                val dupe = hashMapOf(
                                                    "title" to match.title,
                                                    "price" to match.price,
                                                    "link" to match.link,
                                                    "thumbnail" to match.thumbnail,
                                                    "source" to match.source
                                                )
                                                db.collection("looks").document(lookId)
                                                    .collection("items").document(itemId)
                                                    .update(
                                                        if (existingItemImage.isBlank())
                                                            mapOf<String, Any>(
                                                                "dupes" to FieldValue.arrayUnion(dupe),
                                                                "imageUrl" to cropUrl
                                                            )
                                                        else
                                                            mapOf<String, Any>("dupes" to FieldValue.arrayUnion(dupe))
                                                    )
                                                    .await()
                                                if (existingItemImage.isBlank()) existingItemImage = cropUrl
                                                approved.add(match.link)
                                            } catch (e: Exception) {
                                                searchError = e.message ?: context.getString(R.string.error_save_dupe)
                                            }
                                        }
                                    }) { Text(stringResource(R.string.action_approve)) }
                                }
                            }
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
            }

            if (approved.isNotEmpty()) {
                Spacer(Modifier.height(8.dp))
                Button(onClick = onDone, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.action_done)) }
            }
        }
    }
}