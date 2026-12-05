package com.example.dupelicate

import androidx.compose.ui.res.stringResource
import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.launch

@Composable
fun AuthScreen(
    isSignUp: Boolean,
    onSuccess: () -> Unit,
    onSwitch: () -> Unit
) {
    val auth = FirebaseAuth.getInstance()
    val db = FirebaseFirestore.getInstance()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    // Saved on this phone when "Remember me" is on. Nothing is saved until a login succeeds.
    val prefs = remember { context.getSharedPreferences("dupelicate_prefs", Context.MODE_PRIVATE) }
    val savedEmail = prefs.getString("saved_email", "") ?: ""
    val savedPassword = prefs.getString("saved_password", "") ?: ""

    var username by remember { mutableStateOf("") }
    var email by remember { mutableStateOf(if (isSignUp) "" else savedEmail) }
    var password by remember { mutableStateOf(if (isSignUp) "" else savedPassword) }
    var confirmPassword by remember { mutableStateOf("") }
    // On by default once something has been remembered
    var rememberMe by remember { mutableStateOf(savedEmail.isNotEmpty()) }
    var avatarUri by remember { mutableStateOf<Uri?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var loading by remember { mutableStateOf(false) }

    val avatarPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri -> if (uri != null) avatarUri = uri }

    val pickAvatar = {
        avatarPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
    }

    CompositionLocalProvider(LocalContentColor provides Color.Black) {

        StripedBackground(modifier = Modifier.fillMaxSize()) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .imePadding()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 40.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Spacer(Modifier.height(if (isSignUp) 60.dp else 120.dp))
                AppLogo(size = 44.sp)
                Spacer(Modifier.height(if (isSignUp) 24.dp else 48.dp))

                if (isSignUp) {
                    // the circle shows res/drawable/avatar_placeholder.xml until a photo is chosen
                    Box(
                        modifier = Modifier
                            .size(96.dp)
                            .clip(CircleShape)
                            .clickable { pickAvatar() }
                    ) {
                        val picked = avatarUri
                        if (picked != null) {
                            AsyncImage(
                                model = picked,
                                contentDescription = stringResource(R.string.profile_photo),
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        } else {
                            Image(
                                painter = painterResource(R.drawable.avatar_placeholder),
                                contentDescription = stringResource(R.string.add_profile_photo_desc),
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                    }
                    TextButton(onClick = { pickAvatar() }) {
                        Text(
                            if (avatarUri == null) stringResource(R.string.add_profile_photo_optional) else stringResource(R.string.change_photo),
                            color = DupColors.Button
                        )
                    }
                    Spacer(Modifier.height(8.dp))

                    OutlinedTextField(
                        value = username,
                        onValueChange = { username = it },
                        placeholder = { Text(stringResource(R.string.hint_username)) },
                        singleLine = true,
                        enabled = !loading,
                        colors = dupFieldColors(),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(16.dp))
                }

                OutlinedTextField(
                    value = email,
                    onValueChange = { email = it },
                    placeholder = { Text(stringResource(R.string.hint_email)) },
                    singleLine = true,
                    enabled = !loading,
                    colors = dupFieldColors(),
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(16.dp))

                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    placeholder = { Text(stringResource(R.string.hint_password)) },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    enabled = !loading,
                    colors = dupFieldColors(),
                    modifier = Modifier.fillMaxWidth()
                )

                if (isSignUp) {
                    Spacer(Modifier.height(16.dp))
                    OutlinedTextField(
                        value = confirmPassword,
                        onValueChange = { confirmPassword = it },
                        placeholder = { Text(stringResource(R.string.hint_confirm_password)) },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        enabled = !loading,
                        colors = dupFieldColors(),
                        modifier = Modifier.fillMaxWidth()
                    )
                } else {
                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(stringResource(R.string.remember_me))
                        Switch(
                            checked = rememberMe,
                            onCheckedChange = { rememberMe = it },
                            enabled = !loading
                        )
                    }
                }

                error?.let {
                    Spacer(Modifier.height(8.dp))
                    Text(it, color = MaterialTheme.colorScheme.error)
                }

                Spacer(Modifier.height(24.dp))

                PillButton(
                    text = if (isSignUp) stringResource(R.string.sign_up) else stringResource(R.string.log_in),
                    enabled = !loading,
                    modifier = Modifier.fillMaxWidth(),
                    onClick = {
                        if (email.isBlank() || password.isBlank() ||
                            (isSignUp && (username.isBlank() || confirmPassword.isBlank()))
                        ) {
                            error = context.getString(R.string.error_fill_all)
                        } else if (isSignUp && password != confirmPassword) {
                            error = context.getString(R.string.error_passwords_mismatch)
                        } else {
                            loading = true
                            error = null

                            if (isSignUp) {
                                auth.createUserWithEmailAndPassword(email.trim(), password)
                                    .addOnCompleteListener { task ->
                                        if (task.isSuccessful) {
                                            val uid = auth.currentUser!!.uid
                                            scope.launch {
                                                // Upload the profile photo if one was chosen.
                                                // If that fails the account still works and they can add one later.
                                                val photoUrl = try {
                                                    avatarUri?.let { uploadToCloudinary(context, it) } ?: ""
                                                } catch (e: Exception) {
                                                    ""
                                                }
                                                val profile = hashMapOf<String, Any>(
                                                    "username" to username.trim(),
                                                    "email" to email.trim(),
                                                    "photoUrl" to photoUrl
                                                )
                                                db.collection("users").document(uid).set(profile)
                                                    .addOnCompleteListener {
                                                        loading = false
                                                        onSuccess()
                                                    }
                                            }
                                        } else {
                                            loading = false
                                            error = task.exception?.message ?: context.getString(R.string.error_sign_up_failed)
                                        }
                                    }
                            } else {
                                auth.signInWithEmailAndPassword(email.trim(), password)
                                    .addOnCompleteListener { task ->
                                        loading = false
                                        if (task.isSuccessful) {
                                            // Remember or forget the login for next time
                                            if (rememberMe) {
                                                prefs.edit()
                                                    .putString("saved_email", email.trim())
                                                    .putString("saved_password", password)
                                                    .apply()
                                            } else {
                                                prefs.edit()
                                                    .remove("saved_email")
                                                    .remove("saved_password")
                                                    .apply()
                                            }
                                            onSuccess()
                                        } else {
                                            error = task.exception?.message ?: context.getString(R.string.error_sign_in_failed)
                                        }
                                    }
                            }
                        }
                    }
                )

                if (loading) {
                    Spacer(Modifier.height(12.dp))
                    CircularProgressIndicator(color = DupColors.Button)
                }

                TextButton(onClick = onSwitch, enabled = !loading) {
                    Text(
                        if (isSignUp) stringResource(R.string.have_account)
                        else stringResource(R.string.new_here),
                        color = DupColors.Button
                    )
                }
                Spacer(Modifier.height(24.dp))
            }
        }
    }
}