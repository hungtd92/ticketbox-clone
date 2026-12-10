package vn.ticketbox.inventory.adapter.web;

import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.RestController;
import ticketbox.inventory.v1.GetAvailabilityRequest;
import ticketbox.inventory.v1.GetHoldRequest;
import ticketbox.inventory.v1.HoldItem;
import ticketbox.inventory.v1.HoldRequest;
import ticketbox.inventory.v1.ReleaseRequest;
import vn.ticketbox.api.InventoryApi;
import vn.ticketbox.api.model.CreateHoldRequest;
import vn.ticketbox.api.model.HoldDetail;
import vn.ticketbox.api.model.HoldLine;
import vn.ticketbox.api.model.HoldResult;
import vn.ticketbox.api.model.OrderLine;
import vn.ticketbox.api.model.ShowtimeAvailability;
import vn.ticketbox.api.model.TicketTypeAvailability;
import vn.ticketbox.inventory.api.InventoryException;
import vn.ticketbox.inventory.api.InventoryPort;

@RestController
public class HoldController implements InventoryApi {
    private final InventoryPort inventory;

    HoldController(InventoryPort inventory) {
        this.inventory = inventory;
    }

    @Override
    public ResponseEntity<HoldResult> createHold(
            String idempotencyKey, CreateHoldRequest body, String queueToken) {
        var request =
                HoldRequest.newBuilder()
                        .setRequestId(idempotencyKey)
                        .setUserId(subject())
                        .setShowtimeId(body.getShowtimeId().toString());
        if (queueToken != null) {
            request.setQueueToken(queueToken);
        }
        for (var item : body.getItems()) {
            if (item == null) {
                throw InventoryException.invalidRequest();
            }
            request.addItems(
                    HoldItem.newBuilder()
                            .setTicketTypeId(item.getTicketTypeId().toString())
                            .setQty(item.getQty()));
        }
        var hold = inventory.hold(request.build());
        var expires =
                Instant.ofEpochSecond(
                                hold.getExpiresAt().getSeconds(), hold.getExpiresAt().getNanos())
                        .atOffset(ZoneOffset.UTC);
        var items =
                hold.getItemsList().stream()
                        .map(
                                item ->
                                        new HoldLine(
                                                UUID.fromString(item.getTicketTypeId()),
                                                item.getQty()))
                        .toList();
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(new HoldResult(UUID.fromString(hold.getHoldId()), expires, items));
    }

    @Override
    public ResponseEntity<HoldDetail> getHold(UUID id) {
        var hold = inventory.getHold(GetHoldRequest.newBuilder().setHoldId(id.toString()).build());
        if (!subject().equals(hold.getUserId())) {
            throw InventoryException.holdNotFound();
        }
        var items =
                hold.getItemsList().stream()
                        .map(
                                item ->
                                        new OrderLine(
                                                UUID.fromString(item.getTicketTypeId()),
                                                        item.getName(),
                                                item.getQty(), item.getUnitPrice()))
                        .toList();
        return ResponseEntity.ok()
                .header(HttpHeaders.CACHE_CONTROL, "no-store")
                .body(
                        new HoldDetail(
                                id,
                                UUID.fromString(hold.getShowtimeId()),
                                HoldDetail.StatusEnum.fromValue(hold.getStatus()),
                                time(hold.getExpiresAt()),
                                items));
    }

    @Override
    public ResponseEntity<Void> releaseHold(UUID id) {
        inventory.release(
                ReleaseRequest.newBuilder()
                        .setRequestId("http-delete:" + id)
                        .setHoldId(id.toString())
                        .setUserId(subject())
                        .build());
        return ResponseEntity.noContent().build();
    }

    @Override
    public ResponseEntity<ShowtimeAvailability> getAvailability(UUID id) {
        var result =
                inventory.getAvailability(
                        GetAvailabilityRequest.newBuilder().setShowtimeId(id.toString()).build());
        var items =
                result.getItemsList().stream()
                        .map(
                                item ->
                                        new TicketTypeAvailability(
                                                        UUID.fromString(item.getTicketTypeId()),
                                                        item.getName(),
                                                        item.getPrice(),
                                                        item.getRemaining(),
                                                        item.getMaxPerOrder(),
                                                        TicketTypeAvailability.SaleStatusEnum
                                                                .fromValue(item.getSaleStatus()))
                                                .description(item.getDescription())
                                                .totalQty(item.getTotalQty())
                                                .saleStartsAt(time(item.getSaleStartsAt()))
                                                .saleEndsAt(time(item.getSaleEndsAt())))
                        .toList();
        return ResponseEntity.ok()
                .header(HttpHeaders.CACHE_CONTROL, "public, max-age=2")
                .body(new ShowtimeAvailability(items));
    }

    private static java.time.OffsetDateTime time(com.google.protobuf.Timestamp time) {
        return Instant.ofEpochSecond(time.getSeconds(), time.getNanos()).atOffset(ZoneOffset.UTC);
    }

    private static String subject() {
        return SecurityContextHolder.getContext().getAuthentication().getName();
    }
}
