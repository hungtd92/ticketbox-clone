package vn.ticketbox.platform.observability;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class PersonalDataMaskTest {
    @Test
    void masksNamesAndEmails() {
        assertThat(PersonalDataMask.name("Nguyễn Văn Anh")).isEqualTo("N*** A.");
        assertThat(PersonalDataMask.name("  Ánh  ")).isEqualTo("Á***");
        assertThat(PersonalDataMask.name(null)).isEqualTo("***");
        assertThat(PersonalDataMask.email("đ@sub.example.vn")).isEqualTo("đ***@sub.example.vn");
        assertThat(PersonalDataMask.email("nam@example.vn")).isEqualTo("n***@example.vn");
        assertThat(PersonalDataMask.email(null)).isEqualTo("***");
    }
}
