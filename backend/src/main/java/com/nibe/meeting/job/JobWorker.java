package com.nibe.meeting.job;

import com.nibe.meeting.config.JobProperties;
import com.nibe.meeting.job.JobType.Lane;
import com.nibe.meeting.monitoring.StartAtZero;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.observation.Observation;
import io.micrometer.observation.ObservationRegistry;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

/** Runs waiting jobs, one at a time in each lane. */
@Component
public class JobWorker {

    private static final Logger log = LoggerFactory.getLogger(JobWorker.class);
    private static final String TECHNICAL_PROBLEM = "Processing failed because of a technical problem. Please try again.";

    /** How an attempt ended. */
    private enum Outcome {
        COMPLETED,
        /** Failed for good, because of a technical problem. */
        FAILED,
        /** Failed for good, because the input cannot be processed. */
        REJECTED,
        RETRIED,
        POSTPONED,
        STOPPED
    }

    private final JobQueue queue;
    private final Map<JobType, JobHandler> handlers;
    private final TransactionTemplate transaction;
    private final JobProperties properties;
    private final ObservationRegistry observations;
    private final Set<Job> running = ConcurrentHashMap.newKeySet();

    public JobWorker(JobQueue queue, List<JobHandler> handlers, TransactionTemplate transaction,
            JobProperties properties, ObservationRegistry observations, MeterRegistry meters) {
        this.queue = queue;
        this.handlers = handlers.stream().collect(Collectors.toMap(JobHandler::type, Function.identity()));
        this.transaction = transaction;
        this.properties = properties;
        this.observations = observations;
        for (JobType type : JobType.values()) {
            for (Outcome outcome : Outcome.values()) {
                StartAtZero.observation(meters, "background.job", "type", name(type), "outcome", name(outcome));
            }
        }
    }

    @Scheduled(fixedDelayString = "${app.jobs.poll-interval}")
    void runQuickJobs() {
        runLane(Lane.QUICK);
    }

    @Scheduled(fixedDelayString = "${app.jobs.poll-interval}")
    void runSpeechJobs() {
        runLane(Lane.SPEECH);
    }

    @Scheduled(fixedDelayString = "${app.jobs.poll-interval}")
    void runLanguageModelJobs() {
        runLane(Lane.LANGUAGE_MODEL);
    }

    @Scheduled(fixedDelayString = "${app.jobs.poll-interval}")
    void runIndexJobs() {
        runLane(Lane.INDEX);
    }

    /** Shows that this worker is alive. When it stops, another worker takes over the job after the claim timeout. */
    @Scheduled(fixedDelayString = "${app.jobs.heartbeat-interval}")
    void keepClaims() {
        running.forEach(queue::keepClaim);
    }

    private void runLane(Lane lane) {
        Optional<Job> job = queue.claimNext(lane);
        while (job.isPresent()) {
            run(job.get());
            job = queue.claimNext(lane);
        }
    }

    /** Measures each attempt and starts a trace for it. */
    private void run(Job job) {
        String type = name(job.type());
        Observation attempt = Observation.createNotStarted("background.job", observations)
                .contextualName("job " + type)
                .lowCardinalityKeyValue("type", type)
                .lowCardinalityKeyValue("outcome", "failed")
                .highCardinalityKeyValue("job.id", job.id().toString());
        attempt.observe(() -> {
            attempt.lowCardinalityKeyValue("outcome", name(execute(job)));
        });
    }

    private static String name(Enum<?> value) {
        return value.name().toLowerCase(Locale.ROOT);
    }

    private Outcome execute(Job job) {
        if (job.attempts() > properties.maxAttempts()) {
            queue.fail(job, TECHNICAL_PROBLEM); // it crashed the worker on every attempt
            return Outcome.FAILED;
        }
        running.add(job);
        try {
            Runnable saveResult = handlers.get(job.type()).process(job, percent -> queue.reportProgress(job, percent));
            boolean saved = transaction.execute(status -> {
                if (!queue.complete(job)) {
                    return false;
                }
                saveResult.run();
                return true;
            });
            if (!saved) {
                throw new JobStoppedException();
            }
            log.info("Job {} ({}) finished", job.id(), job.type());
            return Outcome.COMPLETED;
        } catch (JobStoppedException e) {
            log.info("Job {} ({}) stopped: its result is not needed any more", job.id(), job.type());
            return Outcome.STOPPED;
        } catch (JobPostponedException e) {
            queue.postpone(job, e.getMessage(), e.getDelay());
            log.info("Job {} ({}) postponed: {}", job.id(), job.type(), e.getMessage());
            return Outcome.POSTPONED;
        } catch (JobFailedException e) {
            queue.fail(job, e.getMessage());
            log.info("Job {} ({}) rejected its input", job.id(), job.type());
            return Outcome.REJECTED;
        } catch (Exception e) {
            // Only the exception type is logged: messages may contain transcript text.
            log.warn("Job {} ({}) attempt {} failed: {}", job.id(), job.type(), job.attempts(), e.getClass().getName());
            if (job.attempts() >= properties.maxAttempts()) {
                queue.fail(job, TECHNICAL_PROBLEM);
                return Outcome.FAILED;
            }
            queue.retryLater(job);
            return Outcome.RETRIED;
        } finally {
            running.remove(job);
        }
    }
}
