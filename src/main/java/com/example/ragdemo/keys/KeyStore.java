package com.example.ragdemo.keys;

import org.springframework.core.env.Environment;
import org.springframework.stereotype.Service;

import jakarta.annotation.PostConstruct;

import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The keys and endpoints of the three services.
 *
 * <p><b>Where a value comes from</b>, in this order:
 * <ol>
 *   <li>a value typed in 🔑 Key Management — <b>kept in memory only</b> for the connection settings (keys and URLs):
 *       never written to the database, gone after a restart;</li>
 *   <li>the default from the environment ({@code RAGDEMO_WEAVIATE_URL}, {@code RAGDEMO_WEAVIATE_KEY},
 *       {@code RAGDEMO_OPENROUTER_KEY}, {@code RAGDEMO_SYSTEM1_*} → {@code ragdemo.defaults.*}), read at runtime;</li>
 *   <li>a built-in default (free models, OpenRouter's URL, the address of the private Laya Space).</li>
 * </ol>
 * Only the System 2 model list is stored in H2. The owner's default keys and URL are never shown on the page.
 *
 * <p><b>A key belongs to its address.</b> The configured keys go to the configured addresses only: an address typed in
 * Key Management gets the key typed with it, or none.
 *
 * <p>Every caller (Weaviate, System 1, System 2) asks this class <b>at the moment of each call</b>. Nothing caches a key,
 * so a key saved a second ago is used by the very next call.
 */
@Service
public class KeyStore {

    // ---- setting names (rows in the api_setting table)
    public static final String WEAVIATE_URL = "weaviate.url";
    public static final String WEAVIATE_KEY = "weaviate.key";
    public static final String SYSTEM2_KEY = "system2.key";
    public static final String SYSTEM2_BASE_URL = "system2.baseUrl";
    public static final String SYSTEM2_MODELS = "system2.models";
    public static final String SYSTEM1_URL = "system1.url";
    /** Sent as {@code Authorization: Bearer}: the Hugging Face token that may read the private Laya Space. */
    public static final String SYSTEM1_TOKEN = "system1.token";
    /** Sent as {@code X-API-Key}: this app's own service key for Laya. */
    public static final String SYSTEM1_KEY = "system1.key";

    // ---- defaults: everything except the keys works out of the box
    public static final String DEFAULT_SYSTEM2_BASE_URL = "https://openrouter.ai/api/v1";
    /**
     * Free OpenRouter models, tried in this order (the first that answers wins). Nemotron first: in the live check
     * (2026-10-16) the free Gemma was busy (429) on every call.
     */
    public static final List<String> DEFAULT_SYSTEM2_MODELS = List.of(
            "nvidia/nemotron-3-ultra-550b-a55b:free",   // first choice; the others take over when it is busy (429)
            "nvidia/nemotron-3-super-120b-a12b:free",
            "google/gemma-4-31b-it:free",
            "google/gemma-4-26b-a4b-it:free");
    /** The private Laya Space; the app calls its Jev-compatible {@code /v1/systemone} through the TypeSafe SDK. */
    public static final String DEFAULT_SYSTEM1_URL = "https://letrthang-thannong-aimtas-erp-decision-laya.hf.space";

    /** Connection settings: what a visitor types is held in memory only — never stored in H2. */
    static final Set<String> IN_MEMORY = Set.of(WEAVIATE_URL, WEAVIATE_KEY, SYSTEM2_KEY, SYSTEM2_BASE_URL,
            SYSTEM1_URL, SYSTEM1_TOKEN, SYSTEM1_KEY);
    /** The secrets among them: never shown, not even in part. */
    static final Set<String> SECRETS = Set.of(WEAVIATE_KEY, SYSTEM2_KEY, SYSTEM1_TOKEN, SYSTEM1_KEY);
    /** The address each secret belongs to: it is never sent anywhere else. */
    private static final Map<String, String> ADDRESS_OF = Map.of(WEAVIATE_KEY, WEAVIATE_URL,
            SYSTEM2_KEY, SYSTEM2_BASE_URL, SYSTEM1_TOKEN, SYSTEM1_URL, SYSTEM1_KEY, SYSTEM1_URL);

    /**
     * The address of Weaviate or System 2 and the key that belongs to it, read together.
     *
     * @param ownersAddress false for an address typed in Key Management: the owner's key is not used there
     */
    public record Connection(String url, String key, boolean ownersAddress) {

        /** The status key of what is missing ({@code noKey} at the owner's address), or null when it can be called. */
        public String missing(String noKey) {
            if (!url.isBlank() && !key.isBlank()) return null;
            return ownersAddress ? noKey : "status.ownKeyMissing";
        }

        /** Never prints the key. */
        @Override
        public String toString() {
            return "Connection[" + url + "]";
        }
    }

    /**
     * System 1's address and the two credentials that belong to it, read together.
     *
     * @param ownersSpace the site owner's private Space: it needs both credentials
     */
    public record System1(String url, String token, String key, boolean ownersSpace) {

        /** The status key of what is missing, or null when Laya can be called. */
        public String missing() {
            if (!ownersSpace) return null;   // a server of your own decides itself what it needs
            if (token.isBlank()) return "status.system1.noToken";
            return key.isBlank() ? "status.system1.noKey" : null;
        }

        /** Never prints a credential. */
        @Override
        public String toString() {
            return "System1[" + url + "]";
        }
    }

    private final ApiSettingRepository repository;
    private final Environment environment;
    private final Map<String, String> memory = new ConcurrentHashMap<>();

    public KeyStore(ApiSettingRepository repository, Environment environment) {
        this.repository = repository;
        this.environment = environment;
    }

    /** Older versions stored keys and URLs in H2: remove them, so no key stays in the database. */
    @PostConstruct
    void forgetStoredConnections() {
        if (repository == null) return;
        for (String name : IN_MEMORY) {
            if (repository.existsById(name)) repository.deleteById(name);
        }
    }

    // ---- typed getters (blank = not set)

    /** Weaviate as it is now. Read once per call: address and key always belong together. */
    public synchronized Connection weaviate() {
        return new Connection(address(WEAVIATE_URL), get(WEAVIATE_KEY), atOwnersAddress(WEAVIATE_URL));
    }

    /** System 2 as it is now. Read once per call: address and key always belong together. */
    public synchronized Connection system2() {
        return new Connection(address(SYSTEM2_BASE_URL), get(SYSTEM2_KEY), atOwnersAddress(SYSTEM2_BASE_URL));
    }

    /** One model per line in the UI; blank lines ignored. */
    public List<String> system2Models() {
        String saved = get(SYSTEM2_MODELS);
        if (saved.isBlank()) return DEFAULT_SYSTEM2_MODELS;
        List<String> models = Arrays.stream(saved.split("[\\n,]")).map(String::strip).filter(m -> !m.isEmpty()).toList();
        return models.isEmpty() ? DEFAULT_SYSTEM2_MODELS : models;
    }

    /** System 1 as it is now. Read once per call: address and credentials always belong together. */
    public synchronized System1 system1() {
        String url = address(SYSTEM1_URL);
        return new System1(url, get(SYSTEM1_TOKEN), get(SYSTEM1_KEY),
                atOwnersAddress(SYSTEM1_URL) && url.endsWith(".hf.space"));
    }

    /** The address in use: the typed one, else the owner's. */
    private String address(String urlName) {
        return atOwnersAddress(urlName) ? ownersAddress(urlName) : stripSlash(typed(urlName));
    }

    /** The configured address, else the built-in one (Weaviate has none). */
    private String ownersAddress(String urlName) {
        return stripSlash(orDefault(configured(urlName), switch (urlName) {
            case SYSTEM1_URL -> DEFAULT_SYSTEM1_URL;
            case SYSTEM2_BASE_URL -> DEFAULT_SYSTEM2_BASE_URL;
            default -> "";
        }));
    }

    /** True when no address is typed, or the typed one is exactly the owner's. */
    private boolean atOwnersAddress(String urlName) {
        String typed = typed(urlName);
        return typed == null || withScheme(stripSlash(typed)).equals(withScheme(ownersAddress(urlName)));
    }

    /** False only for a secret whose address is typed: the owner's secret must not go there. */
    private boolean mayUseConfigured(String name) {
        String urlName = ADDRESS_OF.get(name);
        return urlName == null || atOwnersAddress(urlName);
    }

    /** True when a typed address has no key typed for it. Weaviate and System 2 only: your own System 1 may need none. */
    public synchronized boolean ownKeyMissing(String name) {
        return (name.equals(WEAVIATE_KEY) || name.equals(SYSTEM2_KEY)) && !mayUseConfigured(name) && !has(name);
    }

    // ---- read / write

    /**
     * The value saved in Key Management; if none, the default from the configuration ({@code ragdemo.defaults.*} in
     * application.yml, filled from environment variables or a git-ignored application-local.yml — see README);
     * else "". The default of a key is not used while another address is typed for it.
     */
    public synchronized String get(String name) {
        String typed = typed(name);
        if (typed != null) return typed;
        return mayUseConfigured(name) ? configured(name) : "";
    }

    /** What was typed in Key Management (memory for connection settings, H2 for the model list), or null. */
    private String typed(String name) {
        if (IN_MEMORY.contains(name)) return memory.get(name);
        return repository.findById(name).map(ApiSetting::getValue).map(String::strip).orElse(null);
    }

    /** The configured default of a setting, e.g. {@code weaviate.url} → {@code ragdemo.defaults.weaviate.url}. */
    String configured(String name) {
        return environment == null ? "" : environment.getProperty("ragdemo.defaults." + name, "").strip();
    }

    /** True when the value comes from the configuration (the site owner's default), not from Key Management. */
    public synchronized boolean fromConfig(String name) {
        return typed(name) == null && mayUseConfigured(name) && !configured(name).isBlank();
    }

    /** Forgets every typed connection setting (tests). */
    void clearTyped() {
        memory.clear();
    }

    /** True when a value typed in Key Management is in use. */
    public boolean typedIn(String name) {
        return typed(name) != null;
    }

    /**
     * Uses a value from now on; a blank value removes it (so the default applies again). Connection settings stay in
     * memory; only the model list is written to H2. A new address forgets the credentials typed for the old one, so
     * save the address first.
     */
    public synchronized void set(String name, String value) {
        boolean blank = value == null || value.isBlank();
        if (IN_MEMORY.contains(name)) {
            boolean isAddress = ADDRESS_OF.containsValue(name);
            String before = isAddress ? address(name) : null;
            if (blank) memory.remove(name);
            else memory.put(name, value.strip());
            if (isAddress && !address(name).equals(before)) {
                ADDRESS_OF.forEach((secret, urlName) -> {
                    if (urlName.equals(name)) memory.remove(secret);
                });
            }
        } else if (blank) {
            repository.deleteById(name);
        } else {
            repository.save(new ApiSetting(name, value.strip()));
        }
    }

    /**
     * A URL that is safe to show: the site owner's default Weaviate host is masked
     * ({@code https://••••.c0.us-east-1.aws.weaviate.cloud}); a URL typed by a visitor is shown as it is.
     */
    public String shownUrl(String name, String url) {
        if (url == null || url.isBlank() || !fromConfig(name)) return url;
        return url.replaceFirst("^(https?://)[^.]+", "$1••••");
    }

    public boolean has(String name) {
        return !get(name).isBlank();
    }

    /** What the UI may show of a secret: nothing of the key itself. */
    public String masked(String name) {
        return has(name) ? "••••••••" : "";
    }

    public static String mask(String secret) {
        if (secret == null || secret.isBlank()) return "";
        return "••••" + (secret.length() > 8 ? secret.substring(secret.length() - 4) : "");
    }

    private static String orDefault(String value, String fallback) {
        return value.isBlank() ? fallback : value;
    }

    private static String stripSlash(String url) {
        return url.endsWith("/") ? url.substring(0, url.length() - 1) : url;
    }

    /** Weaviate Cloud shows the REST endpoint without "https://"; people paste it either way. */
    public static String withScheme(String url) {
        return url.startsWith("http://") || url.startsWith("https://") ? url : "https://" + url;
    }
}
