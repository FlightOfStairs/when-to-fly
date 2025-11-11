package org.flightofstairs.whenToFly

import io.kotest.core.spec.style.FunSpec

class ScheduleTest : FunSpec({
    test("decodeResponse") {
        val response = ScheduleTest::class.java.getResource("/example-response.json")!!.readText()
        processSchedule(response)
    }
})
