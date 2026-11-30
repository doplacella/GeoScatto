package com.example.data.network

import com.example.data.model.GeoPoint
import com.example.data.model.SearchSuggestion
import com.squareup.moshi.Json
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory
import retrofit2.http.GET
import retrofit2.http.Query
import java.util.concurrent.TimeUnit

data class NominatimPlaceDto(
    @Json(name = "display_name") val displayName: String,
    @Json(name = "lat") val lat: String,
    @Json(name = "lon") val lon: String,
    @Json(name = "type") val type: String? = null,
    @Json(name = "address") val address: NominatimAddressDto? = null
)

data class NominatimAddressDto(
    @Json(name = "road") val road: String? = null,
    @Json(name = "house_number") val houseNumber: String? = null,
    @Json(name = "city") val city: String? = null,
    @Json(name = "town") val town: String? = null,
    @Json(name = "village") val village: String? = null,
    @Json(name = "municipality") val municipality: String? = null,
    @Json(name = "country") val country: String? = null
)

data class NominatimReverseDto(
    @Json(name = "display_name") val displayName: String? = null,
    @Json(name = "address") val address: NominatimAddressDto? = null
)

interface NominatimApi {
    @GET("search")
    suspend fun search(
        @Query("q") query: String,
        @Query("format") format: String = "json",
        @Query("limit") limit: Int = 6,
        @Query("addressdetails") addressDetails: Int = 1,
        @Query("accept-language") language: String = "it,en"
    ): List<NominatimPlaceDto>

    @GET("reverse")
    suspend fun reverse(
        @Query("lat") lat: Double,
        @Query("lon") lon: Double,
        @Query("format") format: String = "json",
        @Query("zoom") zoom: Int = 18,
        @Query("addressdetails") addressDetails: Int = 1,
        @Query("accept-language") language: String = "it,en"
    ): NominatimReverseDto
}

class GeocodingRepository {
    private val okHttpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(12, TimeUnit.SECONDS)
        .addInterceptor { chain ->
            val req = chain.request().newBuilder()
                .header("User-Agent", "GeoScattoAndroid/1.0 (https://openstreetmap.org)")
                .build()
            chain.proceed(req)
        }
        .build()

    private val moshi = Moshi.Builder()
        .addLast(KotlinJsonAdapterFactory())
        .build()

    private val api: NominatimApi = Retrofit.Builder()
        .baseUrl("https://nominatim.openstreetmap.org/")
        .client(okHttpClient)
        .addConverterFactory(MoshiConverterFactory.create(moshi))
        .build()
        .create(NominatimApi::class.java)

    suspend fun searchAddressOrCoordinates(query: String): Result<List<SearchSuggestion>> = withContext(Dispatchers.IO) {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return@withContext Result.success(emptyList())

        val parsedCoord = CoordinateParser.parse(trimmed)
        if (parsedCoord != null) {
            val reverseName = runCatching {
                formatShortAddress(api.reverse(parsedCoord.latitude, parsedCoord.longitude))
            }.getOrNull()

            return@withContext Result.success(
                listOf(
                    SearchSuggestion(
                        title = "Coordinate: ${parsedCoord.formatCoordinates()}",
                        subtitle = reverseName ?: "Vai alle coordinate esatte",
                        latitude = parsedCoord.latitude,
                        longitude = parsedCoord.longitude,
                        isCoordinateMatch = true
                    )
                )
            )
        }

        runCatching {
            api.search(trimmed).mapNotNull { dto ->
                val lat = dto.lat.toDoubleOrNull() ?: return@mapNotNull null
                val lon = dto.lon.toDoubleOrNull() ?: return@mapNotNull null
                val parts = dto.displayName.split(",").map { it.trim() }.filter { it.isNotEmpty() }
                val primary = parts.take(2).joinToString(", ").ifBlank { dto.displayName }
                val secondary = parts.drop(2).take(3).joinToString(", ")
                SearchSuggestion(
                    title = primary,
                    subtitle = secondary.ifBlank { GeoPoint(lat, lon).formatCoordinates() },
                    latitude = lat,
                    longitude = lon,
                    isCoordinateMatch = false
                )
            }
        }
    }

    suspend fun reverseGeocode(point: GeoPoint): String? = withContext(Dispatchers.IO) {
        runCatching {
            val res = api.reverse(point.latitude, point.longitude)
            formatShortAddress(res)
        }.getOrNull()
    }

    private fun formatShortAddress(res: NominatimReverseDto): String? {
        val addr = res.address
        if (addr != null) {
            val street = listOfNotNull(addr.road, addr.houseNumber).joinToString(" ").trim()
            val locality = addr.city ?: addr.town ?: addr.village ?: addr.municipality
            val combined = listOf(street, locality, addr.country).filter { !it.isNullOrBlank() }.joinToString(", ")
            if (combined.isNotBlank()) return combined
        }
        return res.displayName?.split(",")?.take(3)?.joinToString(", ")?.trim()
    }
}
