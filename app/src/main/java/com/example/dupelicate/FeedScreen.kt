package com.example.dupelicate

import androidx.compose.ui.platform.LocalContext
import kotlin.random.Random
import android.widget.Toast
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query

data class Look(
    val id: String,
    val imageUrl: String,
    val caption: String,
    val inspiredBy: String,
    val tags: List<String>,
    val ownerId: String,
    val ownerName: String,
    val categories: List<String>,
    val displayUrl: String
) {
    // The photo as the poster positioned it goes back to the original photo
    val shownUrl: String get() = displayUrl.ifBlank { imageUrl }
}

fun DocumentSnapshot.toLook(): Look = Look(
    id = id,
    imageUrl = getString("imageUrl") ?: "",
    caption = getString("caption") ?: "",
    inspiredBy = getString("inspiredBy") ?: "",
    tags = (get("tags") as? List<*>)?.filterIsInstance<String>() ?: emptyList(),
    ownerId = getString("ownerId") ?: "",
    ownerName = getString("ownerName") ?: "",
    categories = (get("categories") as? List<*>)?.filterIsInstance<String>() ?: emptyList(),
    displayUrl = getString("displayUrl") ?: ""
)

private val FEED_CATEGORIES = listOf("Clothing", "Shoes", "Accessories", "Makeup", "Skincare")

@Composable
fun FeedScreen(nav: NavActions, onOpenLook: (String) -> Unit) {
    var looks by remember { mutableStateOf<List<Look>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var filter by remember { mutableStateOf<String?>(null) }
    var shuffleSeed by remember { mutableStateOf(0) }
    val context = LocalContext.current

    // Shake the phone to shuffle the feed
    ShakeDetector {
        shuffleSeed = (System.nanoTime() % 100000).toInt() + 1
        Toast.makeText(context, context.getString(R.string.feed_shuffled), Toast.LENGTH_SHORT).show()
    }

    // Live updates: the feed refreshes when a new look is posted
    DisposableEffect(Unit) {
        val registration = FirebaseFirestore.getInstance()
            .collection("looks")
            .orderBy("createdAt", Query.Direction.DESCENDING)
            .addSnapshotListener { snapshot, e ->
                loading = false
                if (e != null) {
                    error = e.message
                    return@addSnapshotListener
                }
                looks = snapshot?.documents?.map { it.toLook() } ?: emptyList()
            }
        onDispose { registration.remove() }
    }

    // Looks that contain at least one item in the chosen category
    val shown = filter?.let { f -> looks.filter { look -> look.categories.any { it.equals(f, true) } } } ?: looks
    // The same seed always gives the same order, so the list does not jump around while you scroll
    val displayed = if (shuffleSeed == 0) shown else shown.shuffled(Random(shuffleSeed))

    DupScaffold(nav = nav, selected = NavTab.Home) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Pinterest-style bar: swipe sideways to see every category
            CategoryChips(selected = filter, enabled = !loading, onSelect = {
                filter = it
                shuffleSeed = 0
            })

            Box(modifier = Modifier.weight(1f)) {
                when {
                    loading -> LoadingSpinner()
                    error != null -> Text(
                        stringResource(R.string.error_load_looks, error.orEmpty()),
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(24.dp)
                    )
                    shown.isEmpty() -> Text(
                        if (filter == null) stringResource(R.string.feed_empty)
                        else stringResource(R.string.feed_empty_filter, categoryLabel(filter ?: "")),
                        modifier = Modifier.padding(24.dp)
                    )
                    else -> LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(16.dp)
                    ) {
                        items(displayed, key = { it.id }) { look ->
                            LookCard(look = look, onClick = { onOpenLook(look.id) }, onTagClick = nav.onTag)
                            Spacer(Modifier.height(16.dp))
                        }
                    }
                }
            }
        }
    }
}

// The sliding category bar. "All" shows everything.
@Composable
fun CategoryChips(selected: String?, enabled: Boolean = true, onSelect: (String?) -> Unit) {
    val options = listOf<String?>(null) + FEED_CATEGORIES
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 12.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        options.forEach { option ->
            val isSelected = option == selected
            Text(
                text = if (option == null) stringResource(R.string.cat_all) else categoryLabel(option),
                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                color = if (isSelected) Color.White else Color.Black,
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(if (isSelected) Color.Black else Color.White)
                    .clickable(enabled = enabled) { onSelect(option) }
                    .padding(horizontal = 16.dp, vertical = 8.dp)
            )
        }
    }
}


@Composable
fun LookImage(url: String, modifier: Modifier) {
    AsyncImage(
        model = url.ifBlank { null },
        contentDescription = stringResource(R.string.look_photo),
        contentScale = ContentScale.Crop,
        modifier = modifier
    )
}

// The white bar under a photo: "@username: caption", hashtags, and the bookmark
@Composable
fun CaptionBar(
    look: Look,
    modifier: Modifier = Modifier,
    small: Boolean = false,
    onTagClick: (String) -> Unit = {}
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(Color.White, RoundedCornerShape(if (small) 16.dp else 24.dp))
            .padding(horizontal = 14.dp, vertical = if (small) 4.dp else 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            val who = if (look.ownerName.isNotBlank()) "@${look.ownerName}: " else ""
            Text(
                text = buildAnnotatedString {
                    // Bold username, like Instagram
                    withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(who) }
                    append(look.caption)
                },
                fontSize = if (small) 12.sp else 16.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            HashtagRow(look.tags, if (small) 11.sp else 14.sp, onTagClick)
        }
        SaveButton(look.id)
    }
}

// Big card for the home feed
@Composable
fun LookCard(look: Look, onClick: () -> Unit, onTagClick: (String) -> Unit = {}) {
    Column(modifier = Modifier.fillMaxWidth().clickable(onClick = onClick)) {
        LookImage(
            url = look.shownUrl,
            modifier = Modifier.fillMaxWidth().height(420.dp).clip(RoundedCornerShape(24.dp))
        )
        Spacer(Modifier.height(4.dp))
        CaptionBar(look, onTagClick = onTagClick)
    }
}

// Smaller card for the two-column grids (search results and saved looks)
@Composable
fun LookGridCard(look: Look, onClick: () -> Unit, onTagClick: (String) -> Unit = {}) {
    Column(modifier = Modifier.clickable(onClick = onClick)) {
        LookImage(
            url = look.shownUrl,
            modifier = Modifier.fillMaxWidth().aspectRatio(0.8f).clip(RoundedCornerShape(20.dp))
        )
        Spacer(Modifier.height(4.dp))
        CaptionBar(look, small = true, onTagClick = onTagClick)
    }
}

// Tappable hashtags ./ Tapping one opens search for that tag.
@Composable
fun HashtagRow(tags: List<String>, fontSize: TextUnit, onTagClick: (String) -> Unit) {
    if (tags.isEmpty()) return
    Row(modifier = Modifier.horizontalScroll(rememberScrollState())) {
        tags.forEach { tag ->
            Text(
                text = "#$tag",
                fontSize = fontSize,
                color = DupColors.Navy,
                maxLines = 1,
                modifier = Modifier
                    .padding(end = 8.dp)
                    .clickable { onTagClick(tag) }
            )
        }
    }
}