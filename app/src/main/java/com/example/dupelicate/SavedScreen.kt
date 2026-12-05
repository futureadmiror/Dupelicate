package com.example.dupelicate

import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import kotlinx.coroutines.tasks.await

// Bookmark toggle.
// BOOKMARK ICONS
@Composable
fun SaveButton(lookId: String) {
    val uid = FirebaseAuth.getInstance().currentUser?.uid ?: return
    val ref = FirebaseFirestore.getInstance()
        .collection("users").document(uid)
        .collection("saved").document(lookId)

    var saved by remember { mutableStateOf(false) }

    DisposableEffect(lookId) {
        val registration = ref.addSnapshotListener { snapshot, _ ->
            saved = snapshot?.exists() == true
        }
        onDispose { registration.remove() }
    }

    IconButton(
        onClick = {
            if (saved) ref.delete()
            else ref.set(hashMapOf("savedAt" to Timestamp.now()))
        },
        modifier = Modifier.size(40.dp)
    ) {
        Icon(
            painter = painterResource(if (saved) R.drawable.ic_bookmark_filled else R.drawable.ic_bookmark),
            contentDescription = if (saved) stringResource(R.string.saved) else stringResource(R.string.action_save),
            tint = if (saved) DupColors.Bookmark else Color.Black,
            modifier = Modifier.size(28.dp)
        )
    }
}

// Two-column grid of look, used by Search and Saved
@Composable
fun LookGrid(
    looks: List<Look>,
    emptyText: String,
    onOpenLook: (String) -> Unit,
    onTagClick: (String) -> Unit = {}
) {
    if (looks.isEmpty()) {
        Text(emptyText, modifier = Modifier.padding(24.dp))
    } else {
        LazyVerticalGrid(
            columns = GridCells.Fixed(2),
            contentPadding = PaddingValues(12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            items(looks, key = { it.id }) { look ->
                LookGridCard(look = look, onClick = { onOpenLook(look.id) }, onTagClick = onTagClick)
            }
        }
    }
}

@Composable
fun SavedScreen(nav: NavActions, onOpenLook: (String) -> Unit, onBack: () -> Unit) {
    val db = FirebaseFirestore.getInstance()
    val uid = FirebaseAuth.getInstance().currentUser?.uid

    var savedIds by remember { mutableStateOf<List<String>?>(null) }
    var looks by remember { mutableStateOf<List<Look>>(emptyList()) }

    DisposableEffect(uid) {
        if (uid == null) {
            savedIds = emptyList()
            return@DisposableEffect onDispose { }
        }
        val registration = db.collection("users").document(uid).collection("saved")
            .orderBy("savedAt", Query.Direction.DESCENDING)
            .addSnapshotListener { snapshot, _ ->
                savedIds = snapshot?.documents?.map { it.id } ?: emptyList()
            }
        onDispose { registration.remove() }
    }

    LaunchedEffect(savedIds) {
        val ids = savedIds ?: return@LaunchedEffect
        looks = ids.mapNotNull { id ->
            try {
                val doc = db.collection("looks").document(id).get().await()
                if (doc.exists()) {
                    doc.toLook()
                } else {
                    // The look was deleted, so remove this person's leftover bookmark
                    uid?.let { db.collection("users").document(it).collection("saved").document(id).delete() }
                    null
                }
            } catch (e: Exception) {
                null
            }
        }
    }

    DupScaffold(nav = nav, selected = null, onBack = onBack) {
        Column(modifier = Modifier.fillMaxSize()) {
            Text(
                stringResource(R.string.saved_looks),
                style = MaterialTheme.typography.headlineSmall,
                modifier = Modifier.padding(start = 16.dp, top = 4.dp)
            )
            Box(modifier = Modifier.weight(1f)) {
                if (savedIds == null) {
                    LoadingSpinner()
                } else {
                    LookGrid(
                        looks = looks,
                        emptyText = stringResource(R.string.saved_empty),
                        onOpenLook = onOpenLook,
                        onTagClick = nav.onTag
                    )
                }
            }
        }
    }
}