package com.example.data.network

import com.example.data.model.GeoPoint

object CoordinateParser {

    private val decimalPairRegex = Regex(
        """^\s*([+-]?\d{1,3}(?:[.,]\d+)?)\s*°?\s*([NSns])?\s*[,;\s]+\s*([+-]?\d{1,3}(?:[.,]\d+)?)\s*°?\s*([EWew])?\s*$"""
    )

    fun parse(input: String): GeoPoint? {
        val match = decimalPairRegex.matchEntire(input.trim()) ?: return null
        val rawLat = match.groupValues[1].replace(',', '.').toDoubleOrNull() ?: return null
        val latDir = match.groupValues[2].uppercase()
        val rawLon = match.groupValues[3].replace(',', '.').toDoubleOrNull() ?: return null
        val lonDir = match.groupValues[4].uppercase()

        val lat = when (latDir) {
            "S" -> -kotlin.math.abs(rawLat)
            "N" -> kotlin.math.abs(rawLat)
            else -> rawLat
        }
        val lon = when (lonDir) {
            "W" -> -kotlin.math.abs(rawLon)
            "E" -> kotlin.math.abs(rawLon)
            else -> rawLon
        }

        if (lat !in -90.0..90.0 || lon !in -180.0..180.0) return null
        return GeoPoint(lat, lon)
    }
}
