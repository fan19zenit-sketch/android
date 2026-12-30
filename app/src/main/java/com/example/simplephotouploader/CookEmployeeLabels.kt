package com.example.simplephotouploader

import java.util.Locale
import java.text.Normalizer

/** A number alone does not tell the user which person has a duplicated name. */
object CookEmployeeLabels {
    private fun normalized(name: String): String = Normalizer.normalize(name, Normalizer.Form.NFKC)
        .trim().replace(Regex("\\s+"), " ").lowercase(Locale.ROOT)

    fun ambiguous(person: CookEmployee, roster: List<CookEmployee>): Boolean =
        roster.any { it.id != person.id && normalized(it.displayName) == normalized(person.displayName) }

    fun nameExists(name: String, roster: List<CookEmployee>): Boolean =
        normalized(name).isNotEmpty() && roster.any { normalized(it.displayName) == normalized(name) }

    fun candidates(name: String, roster: List<CookEmployee>): List<CookEmployee> {
        fun parts(value: String) = normalized(value).replace('ё', 'е').split(" ")
        val entered = parts(name)
        if (entered.first().isBlank()) return emptyList()
        return roster.filter { person ->
            val stored = parts(person.displayName)
            entered == stored || (minOf(entered.size, stored.size) == 2 &&
                maxOf(entered.size, stored.size) == 3 && entered.take(2) == stored.take(2))
        }
    }

    fun compact(person: CookEmployee, roster: List<CookEmployee>): String {
        fun shortName(name: String) = name.trim().split(Regex("\\s+")).take(2).joinToString(" ")
        val name = shortName(person.displayName)
        return if (roster.any { it.id != person.id && shortName(it.displayName).equals(name, true) })
            label(person, roster) else name
    }

    fun label(person: CookEmployee, roster: List<CookEmployee>): String {
        return if (ambiguous(person, roster)) "${person.displayName} · уточнить имя" else person.displayName
    }
}
