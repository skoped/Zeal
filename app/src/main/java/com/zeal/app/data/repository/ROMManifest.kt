package com.zeal.app.data.repository

import com.zeal.app.data.models.ROMImage
import kotlinx.serialization.Serializable

@Serializable
data class ROMManifest(val version: Int = 1, val roms: List<ROMImage>)
