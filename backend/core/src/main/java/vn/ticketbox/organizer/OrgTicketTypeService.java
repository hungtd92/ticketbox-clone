package vn.ticketbox.organizer;

import com.google.protobuf.Timestamp;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ticketbox.inventory.v1.DeleteTicketTypeRequest;
import ticketbox.inventory.v1.ListTicketTypesRequest;
import ticketbox.inventory.v1.TicketType;
import ticketbox.inventory.v1.TicketTypeSettings;
import ticketbox.inventory.v1.UpdateTicketTypeRequest;
import vn.ticketbox.api.model.CreateTicketTypeRequest;
import vn.ticketbox.api.model.OrgEvent.StatusEnum;
import vn.ticketbox.api.model.OrgTicketType;
import vn.ticketbox.catalog.EventService;
import vn.ticketbox.catalog.EventService.TicketShowtime;
import vn.ticketbox.inventory.api.InventoryException;
import vn.ticketbox.inventory.api.InventoryPort;
import vn.ticketbox.organizer.internal.OrgAccessGuard;
import vn.ticketbox.platform.id.UuidV7;

@Service
class OrgTicketTypeService {
    private final EventService events;
    private final OrgAccessGuard access;
    private final InventoryPort inventoryPort;

    OrgTicketTypeService(EventService events, OrgAccessGuard access, InventoryPort inventoryPort) {
        this.events = events;
        this.access = access;
        this.inventoryPort = inventoryPort;
    }

    List<OrgTicketType> list(UUID user, UUID showtime) {
        var scope = events.ticketShowtimes(access.writable(user), showtime, false);
        if (scope.isEmpty()) {
            throw InventoryException.ticketTypeNotFound();
        }
        return types(scope).stream().map(OrgTicketTypeService::toRest).toList();
    }

    @Transactional
    OrgTicketType create(UUID user, UUID id, String requestId, CreateTicketTypeRequest input) {
        var showtime =
                events.ticketShowtimes(access.writable(user), id, true).stream()
                        .findFirst()
                        .orElseThrow(InventoryException::ticketTypeNotFound);
        requireEdit(showtime, false);
        validateEnd(input.getSaleEndsAt(), showtime);
        var settings =
                TicketTypeSettings.newBuilder()
                        .setName(input.getName())
                        .setPrice(input.getPrice())
                        .setTotalQty(input.getTotalQty())
                        .setMaxPerOrder(input.getMaxPerOrder())
                        .setSaleStartsAt(timestamp(input.getSaleStartsAt()))
                        .setSaleEndsAt(timestamp(input.getSaleEndsAt()));
        if (input.getDescription() != null) {
            settings.setDescription(input.getDescription());
        }
        return toRest(
                inventoryPort
                        .createTicketType(
                                ticketbox.inventory.v1.CreateTicketTypeRequest.newBuilder()
                                        .setShowtimeId(id.toString())
                                        .setRequestId(requestId)
                                        .setSettings(settings)
                                        .build())
                        .getItem());
    }

    @Transactional
    OrgTicketType update(UUID user, UUID id, vn.ticketbox.api.model.TicketTypeSettings input) {
        var owned = owned(user, id);
        requireEdit(owned.showtime(), true);
        var before = owned.type().getSettings();
        validateEnd(
                input.getSaleEndsAt() == null
                        ? time(before.getSaleEndsAt())
                        : input.getSaleEndsAt(),
                owned.showtime());
        var settings = TicketTypeSettings.newBuilder();
        if (input.getName() != null) settings.setName(input.getName());
        if (input.getDescription() != null) settings.setDescription(input.getDescription());
        if (input.getPrice() != null) settings.setPrice(input.getPrice());
        if (input.getTotalQty() != null) settings.setTotalQty(input.getTotalQty());
        if (input.getMaxPerOrder() != null) settings.setMaxPerOrder(input.getMaxPerOrder());
        if (input.getSaleStartsAt() != null)
            settings.setSaleStartsAt(timestamp(input.getSaleStartsAt()));
        if (input.getSaleEndsAt() != null) settings.setSaleEndsAt(timestamp(input.getSaleEndsAt()));
        return toRest(
                inventoryPort
                        .updateTicketType(
                                UpdateTicketTypeRequest.newBuilder()
                                        .setShowtimeId(owned.type().getShowtimeId())
                                        .setTicketTypeId(id.toString())
                                        .setRequestId(UuidV7.next().toString())
                                        .setIncreaseOnly(
                                                owned.showtime().status() == StatusEnum.PUBLISHED)
                                        .setSettings(settings)
                                        .build())
                        .getItem());
    }

    @Transactional
    void delete(UUID user, UUID id) {
        var owned = owned(user, id);
        requireEdit(owned.showtime(), false);
        inventoryPort.deleteTicketType(
                DeleteTicketTypeRequest.newBuilder()
                        .setTicketTypeId(id.toString())
                        .setShowtimeId(owned.type().getShowtimeId())
                        .setRequestId(id.toString())
                        .build());
    }

    private List<TicketType> types(List<TicketShowtime> scope) {
        return inventoryPort
                .listTicketTypes(
                        ListTicketTypesRequest.newBuilder()
                                .addAllShowtimeId(
                                        scope.stream()
                                                .map(showtime -> showtime.id().toString())
                                                .toList())
                                .build())
                .getItemsList();
    }

    private OwnedType owned(UUID user, UUID typeId) {
        var scope = events.ticketShowtimes(access.writable(user), null, true);
        if (scope.isEmpty()) {
            throw InventoryException.ticketTypeNotFound();
        }
        var type =
                types(scope).stream()
                        .filter(item -> item.getId().equals(typeId.toString()))
                        .findFirst()
                        .orElseThrow(InventoryException::ticketTypeNotFound);
        var showtime =
                scope.stream()
                        .filter(item -> item.id().toString().equals(type.getShowtimeId()))
                        .findFirst()
                        .orElseThrow();
        return new OwnedType(showtime, type);
    }

    private static void requireEdit(TicketShowtime showtime, boolean update) {
        if (showtime.status() == StatusEnum.PUBLISHED && !update) {
            throw InventoryException.ticketTypeLocked();
        }
        if (showtime.status() != StatusEnum.DRAFT && showtime.status() != StatusEnum.PUBLISHED) {
            throw new OrganizerException(
                    HttpStatus.CONFLICT, "event_not_editable", "This event cannot be edited.");
        }
    }

    private static void validateEnd(OffsetDateTime end, TicketShowtime showtime) {
        if (end.isAfter(showtime.startsAt())) {
            throw InventoryException.invalidSaleWindow();
        }
    }

    private static OrgTicketType toRest(TicketType item) {
        var settings = item.getSettings();
        return new OrgTicketType(
                settings.getName(),
                settings.getDescription(),
                settings.getPrice(),
                settings.getTotalQty(),
                settings.getMaxPerOrder(),
                time(settings.getSaleStartsAt()),
                time(settings.getSaleEndsAt()),
                UUID.fromString(item.getId()),
                UUID.fromString(item.getShowtimeId()),
                item.getSoldQty(),
                item.getHeldQty());
    }

    private static Timestamp timestamp(OffsetDateTime time) {
        return Timestamp.newBuilder()
                .setSeconds(time.toEpochSecond())
                .setNanos(time.getNano())
                .build();
    }

    private static OffsetDateTime time(Timestamp value) {
        return Instant.ofEpochSecond(value.getSeconds(), value.getNanos()).atOffset(ZoneOffset.UTC);
    }

    private record OwnedType(TicketShowtime showtime, TicketType type) {}
}
