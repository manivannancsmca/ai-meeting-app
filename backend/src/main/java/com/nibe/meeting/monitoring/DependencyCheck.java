package com.nibe.meeting.monitoring;

import com.nibe.meeting.config.SpeechProperties;
import com.nibe.meeting.llm.LlmProperties;
import com.nibe.meeting.llm.LlmProperties.Provider;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import java.net.http.HttpClient;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

/**
 * Asks regularly whether the speech service runs and whether Ollama has the models we need. Users notice a missing
 * model only when their notes never arrive. Gemini is not asked, because every request may cost money; its circuit
 * breaker shows problems instead.
 */
@Component
class DependencyCheck {

    private static final Logger log = LoggerFactory.getLogger(DependencyCheck.class);

    record Tags(List<Model> models) {

        record Model(String name) {
        }
    }

    private final RestClient http;
    private final String speechUrl;
    private final String ollamaUrl;
    private final Set<String> ollamaModels;
    private final Map<String, Boolean> available = new ConcurrentHashMap<>();

    DependencyCheck(SpeechProperties speech, LlmProperties llm, MeterRegistry meters) {
        var requests = new JdkClientHttpRequestFactory(HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).build());
        requests.setReadTimeout(Duration.ofSeconds(5));
        this.http = RestClient.builder().requestFactory(requests).build();
        this.speechUrl = speech.url().resolve("/health").toString();
        this.ollamaUrl = llm.ollamaUrl() + "/api/tags";
        this.ollamaModels = llm.models().values().stream().filter(model -> model.provider() == Provider.OLLAMA)
                .map(LlmProperties.Model::name).collect(Collectors.toCollection(TreeSet::new));
        ollamaModels.add(llm.embeddingModel());
        register("speech", meters);
        ollamaModels.forEach(model -> register(model, meters));
    }

    private void register(String name, MeterRegistry meters) {
        available.put(name, false);
        Gauge.builder("dependency.up", available, map -> map.get(name) ? 1 : 0).tag("name", name)
                .description("1 when the service or model can be used").register(meters);
    }

    @Scheduled(fixedDelayString = "${app.monitoring.interval}")
    void check() {
        set("speech", speechAnswers());
        Set<String> installed = installedModels();
        ollamaModels.forEach(model -> set(model, installed.contains(model) || installed.contains(model + ":latest")));
    }

    private boolean speechAnswers() {
        try {
            return http.get().uri(speechUrl).retrieve().toBodilessEntity().getStatusCode().is2xxSuccessful();
        } catch (RuntimeException e) {
            return false;
        }
    }

    private Set<String> installedModels() {
        try {
            Tags tags = http.get().uri(ollamaUrl).retrieve().body(Tags.class);
            return tags == null || tags.models() == null ? Set.of()
                    : tags.models().stream().map(Tags.Model::name).collect(Collectors.toSet());
        } catch (RuntimeException e) {
            return Set.of();
        }
    }

    private void set(String name, boolean up) {
        if (available.put(name, up) != up) {
            log.info("{} is {}", name, up ? "available" : "not available");
        }
    }
}
