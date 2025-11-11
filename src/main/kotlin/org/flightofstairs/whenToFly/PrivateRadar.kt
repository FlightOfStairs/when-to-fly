package org.flightofstairs.whenToFly

import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonIgnoreUnknownKeys

@OptIn(ExperimentalSerializationApi::class)
@JsonIgnoreUnknownKeys
@Serializable
data class ApiBooking(
    @SerialName("timestamp_begin") val start: Long,
    @SerialName("timestamp_end") val end: Long,
    @SerialName("prebrief_min") val prebriefMin: Long,
    @SerialName("postbrief_min") val postBriefMin: Long,
    @SerialName("cancel_reason") val cancelReason: String? = null,
    val type: String
) {
    val considerBooked = cancelReason == null || type == "N"
}

@JsonIgnoreUnknownKeys
@Serializable
data class AircraftWithBookings(
    val registration: String,
    val model: String,
    val bookings: List<ApiBooking>,
)

@JsonIgnoreUnknownKeys
@Serializable
data class UsersLightWithBookings(
    val firstname: String,
    val lastname: String,
    val bookings: List<ApiBooking>,
)

@JsonIgnoreUnknownKeys
@Serializable
data class GetByFilterResponse(
    val aircraftsWithBookings: List<AircraftWithBookings>,
    val usersLightWithBookings: List<UsersLightWithBookings>,
)
