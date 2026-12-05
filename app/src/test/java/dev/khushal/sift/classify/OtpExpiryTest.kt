package dev.khushal.sift.classify

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneOffset

class OtpExpiryTest {
    private val zone = ZoneOffset.ofHoursMinutes(5, 30)
    private val received = LocalDateTime.of(2026, 10, 31, 22, 40).atZone(zone).toInstant().toEpochMilli()
    private fun minutes(body: String) = (OtpExpiry.expiresAt(body, received, zone) - received) / 60_000.0

    @Test fun durations() {
        assertEquals(10.0, minutes("482913 is your OTP. Valid for 10 mins. Do not share."), 0.0)
        assertEquals(2.0, minutes("Your code is 7731. It expires in 2 minutes."), 0.0)
        assertEquals(5.0, minutes("Use 558120 to login. OTP is valid for 5 min only."), 0.0)
        assertEquals(3.0, minutes("123456 is your verification code. This code will expire in 3 minutes"), 0.0)
        assertEquals(0.5, minutes("Code 9921, valid for 30 seconds"), 0.0)
        assertEquals(60.0, minutes("OTP 448812 for the next 1 hour"), 0.0)
        assertEquals(15.0, minutes("OTP 448812, 15 min validity"), 0.0)
        assertEquals(10.0, minutes("Enter 448812 within 10 minutes to verify"), 0.0)
    }

    @Test fun clockTimes() {
        assertEquals(5.0, minutes("OTP 448812 is valid till 10:45 PM"), 0.0)
        assertEquals(20.0, minutes("Your OTP is 1122 valid until 23:00 hrs"), 0.0)
        assertEquals(35.0, minutes("OTP 991100 valid upto 31-10-2026 23:15:00"), 0.0)
    }

    @Test fun defaultWhenUnstated() {
        assertEquals(OtpExpiry.DEFAULT_MINUTES.toDouble(), minutes("G-552190 is your Google verification code."), 0.0)
    }
}
