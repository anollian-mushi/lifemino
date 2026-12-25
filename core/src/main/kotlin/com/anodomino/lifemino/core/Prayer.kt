package com.anodomino.lifemino.core

import java.time.LocalDate

/** Ready-made sets of times. They only name a time of day: what a person prays is their own. */
enum class Rhythm(val title: String, val times: List<Pair<String, Int>>) {
    TWO("Morning and evening", listOf("Morning prayer" to 7 * 60, "Evening prayer" to 21 * 60)),
    THREE("Three times a day", listOf("Morning prayer" to 7 * 60, "Midday prayer" to 12 * 60, "Evening prayer" to 19 * 60)),
    FIVE("Five times a day", listOf("Dawn prayer" to 5 * 60 + 30, "Midday prayer" to 12 * 60 + 30, "Afternoon prayer" to 15 * 60 + 45, "Sunset prayer" to 18 * 60 + 30, "Night prayer" to 20 * 60)),
}

/** A prayer written by the user: the first line is its name, the rest are its words. */
object OwnPrayer {
    fun join(name: String, words: String) = name.replace('\n', ' ').trim() + "\n" + words.trim()
    fun name(text: String) = text.substringBefore('\n')
    fun words(text: String) = text.substringAfter('\n', "")
}

/** One open question a day. None of them expects a certain faith. */
object ReflectionQuestions {
    val all = listOf(
        "What are you thankful for today?", "What gave you peace today?", "Who needed you today, and how did you answer?", "What would you do differently if today came again?",
        "What are you carrying that you could put down?", "Where did you see something good today?", "Who could you forgive?", "What do you hope for?",
        "What did you learn about yourself this week?", "Which small thing made today better?", "When did you feel close to what matters most to you?", "Whom would you like to thank, and for what?",
        "What are you afraid of, and is it as big as it looks?", "What is worth waiting for?", "When did you listen well today?", "What did you do today without thinking of yourself?",
        "Which habit helps you to be who you want to be?", "What would you tell a friend who had your day?", "What have you been putting off, and why?", "Where do you need courage?",
        "What did silence tell you today?", "Which words of yours would you take back?", "Which words of yours are you glad you said?", "Who has shaped you for the better?",
        "What does enough look like for you?", "What did you receive today without asking?", "Where could you be more patient?", "What keeps you going when it is hard?",
        "What do you want to remember of this week?", "Who is on your mind tonight?", "What would make tomorrow a good day?", "What is one promise you want to keep?",
        "What have you been given that you want to share?", "Where did you feel at home today?", "What did you notice today that you usually miss?", "What are you proud of, quietly?",
        "Which worry can wait until tomorrow?", "How did you treat the person you see the most?", "What do you believe more strongly than a year ago?", "What does your heart ask for right now?",
    )
    fun of(day: LocalDate) = all[Math.floorMod(day.toEpochDay(), all.size.toLong()).toInt()]
}
