package com.koryei.antenna.portal

data class Genre(val id: String, val title: String)

data class Channel(
    val id: String,
    val number: Int,
    val name: String,
    val genreId: String,
    val cmd: String,
)

class PortalException(val action: String, val reason: String, cause: Throwable? = null) :
    Exception("$action failed: $reason", cause)
