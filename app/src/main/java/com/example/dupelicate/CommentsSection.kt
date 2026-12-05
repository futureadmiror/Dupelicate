package com.example.dupelicate

import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await

data class Comment(val id: String, val userName: String, val text: String)

// Comments update live
@Composable
fun CommentsSection(lookId: String) {
    val db = FirebaseFirestore.getInstance()
    val uid = FirebaseAuth.getInstance().currentUser?.uid
    val scope = rememberCoroutineScope()
    val context = LocalContext.current

    var comments by remember { mutableStateOf<List<Comment>>(emptyList()) }
    var text by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }

    DisposableEffect(lookId) {
        val registration = db.collection("looks").document(lookId).collection("comments")
            .orderBy("createdAt", Query.Direction.ASCENDING)
            .addSnapshotListener { snapshot, e ->
                if (e != null) {
                    error = e.message
                    return@addSnapshotListener
                }
                comments = snapshot?.documents?.map {
                    Comment(
                        id = it.id,
                        userName = it.getString("userName") ?: "user",
                        text = it.getString("text") ?: ""
                    )
                } ?: emptyList()
            }
        onDispose { registration.remove() }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(Color.White, RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp))
            .padding(16.dp)
    ) {
        Text(stringResource(R.string.comments), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(8.dp))

        if (comments.isEmpty()) {
            Text(stringResource(R.string.no_comments))
        }
        comments.forEach { c ->
            Text("@${c.userName}: ${c.text}", modifier = Modifier.padding(vertical = 3.dp))
        }

        error?.let {
            Spacer(Modifier.height(4.dp))
            Text(it, color = MaterialTheme.colorScheme.error)
        }

        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                placeholder = { Text(stringResource(R.string.hint_add_comment)) },
                singleLine = true,
                colors = dupFieldColors(),
                modifier = Modifier.weight(1f)
            )
            TextButton(onClick = {
                val message = text.trim()
                if (message.isNotBlank() && uid != null) {
                    scope.launch {
                        try {
                            val name = fetchMyUsername()
                            db.collection("looks").document(lookId).collection("comments")
                                .add(
                                    hashMapOf<String, Any>(
                                        "userId" to uid,
                                        "userName" to name,
                                        "text" to message,
                                        "createdAt" to Timestamp.now()
                                    )
                                ).await()
                            text = ""
                        } catch (e: Exception) {
                            error = e.message ?: context.getString(R.string.error_post_comment)
                        }
                    }
                }
            }) { Text(stringResource(R.string.action_post), color = DupColors.Navy) }
        }
        Spacer(Modifier.height(24.dp))
    }
}