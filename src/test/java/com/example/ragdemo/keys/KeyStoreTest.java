package com.example.ragdemo.keys;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

// every default set here, so a key in someone's local application.yml can never leak into (or break) this test
@SpringBootTest(properties = {"spring.datasource.url=jdbc:h2:mem:keys;DB_CLOSE_DELAY=-1",
        "ragdemo.defaults.weaviate.url=https://from-config.weaviate.cloud",
        "ragdemo.defaults.weaviate.key=", "ragdemo.defaults.system2.key=",
        "ragdemo.defaults.system1.url=" + KeyStore.DEFAULT_SYSTEM1_URL,
        "ragdemo.defaults.system1.token=owner-token", "ragdemo.defaults.system1.key=owner-key"})
class KeyStoreTest {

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
    void defaultsAreFreeModelsOpenRouterAndTheOwnersLaya() {
        assertThat(keys.system2Models()).isNotEmpty().allMatch(m -> m.endsWith(":free"));
        assertThat(keys.system2().url()).isEqualTo("https://openrouter.ai/api/v1");
        assertThat(keys.system1()).isEqualTo(
                new KeyStore.System1(KeyStore.DEFAULT_SYSTEM1_URL, "owner-token", "owner-key", true));
        assertThat(keys.system2().key()).isEmpty();
        assertThat(keys.weaviate().key()).isEmpty();
    }

    @Test
    void savedValuesAreReadBackAndBlankRemovesThem() {
        keys.set(KeyStore.SYSTEM2_KEY, "  sk-or-v1-abcdefgh1234 ");
        keys.set(KeyStore.WEAVIATE_URL, "https://demo.weaviate.cloud/");
        assertThat(keys.system2().key()).isEqualTo("sk-or-v1-abcdefgh1234");
        assertThat(keys.weaviate().url()).isEqualTo("https://demo.weaviate.cloud");

        keys.set(KeyStore.SYSTEM2_KEY, " ");
        assertThat(keys.has(KeyStore.SYSTEM2_KEY)).isFalse();
    }

    @Test
    void modelsOnePerLineIgnoringBlanks() {
        keys.set(KeyStore.SYSTEM2_MODELS, "a/one:free\n\n  b/two:free  \n");
        assertThat(keys.system2Models()).isEqualTo(List.of("a/one:free", "b/two:free"));
    }

    @Test
    void maskShowsOnlyTheLastFourCharacters() {
        assertThat(KeyStore.mask("sk-or-v1-abcdefgh1234")).isEqualTo("••••1234");
        assertThat(KeyStore.mask("short")).isEqualTo("••••");
        assertThat(KeyStore.mask("")).isEmpty();
    }

    @Test
    void configuredDefaultIsUsedUntilAKeyIsSavedInKeyManagement() {
        assertThat(keys.weaviate().url()).isEqualTo("https://from-config.weaviate.cloud");
        assertThat(keys.fromConfig(KeyStore.WEAVIATE_URL)).isTrue();

        keys.set(KeyStore.WEAVIATE_URL, "https://saved.weaviate.cloud");
        assertThat(keys.weaviate().url()).isEqualTo("https://saved.weaviate.cloud");
        assertThat(keys.fromConfig(KeyStore.WEAVIATE_URL)).isFalse();
    }

    @Test
    void keysAreNeverWrittenToTheDatabase_andNeverShown() {
        keys.set(KeyStore.SYSTEM2_KEY, "sk-or-v1-secret-1234");
        keys.set(KeyStore.WEAVIATE_URL, "https://mine.weaviate.cloud");
        keys.set(KeyStore.SYSTEM2_MODELS, "a:free");

        assertThat(keys.system2().key()).isEqualTo("sk-or-v1-secret-1234");   // used…
        assertThat(repository.findById(KeyStore.SYSTEM2_KEY)).isEmpty();      // …but not stored
        assertThat(repository.findById(KeyStore.WEAVIATE_URL)).isEmpty();
        assertThat(repository.findById(KeyStore.SYSTEM2_MODELS)).isPresent(); // only the model list is stored
        assertThat(keys.masked(KeyStore.SYSTEM2_KEY)).doesNotContain("1234");
    }

    @Test
    void aTypedSystemOneAddressNeverGetsTheOwnersCredentials() {
        keys.set(KeyStore.SYSTEM1_URL, "https://visitor.example/");
        assertThat(keys.system1()).isEqualTo(new KeyStore.System1("https://visitor.example", "", "", false));

        keys.set(KeyStore.SYSTEM1_TOKEN, "visitor-token");
        keys.set(KeyStore.SYSTEM1_KEY, "visitor-key");
        assertThat(keys.system1())
                .isEqualTo(new KeyStore.System1("https://visitor.example", "visitor-token", "visitor-key", false));

        keys.set(KeyStore.SYSTEM1_URL, "https://another.example");   // nor what was typed for another address
        assertThat(keys.system1()).isEqualTo(new KeyStore.System1("https://another.example", "", "", false));

        keys.set(KeyStore.SYSTEM1_URL, "");
        assertThat(keys.system1().token()).isEqualTo("owner-token");
        keys.set(KeyStore.SYSTEM1_URL, KeyStore.DEFAULT_SYSTEM1_URL + "/");   // the owner's address, typed
        assertThat(keys.system1().ownersSpace()).isTrue();
        assertThat(keys.system1().key()).isEqualTo("owner-key");
    }

    @Test
    void credentialsAreNeverPrinted() {
        assertThat(keys.system1().toString()).doesNotContain("owner-token").doesNotContain("owner-key");
        keys.set(KeyStore.SYSTEM2_KEY, "sk-or-v1-secret");
        assertThat(keys.system2().toString()).doesNotContain("sk-or-v1-secret");
    }

    @Test
    void keyRowsLeftByAnOlderVersionAreRemovedAtStart() {
        repository.save(new ApiSetting(KeyStore.WEAVIATE_KEY, "old-stored-key"));
        keys.forgetStoredConnections();
        assertThat(repository.findById(KeyStore.WEAVIATE_KEY)).isEmpty();
    }
}
