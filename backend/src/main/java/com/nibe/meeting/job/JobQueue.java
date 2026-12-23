package com.nibe.meeting.job;

import com.nibe.meeting.config.JobProperties;
import java.time.Duration;
import java.util.Arrays;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** Job queue in PostgreSQL. SKIP LOCKED lets several workers take different jobs without waiting. */
@Repository
public class JobQueue {

    private final JdbcClient jdbc;
    private final JobProperties properties;

    public JobQueue(JdbcClient jdbc, JobProperties properties) {
        this.jdbc = jdbc;
        this.properties = properties;
    }

    /** Call inside the transaction that saves the related data, so that neither exists without the other. */
    public void add(UUID meetingId, UUID fileId, UUID userId, JobType type) {
        jdbc.sql("""
                insert into processing_jobs (id, meeting_id, file_id, requested_by, type, status, next_run_at, created_at, updated_at)
                values (?, ?, ?, ?, ?, 'QUEUED', now(), now(), now())
                """).params(UUID.randomUUID(), meetingId, fileId, userId, type.name()).update();
    }

    /**
     * Like add, but one waiting job of a type is enough: it will use the newest data when it starts. It then belongs to
     * this user and starts at once, even if it was waiting for the budget of somebody else.
     */
    public void addUnlessWaiting(UUID meetingId, UUID userId, JobType type) {
        int waiting = jdbc.sql("""
                update processing_jobs set requested_by = ?, next_run_at = now(), updated_at = now()
                where meeting_id = ? and type = ? and status = 'QUEUED'
                """).params(userId, meetingId, type.name()).update();
        if (waiting == 0) {
            add(meetingId, null, userId, type);
        }
    }

    public Optional<JobView> findLatest(UUID meetingId, JobType type) {
        return jdbc.sql("""
                select id, file_id, status, progress, error_message as message from processing_jobs
                where meeting_id = ? and type = ? order by created_at desc limit 1
                """).params(meetingId, type.name()).query(JobView.class).optional();
    }

    /** True when the meeting has a transcript, or will have one soon. */
    public boolean hasTranscriptOrWork(UUID meetingId) {
        return jdbc.sql("""
                select exists (select 1 from processing_jobs
                               where meeting_id = ? and status <> 'FAILED' and type <> 'SEARCH_INDEX')
                    or exists (select 1 from transcript_versions where meeting_id = ?)
                """).params(meetingId, meetingId).query(Boolean.class).single();
    }

    /** True while a job for this file is waiting or running. */
    public boolean isFileInWork(UUID fileId) {
        return jdbc.sql("select exists (select 1 from processing_jobs where file_id = ? and status in ('QUEUED', 'RUNNING'))")
                .params(fileId).query(Boolean.class).single();
    }

    /** Stops the waiting and running jobs of one type. A running job notices it at its next progress report. */
    public void cancel(UUID meetingId, JobType type, String message) {
        jdbc.sql("""
                update processing_jobs set status = 'FAILED', error_message = ?, updated_at = now()
                where meeting_id = ? and type = ? and status in ('QUEUED', 'RUNNING')
                """).params(message, meetingId, type.name()).update();
    }

    Optional<Job> claimNext(JobType.Lane lane) {
        List<String> types = Arrays.stream(JobType.values()).filter(t -> t.lane() == lane).map(Enum::name).toList();
        return jdbc.sql("""
                update processing_jobs
                set status = 'RUNNING', attempts = attempts + 1, claim_id = :claimId, claimed_at = now(), progress = null, error_message = null, updated_at = now()
                where id = (
                    select id from processing_jobs
                    where type in (:types)
                      and ((status = 'QUEUED' and next_run_at <= now())
                        or (status = 'RUNNING' and claimed_at < now() - make_interval(secs => :timeout)))
                    order by next_run_at
                    limit 1
                    for update skip locked)
                returning id, meeting_id, file_id, type, attempts, claim_id,
                    coalesce(requested_by, (select owner_id from meetings where id = processing_jobs.meeting_id)) as user_id
                """)
                .param("types", types)
                .param("claimId", UUID.randomUUID())
                .param("timeout", seconds(properties.claimTimeout()))
                .query(Job.class).optional();
    }

    void keepClaim(Job job) {
        jdbc.sql("update processing_jobs set claimed_at = now() where id = ? and claim_id = ? and status = 'RUNNING'")
                .params(job.id(), job.claimId()).update();
    }

    void reportProgress(Job job, int percent) {
        int updated = jdbc.sql("""
                update processing_jobs set progress = ?, updated_at = now()
                where id = ? and claim_id = ? and status = 'RUNNING'
                """).params(percent, job.id(), job.claimId()).update();
        if (updated == 0) {
            throw new JobStoppedException();
        }
    }

    /** Returns false when another worker has taken over, or the job was cancelled or deleted. */
    boolean complete(Job job) {
        // Same lock order as deleting a meeting (meeting first, then its jobs), so the two cannot block each other.
        jdbc.sql("select id from meetings where id = ? for no key update").params(job.meetingId())
                .query(UUID.class).optional();
        return jdbc.sql("""
                update processing_jobs set status = 'COMPLETED', progress = null, error_message = null, updated_at = now()
                where id = ? and claim_id = ? and status = 'RUNNING'
                """).params(job.id(), job.claimId()).update() == 1;
    }

    void fail(Job job, String message) {
        jdbc.sql("""
                update processing_jobs set status = 'FAILED', error_message = ?, updated_at = now()
                where id = ? and claim_id = ? and status = 'RUNNING'
                """).params(message, job.id(), job.claimId()).update();
    }

    void retryLater(Job job) {
        double delay = seconds(properties.retryDelay()) * job.attempts() * job.attempts();
        jdbc.sql("""
                update processing_jobs
                set status = 'QUEUED', next_run_at = now() + make_interval(secs => ?), updated_at = now()
                where id = ? and claim_id = ? and status = 'RUNNING'
                """).params(delay, job.id(), job.claimId()).update();
    }

    /** Waits without counting the attempt. @param delay null for the usual delay */
    void postpone(Job job, String message, Duration delay) {
        jdbc.sql("""
                update processing_jobs
                set status = 'QUEUED', attempts = attempts - 1, error_message = ?,
                    next_run_at = now() + make_interval(secs => ?), updated_at = now()
                where id = ? and claim_id = ? and status = 'RUNNING'
                """).params(message, seconds(delay == null ? properties.postponeDelay() : delay), job.id(), job.claimId()).update();
    }

    /** Starts a failed job again. It now belongs to the user who asked for it. */
    boolean restart(UUID jobId, UUID userId) {
        return jdbc.sql("""
                update processing_jobs
                set status = 'QUEUED', requested_by = ?, attempts = 0, error_message = null, next_run_at = now(), updated_at = now()
                where id = ? and status = 'FAILED'
                """).params(userId, jobId).update() == 1;
    }

    Optional<UUID> findMeetingId(UUID jobId) {
        return jdbc.sql("select meeting_id from processing_jobs where id = ?").params(jobId)
                .query(UUID.class).optional();
    }

    public List<JobView> findByMeeting(UUID meetingId) {
        return jdbc.sql("""
                select id, file_id, status, progress, error_message as message from processing_jobs
                where meeting_id = ? order by created_at
                """).params(meetingId).query(JobView.class).list();
    }

    /** The state of the newest job of each meeting. The search index is left out, because it runs beside the others. */
    public Map<UUID, LatestJob> latestJobs(Collection<UUID> meetingIds) {
        Map<UUID, LatestJob> result = new HashMap<>();
        if (!meetingIds.isEmpty()) {
            jdbc.sql("""
                    select distinct on (meeting_id) meeting_id, status, progress from processing_jobs
                    where meeting_id in (:ids) and type <> 'SEARCH_INDEX' order by meeting_id, created_at desc
                    """).param("ids", meetingIds)
                    .query(row -> {
                        result.put(row.getObject("meeting_id", UUID.class), new LatestJob(JobStatus.valueOf(row.getString("status")),
                                row.getObject("progress", Integer.class)));
                    });
        }
        return result;
    }

    private static double seconds(Duration duration) {
        return duration.toMillis() / 1000.0;
    }
}
