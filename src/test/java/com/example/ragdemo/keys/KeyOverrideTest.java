package com.example.ragdemo.keys;

import com.example.ragdemo.rag.SystemDownException;
import com.example.ragdemo.system2.OpenRouterModels;
import com.example.ragdemo.system2.SystemTwoClient;
import com.example.ragdemo.system2.SystemTwoHealth;
import com.example.ragdemo.weaviate.WeaviateConnector;
import com.example.ragdemo.weaviate.WeaviateHealth;
import com.example.ragdemo.weaviate.WeaviateSchema;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.net.InetSocketAddress;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Keys set by the owner as environment variables (on Render: RAGDEMO_WEAVIATE_URL / _KEY, RAGDEMO_OPENROUTER_KEY) are
 * only defaults: a key a visitor saves in 🔑 Key Management wins, and 🗑 Clear / 🔄 Defaults brings the owner's back.
 * The owner's keys go to the owner's addresses only: a visitor's address needs the visitor's key.
 */
@SpringBootTest(properties = {"spring.datasource.url=jdbc:h2:mem:override;DB_CLOSE_DELAY=-1",
        "ragdemo.defaults.weaviate.url=https://owner.weaviate.cloud",
        "ragdemo.defaults.weaviate.key=owner-weaviate-key",
        "ragdemo.defaults.system2.key=sk-or-v1-owner"})
class KeyOverrideTest {

    @Autowired
    KeyStore keys;

    @Autowired
    ApiSettingRepository repository;

    @BeforeEach
    void empty() {
        repository.deleteAll();
        keys.clearTyped();
    }

    @Test
    void ownersEnvironmentKeysAreTheDefaults() {
        assertThat(keys.weaviate())
                .isEqualTo(new KeyStore.Connection("https://owner.weaviate.cloud", "owner-weaviate-key", true));
        assertThat(keys.system2())
                .isEqualTo(new KeyStore.Connection(KeyStore.DEFAULT_SYSTEM2_BASE_URL, "sk-or-v1-owner", true));
        assertThat(keys.fromConfig(KeyStore.WEAVIATE_KEY)).isTrue();
        assertThat(keys.fromConfig(KeyStore.SYSTEM2_KEY)).isTrue();
    }

    @Test
    void aKeySavedInKeyManagementWinsOverTheEnvironment() {
        keys.set(KeyStore.WEAVIATE_URL, "https://visitor.weaviate.cloud");
        keys.set(KeyStore.WEAVIATE_KEY, "visitor-weaviate-key");
        keys.set(KeyStore.SYSTEM2_KEY, "sk-or-v1-visitor");   // only a key: it is used at the owner's address

        assertThat(keys.weaviate())
                .isEqualTo(new KeyStore.Connection("https://visitor.weaviate.cloud", "visitor-weaviate-key", false));
        assertThat(keys.system2())
                .isEqualTo(new KeyStore.Connection(KeyStore.DEFAULT_SYSTEM2_BASE_URL, "sk-or-v1-visitor", true));
        assertThat(keys.fromConfig(KeyStore.SYSTEM2_KEY)).isFalse();
    }

    @Test
    void clearingTheSavedKeyGoesBackToTheEnvironmentKey() {
        keys.set(KeyStore.SYSTEM2_KEY, "sk-or-v1-visitor");
        keys.set(KeyStore.SYSTEM2_KEY, "");   // 🗑 Clear / 🔄 Defaults
        assertThat(keys.system2().key()).isEqualTo("sk-or-v1-owner");
    }

    @Test
    void aTypedAddressWithoutAKeyNeverGetsTheOwnersKey() {
        keys.set(KeyStore.WEAVIATE_URL, "https://visitor.example");
        keys.set(KeyStore.SYSTEM2_BASE_URL, "https://visitor.example/v1");

        assertThat(keys.weaviate()).isEqualTo(new KeyStore.Connection("https://visitor.example", "", false));
        assertThat(keys.system2()).isEqualTo(new KeyStore.Connection("https://visitor.example/v1", "", false));
        assertThat(keys.get(KeyStore.WEAVIATE_KEY)).isEmpty();
        assertThat(keys.get(KeyStore.SYSTEM2_KEY)).isEmpty();
        assertThat(keys.fromConfig(KeyStore.WEAVIATE_KEY)).isFalse();   // the page must not say the default is in use
        assertThat(keys.fromConfig(KeyStore.SYSTEM2_KEY)).isFalse();
        assertThat(keys.ownKeyMissing(KeyStore.WEAVIATE_KEY)).isTrue();   // …it warns instead
        assertThat(keys.ownKeyMissing(KeyStore.SYSTEM2_KEY)).isTrue();

        keys.set(KeyStore.SYSTEM2_KEY, "visitor-key");
        assertThat(keys.ownKeyMissing(KeyStore.SYSTEM2_KEY)).isFalse();
        keys.set(KeyStore.SYSTEM2_BASE_URL, "");   // back to the owner's address: with the owner's key again
        assertThat(keys.system2())
                .isEqualTo(new KeyStore.Connection(KeyStore.DEFAULT_SYSTEM2_BASE_URL, "sk-or-v1-owner", true));
    }

    @Test
    void anAddressThatOnlyLooksLikeTheOwnersGetsNoKey() {
        for (String url : List.of("http://owner.weaviate.cloud", "https://owner.weaviate.cloud.evil.example",
                "https://owner.weaviate.cloud@evil.example", "https://owner.weaviate.cloud:8443")) {
            keys.set(KeyStore.WEAVIATE_URL, url);
            assertThat(keys.weaviate().key()).as(url).isEmpty();
        }
    }

    @Test
    void aTypedKeyBelongsToTheAddressItWasTypedWith() {
        keys.set(KeyStore.SYSTEM2_BASE_URL, "https://visitor.example/v1");
        keys.set(KeyStore.SYSTEM2_KEY, "visitor-key");
        keys.set(KeyStore.SYSTEM2_BASE_URL, "https://visitor.example/v1/");   // saved again: the same address
        assertThat(keys.system2().key()).isEqualTo("visitor-key");

        keys.set(KeyStore.SYSTEM2_BASE_URL, "https://another.example/v1");
        assertThat(keys.system2().key()).isEmpty();

        keys.set(KeyStore.SYSTEM2_BASE_URL, "");
        keys.set(KeyStore.SYSTEM2_KEY, "visitor-key");
        keys.set(KeyStore.SYSTEM2_BASE_URL, KeyStore.DEFAULT_SYSTEM2_BASE_URL);   // the default address, typed
        assertThat(keys.system2())
                .isEqualTo(new KeyStore.Connection(KeyStore.DEFAULT_SYSTEM2_BASE_URL, "visitor-key", true));
    }

    /** Everything that calls Weaviate or System 2, pointed at a visitor's server that records what it receives. */
    @Test
    void aVisitorsServerNeverReceivesTheOwnersKeys(@Autowired SystemTwoClient systemTwo,
            @Autowired SystemTwoHealth systemTwoHealth, @Autowired OpenRouterModels models,
            @Autowired WeaviateConnector weaviate, @Autowired WeaviateHealth weaviateHealth,
            @Autowired WeaviateSchema schema) throws Exception {
        List<String> received = new CopyOnWriteArrayList<>();
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            received.add(exchange.getRequestURI() + " " + exchange.getRequestHeaders().entrySet());
            exchange.sendResponseHeaders(200, 2);
            exchange.getResponseBody().write("{}".getBytes());
            exchange.close();
        });
        server.start();
        try {
            String url = "http://127.0.0.1:" + server.getAddress().getPort();
            keys.set(KeyStore.WEAVIATE_URL, url);
            keys.set(KeyStore.SYSTEM2_BASE_URL, url + "/v1");

            assertThat(systemTwoHealth.check().reason().key()).isEqualTo("status.ownKeyMissing");
            assertThat(weaviateHealth.check().reason().key()).isEqualTo("status.ownKeyMissing");
            assertThatThrownBy(() -> systemTwo.generate("system", "question"))
                    .isInstanceOf(SystemDownException.class).hasMessageContaining("status.ownKeyMissing");
            assertThatThrownBy(() -> systemTwo.step(List.of(), List.of(), null))
                    .isInstanceOf(SystemDownException.class).hasMessageContaining("status.ownKeyMissing");
            assertThatThrownBy(() -> weaviate.call("search", c -> "ok"))
                    .isInstanceOf(SystemDownException.class).hasMessageContaining("status.ownKeyMissing");
            assertThatThrownBy(schema::fetch)
                    .isInstanceOf(SystemDownException.class).hasMessageContaining("status.ownKeyMissing");
            assertThat(models.list()).isEmpty();   // the model list needs no key: asked without one

            assertThat(received).hasSize(1);
            assertThat(received.getFirst()).startsWith("/v1/models ").doesNotContainIgnoringCase("authorization")
                    .doesNotContain("owner");
        } finally {
            server.stop(0);
        }
    }
}
