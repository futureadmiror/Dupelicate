package com.example.dupelicate

import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.tasks.await

// Colors sampled from your design. Change them here and the whole app updates.
object DupColors {
    val Lavender = Color(0xFFA8A4C8)      // app background
    val Navy = Color(0xFF3B4FAE)          // bottom bar and action buttons
    val NavButton = Color(0xFFB0BAD6)     // rounded squares in the bottom bar
    val NavSelected = Color(0xFF6B6A93)   // the current tab
    val Button = Color(0xFF1A00B0)        // login button
    val Pink = Color(0xFFC966E8)          // logo text
    val Bookmark = Color(0xFFFFD94F)      // saved bookmark
    val CardPanel = Color(0xFFE0E0EC)     // item cards on the look page
    val Panel = Color(0xFFF9F5FF)         // light panel on the look page
    val StripeLight = Color(0xFFE6EAFF)   // login wallpaper stripes
    val StripeDark = Color(0xFFD3DBFF)
}

// APP LOGO: your logo image (the wordmark with the tag already in it).
// Add it as res/drawable/app_logo.png (or .webp) before building.
// If it looks too big or small, change the 1.3f below. The width is 3.2x the height,
// so change that number too if your logo is a different shape.
@Composable
fun AppLogo(modifier: Modifier = Modifier, size: TextUnit = 32.sp) {
    val logoHeight = size.value.dp * 1.3f
    Image(
        painter = painterResource(R.drawable.app_logo),
        contentDescription = stringResource(R.string.app_name),
        contentScale = ContentScale.Fit,
        alignment = Alignment.CenterStart,
        modifier = modifier.size(width = logoHeight * 3.2f, height = logoHeight)
    )
}

// WALLPAPER: the login stripes are drawn in code. To use an image instead, add
// res/drawable/login_wallpaper.png and put this as the first line inside the Box:
//     Image(painterResource(R.drawable.login_wallpaper), null, Modifier.matchParentSize(), contentScale = ContentScale.Crop)
@Composable
fun StripedBackground(modifier: Modifier = Modifier, content: @Composable BoxScope.() -> Unit) {
    Box(
        modifier = modifier
            .background(DupColors.StripeLight)
            .drawBehind {
                val stripeWidth = this.size.width / 11f
                var x = 0f
                var dark = false
                while (x < this.size.width) {
                    if (dark) {
                        drawRect(
                            color = DupColors.StripeDark,
                            topLeft = Offset(x, 0f),
                            size = Size(stripeWidth, this.size.height)
                        )
                    }
                    x += stripeWidth
                    dark = !dark
                }
            },
        content = content
    )
}

enum class NavTab { Home, Post, Profile }

// One object holds every bottom-bar and search action so screens stay simple
class NavActions(
    val onHome: () -> Unit,
    val onPost: () -> Unit,
    val onProfile: () -> Unit,
    val onSearch: () -> Unit,
    val onTag: (String) -> Unit
)

// The frame used by almost every screen: logo header, optional back arrow, content, bottom bar
@Composable
fun DupScaffold(
    nav: NavActions,
    selected: NavTab?,
    onBack: (() -> Unit)? = null,
    showSearch: Boolean = true,
    topActions: @Composable RowScope.() -> Unit = {},
    content: @Composable () -> Unit
) {
    val keyboardOpen = WindowInsets.ime.getBottom(LocalDensity.current) > 0

    CompositionLocalProvider(LocalContentColor provides Color.Black) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(DupColors.Lavender)
                .statusBarsPadding()
                .imePadding()
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                AppLogo()
                Spacer(Modifier.weight(1f))
                if (showSearch) {
                    IconButton(onClick = nav.onSearch) {
                        // SEARCH ICON: res/drawable/ic_search.xml
                        Icon(painterResource(R.drawable.ic_search), stringResource(R.string.nav_search), Modifier.size(32.dp))
                    }
                }
                topActions()
            }

            if (onBack != null) {
                IconButton(onClick = onBack, modifier = Modifier.padding(start = 8.dp)) {
                    // BACK ARROW: res/drawable/ic_back.xml
                    Icon(painterResource(R.drawable.ic_back), stringResource(R.string.nav_back), Modifier.size(32.dp))
                }
            }

            Box(modifier = Modifier.weight(1f).fillMaxWidth()) { content() }

            if (!keyboardOpen) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(DupColors.Navy, RoundedCornerShape(topStart = 14.dp, topEnd = 14.dp))
                        .navigationBarsPadding()
                        .padding(horizontal = 20.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    // BOTTOM BAR ICONS: res/drawable/ic_home.xml, ic_add.xml, ic_profile.xml
                    NavButton(R.drawable.ic_home, stringResource(R.string.nav_home), selected == NavTab.Home, nav.onHome)
                    NavButton(R.drawable.ic_add, stringResource(R.string.nav_post), selected == NavTab.Post, nav.onPost)
                    NavButton(R.drawable.ic_profile, stringResource(R.string.nav_profile), selected == NavTab.Profile, nav.onProfile)
                }
            }
        }
    }
}

@Composable
private fun NavButton(icon: Int, label: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .size(width = 68.dp, height = 52.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(if (selected) DupColors.NavSelected else DupColors.NavButton)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(painterResource(icon), label, Modifier.size(34.dp))
    }
}

@Composable
fun PillButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    color: Color = DupColors.Button
) {
    Button(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.height(48.dp),
        shape = RoundedCornerShape(50),
        colors = ButtonDefaults.buttonColors(
            containerColor = color,
            contentColor = Color.White,
            disabledContainerColor = color.copy(alpha = 0.5f),
            disabledContentColor = Color.White
        )
    ) { Text(text) }
}

// White text boxes with a black border, like the design
@Composable
fun dupFieldColors() = OutlinedTextFieldDefaults.colors(
    focusedContainerColor = Color.White,
    unfocusedContainerColor = Color.White,
    focusedBorderColor = Color.Black,
    unfocusedBorderColor = Color.Black,
    focusedTextColor = Color.Black,
    unfocusedTextColor = Color.Black,
    focusedLabelColor = Color.DarkGray,
    unfocusedLabelColor = Color.DarkGray,
    focusedPlaceholderColor = Color.Gray,
    unfocusedPlaceholderColor = Color.Gray,
    cursorColor = Color.Black
)

// The signed-in user's username (saved at sign-up), used for post and comment names
suspend fun fetchMyUsername(): String {
    val uid = FirebaseAuth.getInstance().currentUser?.uid ?: return ""
    return try {
        FirebaseFirestore.getInstance().collection("users").document(uid)
            .get().await().getString("username") ?: ""
    } catch (e: Exception) {
        ""
    }
}

// FONT: Poppins, bundled in res/font. To use a different font, add its files to res/font and
// change the four names below (file names must be lowercase letters, numbers, and underscores).
val AppFontFamily = FontFamily(
    Font(R.font.poppins_regular, FontWeight.Normal),
    Font(R.font.poppins_medium, FontWeight.Medium),
    Font(R.font.poppins_semibold, FontWeight.SemiBold),
    Font(R.font.poppins_bold, FontWeight.Bold)
)

// Puts the app font on every text style and makes headings bolder
fun Typography.withFont(family: FontFamily) = copy(
    displayLarge = displayLarge.copy(fontFamily = family, fontWeight = FontWeight.Bold),
    displayMedium = displayMedium.copy(fontFamily = family, fontWeight = FontWeight.Bold),
    displaySmall = displaySmall.copy(fontFamily = family, fontWeight = FontWeight.Bold),
    headlineLarge = headlineLarge.copy(fontFamily = family, fontWeight = FontWeight.Bold),
    headlineMedium = headlineMedium.copy(fontFamily = family, fontWeight = FontWeight.Bold),
    headlineSmall = headlineSmall.copy(fontFamily = family, fontWeight = FontWeight.Bold),
    titleLarge = titleLarge.copy(fontFamily = family, fontWeight = FontWeight.Bold),
    titleMedium = titleMedium.copy(fontFamily = family, fontWeight = FontWeight.SemiBold),
    titleSmall = titleSmall.copy(fontFamily = family, fontWeight = FontWeight.SemiBold),
    bodyLarge = bodyLarge.copy(fontFamily = family),
    bodyMedium = bodyMedium.copy(fontFamily = family),
    bodySmall = bodySmall.copy(fontFamily = family),
    labelLarge = labelLarge.copy(fontFamily = family, fontWeight = FontWeight.SemiBold),
    labelMedium = labelMedium.copy(fontFamily = family, fontWeight = FontWeight.Medium),
    labelSmall = labelSmall.copy(fontFamily = family, fontWeight = FontWeight.Medium)
)

// A spinning progress bar with an optional message, shown while something loads
@Composable
fun LoadingSpinner(modifier: Modifier = Modifier, message: String? = null) {
    Column(
        modifier = modifier.fillMaxWidth().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        CircularProgressIndicator(color = DupColors.Navy)
        if (message != null) {
            Spacer(Modifier.height(8.dp))
            Text(message)
        }
    }
}

// Categories are stored in English in the database, but shown in the phone's language
@Composable
fun categoryLabel(category: String): String = when (category) {
    "Clothing" -> stringResource(R.string.cat_clothing)
    "Shoes" -> stringResource(R.string.cat_shoes)
    "Accessories" -> stringResource(R.string.cat_accessories)
    "Makeup" -> stringResource(R.string.cat_makeup)
    "Skincare" -> stringResource(R.string.cat_skincare)
    else -> category
}