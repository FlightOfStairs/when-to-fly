@file:OptIn(ExperimentalSerializationApi::class)

package org.flightofstairs.whenToFly

import com.google.common.collect.Range
import com.google.common.collect.TreeRangeSet
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.json.Json
import java.time.Duration
import java.time.Instant
import java.time.ZoneOffset.UTC
import java.time.temporal.ChronoUnit.DAYS

private val EARLIEST_INSTANT = Instant.now().atZone(UTC).truncatedTo(DAYS).toInstant()
private val LATEST_INSTANT = EARLIEST_INSTANT.atZone(UTC).plusMonths(3).toInstant()

private const val EARLIEST_HOUR = 9
private const val LATEST_HOUR = 18

private val AIRCRAFT_SUPPRESSION_RANGES = sequence {
    var day = EARLIEST_INSTANT.atZone(UTC)

    while (day.toInstant() < LATEST_INSTANT) {
        yield(Range.closed(day.toInstant(), day.withHour(EARLIEST_HOUR).toInstant()))
        yield(Range.closed(day.withHour(LATEST_HOUR).toInstant(), day.plusDays(1).toInstant()))

        day = day.plusDays(1)
    }
}.toList()

private val DESIRED_PREBRIEF = Duration.ofMinutes(15)
private val DESIRED_DEBRIEF = Duration.ofMinutes(15)
private val DESIRED_FLIGHT = Duration.ofHours(1)

fun processSchedule(responseString: String): List<AvailabilityRange> {
    val response = Json.decodeFromString<GetByFilterResponse>(responseString)

    val instructorsFree = instructorFreePeriods(response.usersLightWithBookings)
    val aircraftFree = aircraftFreePeriods(response.aircraftsWithBookings)

    val aircraftStartRanges = aircraftFree.map { it.copy(end = it.end - DESIRED_FLIGHT) }
        .filterNot { it.duration.isNegative }

    // Aircraft-aligned ranges
    val instructorStartRanges = instructorsFree.map {
        it.copy(start = it.start + DESIRED_PREBRIEF, end = it.end - DESIRED_FLIGHT - DESIRED_DEBRIEF)
    }.filterNot { it.duration.isNegative }

    val events = (
        aircraftStartRanges.flatMap {
            listOf(
                AvailabilityChange(it.start, isAvailable = true, it.aircraft),
                AvailabilityChange(it.end, isAvailable = false, it.aircraft)
            )
        } + instructorStartRanges.flatMap {
            listOf(
                AvailabilityChange(it.start, isAvailable = true, it.instructor),
                AvailabilityChange(it.end, isAvailable = false, it.instructor)
            )
        }
        ).sorted()

    val eventGroups = events.splitPairwise { a, b ->
        a.instant.toEpochMilli() == b.instant.toEpochMilli() && a.isAvailable == b.isAvailable
    }

    val availabilities = eventGroups.runningFold(
        Availability(EARLIEST_INSTANT, emptySet(), emptySet())
    ) { availability, changes ->
        changes.fold(availability) { acc, change ->
            when (change.resource) {
                is Aircraft -> when (change.isAvailable) {
                    true -> acc.copy(earliestStart = change.instant, aircraft = acc.aircraft + change.resource)
                    false -> acc.copy(earliestStart = change.instant, aircraft = acc.aircraft - change.resource)
                }

                is Instructor -> when (change.isAvailable) {
                    true -> acc.copy(earliestStart = change.instant, instructors = acc.instructors + change.resource)
                    false -> acc.copy(earliestStart = change.instant, instructors = acc.instructors - change.resource)
                }
            }
        }
    }

    val availabilityRanges = availabilities.zipWithNext { a, b ->
        AvailabilityRange(a.earliestStart, b.earliestStart, a.instructors, a.aircraft)
    }

    val slotSuggestions = availabilityRanges.filter { it.instructors.isNotEmpty() && it.aircraft.isNotEmpty() }

    return slotSuggestions
}

private fun instructorFreePeriods(usersLightWithBookings: List<UsersLightWithBookings>) =
    usersLightWithBookings.flatMap { (firstName, lastName, bookings) ->

        val ranges = bookings
            .filter { it.considerBooked }
            .map {
                Range.closed(
                    Instant.ofEpochMilli(it.start) - Duration.ofMinutes(it.prebriefMin),
                    Instant.ofEpochMilli(it.end) + Duration.ofMinutes(it.postBriefMin)
                )
            }

        freeRanges(ranges).map {
            InstructorPeriod(
                Instructor(firstName, lastName),
                it.lowerEndpoint(),
                it.upperEndpoint()
            )
        }
    }

private fun aircraftFreePeriods(aircraftWithBookings: List<AircraftWithBookings>) =
    aircraftWithBookings.flatMap { (registration, _, bookings) ->
        val ranges = bookings
            .filter { it.considerBooked }
            .map { Range.closed(Instant.ofEpochMilli(it.start), Instant.ofEpochMilli(it.end)) }

        freeRanges(ranges + AIRCRAFT_SUPPRESSION_RANGES).map {
            AircraftPeriod(
                Aircraft(registration),
                it.lowerEndpoint(),
                it.upperEndpoint()
            )
        }
    }

data class AvailabilityChange(
    val instant: Instant,
    val isAvailable: Boolean,
    val resource: Resource,
) : Comparable<AvailabilityChange> {
    override fun compareTo(other: AvailabilityChange): Int = compareBy<AvailabilityChange> { it.instant }
        .thenByDescending { it.isAvailable }
        .compare(this, other)
}

data class Availability(
    val earliestStart: Instant,
    val instructors: Set<Instructor>,
    val aircraft: Set<Aircraft>
)

data class AvailabilityRange(
    val earliestStart: Instant,
    val latestStart: Instant,
    val instructors: Set<Instructor>,
    val aircraft: Set<Aircraft>
)

private fun freeRanges(ranges: List<Range<Instant>>): List<Range<Instant>> {
    val rangeSet = TreeRangeSet.create(ranges)
    val complement = rangeSet.complement()
    complement.remove(Range.atMost(EARLIEST_INSTANT))
    complement.remove(Range.atLeast(LATEST_INSTANT))

    return complement.asRanges().filter { it.hasLowerBound() && it.hasUpperBound() }
}

sealed interface Resource
data class Instructor(val firstName: String, val lastName: String) : Resource
data class Aircraft(val registration: String) : Resource

data class InstructorPeriod(val instructor: Instructor, val start: Instant, val end: Instant) {
    val duration: Duration = Duration.between(start, end)
}

data class AircraftPeriod(val aircraft: Aircraft, val start: Instant, val end: Instant) {
    val duration: Duration = Duration.between(start, end)
}

fun <T> List<T>.splitPairwise(sameGroup: (prev: T, current: T) -> Boolean): List<List<T>> {
    if (isEmpty()) return emptyList()
    val result = mutableListOf<MutableList<T>>()
    var currentGroup = mutableListOf(this[0])
    result += currentGroup

    for (i in 1 until size) {
        val prev = this[i - 1]
        val curr = this[i]
        if (sameGroup(prev, curr)) {
            currentGroup += curr
        } else {
            currentGroup = mutableListOf(curr)
            result += currentGroup
        }
    }
    return result
}
