package com.example.dupelicate

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.IOException

data class ShopResult(
    val title: String,
    val source: String,
    val price: Double,
    val priceText: String,
    val link: String,
    val thumbnail: String
)

// "Search for item online": a text search on SerpApi's Google Shopping engine
suspend fun searchShopping(query: String): List<ShopResult> = withContext(Dispatchers.IO) {
    val url = HttpUrl.Builder()
        .scheme("https")
        .host("serpapi.com")
        .addPathSegments("search.json")
        .addQueryParameter("engine", "google_shopping")
        .addQueryParameter("q", query)
        .addQueryParameter("api_key", SerpApiConfig.API_KEY)
        .build()

    OkHttpClient().newCall(Request.Builder().url(url).build()).execute().use { response ->
        val text = response.body?.string() ?: ""
        if (!response.isSuccessful) throw IOException("Search failed (${response.code}). $text")
        val json = JSONObject(text)
        if (json.has("error")) throw IOException(json.getString("error"))

        val results = json.optJSONArray("shopping_results")
        val out = mutableListOf<ShopResult>()
        if (results != null) {
            for (i in 0 until minOf(results.length(), 12)) {
                val m = results.getJSONObject(i)
                val price = m.optDouble("extracted_price", Double.NaN)
                if (price.isNaN()) continue
                out.add(
                    ShopResult(
                        title = m.optString("title"),
                        source = m.optString("source"),
                        price = price,
                        priceText = m.optString("price"),
                        link = m.optString("link").ifBlank { m.optString("product_link") },
                        thumbnail = m.optString("thumbnail")
                    )
                )
            }
        }
        out
    }
}
