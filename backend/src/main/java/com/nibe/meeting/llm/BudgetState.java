package com.nibe.meeting.llm;

import java.time.Instant;

/**
 * @param limit         tokens for one day, 0 when there is no limit
 * @param used          tokens used today, can be a little more than the limit
 * @param startsAgainAt when the next day begins
 */
public record BudgetState(long limit, long used, Instant startsAgainAt) {
}
