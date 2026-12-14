package com.example.engine

import com.example.data.WordLanguage
import java.util.Calendar
import java.util.Locale

/**
 * Smart typing utilities:
 * 1. Dynamic slash-command tokens (/date, /time, /তারিখ, /সময়) -> live formatted Bangla & English chips.
 * 2. Smart live word case cycling (hello -> Hello -> HELLO -> hello) when tapping Shift mid-word.
 */
object SmartTypingHelpers {

    private val banglaMonths = arrayOf(
        "জানুয়ারি", "ফেব্রুয়ারি", "মার্চ", "এপ্রিল", "মে", "জুন",
        "জুলাই", "আগস্ট", "সেপ্টেম্বর", "অক্টোবর", "নভেম্বর", "ডিসেম্বর"
    )

    private val englishMonths = arrayOf(
        "Jan", "Feb", "Mar", "Apr", "May", "Jun",
        "Jul", "Aug", "Sep", "Oct", "Nov", "Dec"
    )

    private val banglaWeekdays = arrayOf(
        "রবিবার", "সোমবার", "মঙ্গলবার", "বুধবার", "বৃহস্পতিবার", "শুক্রবার", "শনিবার"
    )

    fun toBanglaDigits(input: String): String {
        val sb = StringBuilder(input.length)
        for (ch in input) {
            sb.append(
                when (ch) {
                    in '0'..'9' -> ('০'.code + (ch.code - '0'.code)).toChar()
                    else -> ch
                }
            )
        }
        return sb.toString()
    }

    /**
     * Cycles case of an ASCII/Latin English word:
     * lowercase -> Title Case -> UPPERCASE -> lowercase.
     */
    fun cycleWordCase(word: String): String {
        if (word.isEmpty()) return word
        val letters = word.filter { it.isLetter() }
        if (letters.isEmpty()) return word

        val allLower = letters.all { it.isLowerCase() }
        val allUpper = letters.all { it.isUpperCase() }
        return when {
            allLower -> word.replaceFirstChar { it.titlecase(Locale.ROOT) }
            allUpper -> word.lowercase(Locale.ROOT)
            else -> word.uppercase(Locale.ROOT)
        }
    }

    /**
     * Returns dynamic live date/time/day suggestions when the user types a slash trigger
     * such as /date, /time, /day, /তারিখ, /সময়, /বার.
     */
    fun dynamicSuggestionsFor(
        rawToken: String,
        transliteratedToken: String,
        activeLanguage: WordLanguage,
        nowMillis: Long = System.currentTimeMillis()
    ): List<WordSuggestion> {
        val qRaw = rawToken.trim().lowercase(Locale.ROOT)
        val qTrans = transliteratedToken.trim()
        if (!qRaw.startsWith("/") && !qTrans.startsWith("/")) return emptyList()

        val cal = Calendar.getInstance().apply { timeInMillis = nowMillis }
        val day = cal.get(Calendar.DAY_OF_MONTH)
        val monthIdx = cal.get(Calendar.MONTH).coerceIn(0, 11)
        val year = cal.get(Calendar.YEAR)
        val dowIdx = (cal.get(Calendar.DAY_OF_WEEK) - Calendar.SUNDAY).coerceIn(0, 6)
        val hour24 = cal.get(Calendar.HOUR_OF_DAY)
        val hour12 = when (val h = cal.get(Calendar.HOUR)) {
            0 -> 12
            else -> h
        }
        val minute = cal.get(Calendar.MINUTE)
        val amPmEn = if (cal.get(Calendar.AM_PM) == Calendar.AM) "AM" else "PM"
        val dayPeriodBn = when (hour24) {
            in 5..11 -> "সকাল"
            in 12..15 -> "দুপুর"
            in 16..18 -> "বিকেল"
            in 19..21 -> "সন্ধ্যা"
            else -> "রাত"
        }

        val dd = String.format(Locale.ROOT, "%02d", day)
        val mm = String.format(Locale.ROOT, "%02d", monthIdx + 1)
        val minStr = String.format(Locale.ROOT, "%02d", minute)
        val hr24Str = String.format(Locale.ROOT, "%02d", hour24)

        val dateBnLong = "${toBanglaDigits(day.toString())} ${banglaMonths[monthIdx]} ${toBanglaDigits(year.toString())}"
        val dateBnShort = toBanglaDigits("$dd/$mm/$year")
        val dateEnLong = "${englishMonths[monthIdx]} $day, $year"
        val dateEnIso = "$year-$mm-$dd"

        val timeBn = "$dayPeriodBn ${toBanglaDigits("$hour12:$minStr")}"
        val timeEn12 = "$hour12:$minStr $amPmEn"
        val timeEn24 = "$hr24Str:$minStr"

        val dayBn = banglaWeekdays[dowIdx]

        val isDateTrigger = qRaw == "/d" || qRaw == "/da" || qRaw == "/dat" || qRaw == "/date" ||
            qRaw == "/tarikh" || qTrans.startsWith("/তারিখ")
        val isTimeTrigger = qRaw == "/t" || qRaw == "/ti" || qRaw == "/tim" || qRaw == "/time" ||
            qRaw == "/somoy" || qTrans.startsWith("/সম")
        val isDayTrigger = qRaw == "/day" || qRaw == "/bar" || qTrans.startsWith("/বার")

        val results = when {
            isDateTrigger -> if (activeLanguage == WordLanguage.BN) {
                listOf(dateBnLong, dateBnShort, dateEnLong)
            } else {
                listOf(dateEnLong, dateEnIso, dateBnLong)
            }
            isTimeTrigger -> if (activeLanguage == WordLanguage.BN) {
                listOf(timeBn, timeEn12, timeEn24)
            } else {
                listOf(timeEn12, timeEn24, timeBn)
            }
            isDayTrigger -> listOf(dayBn, dateBnLong, dateEnLong)
            qRaw == "/" -> if (activeLanguage == WordLanguage.BN) {
                listOf(dateBnLong, timeBn, dayBn)
            } else {
                listOf(dateEnLong, timeEn12, dateBnLong)
            }
            else -> emptyList()
        }

        return results.map { WordSuggestion(text = it, isAutoCorrect = false, shortcutTrigger = qRaw) }
    }
}
