package vn.ticketbox.catalog;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class VietnameseTextTest {
    @Test
    void normalizesUppercaseVietnameseAndBothFormsOfD() {
        assertThat(VietnameseText.normalize("ĐÀ LẠT đêm NHẠC")).isEqualTo("da lat dem nhac");
    }

    @Test
    void removesCombiningMarks() {
        assertThat(VietnameseText.normalize("Đa\u0300 La\u0323t NHA\u0323C SÔ\u0301NG"))
                .isEqualTo("da lat nhac song");
    }
}
