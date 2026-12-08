package vn.ticketbox.ticketing.internal;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class TicketCodeTest {
    @Test
    void usesReadableGroupsWithoutAmbiguousCharacters() {
        assertThat(TicketCode.next()).matches("TBX(-[2-9A-HJ-NP-Z]{4}){3}");
    }
}
