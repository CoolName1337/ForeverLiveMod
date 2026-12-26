package foreverlive.modid.llm;

import java.time.Duration;
import java.util.List;

/** Backwards-compatible LLM facade over the shared credential pool. */
public final class ProviderKeyRotator {
    private final CredentialPool pool;
    public ProviderKeyRotator(List<String> keys) { this.pool = new CredentialPool(keys); }
    public String acquire() { return pool.acquire(); }
    public void coolDown(String key, Duration duration) { pool.coolDown(key, duration); }
    public void markHealthy(String key) { pool.markHealthy(key); }
    public int size() { return pool.size(); }
    public int availableCount() { return pool.availableCount(); }
}
