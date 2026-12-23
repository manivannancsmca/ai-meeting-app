package com.nibe.meeting.insight;

import com.nibe.meeting.job.JobView;

/**
 * @param job      the latest generation, or null when there was none
 * @param outdated true when the transcript changed after the summary was written
 * @param summary  the current summary, or null when there is none
 */
public record SummaryState(JobView job, boolean outdated, SummaryResponse summary) {
}
