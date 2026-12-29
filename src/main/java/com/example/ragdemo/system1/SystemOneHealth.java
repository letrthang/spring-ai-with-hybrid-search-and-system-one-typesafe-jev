package com.example.ragdemo.system1;

import com.example.ragdemo.keys.KeyStore;
import com.example.ragdemo.rag.Http;
import com.example.ragdemo.rag.ServiceStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.time.Duration;

import static com.example.ragdemo.rag.ServiceStatus.Service.SYSTEM1;

/**
 * Is Laya up, and does it accept both credentials?
 * <ol>
 *   <li>{@code GET <url>/health} with the Hugging Face token: {@code {"status":"ok"}} = up. Hugging Face answers 404 for
 *       a private Space when the token is missing or refused. A free Space sleeps when idle; while it wakes up (about a
 *       minute) the server answers 503 or Hugging Face answers with its own page.</li>
 *   <li>{@code GET <url>/v1/models} with the token and the service key: 401 = the service key is refused. It runs no
 *       inference. An accepted key is not checked again for {@link #KEY_CHECK}, because every open page asks for the
 *       status and these calls count towards the key's limit.</li>
 * </ol>
 */
@Component
public class SystemOneHealth {

    static final Duration KEY_CHECK = Duration.ofMinutes(10);

    private record Accepted(KeyStore.System1 system1, long atNanos) {
    }

    private final KeyStore keys;
    private final RestClient rest = Http.restClient(Duration.ofSeconds(15));
    private volatile Accepted accepted;

    public SystemOneHealth(KeyStore keys) {
        this.keys = keys;
    }

    public ServiceStatus check() {
        KeyStore.System1 system1 = keys.system1();
        if (system1.missing() != null) return ServiceStatus.down(SYSTEM1, system1.missing());
        try {
            Http.Reply health = get(system1, "/health", false);
            if (health.status() == 503) return ServiceStatus.waiting(SYSTEM1, "status.system1.waking");
            if (health.status() == 401 || health.status() == 403 || health.status() == 404) {
                return ServiceStatus.down(SYSTEM1, "status.system1.tokenRefused");
            }
            if (health.status() != 200) return ServiceStatus.down(SYSTEM1, "status.http", health.status());
            if (!health.body().contains("\"ok\"")) return ServiceStatus.waiting(SYSTEM1, "status.system1.waking");
            return keyAccepted(system1) ? ServiceStatus.ready(SYSTEM1, "status.system1.ready")
                    : ServiceStatus.down(SYSTEM1, "status.system1.keyRefused");
        } catch (RestClientException e) {
            if (Thread.currentThread().isInterrupted()) return ServiceStatus.down(SYSTEM1, "status.interrupted");
            return ServiceStatus.down(SYSTEM1, "status.unreachable", Http.describe(e.getCause() != null ? e.getCause() : e));
        } catch (RuntimeException e) {
            return ServiceStatus.down(SYSTEM1, "status.unreachable", Http.describe(e));
        }
    }

    /** False only when the server says so (401 / 403); a server of your own may not have {@code /v1/models} at all. */
    private boolean keyAccepted(KeyStore.System1 system1) {
        Accepted last = accepted;
        if (last != null && last.system1().equals(system1) && System.nanoTime() - last.atNanos() < KEY_CHECK.toNanos()) {
            return true;
        }
        int status = get(system1, "/v1/models", true).status();
        if (status == 200) accepted = new Accepted(system1, System.nanoTime());
        return status != 401 && status != 403;
    }

    private Http.Reply get(KeyStore.System1 system1, String path, boolean withServiceKey) {
        return rest.get().uri(system1.url() + path)
                .headers(h -> {
                    if (!system1.token().isBlank()) h.setBearerAuth(system1.token());
                    if (withServiceKey && !system1.key().isBlank()) h.set(LayaClient.SERVICE_KEY_HEADER, system1.key());
                })
                .exchange((request, reply) -> Http.Reply.of(reply));
    }
}
