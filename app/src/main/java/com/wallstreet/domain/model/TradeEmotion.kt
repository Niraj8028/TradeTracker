package com.wallstreet.domain.model

/** How the trader felt going into the trade. Stored by [name]; [label] is for display only. */
enum class TradeEmotion(val label: String) {
    CALM("Calm"),
    CONFIDENT("Confident"),
    ANXIOUS("Anxious"),
    GREEDY("Greedy"),
    FRUSTRATED("Frustrated"),
    BORED("Bored");

    companion object {
        /** Tolerant parse: unknown values from an older or newer app version become `null`. */
        fun fromName(name: String?): TradeEmotion? = entries.firstOrNull { it.name == name }
    }
}
