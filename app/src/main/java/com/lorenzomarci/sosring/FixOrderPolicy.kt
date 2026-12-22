package com.lorenzomarci.sosring

object FixOrderPolicy {
    fun isNewer(previousFixMs: Long?, candidateFixMs: Long): Boolean =
        previousFixMs == null || candidateFixMs > previousFixMs
}
