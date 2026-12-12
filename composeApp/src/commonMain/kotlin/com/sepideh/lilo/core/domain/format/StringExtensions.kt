package com.sepideh.lilo.core.domain.format

/** Lowercases and unifies Arabic/Persian yeh and kaf; callers decide whether to trim. */
fun String.normalizedForTextComparison(): String =
    lowercase().replace('ي', 'ی').replace('ك', 'ک')
