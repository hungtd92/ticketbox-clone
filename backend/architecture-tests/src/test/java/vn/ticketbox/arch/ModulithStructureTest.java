package vn.ticketbox.arch;

import org.junit.jupiter.api.Test;
import org.springframework.modulith.core.ApplicationModules;
import vn.ticketbox.App;

class ModulithStructureTest {
    @Test
    void verifiesApplicationModules() {
        ApplicationModules.of(App.class).verify();
    }
}
