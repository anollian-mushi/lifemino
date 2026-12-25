package com.anodomino.lifemino.core

/** The list of categories for tasks, activities and goals. Capital letters make no difference. */
object Categories {
    val first = listOf("Home", "Work", "Family", "Health", "Study")

    fun merge(chosen: List<String>?, used: List<String>): List<String> =
        ((chosen ?: first) + used.map { it.trim() }.filter { it.isNotEmpty() }).distinctBy { it.lowercase() }

    fun add(list: List<String>, name: String): List<String> {
        val clean = valid(name)
        if (list.any { it.equals(clean, true) }) throw InputProblem("This category is already in the list.")
        return list + clean
    }

    fun rename(list: List<String>, old: String, new: String): List<String> {
        val clean = valid(new)
        return list.map { if (it.equals(old, true)) clean else it }.distinctBy { it.lowercase() }
    }

    private fun valid(name: String): String {
        val clean = name.replace('\n', ' ').trim()
        if (clean.isEmpty()) throw InputProblem("Please enter a name.")
        if (clean.length > 40) throw InputProblem("Please choose a shorter name.")
        return clean
    }
}
