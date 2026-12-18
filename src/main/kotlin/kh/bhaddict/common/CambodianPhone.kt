package kh.bhaddict.common

const val CAMBODIAN_PHONE_PATTERN = "(?:0|\\+855)?[1-9][0-9]{7,8}"

fun canonicalCambodianPhone(phone: String): String =
    if (phone.startsWith("+855")) phone else "+855${phone.removePrefix("0")}"
