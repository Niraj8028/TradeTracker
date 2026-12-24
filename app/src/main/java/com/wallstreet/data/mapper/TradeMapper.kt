package com.wallstreet.data.mapper

import com.wallstreet.data.model.TradeDto
import com.wallstreet.domain.model.Trade
import com.wallstreet.domain.model.TradeEmotion
import com.wallstreet.domain.model.TrendDirection
import com.wallstreet.domain.model.TradeType

fun TradeDto.toDomain(): Trade {
    return Trade(
        id = id,
        symbol = symbol,
        entryPrice = entryPrice,
        exitPrice = exitPrice,
        quantity = quantity,
        strategyId = strategyId,
        tradeType = TradeType.valueOf(tradeType.toString()),
        profitLoss = profitLoss,
        profitLossPercentage = profitLossPercentage,
        strategy = strategy,
        notes = notes,
        comments = comments,
        imageUrl = imageUrl,
        userId = userId,
        mistakes = mistakes,
        tradeDate = tradeDate,
        createAt = createdAt,
        // Tolerant: a value written by a newer version must not stop the whole journal loading.
        trendDirection = TrendDirection.entries.firstOrNull { it.name == trendDirection },
        stopLoss = stopLoss,
        target = target,
        fees = fees ?: 0.0,
        multiplier = multiplier ?: 1.0,
        entryTime = entryTime,
        exitTime = exitTime,
        emotion = TradeEmotion.fromName(emotion),
        followedPlan = followedPlan,
        rating = rating,
        updatedAt = updatedAt,
    )
}

fun Trade.toDto(): TradeDto {
    return TradeDto(
        id = id,
        symbol = symbol,
        entryPrice = entryPrice,
        exitPrice = exitPrice,
        quantity = quantity,
        strategyId = strategyId,
        tradeType = TradeType.valueOf(tradeType.toString()),
        profitLoss = profitLoss,
        profitLossPercentage = profitLossPercentage,
        strategy = strategy,
        notes = notes,
        comments = comments,
        imageUrl = imageUrl,
        userId = userId,
        mistakes = mistakes,
        tradeDate = tradeDate,
        createdAt = createAt,
        trendDirection = trendDirection?.name,
        stopLoss = stopLoss,
        target = target,
        fees = fees,
        multiplier = multiplier,
        entryTime = entryTime,
        exitTime = exitTime,
        emotion = emotion?.name,
        followedPlan = followedPlan,
        rating = rating,
        updatedAt = updatedAt,
    )
}
