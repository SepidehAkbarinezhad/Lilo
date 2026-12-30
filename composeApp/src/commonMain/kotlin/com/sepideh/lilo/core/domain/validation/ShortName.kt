package com.sepideh.lilo.core.domain.validation

const val SHORT_NAME_MAX_LENGTH = 20

fun isShortNameTooLong(value: String): Boolean = value.trim().length > SHORT_NAME_MAX_LENGTH

fun requireShortNameLength(value: String) {
    require(!isShortNameTooLong(value)) { "Name exceeds $SHORT_NAME_MAX_LENGTH characters" }
}
