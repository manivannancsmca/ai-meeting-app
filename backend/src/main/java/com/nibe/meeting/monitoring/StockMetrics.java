package com.nibe.meeting.monitoring;

import com.nibe.meeting.job.JobStatus;
import com.nibe.meeting.job.JobType;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.MultiGauge;
import io.micrometer.core.instrument.MultiGauge.Row;
import io.micrometer.core.instrument.Tags;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Numbers that are in the database, such as how much is stored and waiting. They are the same after a restart. */
@Component
class StockMetrics {

    record Totals(long meetings, long indexedMeetings, long chunks) {
    }

    record JobCount(JobType type, JobStatus status, long count, double oldestSeconds) {
    }

    private final JdbcClient jdbc;
    private final AtomicLong meetings;
    private final AtomicLong indexedMeetings;
    private final AtomicLong chunks;
    private final MultiGauge jobs;
    private final MultiGauge oldestJobs;

    StockMetrics(JdbcClient jdbc, MeterRegistry meters) {
        this.jdbc = jdbc;
        this.meetings = meters.gauge("meetings.stored", new AtomicLong());
        this.indexedMeetings = meters.gauge("rag.indexed.meetings", new AtomicLong());
        this.chunks = meters.gauge("rag.indexed.chunks", new AtomicLong());
        this.jobs = MultiGauge.builder("background.jobs.current").description("Jobs in the database").register(meters);
        this.oldestJobs = MultiGauge.builder("background.jobs.oldest.waiting").baseUnit("seconds")
                .description("How long the oldest waiting job has been waiting").register(meters);
    }

    @Scheduled(fixedDelayString = "${app.monitoring.interval}")
    void update() {
        Totals totals = jdbc.sql("""
                select (select count(*) from meetings) as meetings, count(distinct v.meeting_id) as indexed_meetings, count(*) as chunks
                from transcript_chunks c join transcript_versions v on v.id = c.version_id
                """).query(Totals.class).single();
        meetings.set(totals.meetings());
        indexedMeetings.set(totals.indexedMeetings());
        chunks.set(totals.chunks());

        Map<String, JobCount> found = new ConcurrentHashMap<>();
        jdbc.sql("""
                select type, status, count(*) as count, extract(epoch from now() - min(created_at))::float8 as oldest_seconds
                from processing_jobs where status <> 'COMPLETED' group by type, status
                """).query(JobCount.class).list().forEach(job -> found.put(job.type() + "/" + job.status(), job));
        List<Row<?>> counts = new ArrayList<>();
        List<Row<?>> ages = new ArrayList<>();
        for (JobType type : JobType.values()) {
            for (JobStatus status : List.of(JobStatus.QUEUED, JobStatus.RUNNING, JobStatus.FAILED)) {
                JobCount job = found.getOrDefault(type + "/" + status, new JobCount(type, status, 0, 0));
                counts.add(Row.of(Tags.of("type", name(type), "status", name(status)), job.count()));
                if (status == JobStatus.QUEUED) {
                    ages.add(Row.of(Tags.of("type", name(type)), job.oldestSeconds()));
                }
            }
        }
        jobs.register(counts, true);
        oldestJobs.register(ages, true);
    }

    private static String name(Enum<?> value) {
        return value.name().toLowerCase(Locale.ROOT);
    }
}
