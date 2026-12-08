package vn.ticketbox.organizer;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import ticketbox.inventory.v1.ListTicketTypesRequest;
import ticketbox.inventory.v1.TicketType;
import vn.ticketbox.api.model.OrgShowtimeStats;
import vn.ticketbox.api.model.OrgStatsBuyer;
import vn.ticketbox.api.model.OrgStatsKpis;
import vn.ticketbox.api.model.OrgStatsShowtime;
import vn.ticketbox.api.model.OrgStatsShowtime.SaleStatusEnum;
import vn.ticketbox.api.model.OrgStatsTier;
import vn.ticketbox.auth.AuthService;
import vn.ticketbox.catalog.EventService;
import vn.ticketbox.catalog.EventService.DashboardShowtime;
import vn.ticketbox.inventory.api.InventoryPort;
import vn.ticketbox.ordering.OrderDashboardService;
import vn.ticketbox.ordering.OrderDashboardService.Position;
import vn.ticketbox.ordering.OrderDashboardService.RecentOrder;
import vn.ticketbox.organizer.internal.OrgAccessGuard;
import vn.ticketbox.platform.observability.PersonalDataMask;

@Service
class OrgStatsService {
    private static final int PAGE_SIZE = 10;
    private final OrgAccessGuard access;
    private final EventService events;
    private final InventoryPort inventoryPort;
    private final OrderDashboardService orders;
    private final AuthService auth;

    OrgStatsService(
            OrgAccessGuard access,
            EventService events,
            InventoryPort inventoryPort,
            OrderDashboardService orders,
            AuthService auth) {
        this.access = access;
        this.events = events;
        this.inventoryPort = inventoryPort;
        this.orders = orders;
        this.auth = auth;
    }

    OrgShowtimeStats read(UUID user, UUID id, String cursor) {
        var scope =
                events.dashboardShowtime(access.readable(user), id)
                        .orElseThrow(
                                () ->
                                        new OrganizerException(
                                                HttpStatus.NOT_FOUND,
                                                "showtime_not_found",
                                                "Showtime not found."));
        var position = position(cursor);
        var tiers =
                inventoryPort
                        .listTicketTypes(
                                ListTicketTypesRequest.newBuilder()
                                        .addShowtimeId(id.toString())
                                        .build())
                        .getItemsList()
                        .stream()
                        .map(OrgStatsService::tier)
                        .toList();
        var snapshot = orders.read(id, position);
        var page = snapshot.orders().stream().limit(PAGE_SIZE).toList();
        var contacts =
                auth.buyerContacts(
                        page.stream().map(RecentOrder::buyerId).collect(Collectors.toSet()));
        var buyers =
                page.stream()
                        .map(
                                order -> {
                                    var contact = contacts.get(order.buyerId());
                                    return new OrgStatsBuyer(
                                            order.id(),
                                            PersonalDataMask.name(
                                                    contact == null ? null : contact.name()),
                                            PersonalDataMask.email(
                                                    contact == null ? null : contact.email()),
                                            order.itemsSummary(),
                                            order.total(),
                                            OrgStatsBuyer.StatusEnum.fromValue(
                                                    order.status().name()),
                                            order.createdAt());
                                })
                        .toList();
        var kpis =
                new OrgStatsKpis(
                        snapshot.totals().revenue(),
                        tiers.stream().mapToLong(OrgStatsTier::getSold).sum(),
                        tiers.stream().mapToLong(OrgStatsTier::getHeld).sum(),
                        tiers.stream().mapToLong(OrgStatsTier::getRemaining).sum(),
                        snapshot.totals().refundRequiredCount());
        var result = new OrgShowtimeStats(showtime(scope), kpis, tiers, buyers);
        if (snapshot.orders().size() > PAGE_SIZE) {
            var last = page.getLast();
            result.nextCursor(last.createdAt() + "/" + last.id());
        }
        return result;
    }

    private static Position position(String cursor) {
        if (cursor == null) return null;
        try {
            String[] fields = cursor.split("/", -1);
            if (fields.length != 2) throw new IllegalArgumentException();
            return new Position(OffsetDateTime.parse(fields[0]), UUID.fromString(fields[1]));
        } catch (IllegalArgumentException | java.time.DateTimeException ex) {
            throw new OrganizerException(
                    HttpStatus.BAD_REQUEST, "invalid_cursor", "Invalid cursor.");
        }
    }

    private static OrgStatsShowtime showtime(DashboardShowtime showtime) {
        var now = OffsetDateTime.now(ZoneOffset.UTC);
        boolean started = !now.isBefore(showtime.saleStartsAt());
        var status =
                switch (showtime.status()) {
                    case DRAFT -> SaleStatusEnum.DRAFT;
                    case REVIEW -> SaleStatusEnum.REVIEW;
                    case CANCELLED -> SaleStatusEnum.CANCELLED;
                    case PUBLISHED ->
                            !started
                                    ? SaleStatusEnum.UPCOMING
                                    : now.isBefore(showtime.saleEndsAt())
                                            ? SaleStatusEnum.ON_SALE
                                            : SaleStatusEnum.ENDED;
                };
        return new OrgStatsShowtime(
                showtime.id(),
                showtime.startsAt(),
                showtime.title(),
                status,
                started && (status == SaleStatusEnum.ON_SALE || status == SaleStatusEnum.ENDED));
    }

    private static OrgStatsTier tier(TicketType item) {
        var settings = item.getSettings();
        int total = settings.getTotalQty();
        int sold = item.getSoldQty();
        int held = item.getHeldQty();
        int committed = sold + held;
        int progress = total == 0 ? 0 : (int) Math.round(100.0 * committed / total);
        return new OrgStatsTier(
                UUID.fromString(item.getId()),
                settings.getName(),
                settings.getPrice(),
                total,
                sold,
                held,
                total - committed,
                progress);
    }
}
