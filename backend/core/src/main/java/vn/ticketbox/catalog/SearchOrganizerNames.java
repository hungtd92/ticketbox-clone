package vn.ticketbox.catalog;

import java.util.List;
import java.util.Map;
import java.util.UUID;

@FunctionalInterface
public interface SearchOrganizerNames {
    Map<UUID, String> names(List<UUID> ids);
}
