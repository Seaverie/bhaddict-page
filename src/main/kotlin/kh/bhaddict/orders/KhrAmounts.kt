package kh.bhaddict.orders

import java.math.BigDecimal
import java.math.RoundingMode

internal fun roundKhr(exact: BigDecimal): BigDecimal = exact.setScale(-2, RoundingMode.HALF_UP).setScale(2)
