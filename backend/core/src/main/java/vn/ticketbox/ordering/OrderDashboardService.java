package vn.ticketbox.ordering;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import vn.ticketbox.ordering.internal.OrderStore;

@Service
public class OrderDashboardService {
    private final OrderStore store;

    OrderDashboardService(OrderStore store) {
        this.store = store;
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public Snapshot read(UUID showtimeId, Position after) {
        return new Snapshot(
                store.dashboardTotals(showtimeId), store.dashboardOrders(showtimeId, after));
    }

    public record Totals(long revenue, long refundRequiredCount) {}

    public record Position(OffsetDateTime createdAt, UUID id) {}

    public record RecentOrder(
            UUID id,
            UUID buyerId,
            String itemsSummary,
            long total,
            OrderStatus status,
            OffsetDateTime createdAt) {}

    public record Snapshot(Totals totals, List<RecentOrder> orders) {}
}
