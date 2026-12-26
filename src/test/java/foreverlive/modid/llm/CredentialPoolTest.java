package foreverlive.modid.llm;

import org.junit.jupiter.api.Test;
import java.time.Duration;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;

class CredentialPoolTest {
    @Test void rotatesCredentials() {
        CredentialPool pool = new CredentialPool(List.of("one", "two"));
        assertEquals("one", pool.acquire());
        assertEquals("two", pool.acquire());
        assertEquals("one", pool.acquire());
    }
    @Test void coolingDownCredentialIsSkippedAndCanRecover() {
        CredentialPool pool = new CredentialPool(List.of("one", "two"));
        pool.coolDown("one", Duration.ofMinutes(1));
        assertEquals("two", pool.acquire());
        assertEquals(1, pool.availableCount());
        pool.markHealthy("one");
        assertEquals(2, pool.availableCount());
    }
    @Test void removesDuplicateAndBlankCredentials() {
        CredentialPool pool = new CredentialPool(List.of("one", "one", " ", "two"));
        assertEquals(2, pool.size());
    }
}
