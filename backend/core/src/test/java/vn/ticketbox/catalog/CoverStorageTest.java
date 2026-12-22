package vn.ticketbox.catalog;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import vn.ticketbox.catalog.internal.CoverStorage;

class CoverStorageTest {
    @Test
    void constructsPathStyleDevAndSameOriginStagingUrls() {
        String key = "event-covers/example.png";
        var dev = storage("");
        assertThat(dev.publicUrl(null)).isNull();
        assertThat(dev.publicUrl("legacy")).isEqualTo("http://storage/bucket/legacy");
        assertThat(dev.publicUrl(key)).isEqualTo("http://storage/bucket/" + key);
        assertThat(storage("https://web.test/").publicUrl(key))
                .isEqualTo("https://web.test/" + key);
    }

    private CoverStorage storage(String base) {
        return new CoverStorage("http://storage/", "bucket", base, "", "", "us-east-1");
    }
}
