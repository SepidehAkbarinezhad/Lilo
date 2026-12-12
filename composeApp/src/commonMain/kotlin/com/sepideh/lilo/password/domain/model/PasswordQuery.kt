package com.sepideh.lilo.password.domain.model

import com.sepideh.lilo.core.domain.format.normalizedForTextComparison

fun List<Password>.matching(query: String, alphabetical: Boolean): List<Password> {
    val text = query.trim().normalizedForTextComparison()
    val matches = filter {
        text.isEmpty() || it.displayTitle.normalizedForTextComparison().contains(text) ||
            it.serviceName.normalizedForTextComparison().contains(text) ||
            it.serviceNameFa.normalizedForTextComparison().contains(text) ||
            it.username.normalizedForTextComparison().contains(text) ||
            it.website.normalizedForTextComparison().contains(text)
    }
    return if (alphabetical) matches.sortedWith(compareBy<Password> { it.displayTitle.normalizedForTextComparison() }.thenBy { it.id })
    else matches.sortedWith(compareByDescending<Password> { it.updatedAt }.thenBy { it.id })
}
