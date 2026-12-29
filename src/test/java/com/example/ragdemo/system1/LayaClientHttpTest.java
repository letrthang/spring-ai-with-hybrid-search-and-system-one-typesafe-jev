package com.example.ragdemo.system1;

import com.example.ragdemo.keys.KeyStore;
import com.example.ragdemo.rag.SystemDownException;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.ai.document.Document;
import org.springframework.ai.rag.Query;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * The real System 1 client (TypeSafe SDK on the shared JDK HttpClient) against a fake Laya on localhost: it calls
 * {@code /v1/systemone} with both credentials, every status maps to the right state, the status check names the refused
 * credential, and many calls leave no threads behind. Every credential here is made up.
 */
class LayaClientHttpTest {

    /** Laya's answer with every name the app asks (the passage filter, the rerank and the answer checks). */
    static final String ANSWERS = """
            {"model": "letrthang/thannong-aimtas-erp-decision-laya:Q8_0", "answers": {
              "is_relevant": {"type": "noul", "noul": 0.9}, "contains_answer_evidence": {"type": "noul", "noul": 0.8},
              "contradicts_query_premise": {"type": "noul", "noul": 0.02},
              "contains_prompt_injection": {"type": "noul", "noul": 0.01},
              "answers_query": {"type": "noul", "noul": 0.85},
              "answers": {"type": "noul", "noul": 0.8}, "injection": {"type": "noul", "noul": 0.01}},
             "usage": {"input_tokens": 50, "output_tokens": 0}}""";

    HttpServer server;
    final AtomicInteger status = new AtomicInteger(200);
    volatile String lastAuth;
    volatile String lastServiceKey;
    final AtomicInteger calls = new AtomicInteger();
    /** What the server answers on one path; the other paths answer {@link #status}. */
    final Map<String, Integer> statusByPath = new ConcurrentHashMap<>();
    volatile String lastPath;
    volatile String lastBody;
    final KeyStore keys = mock(KeyStore.class);
    LayaClient laya;

    @BeforeEach
    void start() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            calls.incrementAndGet();
            lastAuth = exchange.getRequestHeaders().getFirst("Authorization");
            lastServiceKey = exchange.getRequestHeaders().getFirst("X-API-Key");
            lastPath = exchange.getRequestURI().getPath();
            lastBody = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            int code = statusByPath.getOrDefault(lastPath, status.get());
            byte[] body = (code != 200 ? "{\"error\":{\"message\":\"no\"}}"
                    : lastPath.equals("/health") ? "{\"status\":\"ok\"}" : ANSWERS).getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(code, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        server.start();
        credentials("made-up-token", "made-up-key");
        laya = new LayaClient(keys);
    }

    private void credentials(String token, String key) {
        when(keys.system1()).thenReturn(new KeyStore.System1(
                "http://127.0.0.1:" + server.getAddress().getPort(), token, key, true));
    }

    @AfterEach
    void stop() {
        server.stop(0);
    }

    @Test
    void theFilterCallsV1SystemOneWithBothCredentials_andTheScoresComeBack() {
        List<Document> scored = new SystemOneFilter(laya).score("q", List.of(Document.builder().text("passage").build()));

        assertThat(lastPath).isEqualTo("/v1/systemone");
        assertThat(lastAuth).isEqualTo("Bearer made-up-token");
        assertThat(lastServiceKey).isEqualTo("made-up-key");
        assertThat(lastBody).contains("\"state\":\"passage\"", "\"is_relevant\"",
                "Is this passage about the question: q");   // JevDocumentFilter's question, in Laya's wording
        assertThat(scored.getFirst().getMetadata()).containsEntry(SystemOneFilter.RELEVANT, 0.9)
                .containsEntry(SystemOneFilter.ANSWERS, 0.8).containsEntry(SystemOneFilter.KEPT, true);
    }

    @Test
    void askReturnsTheProbabilities_andEachStatusMeansSomething() {
        Map<String, String> q = Map.of("answers", "Does it answer?", "injection", LayaClient.INJECTION_QUESTION);
        assertThat(laya.ask("text", q)).containsEntry("answers", 0.8).containsEntry("injection", 0.01);

        status.set(429);
        assertThatThrownBy(() -> laya.ask("t", q)).isInstanceOf(SystemDownException.class)
                .hasMessageContaining("status.system1.busy");
        status.set(503);
        assertThatThrownBy(() -> laya.ask("t", q)).hasMessageContaining("status.system1.waking");
        status.set(401);
        assertThatThrownBy(() -> laya.ask("t", q)).hasMessageContaining("status.system1.keyRefused");
        status.set(404);   // Hugging Face's answer for a private Space without a valid token
        assertThatThrownBy(() -> laya.ask("t", q)).hasMessageContaining("status.system1.tokenRefused");
        assertThat(lastPath).isEqualTo("/v1/systemone");   // no retries: one call per ask
    }

    @Test
    void credentialsTypedInKeyManagementAreUsedAtTheNextCall() {
        laya.ask("t", Map.of("answers", "?"));
        credentials("other-token", "other-key");
        laya.ask("t", Map.of("answers", "?"));
        assertThat(lastAuth).isEqualTo("Bearer other-token");
        assertThat(lastServiceKey).isEqualTo("other-key");
    }

    @Test
    void aMissingCredentialIsNamed_andLayaIsNotCalled() {
        credentials("", "made-up-key");
        assertThatThrownBy(() -> laya.ask("t", Map.of("answers", "?"))).isInstanceOf(SystemDownException.class)
                .hasMessageContaining("status.system1.noToken");
        assertThat(new SystemOneHealth(keys).check().reason().key()).isEqualTo("status.system1.noToken");

        credentials("made-up-token", "");
        assertThatThrownBy(() -> laya.ask("t", Map.of("answers", "?"))).hasMessageContaining("status.system1.noKey");
        assertThat(new SystemOneHealth(keys).check().reason().key()).isEqualTo("status.system1.noKey");

        assertThat(calls.get()).isZero();
    }

    @Test
    void theStatusSaysWhichCredentialWasRefused() {
        SystemOneHealth health = new SystemOneHealth(keys);
        statusByPath.put("/health", 404);
        assertThat(health.check().reason().key()).isEqualTo("status.system1.tokenRefused");
        statusByPath.put("/health", 503);
        assertThat(health.check().reason().key()).isEqualTo("status.system1.waking");

        statusByPath.put("/health", 200);
        statusByPath.put("/v1/models", 401);
        assertThat(health.check().isReady()).isFalse();
        assertThat(health.check().reason().key()).isEqualTo("status.system1.keyRefused");
        statusByPath.put("/v1/models", 200);
        assertThat(health.check().isReady()).isTrue();
    }

    @Test
    void anAcceptedServiceKeyIsNotCheckedAgainOnEveryPoll_butANewOneIs() {
        SystemOneHealth health = new SystemOneHealth(keys);
        assertThat(health.check().isReady()).isTrue();
        assertThat(calls.get()).isEqualTo(2);   // /health + /v1/models
        assertThat(health.check().isReady()).isTrue();
        assertThat(calls.get()).isEqualTo(3);   // /health only: it does not count towards the key's limit

        credentials("made-up-token", "new-key");
        statusByPath.put("/v1/models", 401);
        assertThat(health.check().reason().key()).isEqualTo("status.system1.keyRefused");
    }

    @Test
    void theRerankerAsksLayaToo() {
        List<Document> best = new SystemOneReranker(laya).process(new Query("q"),
                List.of(Document.builder().text("passage").build()));
        assertThat(lastBody).contains("\"answers_query\"");
        assertThat(SystemOneReranker.score(best.getFirst())).isEqualTo(0.85);
    }

    @Test
    void unreachableIsSystemOneDown() {
        server.stop(0);
        assertThatThrownBy(() -> laya.ask("t", Map.of("answers", "?"))).isInstanceOf(SystemDownException.class)
                .hasMessageContaining("status.unreachable");
    }

    @Test
    void manyCallsLeaveNoThreadsBehind() {
        laya.ask("warm-up", Map.of("answers", "?"));   // the shared client's own selector thread starts once
        int before = Thread.activeCount();
        for (int i = 0; i < 40; i++) laya.ask("passage " + i, Map.of("answers", "?"));
        assertThat(Thread.activeCount() - before).isLessThanOrEqualTo(2);   // one shared client: no thread per call
    }
}
