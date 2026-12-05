package com.example.dupelicate

import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.google.firebase.auth.FirebaseAuth

@Composable
fun AppNavigation() {
    val navController = rememberNavController()
    val auth = FirebaseAuth.getInstance()

    // If the user is already logged in, skip straight to the feed
    val startDestination = if (auth.currentUser != null) "feed" else "signin"

    // Bottom bar and header search actions, shared by every screen
    val nav = NavActions(
        onHome = {
            navController.navigate("feed") {
                popUpTo("feed") { inclusive = false }
                launchSingleTop = true
            }
        },
        onPost = { navController.navigate("postlook") { launchSingleTop = true } },
        onProfile = { navController.navigate("profile") { launchSingleTop = true } },
        onSearch = { navController.navigate("search") { launchSingleTop = true } },
        onTag = { tag -> navController.navigate("search?q=${Uri.encode(tag)}") }
    )

    NavHost(navController = navController, startDestination = startDestination) {

        composable("signin") {
            AuthScreen(
                isSignUp = false,
                onSuccess = {
                    navController.navigate("feed") { popUpTo("signin") { inclusive = true } }
                },
                onSwitch = { navController.navigate("signup") }
            )
        }

        composable("signup") {
            AuthScreen(
                isSignUp = true,
                onSuccess = {
                    navController.navigate("feed") { popUpTo("signin") { inclusive = true } }
                },
                onSwitch = { navController.popBackStack() }
            )
        }

        composable("feed") {
            FeedScreen(
                nav = nav,
                onOpenLook = { lookId -> navController.navigate("look/$lookId") }
            )
        }

        composable(
            route = "search?q={q}",
            arguments = listOf(navArgument("q") { type = NavType.StringType; defaultValue = "" })
        ) { backStackEntry ->
            SearchScreen(
                nav = nav,
                initialQuery = backStackEntry.arguments?.getString("q") ?: "",
                onOpenLook = { lookId -> navController.navigate("look/$lookId") },
                onBack = { navController.popBackStack() }
            )
        }

        composable("saved") {
            SavedScreen(
                nav = nav,
                onOpenLook = { lookId -> navController.navigate("look/$lookId") },
                onBack = { navController.popBackStack() }
            )
        }

        composable("profile") {
            ProfileScreen(
                nav = nav,
                onOpenLook = { lookId -> navController.navigate("look/$lookId") },
                onSaved = { navController.navigate("saved") },
                onSignOut = {
                    auth.signOut()
                    navController.navigate("signin") { popUpTo("feed") { inclusive = true } }
                }
            )
        }

        composable("postlook") {
            PostLookScreen(
                nav = nav,
                onPosted = { lookId ->
                    navController.navigate("tagitems/$lookId") {
                        popUpTo("postlook") { inclusive = true }
                    }
                },
                onCancel = { navController.popBackStack() }
            )
        }

        composable(
            route = "tagitems/{lookId}",
            arguments = listOf(navArgument("lookId") { type = NavType.StringType })
        ) { backStackEntry ->
            val lookId = backStackEntry.arguments?.getString("lookId") ?: ""
            TagItemsScreen(
                lookId = lookId,
                nav = nav,
                onDone = nav.onHome
            )
        }

        composable(
            route = "look/{lookId}",
            arguments = listOf(navArgument("lookId") { type = NavType.StringType })
        ) { backStackEntry ->
            val lookId = backStackEntry.arguments?.getString("lookId") ?: ""
            LookDetailScreen(
                lookId = lookId,
                nav = nav,
                onBack = { navController.popBackStack() },
                onFindDupes = { itemId -> navController.navigate("dupefinder/$lookId/$itemId") },
                onRequestDupe = { itemId -> navController.navigate("suggestdupe/$lookId/$itemId") },
                onEditLook = { navController.navigate("editlook/$lookId") },
                onDeleted = { navController.popBackStack() }
            )
        }

        composable(
            route = "editlook/{lookId}",
            arguments = listOf(navArgument("lookId") { type = NavType.StringType })
        ) { backStackEntry ->
            val lookId = backStackEntry.arguments?.getString("lookId") ?: ""
            EditLookScreen(
                lookId = lookId,
                nav = nav,
                onDone = { navController.popBackStack() }
            )
        }

        composable(
            route = "suggestdupe/{lookId}/{itemId}",
            arguments = listOf(
                navArgument("lookId") { type = NavType.StringType },
                navArgument("itemId") { type = NavType.StringType }
            )
        ) { backStackEntry ->
            val lookId = backStackEntry.arguments?.getString("lookId") ?: ""
            val itemId = backStackEntry.arguments?.getString("itemId") ?: ""
            SuggestDupeScreen(
                lookId = lookId,
                itemId = itemId,
                nav = nav,
                onBack = { navController.popBackStack() }
            )
        }

        composable(
            route = "dupefinder/{lookId}/{itemId}",
            arguments = listOf(
                navArgument("lookId") { type = NavType.StringType },
                navArgument("itemId") { type = NavType.StringType }
            )
        ) { backStackEntry ->
            val lookId = backStackEntry.arguments?.getString("lookId") ?: ""
            val itemId = backStackEntry.arguments?.getString("itemId") ?: ""
            DupeFinderScreen(
                lookId = lookId,
                itemId = itemId,
                onDone = { navController.popBackStack() }
            )
        }
    }
}