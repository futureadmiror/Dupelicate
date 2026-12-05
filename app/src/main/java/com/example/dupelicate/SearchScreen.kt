package com.example.dupelicate

import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await

@Composable
fun SearchScreen(
    nav: NavActions,
    initialQuery: String,
    onOpenLook: (String) -> Unit,
    onBack: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current

    var query by remember { mutableStateOf("") }
    var results by remember { mutableStateOf<List<Look>>(emptyList()) }
    var searched by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    val runSearch: () -> Unit = {
        val raw = query.trim()
        val byUser = raw.startsWith("@")
        val userTerm = raw.removePrefix("@").trim().lowercase()
        // "#Fall fit" -> ["fall", "fit"]
        val words = raw.lowercase().replace("#", " ").split(" ", ",").filter { it.isNotBlank() }

        if ((byUser && userTerm.isBlank()) || (!byUser && words.isEmpty())) {
            error = context.getString(R.string.error_search_empty)
        } else {
            loading = true
            error = null
            scope.launch {
                try {
                    val db = FirebaseFirestore.getInstance()
                    val looks = db.collection("looks").get().await().documents
                        .map { it.toLook() to (it.getTimestamp("createdAt")?.seconds ?: 0L) }

                    results = if (byUser) {
                        // @username: that person's looks, newest first
                        val exact = looks.filter { it.first.ownerName.equals(userTerm, ignoreCase = true) }
                        val matches =
                            if (exact.isNotEmpty()) exact
                            else looks.filter { it.first.ownerName.lowercase().contains(userTerm) }
                        matches.sortedByDescending { it.second }.map { it.first }
                    } else {
                        // Words: caption, hashtags, "inspired by", and username. Best matches first.
                        looks.map { (look, time) ->
                            val text = listOf(
                                look.caption,
                                look.inspiredBy,
                                look.ownerName,
                                look.tags.joinToString(" ")
                            ).joinToString(" ").lowercase()
                            Triple(look, words.count { text.contains(it) }, time)
                        }
                            .filter { it.second > 0 }
                            .sortedWith(
                                compareByDescending<Triple<Look, Int, Long>> { it.second }
                                    .thenByDescending { it.third }
                            )
                            .map { it.first }
                    }
                    searched = true
                } catch (e: Exception) {
                    error = e.message ?: context.getString(R.string.error_search_failed)
                }
                loading = false
            }
        }
    }

    // Opened by tapping a hashtag: run that search straight away
    LaunchedEffect(initialQuery) {
        if (initialQuery.isNotBlank()) {
            query = initialQuery
            runSearch()
        }
    }

    // The search icon is already the search box here so the header icon is hidden
    DupScaffold(nav = nav, selected = null, onBack = onBack, showSearch = false) {
        Column(modifier = Modifier.fillMaxSize()) {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text(stringResource(R.string.search_hint)) },
                leadingIcon = {
                    Icon(painterResource(R.drawable.ic_search), stringResource(R.string.nav_search), Modifier.size(24.dp))
                },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { runSearch() }),
                enabled = !loading,
                colors = dupFieldColors(),
                modifier = Modifier.fillMaxWidth().padding(16.dp)
            )

            error?.let {
                Text(
                    it,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(horizontal = 16.dp)
                )
            }
            if (loading) LoadingSpinner()

            if (searched) {
                Box(modifier = Modifier.weight(1f)) {
                    LookGrid(
                        looks = results,
                        emptyText = stringResource(R.string.search_no_results),
                        onOpenLook = onOpenLook,
                        onTagClick = nav.onTag
                    )
                }
            }
        }
    }
}