package com.anodomino.lifemino.core

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.time.LocalDate
import java.util.Random
import org.junit.Assert.*
import org.junit.Test

class DiaryAndCryptoTest {
    private val today = LocalDate.of(2026, 3, 10)

    @Test fun questionsComeFromTheDay() {
        assertTrue(DiaryQuestions.of(today, DayFacts()) in DiaryQuestions.general)
        assertEquals("You finished “Call Asha”. How did it go?", DiaryQuestions.of(today, DayFacts(tasksDone = listOf("Call Asha"))))
        assertEquals("You reached your goal “Run 5 km”. How does that feel?", DiaryQuestions.of(today, DayFacts(tasksDone = listOf("x"), goalsReached = listOf("Run 5 km"))))
        assertEquals(DiaryQuestions.general.size, DiaryQuestions.general.indices.map { DiaryQuestions.of(today.plusDays(it.toLong()), DayFacts()) }.toSet().size)
    }

    @Test fun memories() {
        val days = listOf(LocalDate.of(2025, 3, 10), LocalDate.of(2023, 3, 10), LocalDate.of(2026, 2, 10), today)
        assertEquals(listOf("3 years ago today", "A year ago today"), Memories.of(today, days).map { it.label })
        assertEquals(listOf("A month ago"), Memories.of(today, listOf(LocalDate.of(2026, 2, 10), today)).map { it.label })
        assertTrue(Memories.of(today, listOf(today, today.minusDays(3))).isEmpty())
        assertEquals(1, Memories.of(LocalDate.of(2025, 2, 28), listOf(LocalDate.of(2024, 2, 29))).size)
    }

    @Test fun lockedTextOpensOnlyWithTheRightPassword() {
        val salt = Crypto.random(16); val nonce = Crypto.random(12)
        val key = Crypto.key("pässword", salt, 1000)
        val sealed = Crypto.encrypt("diary".encodeToByteArray(), key, nonce, "x")
        assertEquals("diary", Crypto.decrypt(sealed, key, nonce, "x").decodeToString())
        assertThrows(Exception::class.java) { Crypto.decrypt(sealed, Crypto.key("password", salt, 1000), nonce, "x") }
        assertThrows(Exception::class.java) { Crypto.decrypt(sealed, key, nonce, "y") }
        // Known answer (RFC 7914, section 11), so a backup can be opened by other software as well.
        assertEquals("55ac046e56e3089fec1691c22544b605f94185216dde0465e68b9d57c20dacbc", Crypto.hex(Crypto.key("passwd", "salt".encodeToByteArray(), 1)))
    }

    @Test fun lockedFilesOfEverySize() {
        val master = Crypto.random(32)
        for (size in listOf(0, 1, (1 shl 20) - 1, 1 shl 20, (1 shl 20) + 1, 2 shl 20, 3_000_000)) {
            val data = ByteArray(size).also { Random(size.toLong()).nextBytes(it) }
            val sha = Crypto.sha256(ByteArrayInputStream(data))
            val sealed = ByteArrayOutputStream().also { Crypto.encryptFile(ByteArrayInputStream(data), it, master, sha) }.toByteArray()
            val opened = ByteArrayOutputStream().also { Crypto.decryptFile(ByteArrayInputStream(sealed), it, master, sha) }.toByteArray()
            assertArrayEquals("$size", data, opened)
            fun fails(bytes: ByteArray) = assertThrows("$size", Exception::class.java) { Crypto.decryptFile(ByteArrayInputStream(bytes), ByteArrayOutputStream(), master, sha) }
            fails(sealed.copyOf(sealed.size - 1))
            fails(sealed.clone().also { it[it.size - 1] = (it[it.size - 1] + 1).toByte() })
            // Cutting off the last block must be noticed too.
            if (size > 1 shl 20) fails(sealed.copyOf(4 + 5 + (1 shl 20) + 16))
        }
    }
}
